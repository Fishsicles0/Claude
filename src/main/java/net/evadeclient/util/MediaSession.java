package net.evadeclient.util;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * What's playing on the PC (Spotify, a browser tab, any player that shows in Windows' media overlay), for the Now
 * Playing HUD. Windows only: one small PowerShell process asks Windows' media controls once a second and prints a line
 * of JSON; it runs only while the HUD is on and is stopped with it. Play/pause, next and previous each start a short
 * PowerShell command. Nothing leaves the PC.
 */
public final class MediaSession {
    private MediaSession() {}

    /** One reading. {@code positionMs} is where the track was at {@code readAt} (System.currentTimeMillis()). */
    public record Track(String title, String artist, String app, boolean playing, long positionMs, long durationMs, long readAt) {
        /** Where the track is now, moving on from the last reading while it plays. */
        public long positionNow() {
            if (!playing || durationMs <= 0) return positionMs;
            return Math.min(durationMs, positionMs + (System.currentTimeMillis() - readAt));
        }
    }

    public static final boolean SUPPORTED = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");

    private static volatile Track current;
    private static volatile Process process;
    private static volatile String lastError;
    private static boolean hooked;
    private static long lastStart;

    /** The current track, or null when nothing is playing (or not on Windows). */
    public static Track current() { return current; }

    public static String lastError() { return lastError; }

    /** Tests: pretend a reading arrived. */
    public static void setForTest(Track t) { current = t; }

    // Windows PowerShell 5.1 can await WinRT calls through AsTask; this preamble finds it and the session manager.
    private static final String PREAMBLE = String.join("\n",
            "$ErrorActionPreference='Stop'",
            "[Console]::OutputEncoding = [System.Text.Encoding]::UTF8",
            "Add-Type -AssemblyName System.Runtime.WindowsRuntime",
            "$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | ? { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' })[0]",
            "function Await($op, [Type]$t) { $task = $asTask.MakeGenericMethod($t).Invoke($null, @($op)); $task.Wait(-1) | Out-Null; $task.Result }",
            "[Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager,Windows.Media.Control,ContentType=WindowsRuntime] | Out-Null",
            "$mgr = Await ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager]::RequestAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionManager])");

    private static final String WATCH = PREAMBLE + "\n" + String.join("\n",
            "while ($true) {",
            "  try {",
            "    $s = $mgr.GetCurrentSession()",
            "    if ($s -eq $null) { '{\"none\":true}' } else {",
            "      $p = Await ($s.TryGetMediaPropertiesAsync()) ([Windows.Media.Control.GlobalSystemMediaTransportControlsSessionMediaProperties])",
            "      $i = $s.GetPlaybackInfo(); $t = $s.GetTimelineProperties()",
            "      $o = @{ title = [string]$p.Title; artist = [string]$p.Artist; app = [string]$s.SourceAppUserModelId;",
            "              status = [string]$i.PlaybackStatus; pos = [long]$t.Position.TotalMilliseconds;",
            "              dur = [long]($t.EndTime.TotalMilliseconds - $t.StartTime.TotalMilliseconds);",
            "              at = [long]$t.LastUpdatedTime.ToUnixTimeMilliseconds() }",
            "      $o | ConvertTo-Json -Compress",
            "    }",
            "  } catch { '{\"error\":' + (ConvertTo-Json ([string]$_.Exception.Message)) + '}' }",
            "  [Console]::Out.Flush()",
            "  Start-Sleep -Milliseconds 1000",
            "}");

    /** Starts watching (no-op if already running or not on Windows). */
    public static synchronized void start() {
        if (!SUPPORTED || (process != null && process.isAlive())) return;
        long now = System.currentTimeMillis();
        if (now - lastStart < 30_000) return;                 // it ended or failed: try again at most every 30 s
        lastStart = now;
        try {
            Process p = powershell(WATCH).start();
            process = p;
            if (!hooked) {
                hooked = true;
                Runtime.getRuntime().addShutdownHook(new Thread(MediaSession::stop, "Evade Now Playing stop"));
            }
            Thread t = new Thread(() -> read(p), "Evade Now Playing");
            t.setDaemon(true);
            t.start();
        } catch (Exception e) {
            lastError = e.getMessage();
            EvadeClient.LOG.warn("Now Playing: couldn't start PowerShell: {}", e.toString());
        }
    }

    /** Stops watching and forgets the track. */
    public static synchronized void stop() {
        lastStart = 0;
        Process p = process;
        process = null;
        current = null;
        if (p != null) p.destroy();
    }

    /** Play/pause, next or previous on the current player ("toggle", "next", "previous"). */
    public static void control(String what) {
        if (!SUPPORTED) return;
        String call = switch (what) {
            case "next" -> "TrySkipNextAsync";
            case "previous" -> "TrySkipPreviousAsync";
            default -> "TryTogglePlayPauseAsync";
        };
        String script = PREAMBLE + "\n$s = $mgr.GetCurrentSession(); if ($s) { Await ($s." + call + "()) ([bool]) | Out-Null }";
        Thread t = new Thread(() -> {
            try {
                Process p = powershell(script).start();
                p.waitFor(10, TimeUnit.SECONDS);
                p.destroy();
            } catch (Exception e) {
                lastError = e.getMessage();
            }
        }, "Evade media key");
        t.setDaemon(true);
        t.start();
    }

    private static ProcessBuilder powershell(String script) {
        String enc = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        return new ProcessBuilder("powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                "-WindowStyle", "Hidden", "-EncodedCommand", enc).redirectErrorStream(true);
    }

    private static void read(Process p) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null && process == p) accept(line);
        } catch (Exception e) {
            lastError = e.getMessage();
        }
        if (process == p) current = null;
    }

    /** One line from the watcher (public for tests). Lines that aren't JSON are ignored. */
    public static void accept(String line) {
        String s = line.trim();
        if (!s.startsWith("{")) return;
        try {
            JsonObject o = JsonParser.parseString(s).getAsJsonObject();
            if (o.has("error")) { lastError = o.get("error").getAsString(); return; }
            if (o.has("none")) { current = null; return; }
            String title = str(o, "title"), artist = str(o, "artist");
            if (title.isBlank()) { current = null; return; }
            long now = System.currentTimeMillis();
            long at = o.has("at") ? o.get("at").getAsLong() : now;
            if (at <= 0 || at > now) at = now;
            current = new Track(title, artist, appName(str(o, "app")), "Playing".equalsIgnoreCase(str(o, "status")),
                    Math.max(0, o.has("pos") ? o.get("pos").getAsLong() : 0), Math.max(0, o.has("dur") ? o.get("dur").getAsLong() : 0), at);
        } catch (RuntimeException e) {
            // a half-written line: the next one comes in a second
        }
    }

    private static String str(JsonObject o, String k) {
        return o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : "";
    }

    /** "Spotify.exe" / "SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify" / "308046B0AF4A39CB" -> a readable app name. */
    public static String appName(String id) {
        String l = id.toLowerCase(Locale.ROOT);
        if (l.contains("spotify")) return "Spotify";
        if (l.contains("chrome")) return "Chrome";
        if (l.contains("msedge") || l.contains("microsoftedge")) return "Edge";
        if (l.contains("firefox") || l.equals("308046b0af4a39cb")) return "Firefox";
        if (l.contains("zunemusic") || l.contains("media.player")) return "Media Player";
        if (l.contains("vlc")) return "VLC";
        if (l.contains("music.ui") || l.contains("applemusic")) return "Apple Music";
        if (l.contains("youtube")) return "YouTube";
        String base = id.replaceAll("(?i)\\.exe$", "");
        int bang = base.lastIndexOf('!');
        if (bang >= 0) base = base.substring(bang + 1);
        return base.length() > 20 || base.matches("[0-9A-Fa-f]{12,}") ? "" : base;
    }

    /** m:ss (or h:mm:ss). */
    public static String clock(long ms) {
        long s = Math.max(0, ms / 1000);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }
}

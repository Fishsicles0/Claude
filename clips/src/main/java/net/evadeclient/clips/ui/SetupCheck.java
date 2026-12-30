package net.evadeclient.clips.ui;

import net.evadeclient.clips.ClipsApp;
import net.evadeclient.clips.core.CaptureEngine;
import net.evadeclient.clips.core.CaptureSource;
import net.evadeclient.clips.core.Ffmpeg;
import net.evadeclient.clips.core.LoopbackAudio;
import net.evadeclient.clips.core.Settings;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * "Is everything ready?" on the Record page: the things that make a first clip fail (no ffmpeg, no game sound,
 * keys that don't work in game, a full disk, a capture error), each checked in plain words with a one-click fix
 * where there is one. When everything is fine it's one green line; anything wrong opens it.
 */
public final class SetupCheck extends JPanel {
    public enum Level { OK, INFO, WARN, BAD }

    /** One line of the check: what was checked, what was found, and (optionally) a button that fixes it. */
    public record Item(Level level, String title, String detail, String fixLabel, Runnable fix) {
        Item(Level level, String title, String detail) { this(level, title, detail, null, null); }
    }

    private final App app;
    /** Fixes the Record page owns: pick the lightest quality preset, turn game sound on. */
    private final Runnable useLightPreset, gameSoundOn;
    private final JLabel summary = Theme.label(" ", 14f, true, Theme.TEXT);
    private final JLabel summarySub = Theme.label(" ", 12f, false, Theme.DIM);
    private final StatusDot dot = new StatusDot();
    private final JPanel list = new JPanel();
    private final JButton toggle = Theme.button("Show details", null, false);
    private final JButton again = Theme.button("Check again", null, false);
    private boolean open, userToggled, running, runAgain;
    private List<Item> last = List.of();
    private final Timer recheck;

    SetupCheck(App app, Runnable useLightPreset, Runnable gameSoundOn) {
        super(new BorderLayout());
        this.app = app;
        this.useLightPreset = useLightPreset;
        this.gameSoundOn = gameSoundOn;
        setOpaque(false);
        Theme.pad(this, 16, 20, 16, 20);
        setAlignmentX(LEFT_ALIGNMENT);

        JPanel head = new JPanel(new BorderLayout(14, 0));
        head.setOpaque(false);
        head.add(dot, BorderLayout.WEST);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        words.add(summary);
        words.add(Box.createVerticalStrut(2));
        words.add(summarySub);
        head.add(words, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        toggle.addActionListener(e -> { userToggled = true; setOpen(!open); });
        again.addActionListener(e -> run());
        again.setToolTipText("Run every check again");
        buttons.add(again);
        buttons.add(toggle);
        head.add(buttons, BorderLayout.EAST);
        add(head, BorderLayout.NORTH);

        list.setOpaque(false);
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        Theme.pad(list, 12, 0, 0, 0);
        list.setVisible(false);
        add(list, BorderLayout.CENTER);

        // Re-checked when the things it looks at change (capture state, Minecraft opening), at most every 4 s.
        recheck = new Timer(4000, e -> run());
        recheck.setRepeats(false);
        app.engine.onStatus(s -> SwingUtilities.invokeLater(() -> { if (!recheck.isRunning()) recheck.restart(); }));
        app.onCaptureSettingsChanged(() -> { if (!recheck.isRunning()) recheck.restart(); });
        app.onFfmpegChanged(() -> SwingUtilities.invokeLater(this::run));
        summary.setText("Checking your setup…");
        summarySub.setText("Making sure your first clip will work");
        run();
    }

    @Override protected void paintComponent(Graphics g) { Theme.paintCard(g, getWidth(), getHeight()); }

    @Override public Dimension getMaximumSize() { return new Dimension(Integer.MAX_VALUE, getPreferredSize().height); }

    /** Runs every check off the UI thread (device and encoder probes can take a moment), then shows the result. */
    void run() {
        if (running) { runAgain = true; return; } // a setting changed while checking: check once more after this
        running = true;
        again.setEnabled(false);
        Thread t = new Thread(() -> {
            List<Item> items;
            try { items = check(app, useLightPreset, gameSoundOn); } catch (Exception e) { items = List.of(new Item(Level.WARN, "Setup check", "Couldn't finish: " + e.getMessage())); }
            List<Item> done = items;
            SwingUtilities.invokeLater(() -> { running = false; again.setEnabled(true); show(done); if (runAgain) { runAgain = false; run(); } });
        }, "setup-check");
        t.setDaemon(true);
        t.start();
    }

    List<Item> items() { return last; }

    /** Opens the details for the screenshots. */
    void openForShots() { userToggled = true; setOpen(true); }

    private void show(List<Item> items) {
        last = items;
        Level worst = Level.OK;
        int problems = 0;
        for (Item i : items) {
            if (i.level().ordinal() > worst.ordinal()) worst = i.level();
            if (i.level() == Level.WARN || i.level() == Level.BAD) problems++;
        }
        dot.level = worst == Level.INFO ? Level.OK : worst;
        dot.repaint();
        if (problems == 0) {
            summary.setText("Everything's ready");
            boolean mc = app.minecraftRunning();
            summarySub.setText(mc ? "Press " + app.settings.hotkeySaveClip + " in Minecraft to save the last " + RecordPanel.label(app.settings.replaySeconds) + "."
                    : "Open Minecraft with Evade Client and instant replay starts by itself.");
        } else {
            summary.setText(problems == 1 ? "1 thing to fix before you clip" : problems + " things to fix before you clip");
            Item first = items.stream().filter(i -> i.level() == Level.BAD).findFirst()
                    .orElse(items.stream().filter(i -> i.level() == Level.WARN).findFirst().orElse(null));
            summarySub.setText(first == null ? " " : first.title() + ": " + first.detail());
        }
        list.removeAll();
        for (int k = 0; k < items.size(); k++) {
            if (k > 0) list.add(divider());
            list.add(row(items.get(k)));
        }
        // Problems open the list by themselves (unless the user closed it); all-green stays one line.
        if (!userToggled) setOpen(problems > 0);
        else { list.revalidate(); list.repaint(); }
        revalidate();
        repaint();
    }

    private void setOpen(boolean o) {
        open = o;
        list.setVisible(o);
        toggle.setText(o ? "Hide details" : "Show details");
        Component p = getParent();
        while (p != null && !(p instanceof javax.swing.JScrollPane)) p = p.getParent();
        revalidate();
        repaint();
        if (p != null) { p.revalidate(); p.repaint(); }
    }

    private JPanel row(Item it) {
        JPanel r = new JPanel(new BorderLayout(12, 0));
        r.setOpaque(false);
        r.setAlignmentX(LEFT_ALIGNMENT);
        Theme.pad(r, 9, 2, 9, 0);
        StatusDot d = new StatusDot();
        d.level = it.level();
        d.small = true;
        r.add(d, BorderLayout.WEST);
        JPanel words = new JPanel();
        words.setOpaque(false);
        words.setLayout(new BoxLayout(words, BoxLayout.Y_AXIS));
        words.add(Theme.label(it.title(), 13.5f, true, Theme.TEXT));
        words.add(Box.createVerticalStrut(2));
        JLabel detail = Theme.label("<html>" + esc(it.detail()) + "</html>", 12f, false, it.level() == Level.BAD ? Theme.RED_HI : Theme.DIM);
        words.add(detail);
        r.add(words, BorderLayout.CENTER);
        if (it.fix() != null && it.fixLabel() != null) {
            JButton fix = Theme.button(it.fixLabel(), null, it.level() == Level.BAD);
            fix.addActionListener(e -> { it.fix().run(); recheck.restart(); });
            JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
            right.setOpaque(false);
            right.add(fix);
            r.add(right, BorderLayout.EAST);
        }
        return r;
    }

    private static JPanel divider() {
        JPanel d = new JPanel();
        d.setBackground(Theme.BORDER);
        d.setPreferredSize(new Dimension(1, 1));
        d.setMaximumSize(new Dimension(Integer.MAX_VALUE, 1));
        d.setAlignmentX(LEFT_ALIGNMENT);
        return d;
    }

    private static String esc(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    // ------------------------------------------------------------------ the checks

    /** Every check, in the order a beginner would hit them. Runs off the UI thread. */
    public static List<Item> check(App app, Runnable useLightPreset, Runnable gameSoundOn) {
        Settings s = app.settings;
        boolean test = s.source.startsWith("test");
        List<Item> out = new ArrayList<>();

        // 1. ffmpeg: nothing records without it.
        boolean ff = Ffmpeg.available();
        if (ff) out.add(new Item(Level.OK, "Video tools", "Installed and working."));
        else if (Ffmpeg.WINDOWS) out.add(new Item(Level.BAD, "Video tools", "Missing, so nothing can be recorded yet. One click sets them up (about 90 MB, once).",
                "Set up", () -> ClipsApp.downloadFfmpeg(app, java.awt.KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow())));
        else out.add(new Item(Level.BAD, "Video tools", Ffmpeg.MAC ? "Missing. Install ffmpeg (brew install ffmpeg), then press Check again."
                : "Missing. Install ffmpeg from your package manager, then press Check again."));

        // 2. Minecraft: instant replay only runs while it's open.
        if (app.minecraftRunning() && app.engine.isLive()) out.add(new Item(Level.OK, "Minecraft", "Minecraft with Evade Client is open, and instant replay is running."));
        else if (app.minecraftRunning()) out.add(new Item(Level.INFO, "Minecraft", s.replayEnabled ? "Open. Instant replay isn't running yet."
                : "Open, but instant replay is switched off."));
        else if (!s.replayEnabled || !s.autoReplayForGames) out.add(new Item(Level.INFO, "Minecraft", "Not open. Instant replay won't turn on by itself: "
                + (s.replayEnabled ? "that's switched off in Settings, Behavior." : "it's switched off.")));
        else out.add(new Item(Level.INFO, "Minecraft", "Not open. Start Minecraft with Evade Client and instant replay turns on by itself."));

        // 3. The encoder: the graphics card keeps the game fast; the processor costs frames.
        if (ff) {
            List<String> encs = Ffmpeg.captureEncoders("h264");
            String best = encs.isEmpty() ? "" : encs.get(0);
            boolean gpu = !best.isEmpty() && !best.startsWith("lib");
            if (gpu) out.add(new Item(Level.OK, "Recording uses your graphics card", Ffmpeg.encoderLabel(CaptureEngine.previewEncoder(s)).replace(" (GPU)", "")
                    + ", so Minecraft keeps its FPS while you record."));
            // Built-in graphics runs the game and the recorder on one chip: 1080p 60 there stutters and ends late.
            boolean heavyCapture = s.resolution == 0 || s.resolution > 720 || s.fps > 30;
            if (gpu && heavyCapture && !test && net.evadeclient.clips.core.GpuInfo.integratedOnly()) {
                if (s.keepUp) out.add(new Item(Level.INFO, "Built-in graphics",
                        "Clips record at 720p 30 FPS on this PC so the game and your clips stay smooth (Keep clips smooth, under Advanced)."));
                else out.add(new Item(Level.WARN, "Built-in graphics",
                        "1080p or 60 FPS on built-in graphics makes clips stutter and end late. The Smooth preset fixes it.",
                        "Use Smooth", useLightPreset));
            }
            else if (!gpu) {
                boolean heavy = s.resolution == 0 || s.resolution > 720 || s.fps > 30;
                out.add(new Item(heavy ? Level.WARN : Level.OK, "Recording uses your processor",
                        "No graphics-card recorder was found" + (heavy ? ". The Smooth preset keeps Minecraft fast on this PC." : ", so the light Smooth preset is in use."),
                        heavy ? "Use Smooth" : null, heavy ? useLightPreset : null));
            }
        }

        // 4. Game sound: a silent clip is the most common first-day surprise.
        if (!s.recordSystemAudio) out.add(new Item(Level.WARN, "Game sound", "Off, so your clips will be silent.", "Turn on", gameSoundOn));
        else if (!test && (Ffmpeg.WINDOWS || Ffmpeg.MAC) && s.systemAudioDevice.isBlank()
                && !(Ffmpeg.WINDOWS && LoopbackAudio.windowsAvailable()) && CaptureSource.defaultSystemAudio() == null)
            out.add(new Item(Level.BAD, "Game sound", Ffmpeg.WINDOWS
                    ? "No sound device to record from. Turn on \"Stereo Mix\" (Sound settings, Recording) or install VB-Cable, then press Check again."
                    : "No sound device to record from. Install BlackHole, then press Check again."));
        else out.add(new Item(Level.OK, "Game sound", "Recorded on its own track."));

        // 5. Microphone: only checked when it's on.
        if (!s.recordMic) out.add(new Item(Level.INFO, "Microphone", "Off. Turn it on under Sound if you want your voice in clips."));
        else if (!test && s.micDevice.isBlank() && CaptureSource.defaultMic() == null)
            out.add(new Item(Level.BAD, "Microphone", "On, but no microphone was found. Plug one in, or turn it off under Sound."));
        else out.add(new Item(Level.OK, "Microphone", "Recorded on its own track" + (s.micNoiseRemoval ? ", with fan, keyboard and hiss noise taken out." : ", so you can turn it down per clip.")));

        // 5b. Voice chat: only checked when it's on.
        if (s.recordVoice) {
            if (!s.voiceDevice.isBlank()) out.add(new Item(Level.OK, "Voice chat", "Recorded from the device you picked, on its own track."));
            else if (test) out.add(new Item(Level.OK, "Voice chat", "Recorded on its own track."));
            else if (Ffmpeg.WINDOWS) {
                var va = net.evadeclient.clips.core.GameDetector.voiceApp();
                out.add(va.isPresent()
                        ? new Item(Level.OK, "Voice chat", va.get().name() + " is open: friends' voices go on their own track, nothing to install.")
                        : new Item(Level.INFO, "Voice chat", "Open Discord, TeamSpeak or Mumble and friends' voices are recorded on their own track."));
            } else out.add(new Item(Level.WARN, "Voice chat", "On, but no device is picked. Set your chat app's output to BlackHole and pick it under Advanced settings."));
        }

        // 6. Hotkeys that work in fullscreen Minecraft.
        if (app.hotkeys.active())
            out.add(new Item(Level.OK, "Hotkeys", s.hotkeySaveClip + " saves a replay, " + s.hotkeyRecord + " records, even in fullscreen."));
        else if (app.hotkeysTried())
            out.add(new Item(Level.WARN, "Hotkeys", "Keys outside this window don't work on this PC. Evade Client's own clip key in game still works, and so do the buttons here."));

        // 7. Disk space where clips are saved.
        long free = freeSpace(s.clipsDir());
        if (free >= 0) {
            double gb = free / 1e9;
            String where = String.format(Locale.ROOT, "%.0f GB free where clips are saved", gb);
            if (gb < 2) out.add(new Item(Level.BAD, "Space for clips", String.format(Locale.ROOT, "Only %.1f GB free. Free some space or move the clips folder in Settings.", gb)));
            else if (gb < 10) out.add(new Item(Level.WARN, "Space for clips", where + ". That's about " + minutesFor(free, app) + " of recording."));
            else out.add(new Item(Level.OK, "Space for clips", where + "."));
        }

        // 7b. Look back keeps its minutes on disk while you play: make sure they fit with room to spare.
        if (free >= 0 && s.bufferSeconds() > 600) {
            long need = (long) (bitsPerSecond(s) / 8.0 * (s.bufferSeconds() + 3));
            if (free < need * 3L + 2_000_000_000L)
                out.add(new Item(Level.WARN, "Look back", String.format(Locale.ROOT,
                        "Reaching back %s needs about %.1f GB while you play, and this drive is nearly full. Pick a shorter Look back under Instant replay.",
                        RecordPanel.label(s.bufferSeconds()), need / 1e9)));
        }

        // 8. The last capture: an error stays here until it's fixed.
        CaptureEngine.Status st = app.status;
        if (st.state() == CaptureEngine.State.ERROR)
            out.add(new Item(Level.BAD, "Last capture", st.message() == null || st.message().isBlank() ? "Capture stopped with an error." : st.message()));
        return out;
    }

    /** Usable bytes on the drive of {@code dir} (or its nearest existing parent), or -1 if unknown. */
    static long freeSpace(Path dir) {
        try {
            Path p = dir.toAbsolutePath();
            while (p != null && !Files.exists(p)) p = p.getParent();
            return p == null ? -1 : Files.getFileStore(p).getUsableSpace();
        } catch (Exception e) {
            return -1;
        }
    }

    /** The most a second of capture can cost at the current settings (video ceiling plus sound). */
    private static long bitsPerSecond(Settings s) {
        Dimension out = CaptureSource.outputSize(s);
        try {
            return (s.replayBitrateMbps > 0 ? (long) (s.replayBitrateMbps * 1e6)
                    : Ffmpeg.liveCapBits(CaptureEngine.previewEncoder(s), s.quality, s.fps, out.width, out.height)) + 480_000L;
        } catch (Exception e) {
            return 8_000_000;
        }
    }

    /** "about 40 minutes" / "about 3 hours": how much the free space holds at the current settings. */
    private static String minutesFor(long free, App app) {
        Settings s = app.settings;
        Dimension out = CaptureSource.outputSize(s);
        long bits;
        try {
            bits = s.replayBitrateMbps > 0 ? (long) (s.replayBitrateMbps * 1e6)
                    : Ffmpeg.liveCapBits(CaptureEngine.previewEncoder(s), s.quality, s.fps, out.width, out.height);
        } catch (Exception e) {
            bits = 8_000_000;
        }
        double minutes = free * 8.0 / Math.max(1, bits) / 60;
        return minutes >= 120 ? Math.round(minutes / 60) + " hours" : Math.round(minutes) + " minutes";
    }

    /** A round status light: green tick, grey dot, gold "!" or red "×". */
    private static final class StatusDot extends JPanel {
        Level level = Level.INFO;
        boolean small;

        StatusDot() { setOpaque(false); }

        @Override public Dimension getPreferredSize() { return small ? new Dimension(20, 20) : new Dimension(34, 34); }

        @Override protected void paintComponent(Graphics g0) {
            Graphics2D g = (Graphics2D) g0.create();
            Theme.hq(g);
            int d = small ? 18 : 30, x = 0, y = (getHeight() - d) / 2;
            Color c = switch (level) { case OK -> Theme.OK; case INFO -> Theme.FAINT; case WARN -> Theme.GOLD; case BAD -> Theme.RED_HI; };
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 50));
            g.fill(new Ellipse2D.Double(x, y, d, d));
            g.setColor(c);
            g.setStroke(new BasicStroke(small ? 1.8f : 2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double cx = x + d / 2.0, cy = y + d / 2.0, u = d / 30.0;
            switch (level) {
                case OK -> {
                    Path2D p = new Path2D.Double();
                    p.moveTo(cx - 7 * u, cy);
                    p.lineTo(cx - 2 * u, cy + 5 * u);
                    p.lineTo(cx + 7.5 * u, cy - 5 * u);
                    g.draw(p);
                }
                case INFO -> g.fill(new Ellipse2D.Double(cx - 3 * u, cy - 3 * u, 6 * u, 6 * u));
                case WARN -> {
                    g.drawLine((int) cx, (int) (cy - 7 * u), (int) cx, (int) (cy + 2 * u));
                    g.fill(new Ellipse2D.Double(cx - 1.6 * u, cy + 5 * u, 3.2 * u, 3.2 * u));
                }
                case BAD -> {
                    g.drawLine((int) (cx - 5.5 * u), (int) (cy - 5.5 * u), (int) (cx + 5.5 * u), (int) (cy + 5.5 * u));
                    g.drawLine((int) (cx + 5.5 * u), (int) (cy - 5.5 * u), (int) (cx - 5.5 * u), (int) (cy + 5.5 * u));
                }
            }
            g.dispose();
        }
    }
}

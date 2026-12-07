package net.evadeclient.clips.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Which graphics chips this PC has. Built-in graphics (the GPU inside the processor, as in most laptops and many
 * small desktops) runs the game and the video encoder on the same chip and shares the PC's memory, so 1080p 60
 * FPS capture there leaves the game and the clips stuttering: capture drops to 720p 30 FPS on such PCs.
 */
public final class GpuInfo {
    private GpuInfo() {}

    private static volatile List<String> adapters;

    /** The display adapters' names (Windows; empty elsewhere or when Windows doesn't answer). Cached. */
    public static List<String> adapters() {
        List<String> a = adapters;
        if (a != null) return a;
        List<String> found = new ArrayList<>();
        if (Ffmpeg.WINDOWS) {
            String out = Ffmpeg.capture(List.of("powershell", "-NoProfile", "-NonInteractive", "-Command",
                    "Get-CimInstance Win32_VideoController | ForEach-Object { $_.Name }"), 15);
            for (String line : out.split("\r?\n")) if (!line.isBlank()) found.add(line.trim());
        }
        adapters = List.copyOf(found);
        return adapters;
    }

    /** Whether this PC records on built-in graphics only (no separate graphics card). */
    public static boolean integratedOnly() { return integratedOnly(adapters()); }

    // Not real graphics chips: remote desktop, virtual displays, screen-sharing drivers.
    private static final Pattern IGNORE = Pattern.compile("basic (display|render)|remote|virtual|parsec|mirage|displaylink|"
            + "spacedesk|citrix|vmware|virtualbox|hyper-v|indirect|meta virtual|oculus|steam(vr)? |usb");
    // Separate graphics cards.
    private static final Pattern DISCRETE = Pattern.compile("nvidia|geforce|quadro|rtx|gtx|\\brx ?\\d|radeon pro|"
            + "firepro|\\barc\\b.*\\b[ab]\\d{3}");
    // Graphics built into the processor: Intel UHD/Iris/HD and the newer "Intel Graphics" / "Arc Graphics",
    // AMD "Radeon Graphics", "Radeon 780M"-style names and Vega in APUs.
    private static final Pattern INTEGRATED = Pattern.compile("intel.*(uhd|iris|hd graphics|\\(r\\) graphics|arc\\(tm\\) graphics|arc graphics)|"
            + "radeon(\\(tm\\))? graphics|radeon(\\(tm\\))? \\d{3}m\\b|radeon(\\(tm\\))? vega|vega \\d+ graphics");

    /** {@link #integratedOnly()} for a list of adapter names (testable). Unknown names count as a graphics card. */
    public static boolean integratedOnly(List<String> names) {
        boolean any = false;
        for (String n : names) {
            String l = n.toLowerCase(Locale.ROOT);
            if (IGNORE.matcher(l).find()) continue;
            if (DISCRETE.matcher(l).find()) return false;
            if (!INTEGRATED.matcher(l).find()) return false;
            any = true;
        }
        return any;
    }
}

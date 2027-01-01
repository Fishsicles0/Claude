package net.evadeclient.installer;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Quiet checks a few seconds after the launcher opens, reported in the bell (never a pop-up): updates for the mods,
 * resource packs and shader packs the player added to each installed instance (the same Modrinth lookup the Mods page
 * uses). Anything that fails (offline, Modrinth busy) is skipped silently. (A newer launcher is found by
 * {@link SelfUpdate#check}.) Also holds the "What's new in the launcher" notes, shown once per version.
 */
final class StartupChecks {
    private StartupChecks() {}

    /** What's new in this launcher version (newest first; shown once after an update). */
    static final String[][] WHATS_NEW = {
            {"New Versions page", "Every Minecraft version has its own in-game picture of what that update added."},
            {"Sign in with Microsoft", "Sign in once on Home and Play starts Minecraft directly. If a sign-in fails, the reason stays on screen long enough to read."},
            {"Three more 1.21 versions", "The Versions page adds Minecraft 1.21.10, 1.21.8 and 1.21.5, for servers that haven't updated."},
            {"Evade 3.9.1", "Evade Network's menus open as Evade screens, a new Wardrobe studio, Evade Shaders 3.0 and more PvP mods."},
            {"Finds more Java", "If you only play Minecraft 26, the launcher now starts with the Java that came with it."},
            {"More Minecraft versions", "The Versions page adds Minecraft 26.4.1, and a smaller Evade for 1.8.9 with the menu, HUD and PvP mods."},
            {"Evade 3.9", "New menus and HUD, one code for your whole setup, and about 50 fixes."},
            {"A quicker launcher", "It opens faster, pages move smoothly, and Play starts the version you have when an update can't download."},
            {"Evade Clips 1.5", "Replays survive a capture restart, sound stays in step, and exports with zooms and speed ramps finish."},
            {"Play, fixed", "Play never opens a folder window: it finds the Xbox app's Minecraft Launcher, or tells you to get it, and names Lunar, Badlion or Feather if one is open."},
            {"Printer upgrades", "The schematic printer takes blocks from your whole inventory, and looking at a ghost block tells you what it is."},
            {"Evade 3.8", "Settings history with undo, FPS Doctor, profile compare and faster frames in busy scenes."},
            {"Pause downloads", "Pause and resume big downloads; a dropped connection picks up where it stopped."},
            {"Evade Clips 1.4", "Pause a recording, see live capture health, auto-edited clips and a session recap."},
            {"Evade 3.7", "Chat search, exact schematic placement, an injection guard and easier settings."},
            {"Repair button", "Instances have a Repair button: the next Play downloads Evade's files again and checks each one."},
            {"Injection guard", "Every Evade profile now blocks tools that inject into a running game."},
            {"Evade 3.6", "Tidier settings, new mods, smoother frames and menus in six languages."},
            {"New Versions page", "Clean cards for each Minecraft version, with one big Play button."},
            {"No admin prompt", "The launcher and Evade Clips open without asking for administrator rights."},
            {"Tested mod builds", "Play installs the FPS mod builds Evade was tested with, and smoother memory settings on PCs with 12 GB or more."},
            {"More shader packs", "Pick from nine shader packs, plus Evade Shaders 2.1 with colored light."},
            {"Game starts again with FPS mods", "Play installs the Sodium build every FPS mod works with, and leaves out any bundled mod that won't run with the others."},
            {"Clips stays light", "Evade Clips can no longer fill your PC's memory: a sound source that stops is left out, and the recorder restarts at a hard limit."},
            {"Replays keep moving", "Instant replay restarts by itself if it stalls, and records 720p 30 FPS on built-in graphics so clips stay smooth."},
            {"Clips setup check", "A setup check on the Record page, a preset picked for your PC, a longer-replay key, a screenshot key and voice chat without a virtual cable."},
            {"Cosmetics store", "Browse bundles, collections and every category on the new Cosmetics page, all free."},
            {"Smooth previews", "Animated cosmetics blend from frame to frame in the launcher too."},
            {"Loading screens", "Start-up, updates and launching show animated screens with stages, speed and time left."},
            {"Finds your Java", "The launcher also finds Java on your PATH, and says plainly what to install if there is none."},
            {"Smoother clips", "Evade Clips records every real frame, without a hitch each second, in truer colours."},
            {"Minecraft updates never blocked", "Evade runs on its own copy of Java, so the Minecraft Launcher can always update its Java."},
            {"Evade 3.1.1", "The 2.9 look is back in the client, with everything 3.x added."},
            {"Steadier glass", "Glass panels hold an even pane over busy scenes, and long folder paths shorten at a folder."},
            {"Evade 3.1", "The finished new look: install it from Home, or let it update on its own."},
            {"Neutral tabs", "Segmented controls lose their red tick, like the client's."},
            {"Calmer switches", "Switches that are on are a light grey instead of red, like the client's settings."},
            {"Plainer words", "Real ellipses and sentence-case labels across the launcher and Clips."},
            {"Calmer crash help", "A crash card is only as tall as it needs to be, with one red edge instead of a red wash."},
            {"Clips matches the launcher", "The Clips pages use the same dark buttons and colours as the rest of the launcher."},
            {"A new look", "The launcher matches Evade 3.0: sharper, calmer and easier to read, with Evade Glass on the account card (switch it off in Settings)."},
            {"Honest update status", "If the launcher can't check for updates it says so, with when it last checked and a Retry, instead of showing \"Up to date\"."},
            {"Fixes itself", "If a download doesn't match the release list, the launcher fetches a fresh list and retries on its own."},
            {"One version everywhere", "Every screen shows the same client and launcher version."}};

    /** Checks every installed instance's own mods and packs; {@code report(instance, updates)} runs for each with updates. */
    static void modUpdates(List<Launcher.Instance> instances, BiConsumer<Launcher.Instance, Integer> report) {
        for (Launcher.Instance i : instances) {
            if (i.installed == null) continue;
            try {
                Map<Path, Content.Type> files = new LinkedHashMap<>();
                for (Path f : Updates.playerMods(Mods.list(i.dir))) files.put(f, Content.Type.MOD);
                for (Content.Type t : new Content.Type[]{Content.Type.RESOURCEPACK, Content.Type.SHADER}) {
                    try { for (Content.Pack p : Content.packs(i.dir, t, null)) if (!p.folder()) files.put(p.file(), t); } catch (RuntimeException ignored) { }
                }
                if (files.isEmpty()) continue;
                int n = ContentPins.unpinnedUpdates(i.dir, Updates.check(files).values()).size(); // pinned ones aren't news
                if (n > 0) report.accept(i, n);
            } catch (Exception e) {
                return; // offline or Modrinth unavailable: try again next start
            }
        }
    }

    /** Whether the "What's new" sheet should open for {@code version} (once; not for a first install or a dev build). */
    static boolean showWhatsNew(UiPrefs p, String version, boolean firstRun) {
        if (version == null || version.equals("dev")) return false;
        if (version.equals(p.seenVersion)) return false;
        if (firstRun && p.seenVersion == null) { p.seenVersion = version; p.save(); return false; }
        return true;
    }

    /** A short list "3 mods" etc. for a notice. */
    static String plural(int n, String one) { return n + " " + one + (n == 1 ? "" : "s"); }

    static List<String> lines() {
        List<String> out = new ArrayList<>();
        for (String[] w : WHATS_NEW) out.add(w[0]);
        return out;
    }
}

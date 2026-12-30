package net.evadeclient.installer;
import java.nio.file.*; import java.util.*;
/** Launcher pictures for the adverts: real pages, neutral sample data. */
public final class AdShots {
    public static void main(String[] a) throws Exception {
        Path out = Path.of(a[0]); Files.createDirectories(out);
        LauncherView v = new LauncherView();
        v.version = LauncherInfo.VERSION;
        Path mc = Paths.get("C:/Users/Player/AppData/Roaming/.minecraft");
        v.settings.minecraftDir = mc.toString(); v.settings.defaultMemoryGb = 4;
        InstallerCore.ModFile mod = new InstallerCore.ModFile("Sodium", "0.6.13", "", "", "sodium-fabric-0.6.13+mc1.21.11.jar", "AANobbMI", List.of(), Map.of());
        String C = Screenshots.CLIENT;
        v.release = new InstallerCore.Release(C, "", "", "0.18.6", "0.141.6+1.21.11", "", "", "", mod, List.of(mod), "1.4.0", "downloads/Evade-Clips.exe", "", null, null, mod, mod, mod, List.of(mod), mod);
        v.releaseCheckedAt = System.currentTimeMillis() - 180_000;
        v.news = Screenshots.sampleNews(); v.newsLoading = false; v.content.offline = true;
        InstallerCore.Installed now = new InstallerCore.Installed(C, "0.18.6", "0.141.6+1.21.11");
        Launcher.Instance main = Screenshots.instance("default", mc.resolve("evade"), "Main", now, 4, 16);
        Launcher.Instance pvp = Screenshots.instance("pvp", mc.resolve("evade-instances/pvp"), "PvP", now, 2, 9);
        Launcher.Instance bw = Screenshots.instance("bedwars", mc.resolve("evade-instances/bedwars"), "Bedwars", now, 3, 11);
        Launcher.Instance smp = Screenshots.instance("smp", mc.resolve("evade-instances/smp"), "Survival", now, 6, 24);
        Launcher.Instance builds = Screenshots.instance("builds", mc.resolve("evade-instances/builds"), "Builds with shaders", now, 6, 19);
        builds.shaders = true;
        v.instances = new ArrayList<>(List.of(main, pvp, bw, smp, builds)); v.settings.selected = "default";
        Screenshots.sampleHome(v);
        v.settings.servers.clear(); v.notices.clear(); v.unread = 0;
        long t = System.currentTimeMillis(); int[] h = {41, 12, 6, 19, 2};
        for (int k = 0; k < v.instances.size(); k++) v.game.info(v.instances.get(k)).playtime = new GameState.Playtime(h[k] * 3_600_000L, t - (k + 1) * 7_200_000L, 10, null, null, null);
        look(v, false, 0);
        v.focusedId = "default"; Screenshots.save(v, out, "home");
        for (int k : new int[]{1, 2, 4}) { look(v, false, k); Screenshots.save(v, out, "home-" + k); }
        look(v, true, 0); Screenshots.save(v, out, "home-light"); look(v, false, 0);
        v.play = LauncherView.Play.UPDATING; v.playName = "Main"; v.updateCancellable = true;
        v.status = "Downloading Evade Client " + C;
        for (int i = 0; i <= 40; i++) { v.progress = i / 40.0; v.meter.fix((long) (38_600_000 * (1 - i / 40.0)), 5_200_000, 7);
            v.snapshot(1f); v.snapshot(1f); javax.imageio.ImageIO.write(v.snapshot(Screenshots.SCALE), "png", out.resolve(String.format("play-%02d.png", i)).toFile()); }
        v.play = LauncherView.Play.LAUNCHING; Screenshots.save(v, out, "launching");
        v.play = LauncherView.Play.IDLE;
        v.page = LauncherView.Page.VERSIONS; Screenshots.save(v, out, "versions");
        v.page = LauncherView.Page.INSTANCES; v.focusedId = "pvp"; Screenshots.save(v, out, "instances");
        v.focusedId = "builds"; Screenshots.save(v, out, "instances-builds");
        v.page = LauncherView.Page.SETTINGS; Screenshots.save(v, out, "settings");
        System.exit(0);
    }
    static void look(LauncherView v, boolean light, int accent) { UiPrefs p = v.extras.prefs; p.light = light; p.accent = accent; p.textSize = 100; p.reduceMotion = false; v.extras.setPrefs(p); }
}

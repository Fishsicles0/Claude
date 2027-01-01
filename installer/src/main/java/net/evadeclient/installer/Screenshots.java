package net.evadeclient.installer;

import javax.imageio.ImageIO;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** --screenshots: every launcher page and state, rendered with sample data (no display, network or files needed). */
final class Screenshots {
    private Screenshots() {}

    /** Device pixels per design pixel in the PNGs (-Devade.shots.scale=1, 1.25, 1.5 or 2; default 2). */
    static final float SCALE = Float.parseFloat(System.getProperty("evade.shots.scale", "2"));

    /**
     * The sample Evade Client version every screenshot shows (one source of truth): the client's real version from the
     * repository's gradle.properties when it's there, and the release before it for "an update is out".
     */
    static final String CLIENT = clientVersion(), CLIENT_PREV = previous(CLIENT);

    private static String clientVersion() {
        for (Path p : new Path[]{Paths.get("../gradle.properties"), Paths.get("gradle.properties")}) {
            try {
                for (String l : Files.readAllLines(p)) if (l.startsWith("mod_version=")) return l.substring(12).trim();
            } catch (Exception ignored) { }
        }
        return "2.9.3";
    }

    private static String previous(String v) {
        String[] p = v.split("\\.");
        try {
            int last = Integer.parseInt(p[p.length - 1]);
            if (last > 0) { p[p.length - 1] = String.valueOf(last - 1); return String.join(".", p); }
            // x.y.0: the previous minor line's first release (3.1.0 → 3.0.0, the "new look" entry below).
            if (p.length >= 2 && Integer.parseInt(p[p.length - 2]) > 0) {
                p[p.length - 2] = String.valueOf(Integer.parseInt(p[p.length - 2]) - 1);
                return String.join(".", p);
            }
        } catch (NumberFormatException ignored) { }
        return v;
    }

    static void render(Path out) throws Exception {
        if ("content".equals(System.getProperty("evade.shots.only"))) { ContentShots.render(out); return; }
        if ("look".equals(System.getProperty("evade.shots.only"))) { LookShots.render(out); return; }
        if ("v25".equals(System.getProperty("evade.shots.only"))) { V25Shots.render(out); return; }
        if ("shaders".equals(System.getProperty("evade.shots.only"))) { ShaderShots.render(out); return; }
        if ("cosmetics".equals(System.getProperty("evade.shots.only"))) { CosmeticsShots.render(out); return; }
        LauncherView v = new LauncherView();
        v.version = EvadeInstaller.launcherVersion();
        Path mc = Paths.get("C:/Users/Player/AppData/Roaming/.minecraft");
        v.settings.minecraftDir = mc.toString();
        v.settings.defaultMemoryGb = 4;
        v.setupMemory = 4;

        InstallerCore.ModFile mod = new InstallerCore.ModFile("Sodium", "0.6.13", "", "", "sodium-fabric-0.6.13+mc1.21.11.jar",
                "AANobbMI", List.of(), Map.of());
        InstallerCore.Release release = new InstallerCore.Release(CLIENT, "", "", "0.18.6", "0.141.6+1.21.11", "", "", "", mod,
                List.of(mod), "1.4.0", "downloads/Evade-Clips.exe", "", null, null, mod, mod, mod, List.of(mod), mod);
        v.release = release;
        v.releaseCheckedAt = System.currentTimeMillis() - 3 * 60_000;
        v.news = sampleNews();
        v.newsLoading = false;

        // ---- first run: nothing installed yet
        Launcher.Instance main = instance("default", mc.resolve("evade"), "Main", null, 4, 0);
        v.instances = new ArrayList<>(List.of(main));
        save(v, out, "01-welcome");
        v.setup = true;
        v.play = LauncherView.Play.UPDATING;
        v.progress = 0.62;
        v.status = "Downloading Evade Client " + CLIENT;
        v.meter.fix(21_400_000, 4_300_000, 9);
        save(v, out, "02-welcome-installing");
        v.play = LauncherView.Play.ERROR;
        v.error = "Couldn't reach evadeclient.com. Check your internet connection and try again.";
        save(v, out, "03-welcome-error");
        v.setup = false;
        v.play = LauncherView.Play.IDLE;

        // ---- installed: three instances
        main = instance("default", mc.resolve("evade"), "Main", new InstallerCore.Installed(CLIENT, "0.18.6", "0.141.6+1.21.11"), 4, 16);
        Launcher.Instance pvp = instance("pvp", mc.resolve("evade-instances").resolve("pvp"), "PvP", new InstallerCore.Installed(CLIENT_PREV, "0.18.6", "0.141.6+1.21.11"), 2, 9);
        pvp.pending = "Evade Client " + CLIENT + " is out";
        pvp.shaders = false;
        pvp.voice = false;
        Launcher.Instance builds = instance("builds", mc.resolve("evade-instances").resolve("builds"), "Builds with shaders", new InstallerCore.Installed(CLIENT, "0.18.6", "0.141.6+1.21.11"), 6, 19);
        builds.shaders = true;
        v.instances = new ArrayList<>(List.of(main, pvp, builds));
        v.settings.selected = "default";
        sampleHome(v);
        save(v, out, "04-home");
        { var keep = v.news; v.news = List.of(); v.newsLoading = true; save(v, out, "04g-home-news-loading"); v.news = keep; v.newsLoading = false; }
        v.overlay = "friends";
        save(v, out, "04b-home-friends");
        v.overlay = "server:1";
        save(v, out, "04c-home-server-card");
        v.overlay = "bell";
        save(v, out, "04d-home-notifications");
        v.overlay = null;
        v.unread = 0;
        v.openServerModal(-1);
        v.modalField.setText("Practice");
        v.modalField2.setText("practice.example.net");
        save(v, out, "04e-home-add-server");
        v.closeOverlays();
        v.nextSlide(1);
        v.nextSlide(1);
        v.nextSlide(1);
        save(v, out, "04f-home-slide-clips");
        v.nextSlide(1);

        v.settings.selected = "pvp";
        save(v, out, "05-home-update");
        v.play = LauncherView.Play.UPDATING;
        v.playName = "PvP";
        v.progress = 0.71;
        v.updateCancellable = true;
        v.status = "Downloading Lithium 0.15.0";
        v.meter.fix(38_600_000, 5_200_000, 7);
        save(v, out, "06-home-updating");
        v.progress = 0.08;
        v.status = "Setting up Fabric Loader 0.18.6";
        v.meter.fix(0, 0, -1);
        save(v, out, "06b-home-updating-start");
        v.updateCancellable = false;
        v.play = LauncherView.Play.LAUNCHING;
        save(v, out, "06c-home-launching");
        v.play = LauncherView.Play.IDLE;
        v.selfUpdate = 0.46;
        v.selfUpdateVersion = "2.9.4";
        v.meter.fix(9_800_000, 3_100_000, -1);
        save(v, out, "06d-launcher-self-update");
        v.selfUpdate = 1;
        save(v, out, "06e-launcher-self-update-restarting");
        v.selfUpdate = -1;
        v.meter.fix(0, -1, -1);
        javax.imageio.ImageIO.write(BootSplash.render("Starting Evade", "", 2), "png", out.resolve("00-splash.png").toFile());
        javax.imageio.ImageIO.write(BootSplash.render("Setting up Evade's own Java", "First start only: a few seconds", 2), "png", out.resolve("00b-splash-java.png").toFile());
        v.play = LauncherView.Play.UPDATING;
        v.progress = 0.71;
        v.status = "Downloading Lithium 0.15.0";
        v.play = LauncherView.Play.LAUNCHED;
        save(v, out, "07-home-press-play");
        v.signInOffered = v.signedIn = v.startedDirectly = true;
        save(v, out, "07b-home-started-directly");
        v.play = LauncherView.Play.IDLE;
        save(v, out, "07c-account-signed-in");
        v.openPopupFor("account-menu");
        save(v, out, "07d-account-menu");
        v.closeOverlays();
        v.signedIn = v.startedDirectly = false;
        { String n = v.playerName; v.playerName = null; save(v, out, "07e-account-sign-in"); v.signingIn = true; save(v, out, "07f-account-browser"); v.signingIn = false; v.playerName = n; }
        v.signInOffered = false;
        v.play = LauncherView.Play.NO_LAUNCHER;
        save(v, out, "08-home-no-launcher");
        v.play = LauncherView.Play.ERROR;
        v.error = "Minecraft is using sodium-fabric-0.6.13+mc1.21.11.jar. Close Minecraft and the Minecraft Launcher, then try again.";
        save(v, out, "09-home-error");
        v.play = LauncherView.Play.IDLE;
        v.settings.selected = "default";

        // ---- versions
        v.page = LauncherView.Page.VERSIONS;
        save(v, out, "10v-versions");
        v.versions.focus = GameVersions.LATEST.id();
        v.hovered = "ver:" + GameVersions.LATEST.id();
        save(v, out, "10w-versions-latest");
        v.hovered = null;
        v.versions.focus = GameVersions.LEGACY.id();
        save(v, out, "10x-versions-1.8.9");
        v.versions.focus = "1.21.10"; // one of the longest descriptions
        save(v, out, "10y-versions-1.21.10");
        v.versions.focus = null;

        // ---- instances
        v.page = LauncherView.Page.INSTANCES;
        v.focusedId = "pvp";
        pvp.dirty = true;
        save(v, out, "10-instances");
        pvp.dirty = false;
        { String was = pvp.mc; pvp.mc = GameVersions.LEGACY.id(); save(v, out, "10y-instances-1.8.9"); pvp.mc = was; }
        v.openModalForShots("create", "Survival");
        save(v, out, "11-instances-new");
        v.closeOverlays();
        v.openModalForShots("delete", null);
        save(v, out, "12-instances-delete");
        v.closeOverlays();

        // ---- mods
        v.page = LauncherView.Page.MODS;
        // With -Devade.shots.instance=<a game folder>, its real mods (and their real icons) are listed.
        String real = System.getProperty("evade.shots.instance");
        if (real != null && Files.isDirectory(Path.of(real, "mods"))) {
            v.mods = Mods.list(Path.of(real));
            for (Mods.Entry e : v.mods) ModIcons.get(e.file(), null);
            for (int i = 0; i < 150 && ModIcons.busy(); i++) Thread.sleep(200);
        } else v.mods = sampleMods(main.dir.resolve("mods"));
        save(v, out, "13-mods");
        v.browse = true;
        v.searchField.setText("");
        v.lastQuery = "";
        v.hits = sampleHits();
        v.hitsTotal = 4210;
        if (Boolean.getBoolean("evade.shots.live")) {
            // the real Modrinth results, with their icons
            try {
                Mods.Page page = Mods.search(new InstallerCore(), "", 0);
                v.hits = page.hits();
                v.hitsTotal = page.total();
                for (Mods.Hit h : v.hits) ModIcons.url(h.iconUrl(), null);
                for (int i = 0; i < 150 && ModIcons.busy(); i++) Thread.sleep(200);
            } catch (Exception e) {
                System.err.println("Live Modrinth results skipped: " + e.getMessage());
            }
        }
        v.installedProjects.add("w7ThoJFB");
        v.modState.put("1IjD5062", "installing");
        v.modProgress = 0.55;
        save(v, out, "14-mods-browse");
        v.modState.clear();
        v.browse = false;

        // ---- settings
        v.page = LauncherView.Page.SETTINGS;
        v.legacyClips = true;
        save(v, out, "15-settings");
        v.legacyClips = false;
        v.clipsBlocked = true;
        save(v, out, "15b-settings-old-clips-running");
        v.page = LauncherView.Page.CLIPS;
        save(v, out, "15c-clips-old-app-running");
        v.clipsBlocked = false;
        v.page = LauncherView.Page.SETTINGS;

        // ---- small screens: 1366×768 at 125% (about 1092×582 usable) and a 1280×720 laptop with a taskbar
        v.page = LauncherView.Page.HOME;
        v.setUiScale(LauncherView.fitScale(1092, 582));
        save(v, out, "21-small-1366x768-125pct");
        v.setUiScale(LauncherView.fitScale(1280, 680));
        save(v, out, "22-small-1280x720");
        v.page = LauncherView.Page.INSTANCES;
        v.setUiScale(LauncherView.fitScale(1092, 582));
        save(v, out, "23-small-instances");
        v.setUiScale(1f);
        v.page = LauncherView.Page.SETTINGS;

        // ---- clips (the real Clips pages, with the self-test's sample library when it's there)
        // ---- game state, logs, crash help, instance settings
        GameShots.render(v, out);
        clipsPages(v, out);
        v.page = LauncherView.Page.HOME;
        v.openPopupFor("home-switch");
        save(v, out, "16-home-switch-instance");
        v.closeOverlays();
        ContentShots.render(out);
    }

    /** Sample player, servers (with drawn icons, no real server art), notices and a Clips stand-in for Home. */
    /**
     * A stand-in for a skin render (dev only): an original blocky figure in a dark hoodie, drawn from rectangles with a
     * little side shading, the way the body render service returns a transparent PNG. No game art.
     */
    static java.awt.image.BufferedImage sampleBody() {
        // A tiny orthographic box renderer: head, torso, arms and legs as textured boxes seen from a 3/4 angle
        // (yaw 25°, pitch 12°), lit from the top-left, like the body render service returns. Original design, no game art.
        int u = 9;
        double yaw = Math.toRadians(-25), pitch = Math.toRadians(12);
        double cy = Math.cos(yaw), syw = Math.sin(yaw), cp = Math.cos(pitch), sp = Math.sin(pitch);
        java.util.function.Function<double[], double[]> proj = v -> {
            double x = v[0] * cy + v[2] * syw, z = -v[0] * syw + v[2] * cy;
            double y = v[1] * cp - z * sp;
            return new double[]{x * u, y * u, v[1] * sp + z * cp};
        };
        int W = 26 * u, H = 36 * u;
        var img = new java.awt.image.BufferedImage(W, H, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.translate(W / 2.0, 3 * u);
        // boxes: x0, y0, z0, w, h, d, and texture colour rules per face
        java.util.List<double[]> boxes = java.util.List.of(
                new double[]{-4, 20, -2, 4, 12, 4, 3}, new double[]{0, 20, -2, 4, 12, 4, 3},   // legs
                new double[]{-8, 8, -2, 4, 12, 4, 2}, new double[]{4, 8, -2, 4, 12, 4, 2},     // arms
                new double[]{-4, 8, -2, 8, 12, 4, 1},                                           // torso
                new double[]{-4, 0, -4, 8, 8, 8, 0});                                           // head
        java.util.List<double[]> order = new java.util.ArrayList<>(boxes);
        order.sort(java.util.Comparator.comparingDouble(b -> proj.apply(new double[]{b[0] + b[3] / 2, b[1] + b[4] / 2, b[2] + b[5] / 2})[2]));
        for (double[] b : order) {
            int part = (int) b[6];
            // visible faces for this view: left side (-x), front (+z), top (-y); back to front
            double x0 = b[0], y0 = b[1], z0 = b[2], w = b[3], h = b[4], d = b[5];
            face(g, proj, new double[]{x0 + w, y0, z0 + d}, new double[]{x0 + w, y0, z0}, new double[]{x0 + w, y0 + h, z0 + d}, texture(part, 1, (int) d, (int) h), 0.72f);
            face(g, proj, new double[]{x0, y0, z0}, new double[]{x0, y0, z0 + d}, new double[]{x0, y0 + h, z0}, texture(part, 1, (int) d, (int) h), 0.62f);
            face(g, proj, new double[]{x0, y0, z0}, new double[]{x0 + w, y0, z0}, new double[]{x0, y0, z0 + d}, texture(part, 2, (int) w, (int) d), 1.12f);
            face(g, proj, new double[]{x0, y0, z0 + d}, new double[]{x0 + w, y0, z0 + d}, new double[]{x0, y0 + h, z0 + d}, texture(part, 0, (int) w, (int) h), 1.0f);
        }
        g.dispose();
        return img;
    }

    /** Draws a texture onto the parallelogram p00 (its top-left), p10 (top-right), p01 (bottom-left), shaded by {@code light}. */
    private static void face(java.awt.Graphics2D g, java.util.function.Function<double[], double[]> proj, double[] p00, double[] p10, double[] p01,
                             java.awt.image.BufferedImage tex, float light) {
        double[] a = proj.apply(p00), b = proj.apply(p10), c = proj.apply(p01);
        // skip faces turned away from the viewer (their winding flips)
        double cross = (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
        if (cross <= 0) return;
        var shaded = new java.awt.image.BufferedImage(tex.getWidth(), tex.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < tex.getHeight(); y++)
            for (int x = 0; x < tex.getWidth(); x++) {
                int p = tex.getRGB(x, y);
                int r = Math.min(255, Math.round(((p >> 16) & 255) * light)), gg = Math.min(255, Math.round(((p >> 8) & 255) * light)),
                        bb = Math.min(255, Math.round((p & 255) * light));
                shaded.setRGB(x, y, (p & 0xFF000000) | (r << 16) | (gg << 8) | bb);
            }
        var at = new java.awt.geom.AffineTransform((b[0] - a[0]) / tex.getWidth(), (b[1] - a[1]) / tex.getWidth(),
                (c[0] - a[0]) / tex.getHeight(), (c[1] - a[1]) / tex.getHeight(), a[0], a[1]);
        // a hair of overlap so neighbouring faces don't show seams
        at.scale(1.004, 1.004);
        g.drawImage(shaded, at, null);
    }

    /** The stand-in skin: part 0 head, 1 torso, 2 arm, 3 leg; face 0 front, 1 side, 2 top. */
    private static java.awt.image.BufferedImage texture(int part, int face, int w, int h) {
        var t = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        int skin = 0xFFC99A7A, hair = 0xFF2A1E19, eye = 0xFF1B2430, mouth = 0xFFA67A60, hood = 0xFF23262E, hoodLight = 0xFF30343E,
                zip = 0xFFC81E2E, jeans = 0xFF2B3345, shoe = 0xFF15171B;
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int c;
                if (part == 0) {
                    if (face == 2) c = hair;
                    else if (face == 1) c = y < 3 || (y < 6 && x > 4) ? hair : skin;
                    else c = y < 2 || (y < 4 && (x == 0 || x == 7)) ? hair : (y == 4 && (x == 2 || x == 5)) ? eye : (y == 6 && (x == 3 || x == 4)) ? mouth : skin;
                } else if (part == 1) {
                    c = face == 0 && x == 4 && y > 0 && y < 11 ? zip : y == 0 ? hoodLight : hood;
                } else if (part == 2) {
                    c = y >= 10 ? skin : y == 0 ? hoodLight : 0xFF1E2128;
                } else c = y >= 10 ? shoe : jeans;
                // a little per-pixel variation, like a real skin
                int n = ((x * 7 + y * 13 + part * 5 + face * 3) % 5) - 2;
                int r = Math.max(0, Math.min(255, ((c >> 16) & 255) + n * 2)), gg = Math.max(0, Math.min(255, ((c >> 8) & 255) + n * 2)),
                        bb = Math.max(0, Math.min(255, (c & 255) + n * 2));
                t.setRGB(x, y, 0xFF000000 | (r << 16) | (gg << 8) | bb);
            }
        return t;
    }

    static void sampleHome(LauncherView v) throws Exception {
        long t0 = System.currentTimeMillis();
        while (v.heroImages.size() < 10 && System.currentTimeMillis() - t0 < 5000) Thread.sleep(50);
        v.playerName = "Player";
        v.playerBody = sampleBody();
        v.settings.servers.clear();
        String[][] servers = {{"Evade Practice", "practice.example.net", "1834", "4000", "41"}, {"Skyblock", "sky.example.org", "612", "1000", "63"},
                {"Friends SMP", "smp.example.com:25570", "4", "20", "18"}, {"Build Comp", "build.example.net", null, null, null}};
        int[] colors = {0x8A2A33, 0x2E5D7A, 0x3B6B4C, 0x6B5236};
        for (int i = 0; i < servers.length; i++) {
            String[] sv = servers[i];
            v.settings.servers.add(new Launcher.Server(sv[0], sv[1]));
            String k = ServersDat.key(sv[1]);
            if (sv[2] != null) {
                v.serverStatus.put(k, new ServerPing.Status(i == 0 ? "Evade Practice · duels, FFA and parkour" : i == 1 ? "Season 4 is live: new islands" : "Just us. Be nice.",
                        Integer.parseInt(sv[2]), Integer.parseInt(sv[3]), "1.21.11", null, Long.parseLong(sv[4])));
                v.serverIcons.put(k, icon(colors[i], i));
            } else v.serverDown.add(k);
        }
        long now = System.currentTimeMillis();
        v.notices.add(new LauncherView.Notice("Clip saved", "1v3 clutch at mid · 0:30", now - 4 * 60_000, false));
        v.notices.add(new LauncherView.Notice("Update ready for PvP", "Evade Client " + CLIENT + " is out. Press Play to update.", now - 26 * 60_000, false));
        v.notices.add(new LauncherView.Notice("Evade Clips is built in now", "The separate Evade Clips app isn't needed any more.", now - 3 * 3_600_000, false));
        v.unread = 2;
        // where the player left off (the hero's "Last played" line)
        for (Launcher.Instance i : v.instances)
            if (i.installed != null && v.game.info(i).playtime.lastPlayed() <= 0)
                v.game.info(i).playtime = new GameState.Playtime(41 * 3_600_000L, now - 2 * 3_600_000L, 87, null, null, "practice.example.net");
        v.clipsNote = "Instant replay, the clip library and the editor run inside the launcher.";
    }

    /** A simple 64×64 server icon: a coloured tile with a pixel letter shape (made here, no real server art). */
    private static java.awt.image.BufferedImage icon(int rgb, int kind) {
        // sample favicons drawn like real server icons: a 16×16 pixel-art emblem on a transparent field (no game art)
        String[][] art = {
                {"..............aa", ".............aba", "............aba.", "...........aba..", "..........aba...", ".........aba....",
                 "..c.....aba.....", "..cc...aba......", "...cc.aba.......", "....ccba........", "....dccc........", "...ddd.cc.......",
                 "..ddd...c.......", ".ddd............", ".dd.............", "................"},
                {"................", "................", "......aaaa......", "....aaaaaaaa....", "...aaabbaaaaa...", "..aaaaaaaaaaaa..",
                 "..cccccccccccc..", "...cccdddddcc...", "....cddddddc....", ".....dddddd.....", "......dddd......", ".......dd.......",
                 "................", "......b.....b...", "....b...b.......", "................"},
                {"................", ".......aa.......", "......aaaa......", ".....aaaaaa.....", "....aaaaaaaa....", "...aaaaaaaaaa...",
                 "..aaaaaaaaaaaa..", "...cccccccccc...", "...cbbccccbbc...", "...cbbccccbbc...", "...cccccccccc...", "...ccccddcccc...",
                 "...ccccddcccc...", "...ccccddcccc...", "..eeeeeeeeeeee..", "................"}};
        int[][] pal = {{0xC9D2DC, 0xF2F5F8, 0x7A5230, 0x8A2A33}, {0x4E9A5A, 0x9AD08F, 0x6B4A2E, 0x8C6A48, 0x6FB4E0},
                {0xA8473C, 0xE8C46A, 0xC9A27A, 0x5A3A22, 0x4E7A3A}};
        int k = kind % art.length;
        var img = new java.awt.image.BufferedImage(64, 64, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        var g = img.createGraphics();
        for (int y = 0; y < 16; y++)
            for (int x = 0; x < 16; x++) {
                char ch = art[k][y].charAt(x);
                if (ch == '.') continue;
                int i = ch - 'a';
                g.setColor(new java.awt.Color(pal[k][Math.min(i, pal[k].length - 1)]));
                g.fillRect(x * 4, y * 4, 4, 4);
            }
        g.dispose();
        return img;
    }

    /** The Clips section with the real Clips pages (headless: laid out by hand). */
    private static void clipsPages(LauncherView v, Path out) {
        try {
            Path data = Path.of(System.getProperty("clips.shots.data", "clips/build/selftest"));
            net.evadeclient.clips.core.Settings.overrideAppDir(out.resolve("clips-appdata").toAbsolutePath());
            net.evadeclient.clips.core.Settings s = new net.evadeclient.clips.core.Settings();
            s.clipsFolder = (Files.isDirectory(data.resolve("clips")) ? data.resolve("clips") : out.resolve("clips-sample")).toAbsolutePath().toString();
            s.source = "test";
            s.playSound = false;
            s.showToast = false;
            s.controlServer = false;
            net.evadeclient.clips.ClipsApp.hosted = true; // as in the real launcher
            net.evadeclient.clips.ui.Theme.install();
            var app = new net.evadeclient.clips.ui.App(s);
            app.library.load();
            int n = 0;
            String[] names = {"1v3 clutch at mid", "Crystal PvP final", "Bridge fight", "Pearl escape", "Totem pop chain", "Montage draft"};
            for (var c : app.library.query("", "all", null, "newest")) if (n < names.length && c.kind != net.evadeclient.clips.core.Clip.Kind.EXPORT) c.title = names[n++];
            v.clips = app;
            v.clipsNote = null;
            var pages = new net.evadeclient.clips.ui.ClipsPages(app);
            pages.onPageChanged(p -> v.clipsPage = p);
            v.clipsHost = pages;
            v.add(pages);
            v.page = LauncherView.Page.CLIPS;
            Thread.sleep(1500); // thumbnails
            saveEdt(v, out, "17-clips-library");
            javax.swing.SwingUtilities.invokeAndWait(() -> pages.show("record"));
            saveEdt(v, out, "18-clips-record");
            javax.swing.SwingUtilities.invokeAndWait(() -> pages.show("settings"));
            saveEdt(v, out, "19-clips-settings");
            v.page = LauncherView.Page.HOME;
            saveEdt(v, out, "20-home-with-clips");
            v.page = LauncherView.Page.CLIPS;
            javax.swing.SwingUtilities.invokeAndWait(() -> pages.show("library"));
            v.setUiScale(LauncherView.fitScale(1092, 582));
            saveEdt(v, out, "24-small-clips-library");
            v.setUiScale(1f);
            app.shutdown();
        } catch (Throwable e) {
            System.err.println("Clips pages not rendered: " + e);
            e.printStackTrace();
        }
    }

    /** Like {@link #save}, on the UI thread, letting the Clips pages' background work (thumbnails) land between passes. */
    static void saveEdt(LauncherView v, Path dir, String name) throws Exception {
        for (int i = 0; i < 6; i++) {
            javax.swing.SwingUtilities.invokeAndWait(() -> v.snapshot(1f));
            Thread.sleep(250);
        }
        java.awt.image.BufferedImage[] img = new java.awt.image.BufferedImage[1];
        javax.swing.SwingUtilities.invokeAndWait(() -> { v.snapshot(Screenshots.SCALE); img[0] = v.snapshot(Screenshots.SCALE); });
        ImageIO.write(img[0], "png", dir.resolve(name + ".png").toFile());
    }

    static Launcher.Instance instance(String id, Path dir, String name, InstallerCore.Installed installed, int mem, int mods) {
        Launcher.Instance i = new Launcher.Instance(id, dir, name);
        i.installed = installed;
        i.memoryGb = mem;
        i.modCount = mods;
        return i;
    }

    /**
     * The Home news cards: the two newest Evade Client releases from the website's own site/news.json when the
     * repository has it (so the screenshots on evadeclient.com show the real headlines), else the samples below.
     */
    static List<News.Entry> sampleNews() {
        for (Path p : new Path[]{Paths.get("../site/news.json"), Paths.get("site/news.json")}) {
            try {
                if (!Files.isRegularFile(p)) continue;
                List<News.Entry> real = new ArrayList<>();
                for (News.Entry e : News.parse(InstallerCore.readJsonObject(p)))
                    if (e.id().matches("v\\d.*") && real.size() < 2) real.add(new News.Entry(e.id().substring(1), e.id().substring(1), e.date(), e.summary(), e.items(), null));
                if (real.size() == 2) return real;
            } catch (RuntimeException ignored) { }
        }
        return List.of(
                new News.Entry(CLIENT, CLIENT, "30 Nov 2026", "Evade 3.1: the new look, finished.", List.of(
                        "Seven polish rounds on 3.0: a steadier HUD at every window size, calmer red and clearer names.",
                        "Evade Glass stays readable over anything, and every mod has its own icon.",
                        "Key binds that read as actions, dialogs with real buttons, and a teal colour swatch."), null),
                new News.Entry(CLIENT_PREV, CLIENT_PREV, "29 Nov 2026", "A new look, a much bigger FPS boost, deeper mods, a minimap, and Evade icons that work.", List.of(
                        "New look: smooth rounded shapes, soft shadows, sharp Inter text at every GUI scale, and animations throughout the menu.",
                        "FPS Mode (Performance): one-click Max FPS, Balanced (default) or Quality.",
                        "Benchmark: type .bench to measure your average FPS and 1% low over 30 seconds.",
                        "Minimap (new HUD element): terrain only, never players, mobs or caves."), null));
    }

    private static List<Mods.Entry> sampleMods(Path dir) {
        Object[][] rows = {
                {"evade-client-" + CLIENT + ".jar", true, "Evade Client", CLIENT, "Server-safe quality-of-life client: HUD, zoom, freelook, waypoints and more.", "Evade"},
                {"fabric-api-0.141.6+1.21.11.jar", true, "Fabric API", "0.141.6+1.21.11", "Core API module providing key hooks and inter-compatibility features.", "Evade"},
                {"sodium-fabric-0.6.13+mc1.21.11.jar", true, "Sodium", "0.6.13+mc1.21.11", "Sodium is a powerful rendering engine for Minecraft which improves frame rates.", "FPS mods"},
                {"lithium-fabric-0.15.0+mc1.21.11.jar", true, "Lithium", "0.15.0+mc1.21.11", "General-purpose optimization mod for Minecraft.", "FPS mods"},
                {"voicechat-fabric-1.21.11-2.6.6.jar", true, "Simple Voice Chat", "1.21.11-2.6.6", "A working voice chat in Minecraft!", "Voice chat"},
                {"zoomify-2.14.6+1.21.11.jar", true, "Zoomify", "2.14.6+1.21.11", "A zoom mod with infinite customizability.", null},
                {"appleskin-fabric-mc1.21.11-3.0.7.jar", true, "AppleSkin", "3.0.7+mc1.21.11", "Adds food value information to tooltips and HUD.", null},
                {"mousetweaks-fabric-mc1.21.11-2.30.jar.disabled", false, "Mouse Tweaks", "2.30", "Enhances inventory management by adding various functions to the mouse buttons.", null},
                {"yet-another-config-lib-3.8.0+1.21.11-fabric.jar", true, "YetAnotherConfigLib", "3.8.0+1.21.11-fabric", "A builder-based configuration library for Minecraft.", null},
        };
        List<Mods.Entry> out = new ArrayList<>();
        for (Object[] r : rows) {
            out.add(new Mods.Entry(dir.resolve((String) r[0]), (boolean) r[1], null, (String) r[2], (String) r[3], (String) r[4], "", (String) r[5], 1));
        }
        return out;
    }

    private static List<Mods.Hit> sampleHits() {
        return List.of(
                new Mods.Hit("w7ThoJFB", "zoomify", "Zoomify (Zoom)", "isxander", "A zoom mod with infinite customizability.", 73_586_418, 4811407),
                new Mods.Hit("1IjD5062", "continuity", "Continuity", "Pepper_Bell", "A Fabric mod that allows for efficient connected textures.", 31_204_551, 0x6C8CBF),
                new Mods.Hit("EsAfCjCV", "appleskin", "AppleSkin", "squeek502", "Food/hunger-related HUD improvements.", 48_002_113, 0xC83C3C),
                new Mods.Hit("AANobbMI", "sodium", "Sodium", "jellysquid3", "The fastest and most compatible rendering optimization mod for Minecraft.", 120_552_800, 0x8EE2A1),
                new Mods.Hit("aC3cM3Vq", "mouse-tweaks", "Mouse Tweaks", "YaLTeR", "Enhances inventory management by adding various functions to the mouse buttons.", 40_120_000, 0x7F6A4E),
                new Mods.Hit("mOgUt4GM", "modmenu", "Mod Menu", "Prospector", "Adds a mod menu to view the list of mods you have installed.", 98_301_559, 0x5A6B7C));
    }

    /** {@code -Devade.shots.match=<regex>}: only the shots whose whole name matches (quick checks). */
    private static final String MATCH = System.getProperty("evade.shots.match", ".*");

    static void save(LauncherView v, Path dir, String name) throws Exception {
        if (!name.matches(MATCH)) return;
        for (int i = 0; i < 40; i++) v.snapshot(1f);
        ImageIO.write(v.snapshot(Screenshots.SCALE), "png", dir.resolve(name + ".png").toFile());
    }
}

package net.evadeclient.gametest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;

/**
 * Camera flights through a saved world (a copy of a server map), for the Evade Network videos.
 * -Devade.footage.world=/folder/of/a/save
 * -Devade.footage.sites="name|dimension|x,y,z|radius from,to|height from,to|angle from,to or auto,sweep|ticks|time|nv;..."
 * The camera circles x,y,z and always looks at it. Angle 0 is south of the point, 90 is west.
 */
final class FootageMap {
    private final ClientGameTestContext ctx;
    private final FootageAds ads;

    FootageMap(ClientGameTestContext ctx, FootageAds ads) { this.ctx = ctx; this.ads = ads; }

    private void cmd(String s) {
        ctx.runOnClient(c -> {
            var srv = c.getSingleplayerServer();
            srv.execute(() -> srv.getCommands().performPrefixedCommand(srv.createCommandSourceStack().withSuppressedOutput(), s));
        });
    }

    private static double[] pair(String s) {
        String[] a = s.split(",");
        double x = Double.parseDouble(a[0]);
        return new double[]{x, a.length > 1 ? Double.parseDouble(a[1]) : x};
    }

    void run() throws Exception {
        Path from = Path.of(System.getProperty("evade.footage.world"));
        Thread old = ctx.computeOnClient(c -> c.getSingleplayerServer() == null ? null : c.getSingleplayerServer().getRunningThread());
        ctx.runOnClient(c -> c.disconnectFromWorld(net.minecraft.network.chat.Component.empty()));
        for (int i = 0; i < 400 && ctx.computeOnClient(c -> c.level != null || c.getSingleplayerServer() != null); i++) ctx.waitTick();
        for (int i = 0; i < 1200 && old != null && old.isAlive(); i++) ctx.waitTick();
        ctx.waitTicks(20);
        System.out.println("[ads] old world closed: " + (old == null || !old.isAlive()));
        Path to = ctx.computeOnClient(c -> c.getLevelSource().getBaseDir()).resolve("ad_map_" + from.getFileName());
        if (!Files.exists(to)) try (var all = Files.walk(from)) {
            for (Path p : all.toList()) {
                Path q = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(q); else if (!p.endsWith("session.lock")) Files.copy(p, q);
            }
        }
        ctx.runOnClient(c -> c.createWorldOpenFlows().openWorld("ad_map_" + from.getFileName(), () -> System.out.println("[ads] world not opened")));
        for (int i = 0; i < 2400 && !ctx.computeOnClient(c -> c.level != null && c.player != null && c.screen == null); i++) {
            ctx.waitTick();
            if (i % 100 == 0) System.out.println("[ads] opening " + ctx.computeOnClient(c -> c.screen == null ? "no screen" : c.screen.getClass().getSimpleName() + " " + c.screen.getTitle().getString()));
            ctx.runOnClient(FootageMap::acceptWarning);
        }
        cmd("gamerule advance_time false");
        cmd("gamerule advance_weather false");
        cmd("gamerule spawn_mobs false");
        cmd("gamerule send_command_feedback false");
        cmd("weather clear");
        cmd("gamemode spectator @a");
        cmd("effect give @a night_vision 1 0 true");
        cmd("effect clear @a");
        ctx.waitTicks(20);
        ads.mapView();
        for (String s : System.getProperty("evade.footage.sites", "").split(";")) if (!s.isBlank()) fly(s.trim().split("\\|"));
    }

    /** "Backup and load" style warnings: press the button that goes on without a backup. */
    private static void acceptWarning(Minecraft c) {
        if (c.screen == null) return;
        for (var w : c.screen.children())
            if (w instanceof net.minecraft.client.gui.components.Button b && b.active) {
                String t = b.getMessage().getString().toLowerCase(java.util.Locale.ROOT);
                if (t.contains("i know what") || t.equals("proceed") || t.equals("continue")) { c.screen.setFocused(b); c.screen.keyPressed(new net.minecraft.client.input.KeyEvent(257, 0, 0)); return; }
            }
    }

    /** How much of the way from the point out to the camera is open air (1 = all of it, with a little room behind). */
    private static double open(Minecraft c, double[] p, double rad, double up, double deg) {
        double ang = Math.toRadians(deg), dx = -Math.sin(ang) * rad, dz = Math.cos(ang) * rad, len = Math.sqrt(rad * rad + up * up) + 3;
        var pos = new net.minecraft.core.BlockPos.MutableBlockPos();
        double full = 1, stop = 1;
        // three lines side by side, so a post right beside the picture counts too; the first blocks round the point don't
        for (double side : new double[]{-2, 0, 2}) for (double d = 8; d < len; d += 0.5) {
            double k = d / (len - 3), sx = Math.cos(ang) * side * k, sz = Math.sin(ang) * side * k;
            pos.set(Mth.floor(p[0] + dx * k + sx), Mth.floor(p[1] + 2 + (up - 2) * k), Mth.floor(p[2] + dz * k + sz));
            if (!c.level.getBlockState(pos).isAir()) { stop = Math.min(stop, (d - 3) / (len - 3)); break; }
        }
        return Math.min(full, stop);
    }

    private void fly(String[] a) throws Exception {
        double[] p = java.util.Arrays.stream(a[2].split(",")).mapToDouble(Double::parseDouble).toArray();
        double[] r = pair(a[3]), h = pair(a[4]);
        boolean auto = a[5].startsWith("auto");
        double[] g = auto ? new double[]{0, Double.parseDouble(a[5].substring(5))} : pair(a[5]);
        int ticks = Integer.parseInt(a[6]);
        cmd("time set " + a[7]);
        // under a huge build the ground is pitch black without a brightness mod: "nv" films it the way players see it with one
        cmd(a.length > 8 && a[8].equals("nv") ? "effect give @a night_vision infinite 0 true" : "effect clear @a");
        BiConsumer<Minecraft, Float> put = (c, k) -> {
            double ang = Math.toRadians(Mth.lerp(k, g[0], g[1])), rad = Mth.lerp(k, r[0], r[1]), up = Mth.lerp(k, h[0], h[1]);
            double x = p[0] - Math.sin(ang) * rad, y = p[1] + up, z = p[2] + Math.cos(ang) * rad;
            double eye = c.player.getEyeHeight();
            float yaw = (float) Math.toDegrees(Math.atan2(-(p[0] - x), p[2] - z)), pitch = (float) Math.toDegrees(Math.atan2(y - p[1], Math.hypot(p[0] - x, p[2] - z)));
            c.player.setPos(x, y - eye, z);
            c.player.xo = c.player.xOld = x; c.player.yo = c.player.yOld = y - eye; c.player.zo = c.player.zOld = z;
            c.player.setDeltaMovement(0, 0, 0);
            c.player.setYRot(yaw); c.player.yRotO = yaw; c.player.setXRot(pitch); c.player.xRotO = pitch;
        };
        double x0 = p[0] - Math.sin(Math.toRadians(g[0])) * r[0], z0 = p[2] + Math.cos(Math.toRadians(g[0])) * r[0];
        cmd(String.format(java.util.Locale.ROOT, "execute in minecraft:%s run tp @a %.2f %.2f %.2f", a[1], x0, p[1] + h[0], z0));
        // chunks: wait until the terrain round the camera has stopped arriving
        for (int i = 0, still = 0, last = -1; i < 900 && still < 60; i++) {
            ctx.waitTick();
            int n = ctx.computeOnClient(c -> c.level.getChunkSource().getLoadedChunksCount());
            still = n == last ? still + 1 : 0; last = n;
        }
        if (auto) { // "auto,40": the 40 degree sweep with the most open air between the camera and the point
            double sweep = g[1];
            double[] best = ctx.computeOnClient(c -> {
                double[] b = {0, -1, 1};
                for (int t = 0; t < 72; t++) {
                    double from = t * 5, to = from + (t % 2 == 0 ? sweep : -sweep), open = 1;
                    for (int k = 0; k <= 8; k++) open = Math.min(open, open(c, p, Mth.lerp(k / 8f, r[0], r[1]), Mth.lerp(k / 8f, h[0], h[1]), Mth.lerp(k / 8.0, from, to)));
                    if (open > b[1] + 1e-6) { b[0] = from; b[1] = open; b[2] = to; }
                }
                return b;
            });
            double pull = Math.max(0.35, Math.min(1, best[1]));
            g[0] = best[0]; g[1] = best[2];
            r[0] *= pull; r[1] *= pull; h[0] *= pull; h[1] *= pull;
            System.out.println("[ads] " + a[0] + " camera " + java.util.Arrays.toString(g) + " open " + best[1]);
        }
        ctx.runOnClient(c -> put.accept(c, 0f));
        ctx.waitTicks(80);
        int total = ticks * 3;
        ads.rollFree("ad_map_" + a[0], ticks, fr -> ctx.runOnClient(c -> {
            float k = fr / (float) total;
            put.accept(c, k * (1.6f - 0.6f * k)); // a little quicker at the start, easing off
        }));
    }
}

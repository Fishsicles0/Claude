package net.evadeclient.gametest;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * An 80 against 80 fight around you: enchanted diamond armour, everyone running, turning, swinging and getting hurt,
 * and ten splash potions breaking every second. The same movements every run, so two builds can be compared.
 */
final class TeamFight {
    private TeamFight() {}

    static final int PLAYERS = Integer.getInteger("evade.fightplayers", 160), ID = 1_910_000, POTIONS = 10;
    private static final List<RemotePlayer> ALL = new ArrayList<>();
    private static boolean running, hooked;
    private static int tick;

    static void start(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var s = sp.getServer();
        s.runCommand("gamemode creative @a");
        s.runCommand("time set noon");
        s.runCommand("weather clear");
        s.runCommand("kill @e[type=!player]");
        s.runCommand("tp @a 600 -60 584 0 8");
        ctx.waitTicks(20);
        ctx.runOnClient(c -> {
            if (!hooked) {
                hooked = true;
                ClientTickEvents.START_CLIENT_TICK.register(TeamFight::move);
            }
            ALL.clear();
            tick = 0;
            for (int i = 0; i < PLAYERS; i++) {
                RemotePlayer p = new RemotePlayer(c.level, new GameProfile(new UUID(0x4649474854L, i), "Fighter" + i));
                p.setId(ID + i);
                EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND};
                var items = new net.minecraft.world.item.Item[]{Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS,
                        i % 4 == 0 ? Items.SPLASH_POTION : Items.DIAMOND_SWORD};
                for (int k = 0; k < slots.length; k++) {
                    ItemStack st = new ItemStack(items[k]);
                    st.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                    p.setItemSlot(slots[k], st);
                }
                NewModsTest.showAllSkinParts(p);
                place(p, i, 0);
                p.xo = p.xOld = p.getX(); p.yo = p.yOld = p.getY(); p.zo = p.zOld = p.getZ();
                c.level.addEntity(p);
                ALL.add(p);
            }
            running = true;
        });
        ctx.waitTicks(60);
        ctx.takeScreenshot("fight");
    }

    static void stop(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            running = false;
            for (RemotePlayer p : ALL) c.level.removeEntity(p.getId(), Entity.RemovalReason.DISCARDED);
            ALL.clear();
        });
    }

    /** Everyone circles their own spot, so the crowd keeps moving but stays in view. */
    private static void place(RemotePlayer p, int i, int t) {
        double a = t * 0.22 + i * 1.7, r = 1.2 + i % 3 * 0.5;
        double x = 600 + (i % 16 - 7.5) * 1.5 + Math.cos(a) * r, z = 590 + i / 16 * 2.2 + Math.sin(a) * r;
        float yaw = (float) Math.toDegrees(a);
        p.setPos(x, -60, z);
        p.setYRot(yaw);
        p.setYHeadRot(yaw + 20);
        p.setYBodyRot(yaw);
        p.setXRot((float) Math.sin(a) * 20);
    }

    private static void move(Minecraft c) {
        if (!running || c.level == null || c.isPaused()) return;
        tick++;
        for (int i = 0; i < ALL.size(); i++) {
            RemotePlayer p = ALL.get(i);
            place(p, i, tick);
            if ((tick + i) % 7 == 0) p.swing(InteractionHand.MAIN_HAND);
            if ((tick + i * 3) % 20 == 0) { p.hurtTime = 10; p.hurtDuration = 10; }
        }
        if (tick % (20 / POTIONS) == 0) {
            RemotePlayer at = ALL.get(tick * 7 % ALL.size());
            c.level.levelEvent(null, 2002, BlockPos.containing(at.position()), 0xF82423);
        }
    }

    // ------------------------------------------------------------------ comparing

    /**
     * {@code -Devade.fightab=modules,Cosmetics,...}: render-thread CPU per frame with each thing off and on, switching
     * back and forth every 1.5 seconds, so a machine that speeds up or slows down hits both sides the same.
     * "modules" is everything Evade has on by default; "static:Class.field" flips a boolean switch in the client.
     */
    static void compare(ClientGameTestContext ctx, TestSingleplayerContext sp, String[] what) {
        ctx.getInput().resizeWindow(854, 480);
        ctx.runOnClient(c -> {
            c.options.renderDistance().set(6);
            c.options.enableVsync().set(false);
            c.options.framerateLimit().set(260);
            c.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
        });
        ctx.runOnClient(c -> { // Performance on, as everyone has it, but none of its lighter settings
            var p = net.evadeclient.EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
            p.fpsMode.set("Custom");
            p.renderScale.set(100.0);
            p.lighterOptions.set(false);
            p.lowEnd.set(false);
            p.particlePercent.set(100.0);
            p.adaptive.set(false);
            p.setEnabled(true);
        });
        sp.getServer().runCommand("tp @a 600 -60 584 0 8");
        ctx.waitTicks(60);
        start(ctx, sp);
        List<String> on = ctx.computeOnClient(c -> net.evadeclient.EvadeClient.modules.all().stream()
                .filter(m -> m.isEnabled() && !(m instanceof net.evadeclient.module.client.ClientSettings) && !m.getName().equals("Performance")).map(m -> m.getName()).toList());
        int rounds = Integer.getInteger("evade.fightrounds", 14);
        for (String w : what) {
            if (w.startsWith("jfr:")) { // a flight recording of that many seconds
                Object rec = FpsPassTest.startJfr();
                long until = System.nanoTime() + Integer.parseInt(w.substring(4)) * 1_000_000_000L;
                while (System.nanoTime() < until) ctx.waitTicks(10);
                FpsPassTest.stopJfr(rec, "fight.jfr");
                continue;
            }
            if (w.startsWith("cost:")) { // render-thread CPU per frame over that many seconds, for comparing two runs
                ctx.waitTicks(200);
                long[] a = sample(ctx);
                ctx.waitTicks(20 * Integer.parseInt(w.substring(5)));
                long[] b = sample(ctx);
                net.evadeclient.EvadeClient.LOG.info(String.format(java.util.Locale.ROOT, "[gametest] FIGHTCOST %.2f ms cpu a frame, %.0f KB allocated a frame, %d frames",
                        (b[0] - a[0]) / 1e6 / (b[1] - a[1]), (b[2] - a[2]) / 1024.0 / (b[1] - a[1]), b[1] - a[1]));
                continue;
            }
            double[][] ms = new double[2][rounds], kb = new double[2][rounds];
            for (int r = 0; r < rounds * 2; r++) {
                int side = (r + r / 2) % 2; // off on on off off on on off
                ctx.runOnClient(c -> flip(w, side == 1, on));
                ctx.waitTicks(6);
                long[] a = sample(ctx);
                ctx.waitTicks(24);
                long[] b = sample(ctx);
                long frames = Math.max(1, b[1] - a[1]);
                ms[side][r / 2] = (b[0] - a[0]) / 1e6 / frames;
                kb[side][r / 2] = (b[2] - a[2]) / 1024.0 / frames;
            }
            double d = 0, dd = 0;
            for (int i = 0; i < rounds; i++) d += (ms[1][i] - ms[0][i]) / rounds;
            for (int i = 0; i < rounds; i++) dd += Math.pow(ms[1][i] - ms[0][i] - d, 2);
            net.evadeclient.EvadeClient.LOG.info(String.format(java.util.Locale.ROOT, "[gametest] FIGHTAB %-24s off %.2f ms, on %.2f ms: %+.2f ms (+-%.2f)  allocated %.0f -> %.0f KB",
                    w, mean(ms[0]), mean(ms[1]), d, Math.sqrt(dd / (rounds - 1) / rounds), mean(kb[0]), mean(kb[1])));
            ctx.runOnClient(c -> flip(w, true, on));
        }
        stop(ctx);
        ctx.getInput().resizeWindow(1920, 1080);
    }

    private static double mean(double[] v) { double s = 0; for (double x : v) s += x; return s / v.length; }

    private static long[] sample(ClientGameTestContext ctx) {
        return ctx.computeOnClient(c -> {
            var bean = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
            return new long[]{bean.getCurrentThreadCpuTime(), net.evadeclient.util.FrameStats.totalFrames(), bean.getThreadAllocatedBytes(Thread.currentThread().threadId())};
        });
    }

    private static void flip(String what, boolean on, List<String> defaults) {
        if (what.startsWith("static:")) {
            String n = what.substring(7);
            try {
                var f = Class.forName("net.evadeclient." + n.substring(0, n.lastIndexOf('.'))).getDeclaredField(n.substring(n.lastIndexOf('.') + 1));
                f.setAccessible(true);
                f.setBoolean(null, on);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
            return;
        }
        for (var m : net.evadeclient.EvadeClient.modules.all())
            if (what.equals("modules") ? defaults.contains(m.getName()) : m.getName().equals(what)) m.setEnabled(on);
    }
}

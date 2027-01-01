package net.evadeclient.gametest;

import com.google.gson.JsonPrimitive;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.mods.AutoClicker;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.util.ClickTracker;
import net.evadeclient.util.ServerRules;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Auto Clicker: the 12 CPS cap (sliders, saved configs, the pacer under any rate and lag), clicking in game in each
 * activation mode, pausing in menus, Blocks Only, and a server switching it off.
 */
public final class AutoClickerTest {
    private AutoClickerTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    @SuppressWarnings("unchecked")
    private static <S extends Setting<?>> S setting(AutoClicker m, String name) {
        for (Setting<?> s : m.getSettings()) if (s.getName().equals(name)) return (S) s;
        throw new AssertionError("No setting " + name + " on " + m.getName());
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        // The Auto Clicker is only registered for allowlisted accounts (jxmp, 1qbra, notpacker); the test account isn't one.
        boolean registered = ctx.computeOnClient(c -> EvadeClient.modules.get(AutoClicker.class) != null);
        boolean allowed = ctx.computeOnClient(c -> AutoClicker.forThisAccount());
        check(!allowed && !registered,
                "Auto Clicker: not registered for an account that isn't allowlisted (allowed " + allowed + ", registered " + registered + ")");
        check(AutoClicker.allowed(AutoClicker.OWNER)
                        && AutoClicker.allowed(AutoClicker.ACCOUNT_1QBRA)
                        && AutoClicker.allowed(AutoClicker.ACCOUNT_NOTPACKER)
                        && !AutoClicker.allowed(java.util.UUID.fromString("00000000-0000-0000-0000-000000000000"))
                        && !AutoClicker.allowed(null),
                "Auto Clicker: jxmp, 1qbra and notpacker are allowlisted, and other UUIDs are not");
        // Add a copy just for these checks, then take it back out so the rest of the suite sees a normal account.
        AutoClicker[] added = new AutoClicker[1];
        ctx.runOnClient(c -> { added[0] = new AutoClicker(); EvadeClient.modules.registerAddon(added[0]); });
        try {
            runChecks(ctx, sp);
        } finally {
            ctx.runOnClient(c -> { added[0].setEnabled(false); EvadeClient.modules.unregisterForTest(added[0]); });
        }
    }

    private static void runChecks(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        cap(ctx);
        pacer(ctx);
        inGame(ctx, sp);
        pvp(ctx, sp);
        combat(ctx, sp);
        timedHit(ctx, sp);
    }

    // ------------------------------------------------------------------ the cap in settings

    private static void cap(ClientGameTestContext ctx) {
        double[] r = ctx.computeOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            NumberSetting l = setting(a, "Left CPS"), rr = setting(a, "Right CPS");
            l.set(50.0);
            double slider = l.get();
            l.fromJson(new JsonPrimitive(1000));
            double loaded = l.get();
            rr.fromJson(new JsonPrimitive(Double.MAX_VALUE));
            double loadedRight = rr.get();
            double max = Math.max(l.getMax(), rr.getMax());
            l.reset();
            rr.reset();
            return new double[]{slider, loaded, loadedRight, max};
        });
        check(r[0] == 12 && r[1] == 12 && r[2] == 12 && r[3] == AutoClicker.MAX_CPS && AutoClicker.MAX_CPS == 12,
                "Auto Clicker: the CPS sliders stop at 12, and a config saying 1000 CPS loads as 12");
    }

    // ------------------------------------------------------------------ the pacer

    /** Most clicks within any one second of {@code times} (nanoseconds, ascending). */
    private static int worstSecond(List<Long> times) {
        int worst = 0;
        for (int i = 0, j = 0; i < times.size(); i++) {
            while (times.get(i) - times.get(j) >= 1_000_000_000L) j++;
            worst = Math.max(worst, i - j + 1);
        }
        return worst;
    }

    /** Ten seconds of 20 TPS ticks at {@code cps}; with {@code lag}, ticks arrive in bursts like a stuttering game. */
    private static List<Long> simulate(double cps, boolean lag) {
        AutoClicker.Pacer p = new AutoClicker.Pacer();
        List<Long> clicks = new ArrayList<>();
        long t = 5_000_000_000L;
        java.util.Random rnd = new java.util.Random(7);
        for (int tick = 0; tick < 200; tick++) {
            // Lag: every so often a frame stalls and several ticks run back to back with almost no time between them.
            t += lag ? (rnd.nextInt(10) == 0 ? 300_000_000L : rnd.nextInt(3) == 0 ? 100_000L : 50_000_000L) : 50_000_000L;
            if (p.due(t, cps)) clicks.add(t);
        }
        return clicks;
    }

    private static void pacer(ClientGameTestContext ctx) {
        List<Long> normal = simulate(12, false);
        check(worstSecond(normal) <= 12 && normal.size() >= 110,
                "Auto Clicker: at 12 CPS it clicks about 12 times a second and never more (" + normal.size() + " in 10s, worst second " + worstSecond(normal) + ")");
        List<Long> ten = simulate(10, false);
        check(ten.size() >= 95 && ten.size() <= 101 && worstSecond(ten) <= 10,
                "Auto Clicker: at 10 CPS it clicks 10 times a second (" + ten.size() + " in 10s)");
        List<Long> forced = simulate(1000, false), nan = simulate(Double.POSITIVE_INFINITY, false);
        check(worstSecond(forced) <= 12 && worstSecond(nan) <= 12,
                "Auto Clicker: a rate of 1000 CPS or infinity handed straight to the pacer still clicks at most 12 times a second");
        List<Long> lag = simulate(12, true);
        check(worstSecond(lag) <= 12, "Auto Clicker: lag spikes never make it catch up in a burst (worst second " + worstSecond(lag) + ")");
    }

    // ------------------------------------------------------------------ in game

    private static void inGame(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        sp.getServer().runCommand("tp @a 0 -60 0 0 -90"); // look straight up: nothing to hit, no block in the way
        sp.getServer().runCommand("clear @a");
        // Creative: no miss lockout for swinging at the sky, so the raw rate shows (pvp() covers survival).
        sp.getServer().runCommand("gamemode creative @a");
        ctx.waitTicks(10);
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            for (Setting<?> s : a.getSettings()) s.reset();
            AutoClicker.ignoreFocusForTest(true);
            ((NumberSetting) setting(a, "Left CPS")).set(12.0);
            ((ModeSetting) setting(a, "Activation")).set("Toggle Key");
            a.setEnabled(true);
            a.setToggledForTest(true);
            ClickTracker.clear();
            a.resetCountsForTest();
        });
        ctx.waitTicks(40);
        int[] made = ctx.computeOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            return new int[]{a.leftMadeForTest(), a.rightMadeForTest(), Math.round(ClickTracker.cps(true, 1000))};
        });
        check(made[0] >= 19 && made[0] <= 25 && made[1] == 0 && made[2] <= 12,
                "Auto Clicker: Toggle Key clicks left about 12 times a second in game, and the CPS counter sees them (" + made[0] + " in 2s, counter " + made[2] + ")");
        ctx.takeScreenshot("autoclicker-status");

        // A menu pauses it.
        ctx.runOnClient(c -> {
            c.setScreen(new InventoryScreen(c.player));
            EvadeClient.modules.get(AutoClicker.class).resetCountsForTest();
        });
        ctx.waitTicks(20);
        int inMenu = ctx.computeOnClient(c -> EvadeClient.modules.get(AutoClicker.class).leftMadeForTest());
        ctx.runOnClient(c -> c.setScreen(null));
        ctx.waitTicks(3); // vanilla blocks attacks after a menu until the attack key has been up for a tick
        check(inMenu == 0, "Auto Clicker: no clicks while a menu is open (" + inMenu + ")");

        // Hold Mouse: holding both buttons clicks both; Blocks Only stops right clicks with an empty hand.
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            a.setToggledForTest(false);
            ((ModeSetting) setting(a, "Activation")).set("Hold Mouse");
            ((BooleanSetting) setting(a, "Right Click")).set(true);
            ((NumberSetting) setting(a, "Left CPS")).set(8.0);
            c.options.keyAttack.setDown(true);
            c.options.keyUse.setDown(true);
            a.resetCountsForTest();
            ClickTracker.clear();
        });
        ctx.waitTicks(40);
        int[] both = ctx.computeOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            return new int[]{a.leftMadeForTest(), a.rightMadeForTest()};
        });
        check(both[0] >= 13 && both[0] <= 17 && both[1] >= 19 && both[1] <= 25,
                "Auto Clicker: Hold Mouse with both buttons held clicks left at 8 and right at 12 CPS (" + both[0] + " / " + both[1] + " in 2s)");
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            ((BooleanSetting) setting(a, "Blocks Only")).set(true);
            a.resetCountsForTest();
        });
        ctx.waitTicks(20);
        int blocksOnly = ctx.computeOnClient(c -> EvadeClient.modules.get(AutoClicker.class).rightMadeForTest());
        check(blocksOnly == 0, "Auto Clicker: Blocks Only doesn't right click with an empty hand (" + blocksOnly + ")");
        ctx.runOnClient(c -> {
            c.options.keyAttack.setDown(false);
            c.options.keyUse.setDown(false);
            EvadeClient.modules.get(AutoClicker.class).resetCountsForTest();
        });
        ctx.waitTicks(10);
        int released = ctx.computeOnClient(c -> EvadeClient.modules.get(AutoClicker.class).leftMadeForTest());
        check(released == 0, "Auto Clicker: Hold Mouse stops the moment you let go (" + released + ")");

        // A server can switch it off.
        boolean[] rules = ctx.computeOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            ServerRules.set(Set.of("auto clicker"));
            boolean off = !a.isEnabled();
            a.setEnabled(true);
            boolean stayedOff = !a.isEnabled();
            ServerRules.clear();
            return new boolean[]{off, stayedOff, a.isEnabled()};
        });
        check(rules[0] && rules[1] && rules[2], "Auto Clicker: a server can switch it off, and it comes back when the rule lifts");

        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            for (Setting<?> s : a.getSettings()) s.reset();
            a.setToggledForTest(false);
            a.setEnabled(false);
            AutoClicker.ignoreFocusForTest(false);
            ClickTracker.clear();
        });
        sp.getServer().runCommand("gamemode survival @a");
        sp.getServer().runCommand("tp @a 0 -60 0 0 0");
        ctx.waitTicks(5);
    }

    // ------------------------------------------------------------------ PvP

    private static void startToggle(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            for (Setting<?> s : a.getSettings()) s.reset();
            AutoClicker.ignoreFocusForTest(true);
            ((NumberSetting) setting(a, "Left CPS")).set(12.0);
            ((ModeSetting) setting(a, "Activation")).set("Toggle Key");
            a.setEnabled(true);
            a.setToggledForTest(true);
            ClickTracker.clear();
        });
        resetCounts(ctx);
    }

    /** When the counts were last reset (game clock, ms): ticks under xvfb can run slower than 20 a second. */
    private static long countsFrom;

    private static void resetCounts(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(AutoClicker.class).resetCountsForTest();
            countsFrom = net.minecraft.util.Util.getMillis();
        });
    }

    /** {left clicks made, clicks per second over the real time since the reset x10, the CPS counter}. */
    private static int[] made(ClientGameTestContext ctx) {
        return ctx.computeOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            double secs = Math.max(0.05, (net.minecraft.util.Util.getMillis() - countsFrom) / 1000.0);
            return new int[]{a.leftMadeForTest(), (int) Math.round(10 * a.leftMadeForTest() / secs), Math.round(ClickTracker.cps(true, 1000))};
        });
    }

    /** Points the crosshair at the middle of the test pig. */
    private static void aimAtPig(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            for (var e : c.level.entitiesForRendering()) {
                if (e instanceof net.minecraft.world.entity.animal.pig.Pig pig) {
                    c.player.lookAt(net.minecraft.commands.arguments.EntityAnchorArgument.Anchor.EYES, pig.getBoundingBox().getCenter());
                    return;
                }
            }
        });
        ctx.waitTicks(2);
    }

    /**
     * Survival PvP: full rate on a target, no clicks spent during vanilla's miss lockout (swinging at air), and Pause
     * On Blocks only pausing once you keep aiming at the same block, not while the crosshair passes over the ground.
     */
    private static void pvp(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("gamemode survival @a");
        server.runCommand("kill @e[type=pig]");
        server.runCommand("tp @a 200 -60 200 0 30");
        ctx.waitTicks(30); // let the chunks there load before building
        // A clear patch of flat ground away from what other tests built near spawn.
        server.runCommand("fill 196 -61 196 204 -61 204 grass_block");
        server.runCommand("fill 196 -60 196 204 -55 204 air");
        server.runCommand("summon pig 200.5 -60 202.5 {NoAI:1b,Invulnerable:1b,Silent:1b,Rotation:[180f,0f]}");
        ctx.waitTicks(20);
        aimAtPig(ctx);
        boolean onPig = ctx.computeOnClient(c -> c.hitResult != null && c.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.ENTITY);
        check(onPig, "Auto Clicker PvP: the test aims at a pig");
        startToggle(ctx);
        ctx.waitTicks(40);
        int[] target = made(ctx);
        check(target[1] >= 105 && target[1] <= 125 && target[2] <= 12,
                "Auto Clicker PvP: on a target in survival it keeps a full 12 CPS (" + target[1] / 10.0 + " CPS, counter " + target[2] + ")");

        // Hold Mouse, swinging at air: vanilla locks attacks for 10 ticks after a miss while the attack button is held.
        // Clicking by hand lets go between clicks, so it never applies; auto clicks must behave the same and keep the
        // full rate instead of stalling for half a second after each miss (the stutter when switching targets).
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            a.setToggledForTest(false);
            ((ModeSetting) setting(a, "Activation")).set("Hold Mouse");
            c.options.keyAttack.setDown(true);
        });
        server.runCommand("tp @a 200 -60 200 0 -90");
        ctx.waitTicks(5);
        ctx.runOnClient(c -> ClickTracker.clear());
        resetCounts(ctx);
        ctx.waitTicks(40);
        int[] air = made(ctx);
        int lock = ctx.computeOnClient(c -> c.missTime);
        check(air[1] >= 100 && air[1] <= 125 && lock == 0,
                "Auto Clicker PvP: holding left and swinging at air keeps the full rate, no miss lockout (" + air[1] / 10.0 + " CPS, lockout " + lock + ")");

        // Straight back onto the target: full rate again at once, not throttled by clicks spent in the air.
        server.runCommand("tp @a 200 -60 200 0 30");
        ctx.waitTicks(1);
        aimAtPig(ctx);
        resetCounts(ctx);
        // Two seconds, like the checks above: over one, a single late tick reads as 9.7. A half-second stall still fails (9).
        ctx.waitTicks(40);
        int[] back = made(ctx);
        ctx.runOnClient(c -> {
            c.options.keyAttack.setDown(false);
            EvadeClient.modules.get(AutoClicker.class).setToggledForTest(true);
            ((ModeSetting) setting(EvadeClient.modules.get(AutoClicker.class), "Activation")).set("Toggle Key");
        });
        check(back[1] >= 100 && back[1] <= 130,
                "Auto Clicker PvP: switching from air back to a target is straight back at full rate (" + back[1] / 10.0 + " CPS)");

        // Pause On Blocks: staring at the ground pauses after a quarter of a second; sweeping across it doesn't.
        server.runCommand("kill @e[type=pig]");
        server.runCommand("tp @a 200 -60 200 0 90");
        ctx.waitTicks(3);
        resetCounts(ctx);
        ctx.waitTicks(30);
        int[] mining = made(ctx);
        check(mining[0] <= AutoClicker.MINING_TICKS,
                "Auto Clicker PvP: Pause On Blocks stops clicking once you keep aiming at one block (" + mining[0] + " in 30 ticks)");
        resetCounts(ctx);
        for (int i = 0; i < 20; i++) {
            float yaw = i * 18f;
            ctx.runOnClient(c -> { c.player.setYRot(yaw); c.player.setXRot(60f); });
            ctx.waitTick();
        }
        int[] sweep = made(ctx);
        check(sweep[1] >= 90, "Auto Clicker PvP: sweeping the crosshair over the ground keeps clicking (" + sweep[1] / 10.0 + " CPS)");

        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            for (Setting<?> s : a.getSettings()) s.reset();
            a.setToggledForTest(false);
            a.setEnabled(false);
            AutoClicker.ignoreFocusForTest(false);
            ClickTracker.clear();
        });
        server.runCommand("tp @a 0 -60 0 0 0");
        ctx.waitTicks(20);
    }

    // ------------------------------------------------------------------ 3.1.6 combat upgrades

    private static int leftMade(ClientGameTestContext ctx) {
        return ctx.computeOnClient(c -> EvadeClient.modules.get(AutoClicker.class).leftMadeForTest());
    }

    private static void giveMainhand(TestSingleplayerContext sp, String item) {
        sp.getServer().runCommand("item replace entity @a weapon.mainhand with " + item);
    }

    /**
     * The 3.1.6 upgrades: half-step CPS, Cooldown hit mode (swing only when the attack is charged and on a target,
     * never at air), and Pause On Blocks reacting at once to a mining tool.
     */
    private static void combat(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("gamemode creative @a");
        server.runCommand("kill @e[type=pig]");
        server.runCommand("tp @a 300 -60 300 0 30");
        ctx.waitTicks(30); // load the chunks before building
        server.runCommand("fill 296 -61 296 304 -61 304 stone");
        server.runCommand("fill 296 -60 296 304 -54 304 air");
        // Full knockback resistance so the hits below never nudge it out of the crosshair.
        server.runCommand("summon pig 300.5 -60 302.5 {NoAI:1b,Invulnerable:1b,Silent:1b,Rotation:[180f,0f],Attributes:[{id:\"minecraft:knockback_resistance\",base:1}]}");
        giveMainhand(sp, "minecraft:netherite_sword");
        ctx.waitTicks(20);
        // Aim at the pig once and keep it: re-aiming after a server tp is flaky (its rotation packet can land after
        // aimAtPig), so every "clicks on a target" check below runs while still pointed here, and only the negative
        // "never clicks at air" checks look away, which needs no re-aim.
        aimAtPig(ctx);
        boolean onPig = ctx.computeOnClient(c -> c.hitResult != null && c.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.ENTITY);
        check(onPig, "Auto Clicker: the combat test aims at a pig");

        // Half-step CPS stores exactly (not snapped to a whole number).
        double half = ctx.computeOnClient(c -> {
            NumberSetting l = setting(EvadeClient.modules.get(AutoClicker.class), "Left CPS");
            l.set(11.5);
            double v = l.get();
            l.reset();
            return v;
        });
        check(half == 11.5, "Auto Clicker: Left CPS takes half steps (stored " + half + ")");

        // Cooldown mode on a mob: swings only when the sword is fully charged, so a few full hits, not a 12/s spam.
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            for (Setting<?> s : a.getSettings()) s.reset();
            AutoClicker.ignoreFocusForTest(true);
            ((ModeSetting) setting(a, "Left Mode")).set("Cooldown");
            ((ModeSetting) setting(a, "Activation")).set("Toggle Key");
            ((NumberSetting) setting(a, "Left CPS")).set(12.0);
            a.setEnabled(true);
            a.setToggledForTest(true);
            ClickTracker.clear();
        });
        resetCounts(ctx);
        ctx.waitTicks(40);
        int cd = leftMade(ctx);
        check(cd >= 2 && cd <= 8, "Auto Clicker: Cooldown mode hits only when the sword is charged, a few full hits not a spam (" + cd + " in ~2s)");

        // Spam mode with Only On Target: clicks at the full rate on a mob. A fresh pig in case the Cooldown hits above
        // disturbed the first one, then re-aim and confirm the crosshair is on it before measuring.
        server.runCommand("kill @e[type=pig]");
        server.runCommand("summon pig 300.5 -60 302.5 {NoAI:1b,Invulnerable:1b,Silent:1b,Rotation:[180f,0f],Attributes:[{id:\"minecraft:knockback_resistance\",base:1}]}");
        ctx.waitTicks(5);
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            ((ModeSetting) setting(a, "Left Mode")).set("Spam");
            ((BooleanSetting) setting(a, "Only On Target")).set(true);
            ((NumberSetting) setting(a, "Left CPS")).set(10.0);
        });
        aimAtPig(ctx);
        boolean onPig2 = ctx.computeOnClient(c -> c.hitResult != null && c.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.ENTITY);
        check(onPig2, "Auto Clicker: Only On Target test aims at the fresh pig");
        resetCounts(ctx);
        ctx.waitTicks(20);
        int targetPig = leftMade(ctx);
        check(targetPig >= 8, "Auto Clicker: Only On Target clicks on a mob (" + targetPig + " in 1s)");

        // Now look straight up at air. Neither Cooldown mode nor Only On Target should swing with no target.
        server.runCommand("tp @a 300 -60 300 0 -90");
        ctx.waitTicks(5);
        resetCounts(ctx);
        ctx.waitTicks(20);
        int targetAir = leftMade(ctx);
        check(targetAir == 0, "Auto Clicker: Only On Target doesn't click at air (" + targetAir + ")");
        ctx.runOnClient(c -> ((ModeSetting) setting(EvadeClient.modules.get(AutoClicker.class), "Left Mode")).set("Cooldown"));
        resetCounts(ctx);
        ctx.waitTicks(30);
        int cdAir = leftMade(ctx);
        check(cdAir == 0, "Auto Clicker: Cooldown mode doesn't swing at air (" + cdAir + ")");

        // Pause On Blocks reacts at once to a mining tool: a pickaxe aimed at the floor never clicks.
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            ((ModeSetting) setting(a, "Left Mode")).set("Spam");
            ((BooleanSetting) setting(a, "Only On Target")).set(false);
        });
        giveMainhand(sp, "minecraft:netherite_pickaxe");
        server.runCommand("tp @a 300 -60 300 0 90"); // look straight down at the stone floor
        ctx.waitTicks(3);
        resetCounts(ctx);
        ctx.waitTicks(20);
        int pick = leftMade(ctx);
        check(pick <= 1, "Auto Clicker: Pause On Blocks stops a mining tool at once (" + pick + " in 1s)");

        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            for (Setting<?> s : a.getSettings()) s.reset();
            a.setToggledForTest(false);
            a.setEnabled(false);
            AutoClicker.ignoreFocusForTest(false);
            ClickTracker.clear();
        });
        server.runCommand("kill @e[type=pig]");
        giveMainhand(sp, "minecraft:air");
        server.runCommand("gamemode survival @a");
        server.runCommand("tp @a 0 -60 0 0 0");
        ctx.waitTicks(10);
    }

    // ------------------------------------------------------------------ Timed Hit

    /**
     * Timed Hit: one normal hit every Hit Interval seconds with no button held, nothing faster than every 5 s, only on
     * Evade Network / EvadeCraft / singleplayer, and off when a server switches the module off.
     */
    private static void timedHit(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        boolean[] hosts = {
                AutoClicker.timedHitAllowedOn("play.evadenetwork.com"),
                AutoClicker.timedHitAllowedOn("PLAY.EvadeNetwork.com:25565"),
                AutoClicker.timedHitAllowedOn("play.evadeclient.com"),
                AutoClicker.timedHitAllowedOn("104.193.178.28"),
                AutoClicker.timedHitAllowedOn("play.evadecraft.com"),
                AutoClicker.timedHitAllowedOn("evadecraft.com."),
                !AutoClicker.timedHitAllowedOn("mc.hypixel.net"),
                !AutoClicker.timedHitAllowedOn("evadecraft.com.evil.net"),
                !AutoClicker.timedHitAllowedOn("notevadecraft.com"),
                !AutoClicker.timedHitAllowedOn(""),
                !AutoClicker.timedHitAllowedOn(null)};
        boolean allHosts = true;
        for (boolean h : hosts) allHosts &= h;
        check(allHosts, "Timed Hit: allowed on Evade Network and EvadeCraft addresses only (" + java.util.Arrays.toString(hosts) + ")");

        double[] interval = ctx.computeOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            NumberSetting n = setting(a, "Hit Interval");
            double def = n.get();
            boolean off = ((BooleanSetting) setting(a, "Timed Hit")).get();
            n.fromJson(new JsonPrimitive(0.1));
            double loaded = n.get();
            n.reset();
            return new double[]{def, off ? 1 : 0, loaded};
        });
        check(interval[0] == 30 && interval[1] == 0 && interval[2] == AutoClicker.MIN_TIMED_S,
                "Timed Hit: off by default, every 30 s by default, and a config saying 0.1 s loads as 5 s");

        var server = sp.getServer();
        server.runCommand("gamemode survival @a");
        server.runCommand("kill @e[type=pig]");
        server.runCommand("tp @a 400 -60 400 0 30");
        ctx.waitTicks(30);
        server.runCommand("fill 396 -61 396 404 -61 404 stone");
        server.runCommand("fill 396 -60 396 404 -54 404 air");
        server.runCommand("summon pig 400.5 -60 402.5 {NoAI:1b,Silent:1b,Rotation:[180f,0f],Health:10f,Attributes:[{id:\"minecraft:knockback_resistance\",base:1}]}");
        giveMainhand(sp, "minecraft:air");
        ctx.waitTicks(20);
        aimAtPig(ctx);
        boolean onPig = ctx.computeOnClient(c -> c.hitResult != null && c.hitResult.getType() == net.minecraft.world.phys.HitResult.Type.ENTITY);
        check(onPig, "Timed Hit: the test aims at a pig");

        // Hold Mouse with nothing held: only Timed Hit can click.
        long[] start = new long[1];
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            for (Setting<?> st : a.getSettings()) st.reset();
            AutoClicker.ignoreFocusForTest(true);
            ((BooleanSetting) setting(a, "Timed Hit")).set(true);
            ((NumberSetting) setting(a, "Hit Interval")).set(5.0);
            a.setEnabled(true);
            a.resetCountsForTest();
            ClickTracker.clear();
            start[0] = net.minecraft.util.Util.getMillis();
        });
        ctx.waitTicks(230);
        double[] hit = ctx.computeOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            float hp = -1;
            for (var e : c.level.entitiesForRendering())
                if (e instanceof net.minecraft.world.entity.animal.pig.Pig pig) hp = pig.getHealth();
            return new double[]{a.timedMadeForTest(), a.leftMadeForTest(), (net.minecraft.util.Util.getMillis() - start[0]) / 1000.0};
        });
        float serverHp = server.computeOnServer(s2 -> {
            for (var e : s2.overworld().getAllEntities())
                if (e instanceof net.minecraft.world.entity.animal.pig.Pig pig) return pig.getHealth();
            return -1f;
        });
        int expected = (int) Math.floor(hit[2] / 5.0);
        ctx.takeScreenshot("autoclicker-timed-hit");
        check(hit[0] == hit[1] && hit[0] >= Math.max(1, expected - 1) && hit[0] <= expected,
                "Timed Hit: one hit every 5 s with nothing held (" + (int) hit[0] + " hits in " + hit[2] + " s, " + (int) hit[1] + " clicks)");
        check(serverHp >= 0 && serverHp < 10, "Timed Hit: the hits land on the mob (pig health " + serverHp + " of 10)");

        // On a server it isn't for, it never hits.
        ctx.runOnClient(c -> {
            AutoClicker.serverForTest("mc.hypixel.net");
            EvadeClient.modules.get(AutoClicker.class).resetCountsForTest();
        });
        ctx.waitTicks(140);
        int other = ctx.computeOnClient(c -> EvadeClient.modules.get(AutoClicker.class).timedMadeForTest());
        check(other == 0, "Timed Hit: never hits on another server (" + other + " in 7 s on hypixel)");
        ctx.runOnClient(c -> {
            AutoClicker.serverForTest("play.evadenetwork.com");
            EvadeClient.modules.get(AutoClicker.class).resetCountsForTest();
        });
        ctx.waitTicks(120);
        int network = ctx.computeOnClient(c -> EvadeClient.modules.get(AutoClicker.class).timedMadeForTest());
        check(network == 1, "Timed Hit: hits on Evade Network (" + network + " in 6 s)");

        // A server switching the module off stops it.
        ctx.runOnClient(c -> {
            ServerRules.set(Set.of("auto clicker"));
            EvadeClient.modules.get(AutoClicker.class).resetCountsForTest();
        });
        ctx.waitTicks(120);
        int ruled = ctx.computeOnClient(c -> EvadeClient.modules.get(AutoClicker.class).timedMadeForTest());
        check(ruled == 0, "Timed Hit: off while the server's rules switch the Auto Clicker off (" + ruled + ")");

        ctx.runOnClient(c -> {
            ServerRules.clear();
            AutoClicker.serverForTest(null);
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            for (Setting<?> st : a.getSettings()) st.reset();
            a.setEnabled(false);
            AutoClicker.ignoreFocusForTest(false);
            ClickTracker.clear();
        });
        server.runCommand("kill @e[type=pig]");
        server.runCommand("tp @a 0 -60 0 0 0");
        ctx.waitTicks(10);
    }
}

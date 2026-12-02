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
import net.minecraft.client.gui.screen.ingame.InventoryScreen;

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
        if (!ok) throw new AssertionError("FAILED: " + what);
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    @SuppressWarnings("unchecked")
    private static <S extends Setting<?>> S setting(AutoClicker m, String name) {
        for (Setting<?> s : m.getSettings()) if (s.getName().equals(name)) return (S) s;
        throw new AssertionError("No setting " + name + " on " + m.getName());
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        cap(ctx);
        pacer(ctx);
        inGame(ctx, sp);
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
        check(inMenu == 0, "Auto Clicker: no clicks while a menu is open (" + inMenu + ")");

        // Hold Mouse: holding both buttons clicks both; Blocks Only stops right clicks with an empty hand.
        ctx.runOnClient(c -> {
            AutoClicker a = EvadeClient.modules.get(AutoClicker.class);
            a.setToggledForTest(false);
            ((ModeSetting) setting(a, "Activation")).set("Hold Mouse");
            ((BooleanSetting) setting(a, "Right Click")).set(true);
            ((NumberSetting) setting(a, "Left CPS")).set(8.0);
            c.options.attackKey.setPressed(true);
            c.options.useKey.setPressed(true);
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
            c.options.attackKey.setPressed(false);
            c.options.useKey.setPressed(false);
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
        sp.getServer().runCommand("tp @a 0 -60 0 0 0");
        ctx.waitTicks(5);
    }
}

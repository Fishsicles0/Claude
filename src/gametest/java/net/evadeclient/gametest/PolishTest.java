package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.client.ModuleListHud;
import net.evadeclient.module.misc.PartyPing;
import net.evadeclient.util.KeyClashNotice;
import net.evadeclient.util.Keybinds;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import java.util.List;

/**
 * The small-details polish pass after seeing a real PC's client (Dec 2026): key clash fixes, fresh-install defaults,
 * the pause menu's Evade buttons. -Devade.polishonly=true runs only these.
 */
final class PolishTest {
    private PolishTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        keyClashFix(ctx);
        moduleListDefaults(ctx);
        pauseButtons(ctx);
    }

    /** The clash notice's Fix moves Evade's key to a free key that clashes with nothing. */
    private static void keyClashFix(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var ping = EvadeClient.modules.get(PartyPing.class).pingKey;
            int before = ping.get();
            List<Keybinds.Binding> all = Keybinds.all();
            int free = Keybinds.freeKey(all);
            boolean freeIsFree = true;
            for (Keybinds.Binding b : all) if (b.bound() && b.code() == free) freeIsFree = false;
            List<String> moved = KeyClashNotice.fix(List.of("Party ping|Reload shaders|" + Keybinds.comboName(before, 0)));
            int after = ping.get();
            ping.reset();
            return freeIsFree + " " + moved + " " + (after == free) + " " + (after != before);
        });
        check(r.startsWith("true [Party ping: ") && r.endsWith("true true"),
                "Key clash Fix moves Evade's key to a free key (" + r + ")");
    }

    /** Module List is off in a fresh install, and when on it leaves out the helpers that are on from the start. */
    private static void moduleListDefaults(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var list = EvadeClient.modules.get(ModuleListHud.class);
            var perf = EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
            return EvadeClient.config.defaultEnabled(list) + " " + EvadeClient.config.defaultEnabled(perf) + " " + list.listBuiltIn.get();
        });
        check(r.equals("false true false"), "Module List: off in a fresh install, built-in helpers left out of it (" + r + ")");
    }

    /** The pause menu's Evade Menu button sits in the top-left corner with the replay buttons. */
    private static void pauseButtons(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)));
        ctx.waitTicks(3);
        String r = ctx.computeOnClient(c -> {
            for (var b : net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(c.screen))
                if (b.getMessage().getString().equals("Evade Menu")) return b.getX() + "," + b.getY();
            return "none";
        });
        check(!r.equals("none") && Integer.parseInt(r.split(",")[0]) < 160, "Pause menu: Evade Menu is in the left column (" + r + ")");
        // With the setting off: the game's own layout, and Evade Menu in the corner.
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).pauseMenu.set(false));
        ctx.runOnClient(c -> c.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true)));
        ctx.waitTicks(3);
        boolean corner = ctx.computeOnClient(c -> {
            for (var b : net.fabricmc.fabric.api.client.screen.v1.Screens.getButtons(c.screen))
                if (b.getMessage().getString().equals("Evade Menu")) return b.getY() < 60 && !(b instanceof net.evadeclient.gui.title.TitleButton);
            return false;
        });
        ctx.takeScreenshot("polish-pause-game-layout");
        check(corner, "Pause menu: with Evade Pause Menu off, the game's layout stays with Evade Menu in the corner");
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class).pauseMenu.set(true));
        // The HUD editor with no world draws no dock (only its hint): checked by the screenshot tour; here, it opens.
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }
}

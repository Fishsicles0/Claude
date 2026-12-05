package net.evadeclient.gametest;

import net.evadeclient.cosmetics.Slot;
import net.evadeclient.cosmetics.WardrobeScreen;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** Wardrobe grid at rest and part-scrolled, per slot (JAVA_TOOL_OPTIONS=-Devade.wardrobeshot=true). */
final class WardrobeShots {
    private WardrobeShots() {}

    static void run(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().create()) {
            sp.getClientWorld().waitForChunksRender();
            for (int gui : new int[]{2, 3}) {
                ctx.getInput().resizeWindow(1920, 1080);
                ctx.runOnClient(c -> { c.options.getGuiScale().setValue(gui); c.onResolutionChanged(); });
                ctx.waitTicks(3);
                ctx.runOnClient(c -> {
                    net.evadeclient.cosmetics.Wardrobe.setTestMode(true);
                    net.evadeclient.cosmetics.Wardrobe.resetForTest();
                    net.evadeclient.cosmetics.CosmeticsCatalog.loadBundled();
                    net.evadeclient.module.misc.Cosmetics.get().setEnabled(true);
                    net.evadeclient.cosmetics.CosmeticAssets.preloadBundled();
                    WardrobeScreen.openFromCurrent();
                });
                ctx.waitTicks(4);
                for (Slot s : new Slot[]{Slot.HAT, Slot.BACK}) {
                    ctx.runOnClient(c -> ((WardrobeScreen) c.currentScreen).selectSlot(s));
                    ctx.getInput().setCursorPos(40, 1000);
                    ctx.waitTicks(10);
                    ctx.takeScreenshot("wardrobe-" + s.name().toLowerCase() + "-gui" + gui + "-top");
                    for (int notches : new int[]{1, 3}) {
                        ctx.runOnClient(c -> { var w = (WardrobeScreen) c.currentScreen; w.selectSlot(Slot.CAPE); w.selectSlot(s); w.mouseScrolled(0, 0, 0, -notches); });
                        ctx.waitTicks(20);
                        ctx.takeScreenshot("wardrobe-" + s.name().toLowerCase() + "-gui" + gui + "-down" + notches);
                    }
                }
                ctx.runOnClient(c -> c.setScreen(null));
                ctx.waitTicks(2);
            }
        }
    }
}

package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.mods.FasterCraft;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.world.item.Items;

/** Faster Craft: Craft All turns a pile of emeralds into emerald blocks, from the grid or the recipe book. */
public final class FasterCraftTest {
    private FasterCraftTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("gamemode survival @a");
        server.runCommand("tp @a 2600 -60 2600 0 30");
        ctx.waitTicks(30);
        server.runCommand("fill 2590 -61 2590 2610 -61 2610 smooth_stone");
        server.runCommand("fill 2590 -60 2590 2610 -50 2610 air");
        server.runCommand("clear @a");
        server.runCommand("recipe give @a *");
        server.runCommand("give @a minecraft:emerald 1200");          // 133 blocks + 3 left over
        server.runCommand("setblock 2600 -60 2601 crafting_table");
        ctx.waitTicks(10);
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(FasterCraft.class).setEnabled(true);
            c.gameMode.useItemOn(c.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
                    new net.minecraft.world.phys.Vec3(2600.5, -59.5, 2601.5), net.minecraft.core.Direction.UP, new net.minecraft.core.BlockPos(2600, -60, 2601), false));
        });
        ctx.waitTicks(10);
        boolean[] ui = ctx.computeOnClient(c -> {
            var b = EvadeClient.modules.get(FasterCraft.class).buttonForTest();
            var box = net.evadeclient.module.mods.InventorySearch.box();
            boolean clear = box == null || b == null || b.getX() + b.getWidth() <= box.getX() || b.getY() >= box.getY() + box.getHeight();
            return new boolean[]{c.screen instanceof CraftingScreen, b != null && c.screen.children().contains(b),
                    b != null && b.getX() >= 0 && b.getY() >= 0 && b.getX() + b.getWidth() <= c.getWindow().getGuiScaledWidth(), clear};
        });
        check(ui[0] && ui[1] && ui[2] && ui[3], "Faster Craft: a crafting table shows the Craft All button on screen, clear of the search box " + java.util.Arrays.toString(ui));
        // one set from the recipe book (like clicking it once), then forget it: Craft All must find the recipe from the grid alone
        boolean placed = ctx.computeOnClient(c -> {
            var id = FasterCraft.recipeForTest(c.player, Items.EMERALD_BLOCK);
            if (id == null) return false;
            c.gameMode.handlePlaceRecipe(c.player.containerMenu.containerId, id, false);
            return true;
        });
        check(placed, "Faster Craft: the emerald block recipe is in the recipe book");
        ctx.waitTicks(10);
        ctx.takeScreenshot("fastercraft-before");
        ctx.runOnClient(c -> { FasterCraft.forgetPlacedForTest(); EvadeClient.modules.get(FasterCraft.class).toggleRun(); });
        ctx.waitTicks(2);
        check(ctx.computeOnClient(c -> EvadeClient.modules.get(FasterCraft.class).running()), "Faster Craft: Craft All starts from what's in the grid");
        int t = 0;
        while (t < 400 && ctx.computeOnClient(c -> EvadeClient.modules.get(FasterCraft.class).running())) { ctx.waitTicks(5); t += 5; }
        final int took = t;
        int[] counts = ctx.computeOnClient(c -> new int[]{c.player.getInventory().countItem(Items.EMERALD_BLOCK), c.player.getInventory().countItem(Items.EMERALD)});
        check(counts[0] == 133 && counts[1] == 3, "Faster Craft: 1200 emeralds become 133 emerald blocks with 3 emeralds left (" + counts[0] + ", " + counts[1] + ") in " + took + " ticks");
        check(took <= 100, "Faster Craft: done in under 5 s at the default speed (" + took + " ticks)");
        ctx.takeScreenshot("fastercraft-after");
        // from the recipe book, then closing the screen stops it
        server.runCommand("clear @a");
        server.runCommand("give @a minecraft:emerald 1728");
        ctx.waitTicks(5);
        ctx.runOnClient(c -> {
            var id = FasterCraft.recipeForTest(c.player, Items.EMERALD_BLOCK);
            c.gameMode.handlePlaceRecipe(c.player.containerMenu.containerId, id, true);
        });
        ctx.waitTicks(5);
        String gridState = ctx.computeOnClient(c -> c.player.containerMenu.getClass().getSimpleName() + " result="
                + ((net.minecraft.world.inventory.AbstractCraftingMenu) c.player.containerMenu).getResultSlot().getItem());
        ctx.runOnClient(c -> EvadeClient.modules.get(FasterCraft.class).toggleRun());
        boolean started = ctx.computeOnClient(c -> EvadeClient.modules.get(FasterCraft.class).running());
        ctx.waitTicks(6);
        ctx.runOnClient(c -> c.player.closeContainer());
        ctx.waitTicks(3);
        int[] mid = ctx.computeOnClient(c -> new int[]{EvadeClient.modules.get(FasterCraft.class).running() ? 1 : 0,
                c.player.getInventory().countItem(Items.EMERALD_BLOCK)});
        check(mid[0] == 0 && mid[1] > 0 && mid[1] < 192, "Faster Craft: closing the crafting table stops it part way (" + mid[1] + " blocks, started " + started + ", " + gridState + ")");
        // Craft Item picked in settings + a full inventory: 64 emerald blocks -> 576 emeralds, what doesn't fit is dropped
        server.runCommand("clear @a");
        server.runCommand("kill @e[type=item]");
        server.runCommand("give @a minecraft:emerald_block 64");
        server.runCommand("give @a minecraft:dirt " + (35 * 64));
        ctx.waitTicks(5);
        ctx.runOnClient(c -> c.gameMode.useItemOn(c.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
                new net.minecraft.world.phys.Vec3(2600.5, -59.5, 2601.5), net.minecraft.core.Direction.UP, new net.minecraft.core.BlockPos(2600, -60, 2601), false)));
        ctx.waitTicks(10);
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(FasterCraft.class);
            m.craftItem.set("minecraft:emerald");
            FasterCraft.forgetPlacedForTest();
            m.toggleRun();
        });
        ctx.waitTicks(2);
        check(ctx.computeOnClient(c -> EvadeClient.modules.get(FasterCraft.class).running()), "Faster Craft: with Craft Item set, Craft All starts on an empty grid");
        int t2 = 0;
        while (t2 < 400 && ctx.computeOnClient(c -> EvadeClient.modules.get(FasterCraft.class).running())) { ctx.waitTicks(5); t2 += 5; }
        ctx.waitTicks(20);
        int[] full = ctx.computeOnClient(c -> {
            int onGround = 0;
            for (var e : c.level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, c.player.getBoundingBox().inflate(12)))
                if (e.getItem().is(Items.EMERALD)) onGround += e.getItem().getCount();
            return new int[]{c.player.getInventory().countItem(Items.EMERALD), onGround, c.player.getInventory().countItem(Items.EMERALD_BLOCK)};
        });
        check(full[2] == 0 && full[0] + full[1] == 576 && full[1] > 0,
                "Faster Craft: inventory full, it keeps crafting and drops the rest (" + full[0] + " kept, " + full[1] + " dropped, " + full[2] + " blocks left)");
        ctx.takeScreenshot("fastercraft-dropped");
        ctx.runOnClient(c -> { EvadeClient.modules.get(FasterCraft.class).craftItem.set(""); c.player.closeContainer(); });
        server.runCommand("kill @e[type=item]");
        check(ctx.computeOnClient(c -> net.evadeclient.util.Guard.CAUGHT.stream().noneMatch(w -> w.startsWith("Faster Craft"))),
                "Faster Craft: nothing threw (" + ctx.computeOnClient(c -> net.evadeclient.util.Guard.CAUGHT.toString()) + ")");
        server.runCommand("clear @a");
        server.runCommand("setblock 2600 -60 2601 air");
        server.runCommand("gamemode creative @a");
        ctx.waitTicks(3);
    }
}

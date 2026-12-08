package net.evadeclient.module.mods;

import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ItemListSetting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Keeps you from breaking blocks you didn't mean to: chosen blocks (budding amethyst and spawners by default) and,
 * if you like, crops that haven't grown yet. Your own left click on such a block simply does nothing; hold sneak to
 * break it anyway. It only ever holds back your own input: it never breaks anything for you, never switches tools
 * and never makes mining faster. Save Worn Tools likewise only stops your own click with a nearly broken tool.
 */
public class BreakGuard extends Module {
    private final ItemListSetting protectedBlocks = add(new ItemListSetting("Protected Blocks",
            "budding_amethyst,spawner,trial_spawner,vault,end_portal_frame", "Blocks you can't break by accident")
            .describe("Blocks your clicks won’t break. Pick them like items."));
    private final BooleanSetting unripeCrops = add(new BooleanSetting("Protect Unripe Crops", true)
            .describe("Don’t break wheat, carrots, potatoes and other crops until they are fully grown."));
    private final BooleanSetting sneakOverride = add(new BooleanSetting("Sneak To Break", true)
            .describe("Holding sneak lets you break a protected block after all."));
    private final BooleanSetting creativeToo = add(new BooleanSetting("In Creative Too", false)
            .describe("Also guard blocks in Creative mode."));
    private final BooleanSetting saveTools = add(new BooleanSetting("Save Worn Tools", false)
            .describe("Don’t mine with a tool that has only a few uses left, so it never breaks in your hand."));
    private final net.evadeclient.setting.NumberSetting saveAt = add(new net.evadeclient.setting.NumberSetting("Uses Left", 3, 1, 50, 1)
            .describe("With Save Worn Tools: mining stops once the tool has this many uses left."));
    private final BooleanSetting tellMe = add(new BooleanSetting("Say When Blocked", true)
            .describe("Shows a short note above the hotbar when a break is held back."));

    private int blocked;
    private long lastNote;

    public BreakGuard() {
        super("Break Guard", "Stops you breaking chosen blocks or unripe crops by accident. Sneak to break anyway.", Category.MODS);
    }

    /** Whether your click may start or keep breaking the block at {@code pos} (true when the module is off). */
    public boolean allows(LocalPlayer player, BlockPos pos) {
        if (!isEnabled() || player == null || mc.level == null || pos == null) return true;
        if (player.isCreative() && !creativeToo.get()) return true;
        if (sneakOverride.get() && player.isShiftKeyDown()) return true;
        BlockState st = mc.level.getBlockState(pos);
        if (worn(player.getMainHandItem()) && !st.isAir()) {
            blocked++;
            note(player, player.getMainHandItem().getHoverName().getString() + " is almost broken ("
                    + left(player.getMainHandItem()) + " uses left)");
            return false;
        }
        if (!guards(st)) return true;
        blocked++;
        long now = System.currentTimeMillis();
        if (tellMe.get() && now - lastNote > 1000) {
            lastNote = now;
            String what = st.getBlock().getName().getString();
            player.displayClientMessage(Component.literal("Break Guard: " + what + " is protected" + (sneakOverride.get() ? " (sneak to break)" : "")), true);
        }
        return false;
    }

    /** Whether Save Worn Tools holds this tool back: it wears out and has Uses Left or fewer uses left. */
    public boolean worn(net.minecraft.world.item.ItemStack stack) {
        return saveTools.get() && stack != null && stack.isDamageableItem() && left(stack) <= saveAt.getInt();
    }

    private static int left(net.minecraft.world.item.ItemStack stack) { return stack.getMaxDamage() - stack.getDamageValue(); }

    private void note(LocalPlayer player, String text) {
        long now = System.currentTimeMillis();
        if (!tellMe.get() || now - lastNote <= 1000) return;
        lastNote = now;
        player.displayClientMessage(Component.literal("Break Guard: " + text + (sneakOverride.get() ? " (sneak to break)" : "")), true);
    }

    /** Whether this block is one the guard protects. */
    public boolean guards(BlockState st) {
        if (st.isAir()) return false;
        if (unripeCrops.get() && st.getBlock() instanceof CropBlock crop && !crop.isMaxAge(st)) return true;
        return protectedBlocks.contains(st.getBlock().asItem());
    }

    /** How many breaks were held back (for the tests). */
    public int blockedForTest() { return blocked; }
}

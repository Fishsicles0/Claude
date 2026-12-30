package net.evadeclient.module.hud;

import net.evadeclient.module.TextHudModule;
import net.evadeclient.module.misc.Schematics;
import net.evadeclient.schematic.Materials;
import net.evadeclient.schematic.Placement;
import net.evadeclient.schematic.Printer;
import net.evadeclient.setting.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Look at a block of the loaded schematic that isn't built yet (a ghost block) and this tells you what it is: the
 * block's name and icon, which way it faces, whether it's missing or a different block is there, and how many you
 * carry. Follows your crosshair through the ghosts until a real block is in the way, the way you'd look at a block.
 */
public class GhostBlockHud extends TextHudModule {
    private final BooleanSetting showIcon = add(new BooleanSetting("Block Icon", true)
            .describe("The block's item icon on the left."));
    private final BooleanSetting showCount = add(new BooleanSetting("How Many You Carry", true)
            .describe("How many of that block are in your inventory."));

    /** How far the crosshair looks for ghost blocks. */
    public static final int RANGE = 24;
    private ItemStack icon = ItemStack.EMPTY;

    /** Names and free text, not a reading: one plain style. */
    @Override
    protected boolean readout() { return false; }

    public GhostBlockHud() {
        super("Schematic Block Info", "Shows which block the schematic wants where you look: name, facing and how many you carry.", CENTER, -100);
        setEnabled(true);
    }

    /** The schematic block under your crosshair that isn't built (missing or different), or null. */
    public record Look(int x, int y, int z, BlockState want, BlockState have, boolean hidden) {}

    public static Look lookedAtGhost() {
        Minecraft mc = Minecraft.getInstance();
        Schematics s = Schematics.get();
        if (s == null || !s.isEnabled() || mc.player == null || mc.level == null) return null;
        Placement p = s.placement();
        if (p == null) return null;
        Vec3 eye = mc.player.getEyePosition();
        Vec3 dir = mc.player.getViewVector(1f);
        // Walk the voxels the view ray crosses (Amanatides-Woo), nearest first.
        int x = (int) Math.floor(eye.x), y = (int) Math.floor(eye.y), z = (int) Math.floor(eye.z);
        int sx = dir.x > 0 ? 1 : -1, sy = dir.y > 0 ? 1 : -1, sz = dir.z > 0 ? 1 : -1;
        double tdx = dir.x == 0 ? Double.MAX_VALUE : Math.abs(1 / dir.x), tdy = dir.y == 0 ? Double.MAX_VALUE : Math.abs(1 / dir.y), tdz = dir.z == 0 ? Double.MAX_VALUE : Math.abs(1 / dir.z);
        double tx = dir.x == 0 ? Double.MAX_VALUE : ((sx > 0 ? x + 1 - eye.x : eye.x - x) * tdx);
        double ty = dir.y == 0 ? Double.MAX_VALUE : ((sy > 0 ? y + 1 - eye.y : eye.y - y) * tdy);
        double tz = dir.z == 0 ? Double.MAX_VALUE : ((sz > 0 ? z + 1 - eye.z : eye.z - z) * tdz);
        int[] tmp = new int[2];
        var layers = s.options();
        var m = new net.minecraft.core.BlockPos.MutableBlockPos();
        for (int i = 0; i < RANGE * 3; i++) {
            BlockState want = p.stateAtWorld(x, y, z, tmp);
            m.set(x, y, z);
            BlockState have = mc.level.getBlockState(m);
            if (want != null && !want.isAir() && !Printer.matches(want, have)) return new Look(x, y, z, want, have, !layers.layerShown(y - p.origin().getY()));
            if (!have.isAir() && !have.canBeReplaced()) return null; // a real block hides what's behind it
            if (tx < ty && tx < tz) { if (tx > RANGE) return null; x += sx; tx += tdx; }
            else if (ty < tz) { if (ty > RANGE) return null; y += sy; ty += tdy; }
            else { if (tz > RANGE) return null; z += sz; tz += tdz; }
        }
        return null;
    }

    @Override
    protected List<String> lines(boolean preview) {
        Look l = preview ? null : lookedAtGhost();
        if (l == null) {
            if (!preview) { icon = ItemStack.EMPTY; return List.of(); }
            icon = new ItemStack(Items.OAK_STAIRS);
            return List.of("Oak Stairs", "Facing East · missing", "You carry 34");
        }
        Item item = l.want().getBlock().asItem();
        icon = item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
        String name = item == Items.AIR ? l.want().getBlock().getName().getString() : Materials.name(item);
        List<String> out = new ArrayList<>(3);
        out.add(name);
        String detail = detail(l.want());
        String state = l.have().isAir() || l.have().canBeReplaced() ? "missing"
                : l.have().getBlock() == l.want().getBlock() ? "placed the wrong way"
                : Materials.name(l.have().getBlock().asItem()) + " is there instead";
        out.add(detail.isEmpty() ? cap(state) : detail + " · " + state);
        // Its ghost isn't drawn: the Layers setting shows only part of the build (the printer skips it too).
        if (l.hidden()) out.add("Hidden layer: set Layers to All");
        Minecraft mc = Minecraft.getInstance();
        if (showCount.get() && mc.player != null && item != Items.AIR) {
            if (mc.player.hasInfiniteMaterials()) out.add("Creative");
            else {
                Inventory inv = mc.player.getInventory();
                int n = 0;
                for (int i = 0; i < 36; i++) if (inv.getItem(i).is(item)) n += inv.getItem(i).getCount();
                out.add(n == 0 ? "You have none" : "You carry " + String.format(Locale.ROOT, "%,d", n));
            }
        }
        return out;
    }

    /** The parts of the block's state you place by hand: facing, axis, top/bottom, slab type. */
    static String detail(BlockState s) {
        List<String> parts = new ArrayList<>(2);
        Direction f = null;
        if (s.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) f = s.getValue(BlockStateProperties.HORIZONTAL_FACING);
        else if (s.hasProperty(BlockStateProperties.FACING)) f = s.getValue(BlockStateProperties.FACING);
        if (f != null) parts.add("Facing " + Printer.name(f));
        if (s.hasProperty(BlockStateProperties.AXIS)) parts.add("Axis " + s.getValue(BlockStateProperties.AXIS).getName().toUpperCase(Locale.ROOT));
        if (s.hasProperty(BlockStateProperties.HALF)) parts.add(cap(s.getValue(BlockStateProperties.HALF).getSerializedName()) + " half");
        if (s.hasProperty(BlockStateProperties.SLAB_TYPE)) parts.add(cap(s.getValue(BlockStateProperties.SLAB_TYPE).getSerializedName()) + " slab");
        return String.join(" · ", parts);
    }

    private static String cap(String t) { return t.isEmpty() ? t : t.substring(0, 1).toUpperCase(Locale.ROOT) + t.substring(1); }

    @Override
    protected int leadingWidth() { return showIcon.get() && !icon.isEmpty() ? 20 : 0; }

    @Override
    protected int minHeight() { return showIcon.get() && !icon.isEmpty() ? 20 : 0; }

    @Override
    protected void drawLeading(GuiGraphics ctx, int x, int y, int h) {
        if (showIcon.get() && !icon.isEmpty()) ctx.renderItem(icon, x + 1, y + Math.max(0, (h - 16) / 2));
    }
}

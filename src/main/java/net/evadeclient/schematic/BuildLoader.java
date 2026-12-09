package net.evadeclient.schematic;

import net.evadeclient.module.misc.Schematics;
import net.evadeclient.util.Notifications;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * The "Fill" and "Hotbar" buttons on container screens while a schematic is loaded (BuildPrint's container fill).
 * Fill shift-clicks what the build still needs out of the open chest; Hotbar swaps the blocks the printer wants next
 * into your hotbar. Both are ordinary clicks in the open screen, one every {@link #EVERY} ticks (about a fast
 * player's shift-click speed), and stop the moment the screen closes.
 */
public final class BuildLoader {
    private static final int EVERY = 2;
    private enum Mode { NONE, FILL, HOTBAR }

    private static Mode mode = Mode.NONE;
    private static AbstractContainerScreen<?> screen;
    private static int wait;
    private static int moved;

    private BuildLoader() {}

    /** The buttons for a newly opened container screen (empty when there's no schematic). */
    public static List<Button> buttons(AbstractContainerScreen<?> s, int leftPos, int topPos) {
        Schematics m = Schematics.get();
        if (m == null || !m.isEnabled() || m.blockedByServer() || m.placement() == null || s instanceof CreativeModeInventoryScreen) return List.of();
        int x = leftPos - 56;
        if (x < 2) return List.of();
        List<Button> out = new ArrayList<>();
        if (hasOtherSlots(s.getMenu())) {
            out.add(Button.builder(Component.literal("Fill"), b -> start(s, Mode.FILL)).bounds(x, topPos + 2, 52, 18)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Take what your schematic still needs from this container"))).build());
        }
        out.add(Button.builder(Component.literal("Hotbar"), b -> start(s, Mode.HOTBAR)).bounds(x, topPos + 24, 52, 18)
                .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal("Put the blocks the printer needs next in your hotbar"))).build());
        return out;
    }

    private static void start(AbstractContainerScreen<?> s, Mode m) {
        screen = s;
        mode = m;
        wait = 0;
        moved = 0;
    }

    /** One step per {@link #EVERY} ticks while a fill runs (called from the Schematics tick). */
    public static void tick() {
        if (mode == Mode.NONE) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != screen || mc.player == null || mc.gameMode == null) { finish(null); return; }
        if (++wait < EVERY) return;
        wait = 0;
        AbstractContainerMenu menu = screen.getMenu();
        if (!menu.getCarried().isEmpty()) return; // something on the cursor: wait for the player
        boolean did = mode == Mode.FILL ? fillStep(mc.player, menu) : hotbarStep(mc.player, menu);
        if (!did) finish(mode == Mode.FILL ? (moved == 0 ? "Nothing here the build still needs" : "Took " + moved + (moved == 1 ? " stack" : " stacks"))
                : (moved == 0 ? "Hotbar already has what's in your inventory" : "Moved " + moved + " into your hotbar"));
        else moved++;
    }

    private static void finish(String msg) {
        if (msg != null) Notifications.push("Schematics", msg, true);
        mode = Mode.NONE;
        screen = null;
    }

    private static boolean hasOtherSlots(AbstractContainerMenu menu) {
        for (Slot s : menu.slots) if (!(s.container instanceof Inventory)) return true;
        return false;
    }

    /** Shift-clicks one stack the build still needs out of the container. */
    private static boolean fillStep(LocalPlayer player, AbstractContainerMenu menu) {
        Schematics m = Schematics.get();
        if (m == null || m.placement() == null) return false;
        java.util.Map<Item, Integer> missing = new java.util.HashMap<>();
        for (Materials.Entry e : m.freshMaterials()) if (e.missing() > 0) missing.put(e.item(), e.missing());
        if (missing.isEmpty()) return false;
        if (player.getInventory().getFreeSlot() < 0 && !roomFor(player.getInventory(), missing.keySet())) return false;
        for (Slot s : menu.slots) {
            if (s.container instanceof Inventory || !s.hasItem()) continue;
            if (!missing.containsKey(s.getItem().getItem())) continue;
            click(menu, s.index, 0, true, player);
            return true;
        }
        return false;
    }

    private static boolean roomFor(Inventory inv, Set<Item> items) {
        for (int i = 0; i < 36; i++) {
            ItemStack st = inv.getItem(i);
            if (items.contains(st.getItem()) && st.getCount() < st.getMaxStackSize()) return true;
        }
        return false;
    }

    /** Swaps one wanted block from the main inventory into a hotbar slot that doesn't hold something needed. */
    private static boolean hotbarStep(LocalPlayer player, AbstractContainerMenu menu) {
        Schematics m = Schematics.get();
        if (m == null) return false;
        Inventory inv = player.getInventory();
        // Wanted next: what the printer saw in reach first, then the material list (most left first).
        Set<Item> wanted = new LinkedHashSet<>(m.printer().hotbarNeeds().keySet());
        for (Materials.Entry e : m.freshMaterials()) if (e.left() > 0) wanted.add(e.item());
        List<Item> top = new ArrayList<>();
        for (Item it : wanted) { if (top.size() >= 9) break; top.add(it); }
        for (Item it : top) {
            if (Printer.hotbarSlot(inv, it) >= 0) continue;
            int from = -1;
            for (int i = 9; i < 36; i++) if (inv.getItem(i).is(it)) { from = i; break; }
            if (from < 0) continue;
            int to = freeHotbarSlot(inv, top);
            if (to < 0) return false;
            Slot slot = menuSlot(menu, inv, from);
            if (slot == null) return false;
            click(menu, slot.index, to, false, player);
            return true;
        }
        return false;
    }

    /** An empty hotbar slot, else one holding a block the build doesn't need soon; never a tool, weapon or food. */
    private static int freeHotbarSlot(Inventory inv, List<Item> keep) {
        for (int i = 0; i < 9; i++) if (inv.getItem(i).isEmpty()) return i;
        for (int i = 8; i >= 0; i--) {
            ItemStack st = inv.getItem(i);
            if (st.getItem() instanceof BlockItem && !keep.contains(st.getItem())) return i;
        }
        return -1;
    }

    /** A shift-click ({@code quickMove}) or a number-key swap with hotbar slot {@code button}, as the screen sends it. */
    private static void click(AbstractContainerMenu menu, int slot, int button, boolean quickMove, LocalPlayer player) {
        var gm = Minecraft.getInstance().gameMode;
        //#if MC26
        //$$ gm.handleContainerInput(menu.containerId, slot, button, quickMove ? net.minecraft.world.inventory.ContainerInput.QUICK_MOVE : net.minecraft.world.inventory.ContainerInput.SWAP, player);
        //#else
        gm.handleInventoryMouseClick(menu.containerId, slot, button, quickMove ? net.minecraft.world.inventory.ClickType.QUICK_MOVE : net.minecraft.world.inventory.ClickType.SWAP, player);
        //#endif
    }

    private static Slot menuSlot(AbstractContainerMenu menu, Inventory inv, int invIndex) {
        for (Slot s : menu.slots) if (s.container == inv && s.getContainerSlot() == invIndex) return s;
        return null;
    }
}

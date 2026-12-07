package net.evadeclient.module.mods;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Inventory Search: a search box above every inventory and chest. Slots whose item doesn't match are dimmed, so the
 * one you want stands out. Matches the item's name and ID, and optionally its whole tooltip (enchantments, lore).
 * {@code |} means or, {@code &} means and, {@code !} in front of a word means not: "sword & !stone", "log | plank".
 * Looks only: nothing is moved or clicked.
 */
public class InventorySearch extends Module {
    public final BooleanSetting tooltips = add(new BooleanSetting("Search Tooltips", true)
            .describe("Also match enchantments, lore and the rest of an item's tooltip, not just its name."));
    public final BooleanSetting remember = add(new BooleanSetting("Remember Search", false)
            .describe("Keep what you typed when you close and reopen a container."));

    /** What was last typed (kept across screens when Remember Search is on). */
    static String query = "";
    /** The box on the current screen, or null. */
    static EditBox box;
    private static final Map<ItemStack, Boolean> CACHE = new IdentityHashMap<>();
    private static String cacheQuery = "";
    private static long cacheFrame = -1;

    public InventorySearch() {
        super("Inventory Search", "A search box on inventories and chests that dims everything that doesn't match.", Category.MODS);
        setEnabled(true);
    }

    public static InventorySearch active() {
        if (EvadeClient.modules == null) return null;
        InventorySearch m = EvadeClient.modules.get(InventorySearch.class);
        return m != null && m.isEnabled() ? m : null;
    }

    /** From the screen's init hook: puts the box above the container's top-right corner. */
    public static EditBox attach(AbstractContainerScreen<?> screen, int leftPos, int topPos, int imageWidth) {
        box = null;
        InventorySearch m = active();
        if (m == null || screen instanceof CreativeModeInventoryScreen) return null;
        Minecraft mc = Minecraft.getInstance();
        int w = Math.min(110, imageWidth - 4);
        int y = topPos - 16;
        if (y < 2) return null;                           // no room above a very tall screen
        EditBox b = new EditBox(mc.font, leftPos + imageWidth - w, y, w, 13, Component.literal("Search"));
        b.setHint(Component.literal("Search…"));
        b.setMaxLength(80);
        b.setBordered(true);
        if (!m.remember.get()) query = "";
        b.setValue(query);
        b.setResponder(s -> { query = s; CACHE.clear(); });
        box = b;
        return b;
    }

    /** The box is focused: it takes every key but Escape (so typing "e" doesn't close the inventory). */
    public static boolean typing(Screen screen) {
        return box != null && box.isFocused() && active() != null && Minecraft.getInstance().screen == screen;
    }

    public static EditBox box() { return box; }

    public static void setQueryForTest(String q) {
        query = q;
        CACHE.clear();
        if (box != null) box.setValue(q);
    }

    /** Whether a slot holding {@code stack} is dimmed now. Empty slots dim while a search is typed. */
    public static boolean dims(ItemStack stack) {
        InventorySearch m = active();
        if (m == null || box == null || query.isBlank()) return false;
        long frame = Minecraft.getInstance().getFrameTimeNs();
        if (frame != cacheFrame || !query.equals(cacheQuery)) {
            CACHE.clear();
            cacheFrame = frame;
            cacheQuery = query;
        }
        if (stack.isEmpty()) return true;
        return !CACHE.computeIfAbsent(stack, s -> matches(s, query, m.tooltips.get()));
    }

    /** {@code query} against one stack: or-groups of and-terms, a leading ! negates a term. Case is ignored. */
    public static boolean matches(ItemStack stack, String query, boolean tooltip) {
        String text = haystack(stack, tooltip);
        for (String group : query.toLowerCase(Locale.ROOT).split("\\|")) {
            boolean all = true, any = false;
            for (String raw : group.split("&")) {
                String t = raw.trim();
                if (t.isEmpty()) continue;
                any = true;
                boolean not = t.startsWith("!");
                if (not) t = t.substring(1).trim();
                if (t.isEmpty()) continue;
                if (text.contains(t) == not) { all = false; break; }
            }
            if (any && all) return true;
        }
        return false;
    }

    private static String haystack(ItemStack stack, boolean tooltip) {
        StringBuilder b = new StringBuilder(stack.getHoverName().getString());
        Item item = stack.getItem();
        b.append('\n').append(BuiltInRegistries.ITEM.getKey(item).getPath().replace('_', ' '));
        if (tooltip) {
            Minecraft mc = Minecraft.getInstance();
            try {
                List<Component> lines = stack.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.Default.NORMAL);
                for (Component c : lines) b.append('\n').append(c.getString());
            } catch (RuntimeException ignored) {
                // a modded item's tooltip failed: its name still counts
            }
        }
        return b.toString().toLowerCase(Locale.ROOT);
    }
}

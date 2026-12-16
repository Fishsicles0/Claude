package com.evaderaid.hcf;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.io.File;
import java.util.*;

/**
 * 1.62.0 (re-audit, guide ch. 10 "use the kit layout editor"): hotbar layouts for the HCF map's own kits.
 * /kit layout opens a picker: the starter kit, the back-from-the-dead kit, Builder, Miner, Fishing and the class and
 * Diamond kits. Arrange the items once (top 3 rows = your bag, 4th row = hotbar), Save, and every time you take that
 * kit each item goes to its saved slot if the slot is free (anything else fills in as usual, so nothing is ever lost).
 * Order only: nothing is added or removed. Display copies never reach your inventory.
 */
final class HcfLayouts implements Listener {
    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;

    static final List<String> KITS = List.of("starter", "deathkit", "builder", "miner", "fishing", "archer", "bard", "rogue", "mage", "diamond");

    private static final class Holder implements InventoryHolder {
        Inventory inv;
        String kit;
        final Map<Integer, String> slots = new HashMap<>();

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    HcfLayouts(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "hcf-layouts.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        SafeStore.mark(y, file);
    }

    /** The items of an HCF kit, without armour (worn armour never goes in the bag in the right order anyway). */
    static List<ItemStack> items(String kit) {
        return switch (kit) {
            case "starter" -> new ArrayList<>(List.of(Guide.starterItems()));
            case "deathkit" -> new ArrayList<>(List.of(Guide51.deathKitItems()));
            default -> SpawnExtras.kitItems(kit);
        };
    }

    static String name(String kit) {
        return switch (kit) {
            case "starter" -> "&a&lStarter Kit";
            case "deathkit" -> "&7&lBack-from-the-dead Kit";
            case "fishing" -> "&3&lFishing Kit";
            default -> "&f&l" + Character.toUpperCase(kit.charAt(0)) + kit.substring(1) + " Kit";
        };
    }

    private static Material icon(String kit) {
        return switch (kit) {
            case "starter" -> Material.STONE_SWORD;
            case "deathkit" -> Material.SKELETON_SKULL;
            case "builder" -> Material.BRICKS;
            case "miner" -> Material.DIAMOND_PICKAXE;
            case "fishing" -> Material.FISHING_ROD;
            case "archer" -> Material.BOW;
            case "bard" -> Material.BLAZE_POWDER;
            case "rogue" -> Material.GOLDEN_SWORD;
            case "mage" -> Material.SPIDER_EYE;
            default -> Material.DIAMOND_CHESTPLATE;
        };
    }

    boolean has(UUID u, String kit) {
        return y.getStringList(u + "." + kit).size() == 36;
    }

    /**
     * Hands out a kit in the player's saved order: each item goes to its saved slot when that slot is empty, the rest
     * through addItem. Returns what didn't fit (callers check for room first, so normally nothing).
     */
    Collection<ItemStack> give(Player p, String kit, List<ItemStack> items) {
        List<String> saved = y.getStringList(p.getUniqueId() + "." + kit);
        PlayerInventory inv = p.getInventory();
        List<ItemStack> rest = new ArrayList<>();
        if (saved.size() != 36) rest.addAll(items);
        else {
            boolean[] used = new boolean[36];
            for (ItemStack it : items) {
                String sig = KitEditor.sig(it);
                int to = -1;
                for (int i = 0; i < 36 && to < 0; i++) {
                    if (used[i] || !sig.equals(saved.get(i))) continue;
                    ItemStack there = inv.getItem(i);
                    if (there == null || there.getType().isAir()) to = i;
                }
                if (to < 0) rest.add(it);
                else {
                    used[to] = true;
                    inv.setItem(to, it);
                }
            }
        }
        return rest.isEmpty() ? List.of() : inv.addItem(rest.toArray(new ItemStack[0])).values();
    }

    // ---------------------------------------------------------------- menus

    private static int guiToInv(int g) {
        return g < 27 ? g + 9 : g - 27; // rows 1-3: bag, row 4: hotbar
    }

    private static int invToGui(int i) {
        return i < 9 ? i + 27 : i - 9;
    }

    void openPicker(Player p) {
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 36, EvadeHCF.c("&4&lᴋɪᴛ ʟᴀʏᴏᴜᴛꜱ &8» &0pick a kit"));
        h.inv = inv;
        ItemStack black = Guide.item(Material.BLACK_STAINED_GLASS_PANE, " "), red = Guide.item(Material.RED_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 36; i++) if (i < 9 || i >= 27 || i % 9 == 0 || i % 9 == 8) inv.setItem(i, i % 2 == 0 ? red : black);
        int[] at = {10, 11, 12, 13, 14, 15, 16, 20, 22, 24};
        for (int i = 0; i < KITS.size() && i < at.length; i++) {
            String k = KITS.get(i);
            h.slots.put(at[i], k);
            inv.setItem(at[i], named(icon(k), name(k), has(p.getUniqueId(), k) ? "&aYour layout is saved" : "&7Default order", "", "&eClick to arrange"));
        }
        inv.setItem(4, named(Material.BOOK, "&c&lKit Layouts", "&7Pick where each item of a kit goes,", "&7once. Every time you take that kit,",
                "&7its items land in your slots.", "&8Order only: same items for everyone."));
        inv.setItem(31, named(Material.BARRIER, "&cClose"));
        p.openInventory(inv);
    }

    void openEditor(Player p, String kit) {
        Holder h = new Holder();
        h.kit = kit;
        Inventory inv = Bukkit.createInventory(h, 54, EvadeHCF.c("&8Layout: " + name(kit)));
        h.inv = inv;
        List<ItemStack> items = items(kit);
        List<String> saved = y.getStringList(p.getUniqueId() + "." + kit);
        ItemStack[] byInv = new ItemStack[36];
        List<ItemStack> rest = new ArrayList<>();
        if (saved.size() == 36) {
            boolean[] used = new boolean[36];
            for (ItemStack it : items) {
                String sig = KitEditor.sig(it);
                int to = -1;
                for (int i = 0; i < 36 && to < 0; i++) if (!used[i] && byInv[i] == null && sig.equals(saved.get(i))) to = i;
                if (to < 0) rest.add(it);
                else {
                    used[to] = true;
                    byInv[to] = it;
                }
            }
        } else rest.addAll(items);
        // default order = how addItem fills an empty inventory: hotbar first, then the bag
        for (ItemStack it : rest)
            for (int i = 0; i < 36; i++)
                if (byInv[i] == null) {
                    byInv[i] = it;
                    break;
                }
        for (int i = 0; i < 36; i++) if (byInv[i] != null) inv.setItem(invToGui(i), byInv[i].clone());
        ItemStack bar = named(Material.GRAY_STAINED_GLASS_PANE, "&7↑ bag (3 rows) • hotbar row above ↑");
        for (int g = 36; g < 45; g++) inv.setItem(g, bar);
        for (int g = 45; g < 54; g++) inv.setItem(g, named(Material.BLACK_STAINED_GLASS_PANE, " "));
        inv.setItem(45, named(Material.ARROW, "&7« Back"));
        inv.setItem(48, named(Material.ORANGE_DYE, "&6Reset to default", "&7Forget your layout for this kit."));
        inv.setItem(49, named(Material.LIME_DYE, "&a&lSave", "&7Use this order every time", "&7you take this kit."));
        inv.setItem(50, named(Material.RED_DYE, "&cCancel"));
        p.openInventory(inv);
    }

    private static ItemStack named(Material m, String name, String... lore) {
        ItemStack it = new ItemStack(m);
        var im = it.getItemMeta();
        im.displayName(EvadeHCF.c(name).decoration(TextDecoration.ITALIC, false));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c(s).decoration(TextDecoration.ITALIC, false));
        im.lore(l);
        it.setItemMeta(im);
        return it;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h) || !(e.getWhoClicked() instanceof Player p)) return;
        int raw = e.getRawSlot();
        if (h.kit == null) { // picker
            e.setCancelled(true);
            if (raw == 31) p.closeInventory();
            String k = h.slots.get(raw);
            if (k != null) Bukkit.getScheduler().runTask(hcf, () -> openEditor(p, k));
            return;
        }
        if (raw < 0 || raw >= 36) {
            e.setCancelled(true);
            if (raw == 45) Bukkit.getScheduler().runTask(hcf, () -> openPicker(p));
            else if (raw == 48) {
                y.set(p.getUniqueId() + "." + h.kit, null);
                save();
                EvadeHCF.msg(p, "Layout reset to the default.");
                Bukkit.getScheduler().runTask(hcf, () -> openEditor(p, h.kit));
            } else if (raw == 49) {
                if (e.getView().getCursor() != null && !e.getView().getCursor().getType().isAir()) {
                    EvadeHCF.bad(p, "Put down the item you're holding first.");
                    return;
                }
                List<String> l = new ArrayList<>();
                for (int i = 0; i < 36; i++) l.add(KitEditor.sig(h.inv.getItem(invToGui(i))));
                y.set(p.getUniqueId() + "." + h.kit, l);
                save();
                p.closeInventory();
                EvadeHCF.msg(p, "Saved your " + name(h.kit) + "&7 layout. It's used every time you take that kit.");
                p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
            } else if (raw == 50) p.closeInventory();
            return;
        }
        switch (e.getAction()) {
            case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME, PLACE_ALL, PLACE_ONE, PLACE_SOME, SWAP_WITH_CURSOR, NOTHING -> {
            }
            default -> e.setCancelled(true); // no shift-clicks, number keys, drops or pulling into your own inventory
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder)) return;
        for (int s : e.getRawSlots())
            if (s >= 36) {
                e.setCancelled(true);
                return;
            }
    }

    @EventHandler
    public void onClose(InventoryCloseEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder h && h.kit != null && e.getPlayer() instanceof Player p)
            p.setItemOnCursor(null); // the display copy you were holding just disappears
    }
}

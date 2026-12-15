package com.evaderaid.hcf;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.PotionMeta;

import java.io.File;
import java.util.*;

/**
 * P11: a per-kit layout editor for Practice (and FFA, bots and party fights, which use the same kits).
 * The kit's 36 inventory slots are laid out in a chest: the top three rows are your main inventory, the fourth row
 * your hotbar. Move things around, press Save, and every match with that kit hands the items out in your order.
 * Nothing is added or removed: only where each item goes. The items in the editor are display copies; they never
 * reach the player's own inventory.
 */
final class KitEditor implements Listener {
    private final EvadeHCF hcf;
    private final KpDuels duels;
    private final File file;
    private final YamlConfiguration y;

    private static final class Holder implements InventoryHolder {
        Inventory inv;
        String kit;
        boolean picker;
        final Map<Integer, String> slots = new HashMap<>(); // picker: slot -> kit id

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    KitEditor(EvadeHCF hcf, KpDuels duels) {
        this.hcf = hcf;
        this.duels = duels;
        file = new File(hcf.getDataFolder(), "layouts.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    private void save() {
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("layouts.yml: " + e);
        }
    }

    /** What an item is, for matching: material, potion type, Golden Head. Amount and enchants don't matter. */
    static String sig(ItemStack it) {
        if (it == null || it.getType().isAir()) return "";
        StringBuilder s = new StringBuilder(it.getType().name());
        if (it.getItemMeta() instanceof PotionMeta pm && pm.getBasePotionType() != null) s.append(':').append(pm.getBasePotionType().name());
        if (it.hasItemMeta() && it.getItemMeta().getPersistentDataContainer().has(KpDuels.HEAD)) s.append(":HEAD");
        return s.toString();
    }

    private static int guiToInv(int g) {
        return g < 27 ? g + 9 : g - 27; // rows 1-3: main inventory, row 4: hotbar
    }

    /** Rearranges a freshly equipped kit into the player's saved order. */
    void apply(Player p, String kit) {
        List<String> saved = y.getStringList(p.getUniqueId() + "." + kit);
        if (saved.size() != 36) return;
        PlayerInventory inv = p.getInventory();
        ItemStack[] now = new ItemStack[36];
        for (int i = 0; i < 36; i++) now[i] = inv.getItem(i);
        ItemStack[] out = new ItemStack[36];
        boolean[] used = new boolean[36];
        for (int i = 0; i < 36; i++) {
            String want = saved.get(i);
            if (want.isEmpty()) continue;
            int pick = -1;
            for (int j = 0; j < 36 && pick < 0; j++) if (!used[j] && i == j && want.equals(sig(now[j]))) pick = j; // same spot first
            for (int j = 0; j < 36 && pick < 0; j++) if (!used[j] && want.equals(sig(now[j]))) pick = j;
            if (pick < 0) continue;
            used[pick] = true;
            out[i] = now[pick];
        }
        // anything the saved layout didn't place (a kit that changed since) goes to its old spot, or any free one
        for (int j = 0; j < 36; j++) {
            if (used[j] || now[j] == null || now[j].getType().isAir()) continue;
            int to = out[j] == null ? j : -1;
            for (int k = 0; k < 36 && to < 0; k++) if (out[k] == null) to = k;
            if (to >= 0) out[to] = now[j];
        }
        for (int i = 0; i < 36; i++) inv.setItem(i, out[i]);
    }

    boolean has(UUID u, String kit) {
        return y.getStringList(u + "." + kit).size() == 36;
    }

    // ---------------------------------------------------------------- menus

    void openPicker(Player p) {
        if (duels.busy(p)) {
            EvadeHCF.bad(p, "Finish your match first.");
            return;
        }
        Holder h = new Holder();
        h.picker = true;
        // duel kits first, then (guide EvadeKits /kiteditor) the KitPvP FFA kits on their own rows
        int dRows = (KpDuels.KITS.size() + 8) / 9, fRows = (KitPvp.KITS.size() + 8) / 9;
        int rows = Math.min(6, dRows + fRows + 1);
        Inventory inv = Bukkit.createInventory(h, rows * 9, EvadeHCF.c("&8Kit Editor: pick a kit"));
        h.inv = inv;
        int i = 0;
        for (KpDuels.DKit k : KpDuels.KITS.values()) {
            if (i >= rows * 9 - 9) break;
            boolean mine = has(p.getUniqueId(), k.id());
            h.slots.put(i, k.id());
            inv.setItem(i++, named(k.icon(), "&f&l" + k.name(), "&8Duel kit", mine ? "&aYour layout is saved" : "&7Default layout", "&eClick to edit"));
        }
        i = dRows * 9;
        for (KitPvp.Kit k : KitPvp.KITS.values()) {
            if (i >= rows * 9 - 9 || hcf.kitpvp == null) break;
            String id = "ffa:" + k.id();
            boolean mine = has(p.getUniqueId(), id);
            h.slots.put(i, id);
            inv.setItem(i++, named(k.icon(), k.name(), "&8FFA kit", mine ? "&aYour layout is saved" : "&7Default layout", "&eClick to edit"));
        }
        inv.setItem(rows * 9 - 5, named(Material.BARRIER, "&cClose"));
        p.openInventory(inv);
    }

    private void openEditor(Player p, String kit) {
        Holder h = new Holder();
        h.kit = kit;
        Inventory inv = Bukkit.createInventory(h, 54, EvadeHCF.c("&8Edit: " + kitName(kit)));
        h.inv = inv;
        // equip a throwaway copy of the player's inventory to read the kit (their real inventory is put back at once)
        PlayerInventory pi = p.getInventory();
        ItemStack[] keep = pi.getContents().clone();
        ItemStack[] keepArmour = pi.getArmorContents().clone();
        ItemStack keepOff = pi.getItemInOffHand().clone();
        var keepFx = new ArrayList<>(p.getActivePotionEffects());
        try {
            pi.clear();
            if (kit.startsWith("ffa:") && hcf.kitpvp != null) hcf.kitpvp.equipForEditor(p, kit.substring(4)); // its own apply() runs inside
            else duels.equipFor(p, kit);
            apply(p, kit);
            for (int g = 0; g < 36; g++) {
                ItemStack it = pi.getItem(guiToInv(g));
                inv.setItem(g, it == null ? null : it.clone());
            }
        } finally {
            pi.setContents(keep);
            pi.setArmorContents(keepArmour);
            pi.setItemInOffHand(keepOff);
            for (var fx : p.getActivePotionEffects()) p.removePotionEffect(fx.getType());
            p.addPotionEffects(keepFx);
        }
        ItemStack bar = named(Material.GRAY_STAINED_GLASS_PANE, "&7↑ main inventory • hotbar row above ↑");
        for (int g = 36; g < 45; g++) inv.setItem(g, bar);
        for (int g = 45; g < 54; g++) inv.setItem(g, named(Material.BLACK_STAINED_GLASS_PANE, " "));
        inv.setItem(45, named(Material.ARROW, "&7Back"));
        inv.setItem(48, named(Material.ORANGE_DYE, "&6Reset to default", "&7Forget your layout for this kit."));
        inv.setItem(49, named(Material.LIME_DYE, "&a&lSave", "&7Use this order in every match", "&7with this kit."));
        inv.setItem(50, named(Material.RED_DYE, "&cCancel"));
        p.openInventory(inv);
    }

    /** A duel kit's name, or an FFA kit's ("ffa:tank"). */
    static String kitName(String kit) {
        if (kit.startsWith("ffa:")) {
            KitPvp.Kit k = KitPvp.KITS.get(kit.substring(4));
            return k == null ? kit : k.name() + " &8(FFA)";
        }
        KpDuels.DKit k = KpDuels.KITS.get(kit);
        return k == null ? kit : k.name();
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

    // ---------------------------------------------------------------- clicks

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h) || !(e.getWhoClicked() instanceof Player p)) return;
        int raw = e.getRawSlot();
        if (h.picker) {
            e.setCancelled(true);
            if (e.getClickedInventory() != e.getView().getTopInventory()) return;
            ItemStack it = e.getCurrentItem();
            if (it == null || it.getType() == Material.BARRIER) {
                p.closeInventory();
                return;
            }
            String kit = h.slots.get(raw);
            if (kit != null) openEditor(p, kit);
            return;
        }
        // editor: only plain pick-up / place / swap inside the 36 kit slots
        if (raw < 0 || raw >= 36) {
            e.setCancelled(true);
            if (raw == 45) Bukkit.getScheduler().runTask(hcf, () -> openPicker(p));
            else if (raw == 48) {
                y.set(p.getUniqueId() + "." + h.kit, null);
                save();
                EvadeHCF.msg(p, "Layout reset to the default.");
                Bukkit.getScheduler().runTask(hcf, () -> openEditor(p, h.kit));
            } else if (raw == 49) {
                List<String> l = new ArrayList<>();
                ItemStack[] byInv = new ItemStack[36];
                for (int g = 0; g < 36; g++) byInv[guiToInv(g)] = h.inv.getItem(g);
                if (e.getView().getCursor() != null && !e.getView().getCursor().getType().isAir()) {
                    EvadeHCF.bad(p, "Put down the item you're holding first.");
                    return;
                }
                for (int i = 0; i < 36; i++) l.add(sig(byInv[i]));
                y.set(p.getUniqueId() + "." + h.kit, l);
                save();
                p.setItemOnCursor(null);
                p.closeInventory();
                EvadeHCF.msg(p, "Saved your &f" + kitName(h.kit) + "&7 layout.");
                p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
            } else if (raw == 50) p.closeInventory();
            return;
        }
        switch (e.getAction()) {
            case PICKUP_ALL, PICKUP_HALF, PICKUP_ONE, PICKUP_SOME, PLACE_ALL, PLACE_ONE, PLACE_SOME, SWAP_WITH_CURSOR, NOTHING -> {
            }
            default -> e.setCancelled(true); // no shift-clicks, number keys, drops or collecting into your own inventory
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
        if (e.getView().getTopInventory().getHolder() instanceof Holder h && !h.picker && e.getPlayer() instanceof Player p)
            p.setItemOnCursor(null); // the display copy you were holding just disappears
    }
}

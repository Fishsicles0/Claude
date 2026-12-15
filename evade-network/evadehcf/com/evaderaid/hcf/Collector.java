package com.evaderaid.hcf;

import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/**
 * H98: the Collector at HCF spawn wants one grind item a day (the same for everyone, picked from the date).
 * Hand it over once a day for a Rare key. Nothing is sold for money; it only rewards farming.
 */
final class Collector implements Listener {
    record Want(Material item, int amount, String name) {}

    static final List<Want> POOL = List.of(
            new Want(Material.BLAZE_ROD, 16, "Blaze Rods"),
            new Want(Material.NETHER_WART, 64, "Nether Wart"),
            new Want(Material.SUGAR_CANE, 64, "Sugar Cane"),
            new Want(Material.GLOWSTONE_DUST, 64, "Glowstone Dust"),
            new Want(Material.MAGMA_CREAM, 16, "Magma Cream"),
            new Want(Material.GHAST_TEAR, 4, "Ghast Tears"),
            new Want(Material.ENDER_PEARL, 16, "Ender Pearls"),
            new Want(Material.SPIDER_EYE, 32, "Spider Eyes"),
            new Want(Material.GLISTERING_MELON_SLICE, 16, "Glistering Melon"),
            new Want(Material.GOLD_INGOT, 64, "Gold Ingots"),
            new Want(Material.DIAMOND, 16, "Diamonds"),
            new Want(Material.EMERALD, 16, "Emeralds"),
            new Want(Material.LEATHER, 32, "Leather"),
            new Want(Material.FEATHER, 32, "Feathers"),
            new Want(Material.REDSTONE, 64, "Redstone"));

    private final EvadeHCF hcf;
    private final File file;
    private final YamlConfiguration y;
    private int logged;

    private static final class Holder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    Collector(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "collector.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    private LocalDate today() {
        return LocalDate.now(hcf.extras == null ? ZoneId.of("America/New_York") : hcf.extras.zone);
    }

    /** Today's want: stable all day, different each day. */
    Want want() {
        LocalDate d = today();
        return POOL.get(new Random(d.toEpochDay() * 31 + 7).nextInt(POOL.size()));
    }

    private boolean tradedToday(UUID u) {
        return today().toString().equals(y.getString("u." + u));
    }

    /** Same connection key as event rewards (Extras), made safe for a YAML path. */
    static String ipKey(Player p) {
        var a = p.getAddress() == null ? null : p.getAddress().getAddress();
        // Bedrock players behind a local Geyser proxy all show 127.0.0.1: key them by account instead.
        String ip = a == null || a.isLoopbackAddress() || a.isAnyLocalAddress() ? p.getUniqueId().toString() : a.getHostAddress();
        return ip.replace('.', '_').replace(':', '_');
    }

    private boolean ipTradedToday(Player p) {
        return today().toString().equals(y.getString("ip." + ipKey(p)));
    }

    private void saveStamps() {
        String day = today().toString();
        for (String root : List.of("u", "ip")) {
            var sec = y.getConfigurationSection(root);
            if (sec == null) continue;
            for (String k : sec.getKeys(false)) if (!day.equals(sec.getString(k))) sec.set(k, null); // only today matters
        }
        try {
            y.save(file);
        } catch (Exception ex) {
            hcf.getLogger().warning("collector.yml: " + ex);
        }
    }

    private static int count(Player p, Material m) {
        int n = 0;
        for (ItemStack it : p.getInventory().getStorageContents())
            if (it != null && it.getType() == m && !it.hasItemMeta()) n += it.getAmount();
        return n;
    }

    void open(Player p) {
        Want w = want();
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 27, EvadeHCF.c("&8The Collector"));
        h.inv = inv;
        ItemStack pane = named(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        int have = count(p, w.item());
        boolean done = tradedToday(p.getUniqueId()) || ipTradedToday(p);
        ItemStack show = named(w.item(), "&6&lToday: &f" + w.amount() + "x " + w.name(),
                "&7The Collector wants this today.", "&7You have &f" + have + "&7/" + w.amount() + ".", " ", "&7Reward: &b&lRare key", "&8One trade per connection per day.", "&8A new item every day at midnight ET.");
        show.setAmount(Math.min(64, w.amount()));
        inv.setItem(11, show);
        inv.setItem(15, done ? named(Material.GRAY_DYE, "&7Already traded today", "&7Come back tomorrow for a new item.")
                : have >= w.amount() ? named(Material.LIME_DYE, "&a&lHand it over", "&7Gives " + w.amount() + "x " + w.name(), "&7for a &bRare key&7.", "&eClick")
                : named(Material.RED_DYE, "&cNot enough yet", "&7You need &f" + (w.amount() - have) + "&7 more."));
        p.openInventory(inv);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder) || !(e.getWhoClicked() instanceof Player p)) return;
        e.setCancelled(true);
        if (e.getRawSlot() != 15) return;
        Want w = want();
        if (tradedToday(p.getUniqueId())) return;
        if (ipTradedToday(p)) {
            EvadeHCF.bad(p, "Someone on your connection already traded today.");
            return;
        }
        if (hcf.spawnExtras == null) {
            EvadeHCF.bad(p, "The Collector is closed right now. Try again later.");
            return;
        }
        if (count(p, w.item()) < w.amount()) {
            EvadeHCF.bad(p, "You need " + w.amount() + "x " + w.name() + ".");
            return;
        }
        int left = w.amount();
        ItemStack[] st = p.getInventory().getStorageContents();
        for (int i = 0; i < st.length && left > 0; i++) {
            ItemStack it = st[i];
            if (it == null || it.getType() != w.item() || it.hasItemMeta()) continue;
            int take = Math.min(left, it.getAmount());
            it.setAmount(it.getAmount() - take);
            left -= take;
        }
        p.getInventory().setStorageContents(st);
        y.set("u." + p.getUniqueId(), today().toString());
        y.set("ip." + ipKey(p), today().toString());
        saveStamps();
        if (logged++ < 10) hcf.getLogger().info("Collector trade: " + p.getName() + (p.getUniqueId().getMostSignificantBits() == 0 ? " (Bedrock)" : "") + " key " + ipKey(p));
        hcf.spawnExtras.giveKey(p, 1, 1, "the Collector");
        EvadeHCF.msg(p, "&6The Collector &7took your &f" + w.amount() + "x " + w.name() + "&7. Here's a &b&lRare key&7. See you tomorrow.");
        p.playSound(p.getLocation(), org.bukkit.Sound.ENTITY_VILLAGER_YES, 0.7f, 1f);
        p.closeInventory();
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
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
}

package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.util.*;

/**
 * C10: the Hall of Seasons. Each finished HCF map is written down for good: the winning faction, its members, the top
 * killer and the KOTH champion. Everyone named gets a permanent cosmetic chat tag such as [S1 Champion] (no stats, no items).
 * /hall opens it for anyone (also from the Hub menu); staff record a season with /hall record.
 */
final class HallOfSeasons implements Listener {
    private final EvadeHCF hcf;
    private final File file;
    private YamlConfiguration y;

    private static final class Holder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    HallOfSeasons(EvadeHCF hcf) {
        this.hcf = hcf;
        file = new File(hcf.getDataFolder(), "hall.yml");
        y = YamlConfiguration.loadConfiguration(file);
        rebuildTags();
    }

    /** Chat tags, rebuilt whenever the hall changes, so the chat thread never reads YAML. */
    private volatile Map<UUID, String> tags = Map.of();

    private void rebuildTags() {
        Map<UUID, String> m = new HashMap<>();
        for (String s : seasons()) { // oldest first, so the newest season wins
            String base = "seasons." + s + ".", S = s.toUpperCase(Locale.ROOT);
            put(m, y.getString(base + "koth-king"), "&9&l[" + S + " KOTH King]");
            put(m, y.getString(base + "top-killer"), "&c&l[" + S + " Top Killer]");
            for (String id : y.getStringList(base + "champions")) put(m, id, "&6&l[" + S + " Champion]");
        }
        tags = Map.copyOf(m);
    }

    private static void put(Map<UUID, String> m, String id, String tag) {
        if (id == null) return;
        try {
            m.put(UUID.fromString(id), tag);
        } catch (IllegalArgumentException ignored) {
        }
    }

    private void save() {
        rebuildTags();
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("hall.yml: " + e);
        }
    }

    /** 1.61.0: season label -> champion UUIDs (oldest season first), for the Discord champion roles. */
    Map<String, List<String>> championsBySeason() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (String s : seasons()) out.put(s.toUpperCase(Locale.ROOT), y.getStringList("seasons." + s + ".champions"));
        return out;
    }

    private List<String> seasons() {
        ConfigurationSection s = y.getConfigurationSection("seasons");
        if (s == null) return List.of();
        List<String> out = new ArrayList<>(s.getKeys(false));
        out.sort(Comparator.comparingInt(x -> {
            try {
                return Integer.parseInt(x.replaceAll("\\D", ""));
            } catch (NumberFormatException e) {
                return 0;
            }
        }));
        return out;
    }

    /** The best tag a player earned, newest season first, e.g. "&6&l[S2 Champion]"; empty if none. */
    String tag(UUID u) {
        return tags.getOrDefault(u, "");
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        String t = tag(e.getPlayer().getUniqueId());
        if (t.isEmpty()) return;
        var tc = EvadeHCF.c(t + " ");
        var old = e.renderer();
        e.renderer((src, name, msg, viewer) -> tc.append(old.render(src, name, msg, viewer)));
    }

    // ---------------------------------------------------------------- command

    void command(CommandSender s, String[] a) {
        if (a.length >= 1 && a[0].equalsIgnoreCase("remove")) {
            if (!EvadeHCF.staff(s)) {
                EvadeHCF.bad(s, "Staff only.");
                return;
            }
            if (a.length < 2) {
                EvadeHCF.bad(s, "Use &f/hall remove <s1> [team|killer|koth]&c (no type removes the whole season)");
                return;
            }
            String base = "seasons." + a[1].toLowerCase(Locale.ROOT);
            if (!y.contains(base)) {
                EvadeHCF.bad(s, "No season " + a[1] + " in the hall.");
                return;
            }
            if (a.length < 3) y.set(base, null);
            else switch (a[2].toLowerCase(Locale.ROOT)) {
                case "team", "faction" -> {
                    y.set(base + ".faction", null);
                    y.set(base + ".champions", null);
                }
                case "killer" -> y.set(base + ".top-killer", null);
                case "koth" -> y.set(base + ".koth-king", null);
                default -> {
                    EvadeHCF.bad(s, "Pick team, killer or koth.");
                    return;
                }
            }
            save();
            EvadeHCF.msg(s, "Removed &f" + a[1].toUpperCase(Locale.ROOT) + (a.length < 3 ? "" : " " + a[2]) + "&7 from the hall.");
            return;
        }
        if (a.length >= 1 && a[0].equalsIgnoreCase("record")) {
            if (!EvadeHCF.staff(s)) {
                EvadeHCF.bad(s, "Staff only.");
                return;
            }
            // /hall record <season> team <name> | killer <player> | koth <player>
            if (a.length < 4) {
                EvadeHCF.bad(s, "Use &f/hall record <s1> team <faction> &c| &fkiller <player> &c| &fkoth <player>");
                return;
            }
            String season = a[1].toLowerCase(Locale.ROOT), what = a[2].toLowerCase(Locale.ROOT), who = a[3];
            String base = "seasons." + season + ".";
            String ended = y.getString(base + "ended", java.time.LocalDate.now().toString());
            switch (what) {
                case "team", "faction" -> {
                    Team t = hcf.byName(who);
                    if (t == null) {
                        EvadeHCF.bad(s, "No faction called " + who + ".");
                        return;
                    }
                    y.set(base + "faction", t.name);
                    List<String> ids = new ArrayList<>();
                    for (UUID u : t.members.keySet()) ids.add(u.toString());
                    y.set(base + "champions", ids);
                }
                case "killer", "koth" -> {
                    OfflinePlayer o = Bukkit.getOfflinePlayerIfCached(who);
                    if (o == null || (!o.isOnline() && !o.hasPlayedBefore())) {
                        EvadeHCF.bad(s, who + " has never played here.");
                        return;
                    }
                    y.set(base + (what.equals("killer") ? "top-killer" : "koth-king"), o.getUniqueId().toString());
                }
                default -> {
                    EvadeHCF.bad(s, "Pick team, killer or koth.");
                    return;
                }
            }
            y.set(base + "ended", ended);
            save();
            EvadeHCF.msg(s, "Recorded &f" + season.toUpperCase(Locale.ROOT) + " " + what + "&7: &f" + who + "&7.");
            return;
        }
        if (s instanceof Player p) open(p);
        else if (seasons().isEmpty()) EvadeHCF.msg(s, "The Hall of Seasons is empty: no map has ended yet.");
        else for (String se : seasons()) EvadeHCF.msg(s, se + ": " + y.getString("seasons." + se + ".faction", "?"));
    }

    void open(Player p) {
        Holder h = new Holder();
        List<String> ss = seasons();
        Inventory inv = Bukkit.createInventory(h, 27, EvadeHCF.c("&8Hall of Seasons"));
        h.inv = inv;
        ItemStack pane = item(Material.BLACK_STAINED_GLASS_PANE, " ", List.of());
        for (int i = 0; i < 27; i++) inv.setItem(i, pane);
        inv.setItem(4, item(Material.NETHER_STAR, "&c&lHall of Seasons", List.of("&7Every finished HCF map, for good.", "&7Winners keep a cosmetic chat tag forever.")));
        if (ss.isEmpty()) inv.setItem(13, item(Material.CLOCK, "&7No seasons yet", List.of("&7The first map hasn't ended.", "&7Will your team be the first name here?")));
        int slot = 10;
        // the newest 7 seasons, oldest of them first
        for (String s : ss.subList(Math.max(0, ss.size() - 7), ss.size())) {
            String base = "seasons." + s + ".";
            List<String> lore = new ArrayList<>();
            lore.add("&7Ended &f" + y.getString(base + "ended", "?"));
            lore.add("&6Champions: &f" + y.getString(base + "faction", "-"));
            for (String id : y.getStringList(base + "champions")) lore.add(" &8- &f" + name(id));
            lore.add("&cTop killer: &f" + name(y.getString(base + "top-killer")));
            lore.add("&9KOTH King: &f" + name(y.getString(base + "koth-king")));
            inv.setItem(slot++, item(Material.GOLDEN_HELMET, "&6&l" + s.toUpperCase(Locale.ROOT), lore));
        }
        p.openInventory(inv);
    }

    private static String name(String id) {
        if (id == null) return "-";
        try {
            OfflinePlayer o = Bukkit.getOfflinePlayer(UUID.fromString(id));
            return o.getName() == null ? "?" : o.getName();
        } catch (IllegalArgumentException e) {
            return "?";
        }
    }

    private static ItemStack item(Material m, String n, List<String> lore) {
        ItemStack it = new ItemStack(m);
        var meta = it.getItemMeta();
        meta.displayName(EvadeHCF.c(n).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c(s).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }
}

package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.*;

/**
 * X50 /settings: one menu for every personal toggle, saved per player. X6 streamer mode lives here too.
 * Death messages are filtered per viewer (all / your team and fights you're in / off).
 */
final class PlayerSettings implements Listener {
    enum Deaths {ALL, TEAM, OFF}

    private final StaffPlus sp;
    private final File file;
    private final YamlConfiguration y;

    PlayerSettings(StaffPlus sp) {
        this.sp = sp;
        file = new File(sp.hcf.getDataFolder(), "settings.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    // ---------------------------------------------------------------- values

    private String k(UUID u, String key) {
        return "players." + u + "." + key;
    }

    boolean sidebar(UUID u) {
        return y.getBoolean(k(u, "sidebar"), true);
    }

    boolean streamer(UUID u) {
        return y.getBoolean(k(u, "streamer"), false);
    }

    boolean sidebarCoords(UUID u) {
        return y.getBoolean(k(u, "coords"), true) && !streamer(u);
    }

    /** 1.61.0 (guide item 14): each part of the HCF sidebar can be hidden on its own. */
    static final String[][] SECTIONS = {
            {"timers", "CLOCK", "Timers", "Combat, pearl, apple and PvP timer"},
            {"class", "GOLDEN_CHESTPLATE", "Class and boosts", "Bard energy, team buffs, outposts"},
            {"events", "BEACON", "Events", "KOTH, Conquest, Citadel and the rest"},
            {"team", "WHITE_BANNER", "Team", "Team, DTR and focus"},
            {"map", "FILLED_MAP", "Map countdown", "Time left until EOTW"},
            {"zone", "GRASS_BLOCK", "Location", "Which zone you're in"}};

    boolean section(UUID u, String id) {
        return y.getBoolean(k(u, "sb." + id), true);
    }

    Deaths deaths(UUID u) {
        try {
            return Deaths.valueOf(y.getString(k(u, "deaths"), "ALL"));
        } catch (IllegalArgumentException e) {
            return Deaths.ALL;
        }
    }

    private void set(UUID u, String key, Object v) {
        y.set(k(u, key), v);
        SafeStore.mark(y, file);
    }

    void save(boolean now) {
        SafeStore.mark(y, file);
        if (now) SafeStore.flush(sp.hcf, true);
    }

    // ---------------------------------------------------------------- menu

    private static final class Holder implements InventoryHolder {
        Inventory inv;

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static ItemStack item(Material m, String name, String... lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta im = i.getItemMeta();
        im.displayName(EvadeHCF.c("&r" + name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c("&r" + s).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        im.lore(l);
        im.addItemFlags(ItemFlag.values());
        i.setItemMeta(im);
        return i;
    }

    private static String onOff(boolean b) {
        return b ? "&a&lON" : "&c&lOFF";
    }

    void open(Player p) {
        Holder h = new Holder();
        Inventory inv = Bukkit.createInventory(h, 36, EvadeHCF.c("&8More settings"));
        h.inv = inv;
        fill(p, inv);
        p.openInventory(inv);
    }

    private void fill(Player p, Inventory inv) {
        UUID u = p.getUniqueId();
        ItemStack pane = item(Material.BLACK_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < inv.getSize(); i++) inv.setItem(i, pane);
        inv.setItem(10, item(sidebar(u) ? Material.LIME_DYE : Material.GRAY_DYE, "&fSidebar scoreboard " + onOff(sidebar(u)),
                "&7The board on the right: timers, team,", "&7DTR, events, KitPvP stats.", "", "&eClick to turn " + (sidebar(u) ? "off" : "on")));
        inv.setItem(11, item(sidebarCoords(u) ? Material.COMPASS : Material.GRAY_DYE, "&fCoordinates on the sidebar " + onOff(sidebarCoords(u)),
                streamer(u) ? "&7Hidden while streamer mode is on." : "&7Shows where you are.", "", "&eClick to turn " + (sidebarCoords(u) ? "off" : "on")));
        Deaths d = deaths(u);
        inv.setItem(12, item(Material.SKELETON_SKULL, "&fDeath messages: &e" + switch (d) {
                    case ALL -> "everyone";
                    case TEAM -> "my team only";
                    case OFF -> "off";
                }, "&7Everyone: every death in chat.", "&7My team only: your team's deaths and kills,", "&7and fights you were in.", "&7Off: only your own.", "", "&eClick to change"));
        inv.setItem(13, item(streamer(u) ? Material.ENDER_EYE : Material.ENDER_PEARL, "&fStreamer mode " + onOff(streamer(u)),
                "&7Hides your coordinates on the sidebar and", "&7waits 30 seconds before telling chat", "&7that you died, so viewers can't snipe you.", "", "&eClick to turn " + (streamer(u) ? "off" : "on")));
        Boolean fr = friendRequests(u);
        inv.setItem(14, item(fr == null || fr ? Material.PLAYER_HEAD : Material.SKELETON_SKULL, "&fFriend requests " + (fr == null ? "" : onOff(fr)), "&7Let players send you /friend requests.", "", "&eClick to switch"));
        inv.setItem(15, item(Material.DIAMOND_SWORD, "&fKitPvP and Practice settings", "&7Kill messages, streak news, trails,", "&7titles, duel requests.", "", "&eClick to open"));
        if (EvadeHCF.staff(p) && StaffPlus.anticheat())
            inv.setItem(16, item(Material.SHIELD, "&cAnti-cheat alerts", "&7Staff only: turn anti-cheat alerts", "&7on or off for you.", "", "&eClick to switch"));
        for (int i = 0; i < SECTIONS.length; i++) {
            String[] sec = SECTIONS[i];
            boolean on = section(u, sec[0]);
            inv.setItem(19 + i, item(on ? Material.valueOf(sec[1]) : Material.GRAY_DYE, "&fSidebar: " + sec[2] + " " + onOff(on),
                    "&7" + sec[3] + ".", sidebar(u) ? "" : "&8The sidebar itself is off.", "&eClick to " + (on ? "hide" : "show")));
        }
        inv.setItem(31, item(Material.BARRIER, "&cClose"));
    }

    /** Friends keeps its own list; read it so the menu shows the real state. */
    private Boolean friendRequests(UUID u) {
        if (sp.hcf.friends == null) return null;
        try {
            var f = Friends.class.getDeclaredField("closed");
            f.setAccessible(true);
            return !((Set<?>) f.get(sp.hcf.friends)).contains(u);
        } catch (Throwable t) {
            return null;
        }
    }

    private boolean duelRequests(UUID u) {
        if (sp.hcf.kitpvp == null) return true;
        return sp.hcf.kitpvp.statsFile().getBoolean("players." + u + ".duels.requests", true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        UUID u = p.getUniqueId();
        switch (e.getSlot()) {
            case 10 -> {
                set(u, "sidebar", !sidebar(u));
                if (sp.sidebar != null) sp.sidebar.refresh(p);
            }
            case 11 -> set(u, "coords", !y.getBoolean(k(u, "coords"), true));
            case 12 -> set(u, "deaths", Deaths.values()[(deaths(u).ordinal() + 1) % 3].name());
            case 13 -> set(u, "streamer", !streamer(u));
            case 14 -> p.performCommand("friend toggle");
            case 15 -> {
                if (sp.hcf.kitpvp != null && sp.hcf.kitpvp.extras != null && sp.hcf.kitpvp.extras.plus != null) sp.hcf.kitpvp.extras.plus.openSettings(p);
                else p.performCommand("duel toggle");
                return;
            }
            case 16 -> {
                if (EvadeHCF.staff(p)) p.performCommand("guard alerts");
            }
            case 31 -> {
                p.closeInventory();
                return;
            }
            case 19, 20, 21, 22, 23, 24 -> {
                String id = SECTIONS[e.getSlot() - 19][0];
                set(u, "sb." + id, !section(u, id));
                if (sp.sidebar != null) sp.sidebar.refresh(p);
            }
            default -> {
                return;
            }
        }
        p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.5f, 1.2f);
        fill(p, e.getView().getTopInventory());
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- death messages per viewer

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent e) {
        Component m = e.deathMessage();
        if (m == null) return; // KitPvP and duels already handle their own
        Player v = e.getEntity();
        // only take the message over when someone needs it filtered, so DiscordSRV still posts normal deaths
        boolean need = streamer(v.getUniqueId());
        for (Player o : Bukkit.getOnlinePlayers()) need |= deaths(o.getUniqueId()) != Deaths.ALL;
        if (!need) return;
        e.deathMessage(null);
        Player killer = v.getKiller();
        Team vt = sp.hcf.team(v), kt = killer == null ? null : sp.hcf.team(killer);
        Bukkit.getConsoleSender().sendMessage(m);
        List<Player> now = new ArrayList<>(), later = new ArrayList<>();
        boolean delay = streamer(v.getUniqueId());
        for (Player o : Bukkit.getOnlinePlayers()) {
            boolean mine = o == v || o == killer;
            if (!mine) {
                Deaths d = deaths(o.getUniqueId());
                if (d == Deaths.OFF) continue;
                if (d == Deaths.TEAM) {
                    Team ot = sp.hcf.team(o);
                    if (ot == null || ot != vt && ot != kt) continue;
                }
            }
            (delay && !mine ? later : now).add(o);
        }
        for (Player o : now) o.sendMessage(m);
        if (!later.isEmpty()) Bukkit.getScheduler().runTaskLater(sp.hcf, () -> {
            for (Player o : later) if (o.isOnline()) o.sendMessage(m);
        }, 600L);
    }
}

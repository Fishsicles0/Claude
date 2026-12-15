package com.evaderaid.hcf;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * /punish <player>: the punishment ladder as a menu (the guide's "punishment ladder" + "punish GUI"). Each reason
 * steps up with repeat offences in the last 90 days, so every staff member gives the same punishment for the same
 * thing. It runs the LibertyBans command as the staff member (so LibertyBans records who did it) and keeps its own
 * history for the ladder. Click once to see it, click again within 5 s to do it.
 */
final class Punish implements Listener {
    record Reason(String id, Material icon, String name, String describe, List<String> steps) {}

    private final StaffPlus sp;
    private final File file;
    private final YamlConfiguration y;
    private final Map<UUID, String> armed = new HashMap<>(); // staff -> reason id clicked once
    private final Map<UUID, Long> armedAt = new HashMap<>();

    Punish(StaffPlus sp) {
        this.sp = sp;
        file = new File(sp.hcf.getDataFolder(), "punish-history.yml");
        y = YamlConfiguration.loadConfiguration(file);
    }

    /** The ladder. Each step is a LibertyBans command without the leading slash: {player} and {reason} are filled in. */
    List<Reason> reasons() {
        ConfigurationSection c = sp.cfg("punish").getConfigurationSection("ladder");
        List<Reason> out = new ArrayList<>();
        if (c != null) for (String id : c.getKeys(false)) {
            Material m = Material.matchMaterial(c.getString(id + ".icon", "PAPER"));
            out.add(new Reason(id, m == null ? Material.PAPER : m, c.getString(id + ".name", id), c.getString(id + ".describe", ""), c.getStringList(id + ".steps")));
        }
        if (!out.isEmpty()) return out;
        // defaults; copy them under staff-plus.punish.ladder in config.yml to change them
        out.add(new Reason("cheating", Material.DIAMOND_SWORD, "Cheating", "Hacked client, macros, x-ray",
                List.of("ban {player} 30d {reason}", "ban {player} {reason}")));
        out.add(new Reason("combat-log", Material.CLOCK, "Combat logging (abuse)", "Logging out to dodge fights on purpose, again and again",
                List.of("warn {player} {reason}", "ban {player} 1d {reason}", "ban {player} 3d {reason}")));
        out.add(new Reason("toxicity", Material.WITHER_ROSE, "Toxic chat", "Harassment, slurs, telling people to harm themselves",
                List.of("mute {player} 1h {reason}", "mute {player} 1d {reason}", "mute {player} 7d {reason}", "ban {player} 7d {reason}")));
        out.add(new Reason("spam", Material.PAPER, "Spam or advertising", "Flooding chat, other servers' IPs",
                List.of("mute {player} 30m {reason}", "mute {player} 6h {reason}", "ban {player} 3d {reason}")));
        out.add(new Reason("exploit", Material.TNT, "Bug abuse", "Using a bug for gain instead of reporting it (/bugreport)",
                List.of("warn {player} {reason}", "ban {player} 3d {reason}", "ban {player} 14d {reason}", "ban {player} {reason}")));
        out.add(new Reason("alts", Material.ARMOR_STAND, "Ban evasion / alt abuse", "Playing on another account while banned, alt farming",
                List.of("ban {player} {reason}")));
        out.add(new Reason("name", Material.NAME_TAG, "Bad name, skin or build", "Offensive name, skin, sign or build",
                List.of("kick {player} {reason}", "ban {player} 1d {reason}", "ban {player} 7d {reason}")));
        out.add(new Reason("staff", Material.IRON_BARS, "Ignoring staff / logging while frozen", "Logging out during a freeze or screenshare",
                List.of("ban {player} 14d {reason}", "ban {player} {reason}")));
        return out;
    }

    private int count(UUID u, String reason) {
        long since = System.currentTimeMillis() - 90L * 24 * 3600_000L;
        int n = 0;
        for (Map<?, ?> m : y.getMapList("players." + u)) {
            Object at = m.get("at");
            if (reason.equals(m.get("reason")) && at instanceof Number num && num.longValue() > since && !Boolean.TRUE.equals(m.get("undone"))) n++;
        }
        return n;
    }

    private static String nice(String cmd) {
        String[] p = cmd.split(" ");
        String what = p[0];
        boolean timed = p.length > 2 && p[2].matches("\\d+[smhdwy]");
        return switch (what) {
            case "ban" -> timed ? "Ban for " + p[2] : "Permanent ban";
            case "mute" -> timed ? "Mute for " + p[2] : "Permanent mute";
            case "warn" -> "Warning";
            case "kick" -> "Kick";
            default -> cmd;
        };
    }

    // ---------------------------------------------------------------- command

    void command(CommandSender s, String[] a) {
        if (a.length == 0) {
            EvadeHCF.bad(s, "Use &f/punish <player> &cor &f/punish history <player>");
            return;
        }
        if (a[0].equalsIgnoreCase("history")) {
            if (a.length < 2) {
                EvadeHCF.bad(s, "Use &f/punish history <player>");
                return;
            }
            history(s, a[1]);
            return;
        }
        if (a[0].equalsIgnoreCase("undo") && a.length > 1) {
            undoLast(s, a[1]);
            return;
        }
        if (!(s instanceof Player p)) {
            EvadeHCF.bad(s, "Open it in game.");
            return;
        }
        OfflinePlayer t = Bukkit.getPlayerExact(a[0]);
        if (t == null) t = Bukkit.getOfflinePlayerIfCached(a[0]);
        if (t == null || t.getName() == null) {
            EvadeHCF.bad(s, a[0] + " has never joined.");
            return;
        }
        if (t.getUniqueId().equals(p.getUniqueId())) {
            EvadeHCF.bad(s, "You can't punish yourself.");
            return;
        }
        open(p, t, a.length > 1 ? String.join(" ", Arrays.copyOfRange(a, 1, a.length)) : null);
    }

    private static final class Holder implements InventoryHolder {
        final UUID target;
        final String name, note;
        Inventory inv;

        Holder(UUID t, String n, String note) {
            target = t;
            name = n;
            this.note = note;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack i = new ItemStack(m);
        ItemMeta im = i.getItemMeta();
        im.displayName(EvadeHCF.c("&r" + name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c("&r" + s).decoration(TextDecoration.ITALIC, false));
        im.lore(l);
        im.addItemFlags(ItemFlag.values());
        i.setItemMeta(im);
        return i;
    }

    private void open(Player staff, OfflinePlayer t, String note) {
        Holder h = new Holder(t.getUniqueId(), t.getName(), note);
        Inventory inv = Bukkit.createInventory(h, 36, EvadeHCF.c("&4Punish " + t.getName()));
        h.inv = inv;
        draw(staff, h);
        staff.openInventory(inv);
    }

    private void draw(Player staff, Holder h) {
        Inventory inv = h.inv;
        inv.clear();
        List<Reason> rs = reasons();
        int slot = 10;
        for (Reason r : rs) {
            if (slot == 17) slot = 19;
            if (slot > 25) break;
            int done = count(h.target, r.id());
            int step = Math.min(done, r.steps().size() - 1);
            List<String> lore = new ArrayList<>();
            lore.add("&7" + r.describe());
            lore.add("");
            for (int i = 0; i < r.steps().size(); i++)
                lore.add((i == step ? "&c▶ " : i < done ? "&8✓ " : "&8  ") + (i == step ? "&f" : "&7") + (i + 1) + ". " + nice(r.steps().get(i)));
            lore.add("");
            lore.add("&7Earlier (90 days): &f" + done);
            boolean arm = r.id().equals(armed.get(staff.getUniqueId())) && System.currentTimeMillis() - armedAt.getOrDefault(staff.getUniqueId(), 0L) < 5000;
            lore.add(arm ? "&c&lClick again to " + nice(r.steps().get(step)).toLowerCase(Locale.ROOT) + " " + h.name : "&eClick to choose");
            inv.setItem(slot++, item(arm ? Material.REDSTONE_BLOCK : r.icon(), "&c&l" + r.name(), lore));
        }
        inv.setItem(31, item(Material.BOOK, "&f&lHistory", List.of("&7Everything given through this menu")));
        if (h.note != null) inv.setItem(4, item(Material.WRITABLE_BOOK, "&eNote", List.of("&f" + h.note)));
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getView().getTopInventory().getHolder() instanceof Holder h)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p) || e.getClickedInventory() != e.getView().getTopInventory()) return;
        if (e.getSlot() == 31) {
            p.closeInventory();
            history(p, h.name);
            return;
        }
        ItemStack it = e.getCurrentItem();
        if (it == null || it.getType().isAir()) return;
        List<Reason> rs = reasons();
        int idx = e.getSlot() < 17 ? e.getSlot() - 10 : e.getSlot() - 12;
        if (idx < 0 || idx >= rs.size()) return;
        Reason r = rs.get(idx);
        long now = System.currentTimeMillis();
        if (r.id().equals(armed.get(p.getUniqueId())) && now - armedAt.getOrDefault(p.getUniqueId(), 0L) < 5000) {
            armed.remove(p.getUniqueId());
            p.closeInventory();
            give(p, h, r);
        } else {
            armed.put(p.getUniqueId(), r.id());
            armedAt.put(p.getUniqueId(), now);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.5f, 0.8f);
            draw(p, h);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Holder) e.setCancelled(true);
    }

    private void give(Player staff, Holder h, Reason r) {
        int done = count(h.target, r.id());
        String step = r.steps().get(Math.min(done, r.steps().size() - 1));
        String reason = r.name() + (h.note != null ? " - " + h.note : "") + (done > 0 ? " (offence " + (done + 1) + ")" : "");
        String cmd = step.replace("{player}", h.name).replace("{reason}", reason);
        boolean lb = Bukkit.getPluginManager().isPluginEnabled("LibertyBans");
        if (lb) staff.performCommand(cmd); // LibertyBans records the staff member as the operator
        else Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd);
        List<Map<?, ?>> list = new ArrayList<>(y.getMapList("players." + h.target));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("at", System.currentTimeMillis());
        m.put("by", staff.getName());
        m.put("reason", r.id());
        m.put("command", cmd);
        list.add(m);
        y.set("players." + h.target, list);
        y.set("names." + h.target, h.name);
        save(false);
        sp.hcf.getLogger().info("PUNISH " + staff.getName() + ": /" + cmd);
        Extras.staffMsg("&c" + staff.getName() + " &7punished &c" + h.name + "&7: " + nice(step) + " &8(" + r.name() + ", offence " + (done + 1) + ")");
    }

    private void history(CommandSender s, String name) {
        OfflinePlayer t = Bukkit.getPlayerExact(name);
        if (t == null) t = Bukkit.getOfflinePlayerIfCached(name);
        if (t == null) {
            EvadeHCF.bad(s, name + " has never joined.");
            return;
        }
        List<Map<?, ?>> l = y.getMapList("players." + t.getUniqueId());
        DateTimeFormatter f = DateTimeFormatter.ofPattern("MMM d HH:mm").withZone(sp.hcf.extras == null ? ZoneId.of("America/New_York") : sp.hcf.extras.zone);
        EvadeHCF.msg(s, "&fPunishments for " + t.getName() + " &7(this menu; LibertyBans' &f/history " + t.getName() + " &7has all of them): " + (l.isEmpty() ? "&anone" : ""));
        for (int i = Math.max(0, l.size() - 10); i < l.size(); i++) {
            Map<?, ?> m = l.get(i);
            Object at = m.get("at");
            s.sendMessage(EvadeHCF.c(" &8" + (at instanceof Number n ? f.format(Instant.ofEpochMilli(n.longValue())) : "?") + " &c" + m.get("reason")
                    + " &7by &f" + m.get("by") + " &8/" + m.get("command") + (Boolean.TRUE.equals(m.get("undone")) ? " &a(undone)" : "")));
        }
    }

    /** Marks the last one as undone so the ladder steps back (use after /unban or /unmute when it was a mistake). */
    private void undoLast(CommandSender s, String name) {
        OfflinePlayer t = Bukkit.getOfflinePlayerIfCached(name);
        if (t == null) {
            EvadeHCF.bad(s, name + " has never joined.");
            return;
        }
        List<Map<?, ?>> l = new ArrayList<>(y.getMapList("players." + t.getUniqueId()));
        for (int i = l.size() - 1; i >= 0; i--) {
            if (Boolean.TRUE.equals(l.get(i).get("undone"))) continue;
            Map<Object, Object> m = new LinkedHashMap<>(l.get(i));
            m.put("undone", true);
            m.put("undone-by", s.getName());
            l.set(i, m);
            y.set("players." + t.getUniqueId(), l);
            save(false);
            EvadeHCF.msg(s, "Marked &f" + m.get("command") + " &7as undone, so it no longer counts on the ladder. Lift it in LibertyBans too (/unban, /unmute).");
            return;
        }
        EvadeHCF.bad(s, "Nothing to undo for " + name + ".");
    }

    void save(boolean now) {
        SafeStore.mark(y, file);
        if (now) SafeStore.flush(sp.hcf, true);
    }
}

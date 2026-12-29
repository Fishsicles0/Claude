package com.evaderaid.guard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The Staff HQ menus (1.7.0): /staffhq. Teal frame so it never gets mixed up with the red EvadeAC control center.
 * Home (server health charts, today's numbers), Staff team, Players, a timeline page per player with filters and
 * one-click actions, and the action log. Looking needs evadeac.staff; nothing here changes settings.
 */
final class StaffMenu implements Listener {
    private final StaffHQ hq;

    StaffMenu(StaffHQ hq) {
        this.hq = hq;
        Bukkit.getScheduler().runTaskTimer(hq.g, this::refresh, 40L, 40L);
    }

    final class Page implements InventoryHolder {
        final Player viewer;
        final Inventory inv;
        final Map<Integer, Consumer<ClickType>> act = new HashMap<>();
        Runnable live;

        Page(Player viewer, String title) {
            this.viewer = viewer;
            String t = "&3Staff HQ &8» &f" + title;
            if (t.length() > 31) t = t.substring(0, 31);
            if (t.endsWith("&")) t = t.substring(0, t.length() - 1);
            inv = Bukkit.createInventory(this, 54, Alerts.c(t));
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }

        void set(int slot, ItemStack it, Consumer<ClickType> a) {
            inv.setItem(slot, it);
            if (a == null) act.remove(slot);
            else act.put(slot, a);
        }

        void clear() {
            inv.clear();
            act.clear();
        }
    }

    static ItemStack item(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(Alerts.c(name).decoration(TextDecoration.ITALIC, false));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(Alerts.c(s).decoration(TextDecoration.ITALIC, false));
        meta.lore(l);
        meta.addItemFlags(ItemFlag.values());
        it.setItemMeta(meta);
        return it;
    }

    static ItemStack item(Material m, String name, String... lore) {
        return item(m, name, List.of(lore));
    }

    static ItemStack head(UUID id, String name, List<String> lore) {
        ItemStack it = item(Material.PLAYER_HEAD, name, lore);
        SkullMeta sm = (SkullMeta) it.getItemMeta();
        sm.setOwningPlayer(Bukkit.getOfflinePlayer(id));
        it.setItemMeta(sm);
        return it;
    }

    private void frame(Page p, String backName, Runnable back) {
        ItemStack dark = item(Material.BLACK_STAINED_GLASS_PANE, " "), teal = item(Material.CYAN_STAINED_GLASS_PANE, " ");
        for (int i = 0; i < 9; i++) {
            p.set(i, (i == 0 || i == 8) ? teal : dark, null);
            p.set(45 + i, (i == 0 || i == 8) ? teal : dark, null);
        }
        for (int r = 1; r < 5; r++) {
            p.set(r * 9, dark, null);
            p.set(r * 9 + 8, dark, null);
        }
        if (back != null) p.set(45, item(Material.ARROW, "&f« Back", "&7to " + backName), c -> back.run());
        p.set(49, item(Material.BARRIER, "&cClose"), c -> p.viewer.closeInventory());
    }

    private void open(Player v, Page p) {
        v.openInventory(p.inv);
        v.playSound(v.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.2f);
    }

    private static int[] inner() {
        int[] s = new int[28];
        int k = 0;
        for (int r = 1; r <= 4; r++) for (int c = 1; c <= 7; c++) s[k++] = r * 9 + c;
        return s;
    }

    private static String bar(double v, double max, boolean highGood) {
        int n = (int) Math.round(Math.max(0, Math.min(1, v / Math.max(0.01, max))) * 10);
        String col = highGood ? (n >= 9 ? "&a" : n >= 7 ? "&6" : "&c") : (n >= 8 ? "&c" : n >= 5 ? "&6" : "&a");
        return col + "|".repeat(n) + "&8" + "|".repeat(10 - n);
    }

    // ================================================================ home

    void home(Player v) {
        Page p = new Page(v, "Home");
        p.live = () -> drawHome(p);
        drawHome(p);
        open(v, p);
    }

    private void drawHome(Page p) {
        Player v = p.viewer;
        p.clear();
        frame(p, null, null);
        double tps = Math.min(20, Bukkit.getTPS()[0]);
        double mspt = Bukkit.getAverageTickTime();
        int online = Bukkit.getOnlinePlayers().size(), staffOn = 0, afk = 0;
        for (Player o : Bukkit.getOnlinePlayers())
            if (hq.isStaff(o)) {
                staffOn++;
                if (hq.afkNow.contains(o.getUniqueId())) afk++;
            }
        long dayStart = LocalDate.now(Alerts.ZONE).atStartOfDay(Alerts.ZONE).toInstant().toEpochMilli();
        int pun = 0, rep = 0, kicks = 0, ranks = 0;
        for (StaffHQ.Event e : hq.actions) {
            if (e.at() < dayStart) continue;
            switch (e.kind()) {
                case PUNISH -> pun++;
                case REPORT -> rep++;
                case KICK -> kicks++;
                case RANK -> ranks++;
                default -> {}
            }
        }
        int alertsToday = 0;
        for (Alerts.Flag f : hq.g.alerts.recent) if (f.at() >= dayStart) alertsToday++;
        p.set(4, item(Material.CONDUIT, "&3&lSTAFF HQ", List.of("&8Evade Network staff dashboard",
                "",
                "&7TPS   " + bar(tps, 20, true) + " &f" + String.format(Locale.ROOT, "%.1f", tps),
                "&7MSPT  " + bar(mspt, 50, false) + " &f" + String.format(Locale.ROOT, "%.1f ms", mspt),
                "&7Online &f" + online + " &8| &7Staff &f" + staffOn + (afk > 0 ? " &8(" + afk + " AFK)" : ""),
                "",
                "&8Everything stays on this server.")), null);
        // today's numbers
        p.set(10, item(Material.PLAYER_HEAD, "&fPlayers online &b" + online, "&7Click for everyone's timeline"), c -> players(v, 0));
        p.set(11, item(staffOn == 0 ? Material.GRAY_DYE : Material.LIME_DYE, "&fStaff online &b" + staffOn, "&7" + (staffOn - afk) + " active, " + afk + " AFK", "", "&eClick &7for the staff team"), c -> staff(v));
        p.set(12, item(Material.IRON_AXE, "&fPunishments today &c" + pun, "&7Kicks today &6" + kicks, "", "&eClick &7for the action log"), c -> actions(v, 0));
        p.set(13, item(Material.WRITABLE_BOOK, "&fReports today &6" + rep, "&7From /report", "", "&eClick &7for the action log"), c -> actions(v, 0));
        p.set(14, item(Material.NAME_TAG, "&fRank changes today &d" + ranks, "&7From LuckPerms", "", "&eClick &7for the action log"), c -> actions(v, 0));
        p.set(15, item(Material.ENDER_EYE, "&fAnti-cheat alerts today &4" + alertsToday, "&7EvadeAC + Matrix", "", "&eClick &7for the EvadeAC control center"), c -> v.performCommand("guard"));
        p.set(16, item(Material.TARGET, "&fCombat AI", "&7Kill aura, trigger bot and aim", "&7assist scores for every fight", "", "&eClick &7to open"), c -> v.performCommand("guard ai"));
        // charts: the last 70 minutes in 10-minute bars
        List<double[]> h = new ArrayList<>(hq.health);
        long now = System.currentTimeMillis();
        for (int col = 0; col < 7; col++) {
            long from = now - (7 - col) * 600_000L, to = from + 600_000L;
            double tMin = 99, sum = 0, pMax = 0;
            int n = 0;
            for (double[] x : h) {
                if (x[0] < from || x[0] >= to) continue;
                tMin = Math.min(tMin, x[1]);
                sum += x[2];
                pMax = Math.max(pMax, x[3]);
                n++;
            }
            String when = StaffHQ.CLOCK.format(Instant.ofEpochMilli(from)) + " - " + StaffHQ.CLOCK.format(Instant.ofEpochMilli(to));
            Material m = n == 0 ? Material.GRAY_STAINED_GLASS_PANE : tMin >= 19.5 ? Material.LIME_STAINED_GLASS_PANE
                    : tMin >= 18 ? Material.YELLOW_STAINED_GLASS_PANE : tMin >= 16 ? Material.ORANGE_STAINED_GLASS_PANE : Material.RED_STAINED_GLASS_PANE;
            p.set(19 + col, item(m, n == 0 ? "&8No data yet" : "&fLowest TPS &" + (tMin >= 19.5 ? "a" : tMin >= 18 ? "e" : "c") + String.format(Locale.ROOT, "%.1f", tMin),
                    "&7" + when + Alerts.tz(), n == 0 ? "&8Filled once a minute" : "&7Average MSPT &f" + String.format(Locale.ROOT, "%.1f", sum / n)), null);
            ItemStack ppl = item(n == 0 ? Material.LIGHT_GRAY_DYE : Material.LIGHT_BLUE_DYE, n == 0 ? "&8No data yet" : "&fUp to &b" + (int) pMax + " &fplayers", "&7" + when + Alerts.tz());
            ppl.setAmount((int) Math.max(1, Math.min(64, pMax)));
            p.set(28 + col, ppl, null);
        }
        p.set(18, item(Material.CLOCK, "&7TPS, last 70 min", "&8Each pane is 10 minutes", "&aGreen &719.5+  &eYellow &718+", "&6Orange &716+  &cRed &7below"), null);
        p.set(27, item(Material.CLOCK, "&7Players, last 70 min", "&8Stack size = most online"), null);
        // newest actions
        List<StaffHQ.Event> act = new ArrayList<>(hq.actions);
        List<String> lore = new ArrayList<>();
        for (int i = act.size() - 1; i >= Math.max(0, act.size() - 6); i--) lore.add(trim(StaffHQ.line(act.get(i)), 70));
        if (lore.isEmpty()) lore.add("&8Nothing yet since the restart");
        lore.add("");
        lore.add("&eClick &7for the full log");
        p.set(40, item(Material.BOOK, "&fLatest staff actions", lore), c -> actions(v, 0));
        p.set(38, item(Material.SPYGLASS, "&fFind a player", "&7Type &f/staffhq player <name>", "&7Works for players who left too", "&8(today and the last 3 days)"), null);
        p.set(42, item(Material.GRASS_BLOCK, "&fBlock history", "&7Type &f/staffhq inspect <player> [minutes]", "&8From CoreProtect"), null);
        p.set(53, item(Material.KNOWLEDGE_BOOK, "&fCommands", "&f/staffhq &8- &7this menu", "&f/staffhq player <name>", "&f/staffhq staff", "&f/staffhq punishments",
                "&f/staffhq inspect <player> [minutes]", "&f/staffhq note <player> <text>"), null);
    }

    private static String trim(String s, int max) {
        String plain = s.replaceAll("&[0-9a-fk-or]", "");
        if (plain.length() <= max) return s;
        int over = plain.length() - max;
        return s.substring(0, Math.max(0, s.length() - over - 3)) + "...";
    }

    // ================================================================ staff team

    void staff(Player v) {
        Page p = new Page(v, "Staff team");
        p.live = () -> drawStaff(p);
        drawStaff(p);
        open(v, p);
    }

    private void drawStaff(Page p) {
        Player v = p.viewer;
        p.clear();
        frame(p, "Staff HQ", () -> home(v));
        List<UUID> ids = hq.staffIds();
        ids.sort(Comparator.comparing((UUID id) -> Bukkit.getPlayer(id) == null).thenComparing(id -> -hq.totals(id, 7)[0]));
        int[] slots = inner();
        for (int i = 0; i < Math.min(slots.length, ids.size()); i++) {
            UUID id = ids.get(i);
            Player o = Bukkit.getPlayer(id);
            long[] today = hq.totals(id, 1), week = hq.totals(id, 7);
            boolean afk = hq.afkNow.contains(id);
            String state = o == null ? "&8offline, last seen " + StaffHQ.ago(hq.staff.getLong(id + ".last-seen", 0))
                    : afk ? "&6AFK " + StaffHQ.dur((System.currentTimeMillis() - hq.lastActive.getOrDefault(id, System.currentTimeMillis())) / 1000) : "&aonline, active";
            List<String> lore = new ArrayList<>(List.of(state, "",
                    "&7Today      &f" + StaffHQ.dur(today[0]) + " &8(" + StaffHQ.dur(today[1]) + " AFK)",
                    "&7This week  &f" + StaffHQ.dur(week[0]) + " &8(" + StaffHQ.dur(week[1]) + " AFK)",
                    "&7Active     " + bar(week[0] - week[1], Math.max(1, week[0]), true),
                    "&7Punishments &c" + week[2] + " &8this week",
                    "&7Commands    &f" + week[3] + " &8this week"));
            lore.add("");
            lore.add("&eClick &7for their timeline");
            if (o != null) lore.add("&eShift-click &7to teleport");
            String name = hq.nameOf(id);
            p.set(slots[i], head(id, (o == null ? "&7" : afk ? "&6" : "&a") + name, lore), c -> {
                if (c.isShiftClick() && o != null) v.performCommand("tp " + o.getName());
                else player(v, name, 0, null);
            });
        }
        if (ids.isEmpty()) p.set(22, item(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7No staff seen yet", "&8Staff = evadeac.staff, evadehcf.admin/staff", "&8or a group in staffhq.staff-groups"), null);
    }

    // ================================================================ players

    void players(Player v, int page) {
        Page p = new Page(v, "Players");
        p.live = () -> drawPlayers(p, page);
        drawPlayers(p, page);
        open(v, p);
    }

    private void drawPlayers(Page p, int page) {
        Player v = p.viewer;
        p.clear();
        frame(p, "Staff HQ", () -> home(v));
        List<Player> all = new ArrayList<>(Bukkit.getOnlinePlayers());
        all.sort(Comparator.comparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        int[] slots = inner();
        int from = page * slots.length;
        for (int i = 0; i < slots.length && from + i < all.size(); i++) {
            Player t = all.get(from + i);
            List<String> lore = new ArrayList<>();
            Long j = hq.joinedAt.get(t.getUniqueId());
            lore.add("&7Online " + (j == null ? "?" : StaffHQ.dur((System.currentTimeMillis() - j) / 1000)) + " &8| &7" + t.getPing() + " ms &8| &7" + t.getWorld().getName());
            if (hq.afkNow.contains(t.getUniqueId())) lore.add("&6AFK");
            if (hq.isStaff(t)) lore.add("&bStaff");
            List<StaffHQ.Event> ev = hq.events(t.getName(), 3);
            for (int k = ev.size() - 1; k >= 0; k--) lore.add(trim(StaffHQ.line(ev.get(k)), 60));
            lore.add("");
            lore.add("&eClick &7for their timeline");
            p.set(slots[i], head(t.getUniqueId(), "&f" + t.getName(), lore), c -> player(v, t.getName(), 0, null));
        }
        if (page > 0) p.set(48, item(Material.ARROW, "&f« Page " + page), c -> players(v, page - 1));
        if (from + slots.length < all.size()) p.set(50, item(Material.ARROW, "&fPage " + (page + 2) + " »"), c -> players(v, page + 1));
    }

    // ================================================================ one player's timeline

    void player(Player v, String name, int page, StaffHQ.Kind filter) {
        List<StaffHQ.Event> mem = hq.events(name, 10_000);
        if (!mem.isEmpty() || Bukkit.getPlayerExact(name) != null) {
            showPlayer(v, name, mem, page, filter);
            return;
        }
        v.sendMessage(Alerts.c("&3Staff HQ &8» &7Reading the last 3 days of logs for &f" + name + "&7..."));
        Bukkit.getScheduler().runTaskAsynchronously(hq.g, () -> {
            List<StaffHQ.Event> disk = hq.fromDisk(name, 3, 2000);
            Bukkit.getScheduler().runTask(hq.g, () -> {
                if (disk.isEmpty()) v.sendMessage(Alerts.c("&3Staff HQ &8» &7Nothing logged for &f" + name + " &7in the last 3 days."));
                else showPlayer(v, name, disk, page, filter);
            });
        });
    }

    private static Material icon(StaffHQ.Kind k) {
        return switch (k) {
            case JOIN -> Material.LIME_DYE;
            case QUIT -> Material.GRAY_DYE;
            case CHAT -> Material.PAPER;
            case CMD -> Material.COMMAND_BLOCK;
            case PUNISH -> Material.IRON_AXE;
            case KICK -> Material.LEATHER_BOOTS;
            case RANK -> Material.NAME_TAG;
            case REPORT -> Material.WRITABLE_BOOK;
            case AC -> Material.REDSTONE;
            case AFK -> Material.CLOCK;
            case NOTE -> Material.BOOK;
        };
    }

    private void showPlayer(Player v, String name, List<StaffHQ.Event> all, int page, StaffHQ.Kind filter) {
        Page p = new Page(v, name);
        List<StaffHQ.Event> list = new ArrayList<>();
        for (int i = all.size() - 1; i >= 0; i--) {
            StaffHQ.Event e = all.get(i);
            if (filter == null || e.kind() == filter || (filter == StaffHQ.Kind.JOIN && e.kind() == StaffHQ.Kind.QUIT)
                    || (filter == StaffHQ.Kind.PUNISH && (e.kind() == StaffHQ.Kind.KICK || e.kind() == StaffHQ.Kind.REPORT))) list.add(e);
        }
        frame(p, "Players", () -> players(v, 0));
        Player t = Bukkit.getPlayerExact(name);
        UUID id = t != null ? t.getUniqueId() : (all.isEmpty() ? null : all.get(all.size() - 1).player());
        List<String> lore = new ArrayList<>();
        if (t != null) {
            Long j = hq.joinedAt.get(t.getUniqueId());
            PData d = hq.g.data(t);
            lore.add("&aOnline &7for " + (j == null ? "?" : StaffHQ.dur((System.currentTimeMillis() - j) / 1000)) + (hq.afkNow.contains(t.getUniqueId()) ? " &6(AFK)" : ""));
            lore.add("&7Ping &f" + t.getPing() + " ms &8| &7" + t.getWorld().getName() + " " + t.getLocation().getBlockX() + " " + t.getLocation().getBlockY() + " " + t.getLocation().getBlockZ());
            if (d != null) {
                lore.add("&7Client &f" + (d.bedrock ? "Bedrock" : d.clientVersion));
                double conf = hq.g.alerts.confidence(d, System.currentTimeMillis());
                lore.add("&7Cheat confidence " + bar(conf, 1, false) + " &f" + Math.round(conf * 100) + "%");
                CombatAI.State st = hq.g.ai == null ? null : hq.g.ai.states.get(t.getUniqueId());
                if (st != null && st.last != null)
                    lore.add("&7Combat AI &8aura &f" + Math.round(st.last[0] * 100) + "% &8trigger &f" + Math.round(st.last[1] * 100) + "% &8assist &f" + Math.round(st.last[2] * 100) + "%");
            }
            if (Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
                String grp = StaffHooks.group(t.getUniqueId());
                if (!grp.isEmpty()) lore.add("&7Group &f" + grp);
            }
        } else lore.add("&8Offline");
        int pun = 0, ac = 0, rep = 0;
        for (StaffHQ.Event e : all) {
            if (e.kind() == StaffHQ.Kind.PUNISH) pun++;
            if (e.kind() == StaffHQ.Kind.AC) ac++;
            if (e.kind() == StaffHQ.Kind.REPORT) rep++;
        }
        lore.add("");
        lore.add("&7Here: &c" + pun + " &7punishments, &6" + rep + " &7reports, &4" + ac + " &7anti-cheat alerts");
        lore.add("&8" + all.size() + " events kept");
        p.set(4, id == null ? item(Material.PLAYER_HEAD, "&f" + name, lore) : head(id, "&f&l" + name, lore), null);
        int[] slots = inner();
        int from = page * slots.length;
        for (int i = 0; i < slots.length && from + i < list.size(); i++) {
            StaffHQ.Event e = list.get(from + i);
            List<String> l = new ArrayList<>();
            l.add("&8" + StaffHQ.STAMP.format(Instant.ofEpochMilli(e.at())) + Alerts.tz() + " &7(" + StaffHQ.ago(e.at()) + ")");
            for (String part : wrap(e.text(), 40)) l.add("&f" + part);
            if (!e.actor().isEmpty() && e.kind() != StaffHQ.Kind.PUNISH) l.add("&8by " + e.actor());
            p.set(slots[i], item(icon(e.kind()), e.kind().col + cap(e.kind().word), l), null);
        }
        if (list.isEmpty()) p.set(22, item(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7Nothing here", "&8Try another filter"), null);
        // filters
        StaffHQ.Kind[] fk = {null, StaffHQ.Kind.CHAT, StaffHQ.Kind.CMD, StaffHQ.Kind.PUNISH, StaffHQ.Kind.AC, StaffHQ.Kind.JOIN};
        String[] fn = {"Everything", "Chat", "Commands", "Punishments + reports", "Anti-cheat", "Joins + leaves"};
        Material[] fm = {Material.HOPPER, Material.PAPER, Material.COMMAND_BLOCK, Material.IRON_AXE, Material.REDSTONE, Material.LIME_DYE};
        for (int i = 0; i < fk.length; i++) {
            StaffHQ.Kind k = fk[i];
            boolean sel = k == filter;
            ItemStack it = item(fm[i], (sel ? "&b&l» " : "&7") + fn[i], sel ? "&8Showing" : "&eClick &7to show only this");
            if (sel) {
                ItemMeta m = it.getItemMeta();
                m.setEnchantmentGlintOverride(true);
                it.setItemMeta(m);
            }
            p.set(new int[]{1, 2, 3, 5, 6, 7}[i], it, c -> showPlayer(v, name, all, 0, k));
        }
        // actions
        if (t != null) {
            p.set(46, item(Material.ENDER_PEARL, "&fTeleport", "&7/tp " + name), c -> v.performCommand("tp " + name));
            p.set(47, item(Material.ENDER_EYE, "&fAnti-cheat page", "&7Flags, AI scores, freeze, ghost"), c -> v.performCommand("guard menu " + name));
        }
        boolean hcf = Bukkit.getPluginManager().isPluginEnabled("EvadeHCF");
        if (hcf) {
            p.set(51, item(Material.IRON_AXE, "&cPunish", "&7Opens the punishment ladder", "&8/punish " + name), c -> {
                v.closeInventory();
                v.performCommand("punish " + name);
            });
            p.set(52, item(Material.SPYGLASS, "&bLookup card", "&7Team, K/D, alts, history", "&8/lookup " + name), c -> {
                v.closeInventory();
                v.performCommand("lookup " + name);
            });
        }
        p.set(53, item(Material.GRASS_BLOCK, "&fBlock history", "&7Last 30 minutes from CoreProtect", "&8/staffhq inspect " + name + " 30"), c -> {
            v.closeInventory();
            v.performCommand("staffhq inspect " + name + " 30");
        });
        if (page > 0) p.set(48, item(Material.ARROW, "&f« Newer"), c -> showPlayer(v, name, all, page - 1, filter));
        if (from + slots.length < list.size()) p.set(50, item(Material.ARROW, "&fOlder »"), c -> showPlayer(v, name, all, page + 1, filter));
        open(v, p);
    }

    private static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static List<String> wrap(String s, int w) {
        List<String> out = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : s.split(" ")) {
            if (line.length() + word.length() + 1 > w && line.length() > 0) {
                out.add(line.toString());
                line.setLength(0);
                if (out.size() >= 6) break;
            }
            if (line.length() > 0) line.append(' ');
            line.append(word.length() > w ? word.substring(0, w) : word);
        }
        if (line.length() > 0 && out.size() < 6) out.add(line.toString());
        return out;
    }

    // ================================================================ action log

    void actions(Player v, int page) {
        Page p = new Page(v, "Action log");
        frame(p, "Staff HQ", () -> home(v));
        List<StaffHQ.Event> all = new ArrayList<>(hq.actions);
        java.util.Collections.reverse(all);
        int[] slots = inner();
        int from = page * slots.length;
        for (int i = 0; i < slots.length && from + i < all.size(); i++) {
            StaffHQ.Event e = all.get(from + i);
            List<String> l = new ArrayList<>();
            l.add("&8" + StaffHQ.STAMP.format(Instant.ofEpochMilli(e.at())) + Alerts.tz() + " &7(" + StaffHQ.ago(e.at()) + ")");
            for (String part : wrap(e.text(), 40)) l.add("&f" + part);
            l.add("");
            l.add("&eClick &7for " + e.name() + "'s timeline");
            p.set(slots[i], item(icon(e.kind()), e.kind().col + cap(e.kind().word) + " &f" + e.name(), l), c -> player(v, e.name(), 0, null));
        }
        if (all.isEmpty()) p.set(22, item(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7No punishments, kicks, reports or rank changes yet", "&8Since the last restart"), null);
        if (page > 0) p.set(48, item(Material.ARROW, "&f« Newer"), c -> actions(v, page - 1));
        if (from + slots.length < all.size()) p.set(50, item(Material.ARROW, "&fOlder »"), c -> actions(v, page + 1));
        open(v, p);
    }

    // ================================================================ clicks

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder(false) instanceof Page p)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getInventory()) return;
        // 1.8.1: only the staff member it was opened for, and only while they are still staff
        if (!(e.getWhoClicked() instanceof Player who) || !who.equals(p.viewer)) return;
        if (!hq.isStaff(who) && !EvadeGuard.staff(who)) {
            who.closeInventory();
            return;
        }
        ClickType c = e.getClick();
        if (c != ClickType.LEFT && c != ClickType.RIGHT && c != ClickType.SHIFT_LEFT && c != ClickType.SHIFT_RIGHT) return;
        var a = p.act.get(e.getRawSlot());
        if (a != null) Bukkit.getScheduler().runTask(hq.g, () -> a.accept(c));
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder(false) instanceof Page) e.setCancelled(true);
    }

    private void refresh() {
        for (Player pl : Bukkit.getOnlinePlayers()) {
            if (pl.getOpenInventory().getTopInventory().getHolder(false) instanceof Page p && p.live != null && p.viewer.equals(pl)) p.live.run();
        }
    }

    void closeAll() {
        for (Player pl : Bukkit.getOnlinePlayers())
            if (pl.getOpenInventory().getTopInventory().getHolder(false) instanceof Page) pl.closeInventory();
    }
}

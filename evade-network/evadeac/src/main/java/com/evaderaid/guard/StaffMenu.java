package com.evaderaid.guard;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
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
    /** how each staff member sorts the player list: 0 name, 1 alerts, 2 newest */
    final Map<UUID, Integer> sortBy = new HashMap<>();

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

    private static long dayStart() {
        return LocalDate.now(Alerts.ZONE).atStartOfDay(Alerts.ZONE).toInstant().toEpochMilli();
    }

    /** Puts these side by side from this slot on. */
    private record Button(ItemStack it, Consumer<ClickType> act) {}

    /** 3.5.0: one row per job: look things up, go somewhere, who needs a look now. The health charts have their own page. */
    private void drawHome(Page p) {
        Player v = p.viewer;
        p.clear();
        frame(p, null, null);
        int online = Bukkit.getOnlinePlayers().size(), staffOn = 0, afk = 0;
        for (Player o : Bukkit.getOnlinePlayers())
            if (hq.isStaff(o)) {
                staffOn++;
                if (hq.afkNow.contains(o.getUniqueId())) afk++;
            }
        long dayStart = dayStart();
        int pun = 0, rep = 0, kicks = 0, ranks = 0, alertsToday = 0;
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
        for (Alerts.Flag f : hq.g.alerts.recent) if (f.at() >= dayStart) alertsToday++;
        p.set(4, item(Material.CONDUIT, "&3&lSTAFF HQ", healthLore(online, staffOn, afk)), c -> health(v));

        // row 1: look things up
        p.set(9, item(Material.CYAN_STAINED_GLASS_PANE, "&3Look things up"), null);
        List<HcfLink.Report> open = hq.link.reports();
        p.set(10, item(Material.PLAYER_HEAD, "&fPlayers online &b" + online, "&7Everyone's timeline", "", "&eClick &7to open"), c -> players(v, 0));
        p.set(11, item(staffOn == 0 ? Material.GRAY_DYE : Material.LIME_DYE, "&fStaff online &b" + staffOn, "&7" + (staffOn - afk) + " active, " + afk + " AFK", "", "&eClick &7for the staff team"), c -> staff(v));
        if (open == null) p.set(12, item(Material.WRITABLE_BOOK, "&fReports today &6" + rep, "&7From /report", "", "&eClick &7to open"), c -> actions(v, 0, StaffHQ.Kind.REPORT));
        else {
            long free = open.stream().filter(r -> r.claimed() == null).count();
            ItemStack it = item(Material.WRITABLE_BOOK, "&fOpen reports &6" + open.size(), "&7" + free + " nobody has claimed", "&7" + rep + " came in today", "", "&eClick &7to open");
            p.set(12, free > 0 ? glow(it) : it, c -> reports(v, 0));
        }
        p.set(13, item(Material.IRON_AXE, "&fPunishments today &c" + pun, "&7Kicks &6" + kicks + " &8| &7rank changes &d" + ranks, "", "&eClick &7for the action log"), c -> actions(v, 0, null));
        p.set(14, item(Material.ENDER_EYE, "&fAnti-cheat alerts today &4" + alertsToday, "&7EvadeAC + Matrix", "", "&eClick &7for the EvadeAC control center"), c -> v.performCommand("guard"));
        p.set(15, item(Material.TARGET, "&fCombat AI", "&7Kill aura, trigger bot and aim", "&7assist scores for every fight", "", "&eClick &7to open"), c -> v.performCommand("guard ai"));
        p.set(16, item(Material.CLOCK, "&fServer health", "&7TPS and players over the", "&7last hour and the last day", "", "&eClick &7to open"), c -> health(v));

        // row 2: go somewhere
        p.set(18, item(Material.CYAN_STAINED_GLASS_PANE, "&3Go somewhere"), null);
        List<Button> go = new ArrayList<>();
        if (HcfLink.mayGo(v) && !hq.link.places().isEmpty()) {
            List<HcfLink.Ev> live = hq.link.live();
            List<String> l = new ArrayList<>(List.of("&7Every event, the Nether and the End"));
            for (HcfLink.Ev e : live.subList(0, Math.min(5, live.size()))) l.add("&aLive: " + e.name());
            l.addAll(List.of("", "&eClick &7to open", "&8/staffhq tp"));
            ItemStack it = item(Material.ENDER_PEARL, "&b&lTeleports", l);
            go.add(new Button(live.isEmpty() ? it : glow(it), c -> teleports(v, 0)));
        }
        go.add(patrolButton(v));
        if (hq.backAt.containsKey(v.getUniqueId())) go.add(backButton(v, () -> drawHome(p)));
        go.add(new Button(item(Material.NAME_TAG, "&fFind a player", "&7Type a name in chat", "&7Works for players who left too", "", "&eClick &7to type a name"),
                c -> hq.ask(v, "Type a player's name", n -> player(v, n.split(" ")[0], 0, null))));
        if (HcfLink.has("vanish") && v.hasPermission("evadehcf.admin")) go.add(vanishButton(v, () -> drawHome(p)));
        if (HcfLink.has("staff") && v.hasPermission("evadehcf.admin")) go.add(new Button(item(Material.BLAZE_ROD, "&fStaff mode", "&7Your items are put away and you", "&7get the staff tools, vanished", "", "&eClick &7to switch on or off"), c -> {
            v.closeInventory();
            hq.run(v, "staff");
        }));
        for (int i = 0; i < Math.min(7, go.size()); i++) p.set(19 + i, go.get(i).it(), go.get(i).act());

        // row 3: who needs a look
        p.set(27, item(Material.CYAN_STAINED_GLASS_PANE, "&3Needs a look", "&7Online players with an open report", "&7or fresh anti-cheat alerts"), null);
        List<Look> look = needsLook(open);
        for (int i = 0; i < Math.min(7, look.size()); i++) {
            Look k = look.get(i);
            List<String> l = new ArrayList<>(k.why());
            l.addAll(List.of("", "&eClick &7for their timeline", "&eShift-click &7to teleport"));
            p.set(28 + i, head(k.p().getUniqueId(), "&f" + k.p().getName(), l), c -> playerClick(v, k.p().getName(), c));
        }
        if (look.isEmpty()) p.set(31, item(Material.LIME_STAINED_GLASS_PANE, "&aNobody right now", "&7No open reports or fresh alerts", "&7on anyone who is online"), null);

        // row 4
        List<StaffHQ.Event> act = new ArrayList<>(hq.actions);
        List<String> lore = new ArrayList<>();
        for (int i = act.size() - 1; i >= Math.max(0, act.size() - 6); i--) lore.add(trim(StaffHQ.line(act.get(i)), 70));
        if (lore.isEmpty()) lore.add("&8Nothing in the last " + StaffHQ.ACTION_DAYS + " days");
        lore.add("");
        lore.add("&eClick &7for the full log");
        p.set(38, item(Material.GRASS_BLOCK, "&fBlock history", "&7What a player broke and placed", "&7in the last 30 minutes", "&8From CoreProtect", "", "&eClick &7to type a name"),
                c -> hq.ask(v, "Type a player's name", n -> v.performCommand("staffhq inspect " + n.split(" ")[0] + " 30")));
        p.set(40, item(Material.BOOK, "&fLatest staff actions", lore), c -> actions(v, 0, null));
        p.set(42, item(Material.KNOWLEDGE_BOOK, "&fCommands", "&f/staffhq &8- &7this menu", "&f/staffhq tp [place] &8- &7teleports", "&f/staffhq player <name>", "&f/staffhq reports",
                "&f/staffhq staff", "&f/staffhq punishments", "&f/staffhq health", "&f/staffhq inspect <player> [minutes]", "&f/staffhq note <player> <text>"), null);
    }

    private static ItemStack glow(ItemStack it) {
        ItemMeta m = it.getItemMeta();
        m.setEnchantmentGlintOverride(true);
        it.setItemMeta(m);
        return it;
    }

    private List<String> healthLore(int online, int staffOn, int afk) {
        double tps = Math.min(20, Bukkit.getTPS()[0]), mspt = Bukkit.getAverageTickTime();
        return List.of("&8Staff dashboard", "",
                "&7TPS   " + bar(tps, 20, true) + " &f" + String.format(Locale.ROOT, "%.1f", tps),
                "&7MSPT  " + bar(mspt, 50, false) + " &f" + String.format(Locale.ROOT, "%.1f ms", mspt),
                "&7Online &f" + online + " &8| &7Staff &f" + staffOn + (afk > 0 ? " &8(" + afk + " AFK)" : ""),
                "", "&8Everything stays on this server.");
    }

    private void playerClick(Player v, String name, ClickType c) {
        if (c.isShiftClick()) hq.run(v, "tp " + name);
        else player(v, name, 0, null);
    }

    record Look(Player p, double score, List<String> why) {}

    /** Online players with an open report, several fresh alerts or a high cheat confidence; the most urgent first. */
    private List<Look> needsLook(List<HcfLink.Report> open) {
        long now = System.currentTimeMillis();
        Map<UUID, Integer> fresh = new HashMap<>();
        for (Alerts.Flag f : hq.g.alerts.recent) if (f.at() > now - 30 * 60_000L && f.id() != null) fresh.merge(f.id(), 1, Integer::sum);
        List<Look> out = new ArrayList<>();
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (hq.isStaff(t)) continue;
            List<String> why = new ArrayList<>();
            double score = 0;
            if (open != null) for (HcfLink.Report r : open)
                if (r.who().equalsIgnoreCase(t.getName())) {
                    score += r.claimed() == null ? 3 : 1;
                    if (why.size() < 4) why.add("&6Report #" + r.id() + "&7: " + trim(r.why(), 40) + (r.claimed() == null ? "" : " &a(" + r.claimed() + " is on it)"));
                }
            if (open == null) for (StaffHQ.Event e : hq.events(t.getName(), 400))
                if (e.kind() == StaffHQ.Kind.REPORT && e.at() > now - 2 * 3600_000L) {
                    score += 2;
                    if (why.size() < 4) why.add("&6Report&7: " + trim(e.text(), 40));
                }
            int n = fresh.getOrDefault(t.getUniqueId(), 0);
            PData d = hq.g.data(t);
            double conf = d == null ? 0 : hq.g.alerts.confidence(d, now);
            if (n >= 3 || conf >= 0.3) {
                score += conf * 4 + Math.min(n, 20) / 10.0;
                why.add("&4" + n + (n == 1 ? " alert" : " alerts") + " &7in 30 min, cheat confidence &f" + Math.round(conf * 100) + "%");
            }
            if (score > 0) out.add(new Look(t, score, why));
        }
        out.sort(Comparator.comparingDouble((Look l) -> -l.score()).thenComparing(l -> l.p().getName()));
        return out;
    }

    // ================================================================ buttons used on more than one page

    private Button patrolButton(Player v) {
        return new Button(item(Material.LEATHER_BOOTS, "&fNext player", "&7Teleports you to the player you", "&7haven't checked for the longest", "", "&eClick &7to go", "&eAgain &7for the one after"), c -> {
            Player t = hq.nextPatrol(v);
            if (t == null) v.sendMessage(Alerts.c("&3Staff HQ &8» &7Nobody to check right now: everyone is staff, AFK or in the Hub."));
            else {
                v.sendMessage(Alerts.c("&3Staff HQ &8» &7Checking on &f" + t.getName() + "&7."));
                hq.run(v, "tp " + t.getName());
            }
        });
    }

    private Button backButton(Player v, Runnable redraw) {
        Location l = hq.backAt.get(v.getUniqueId());
        String where = l == null || !l.isWorldLoaded() ? "" : l.getWorld().getName() + " " + l.getBlockX() + " " + l.getBlockY() + " " + l.getBlockZ();
        return new Button(item(Material.RECOVERY_COMPASS, "&fBack where you were", "&7" + where, "&8Before your last Staff HQ teleport", "", "&eClick &7to go back"), c -> {
            hq.back(v);
            redraw.run();
        });
    }

    private Button vanishButton(Player v, Runnable redraw) {
        boolean on = hq.vanished(v);
        return new Button(item(on ? Material.ENDER_EYE : Material.GLASS_BOTTLE, on ? "&dVanished" : "&fVisible", on ? "&7Only staff can see you" : "&7Players can see you", "", "&eClick &7to " + (on ? "be seen again" : "vanish")), c -> {
            hq.run(v, "vanish");
            redraw.run();
        });
    }

    // ================================================================ teleports (3.5.0)

    private static final int[][] GO_ROWS = {{10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25}, {28, 29, 30, 31, 32, 33, 34, 37, 38}, {41, 42, 43}};
    private static final char[] DIMS = {'o', 'n', 'e'};

    void teleports(Player v, int page) {
        if (!HcfLink.mayGo(v) || hq.link.places().isEmpty()) {
            v.sendMessage(Alerts.c("&3Staff HQ &8» &7" + (v.hasPermission("evadehcf.admin") || !HcfLink.has("goto") ? "There are no places to teleport to on this server." : "The teleports need the &fevadehcf.admin &7permission.")));
            return;
        }
        Page p = new Page(v, "Teleports");
        p.live = () -> drawTeleports(p, page);
        drawTeleports(p, page);
        open(v, p);
    }

    private void drawTeleports(Page p, int page) {
        Player v = p.viewer;
        p.clear();
        frame(p, "Staff HQ", () -> home(v));
        List<HcfLink.Ev> events = hq.link.events(), live = events.stream().filter(HcfLink.Ev::live).toList();
        Map<String, HcfLink.Ev> liveAt = new HashMap<>();
        for (HcfLink.Ev e : live) {
            HcfLink.Place at = hq.link.near(e.at());
            if (at != null) liveAt.putIfAbsent(at.id(), e);
        }
        // what's on, on top: a live event is one click away wherever it is
        List<String> top = new ArrayList<>();
        if (live.isEmpty()) top.add("&7No event is live right now.");
        for (HcfLink.Ev e : live.subList(0, Math.min(8, live.size()))) top.add("&aLive: " + e.name());
        List<HcfLink.Ev> next = events.stream().filter(e -> !e.live() && e.secs() >= 0).limit(3).toList();
        if (!next.isEmpty()) top.add("");
        for (HcfLink.Ev e : next) top.add("&7Next: " + e.name() + " &7in &f" + StaffHQ.dur(e.secs()));
        top.addAll(List.of("", "&7Takes you there at once, from any world."));
        p.set(4, item(Material.ENDER_PEARL, "&b&lTeleports", top), null);
        int[] ls = {3, 5, 2, 6, 1, 7};
        int n = 0;
        for (HcfLink.Ev e : live) {
            if (e.at() == null || n >= ls.length) continue;
            p.set(ls[n++], glow(item(e.icon(), e.name(), "&aLive now", "&7At " + e.at().getBlockX() + ", " + e.at().getBlockZ(), "", "&eClick &7to go there")), c -> {
                v.closeInventory();
                hq.goEvent(v, e);
            });
        }
        // the places, a block per world. More than fit there (a later EvadeHCF): one plain list with pages
        List<HcfLink.Place> all = hq.link.places();
        boolean fits = true;
        for (int r = 0; r < 3; r++) {
            char d = DIMS[r];
            if (all.stream().filter(x -> x.dim() == d).count() > GO_ROWS[r].length) fits = false;
        }
        if (fits) {
            p.set(9, item(Material.LIME_STAINED_GLASS_PANE, "&aOverworld"), null);
            p.set(27, item(Material.RED_STAINED_GLASS_PANE, "&cNether"), null);
            p.set(40, item(Material.MAGENTA_STAINED_GLASS_PANE, "&dThe End"), null);
            for (int r = 0; r < 3; r++) {
                int i = 0;
                for (HcfLink.Place t : all) if (t.dim() == DIMS[r]) putPlace(p, GO_ROWS[r][i++], t, liveAt.get(t.id()));
            }
        } else {
            int[] slots = inner();
            int from = page * slots.length;
            for (int i = 0; i < slots.length && from + i < all.size(); i++) putPlace(p, slots[i], all.get(from + i), liveAt.get(all.get(from + i).id()));
            if (page > 0) p.set(48, item(Material.ARROW, "&f« Page " + page), c -> teleports(v, page - 1));
            if (from + slots.length < all.size()) p.set(50, item(Material.ARROW, "&fPage " + (page + 2) + " »"), c -> teleports(v, page + 1));
        }
        // the bottom row
        if (hq.link.hub()) p.set(46, item(Material.NETHER_STAR, "&fHub", "", "&eClick &7to go there", "&8/hub"), c -> {
            v.closeInventory();
            hq.run(v, "hub");
        });
        if (HcfLink.has("kitpvp")) p.set(47, item(Material.IRON_SWORD, "&fKitPvP", "&7You join like a player does", "", "&eClick &7to go there", "&8/kitpvp"), c -> {
            v.closeInventory();
            hq.run(v, "kitpvp");
        });
        Runnable redraw = () -> drawTeleports(p, page);
        Button pat = patrolButton(v), van = vanishButton(v, redraw);
        p.set(51, pat.it(), pat.act());
        if (hq.backAt.containsKey(v.getUniqueId())) {
            Button b = backButton(v, redraw);
            p.set(52, b.it(), b.act());
        }
        if (HcfLink.has("vanish")) p.set(53, van.it(), van.act());
    }

    private void putPlace(Page p, int slot, HcfLink.Place t, HcfLink.Ev live) {
        Player v = p.viewer;
        List<String> l = new ArrayList<>();
        if (live != null) l.add("&aLive now: " + live.name());
        l.add("&7" + t.line());
        l.add("&8" + (t.dim() == 'n' ? "Nether " : t.dim() == 'e' ? "End " : "Overworld ") + t.x() + ", " + t.z());
        l.addAll(List.of("", "&eClick &7to go there", "&8/staffhq tp " + t.id()));
        ItemStack it = item(t.icon(), t.name(), l);
        p.set(slot, live != null ? glow(it) : it, c -> {
            v.closeInventory();
            hq.run(v, "goto " + t.id());
        });
    }

    // ================================================================ open reports (3.5.0)

    void reports(Player v, int page) {
        if (hq.link.reports() == null) {
            actions(v, 0, StaffHQ.Kind.REPORT);
            return;
        }
        Page p = new Page(v, "Open reports");
        p.live = () -> drawReports(p, page);
        drawReports(p, page);
        open(v, p);
    }

    private void drawReports(Page p, int page) {
        Player v = p.viewer;
        p.clear();
        frame(p, "Staff HQ", () -> home(v));
        List<HcfLink.Report> all = hq.link.reports();
        if (all == null) return;
        int[] slots = inner();
        int from = page * slots.length;
        for (int i = 0; i < slots.length && from + i < all.size(); i++) {
            HcfLink.Report r = all.get(from + i);
            Player t = Bukkit.getPlayerExact(r.who());
            boolean mine = v.getName().equals(r.claimed());
            List<String> l = new ArrayList<>();
            l.add("&8#" + r.id() + ", " + StaffHQ.ago(r.at()) + (t == null ? ", now offline" : ", online"));
            for (String part : wrap(r.why(), 40)) l.add("&f" + part);
            l.add("&7Reported by &f" + r.by());
            l.add(r.claimed() == null ? "&6Nobody is on it yet" : mine ? "&aYou are on it" : "&a" + r.claimed() + " is on it");
            l.add("");
            l.add("&eClick &7for their timeline");
            if (t != null) l.add("&eShift-click &7to teleport");
            boolean may = v.hasPermission("evadehcf.admin");
            if (may && r.claimed() == null) l.add("&eRight-click &7to take it");
            else if (may && mine) l.add("&eRight-click &7to close it");
            String name = (r.claimed() == null ? "&6" : "&a") + r.who();
            ItemStack it = t != null ? head(t.getUniqueId(), name, l) : item(Material.SKELETON_SKULL, name, l);
            p.set(slots[i], it, c -> {
                if (c == ClickType.RIGHT && may) {
                    // as the page shows it now: a colleague may have taken or closed it a moment ago
                    HcfLink.Report now = hq.link.reports().stream().filter(x -> x.id().equals(r.id())).findFirst().orElse(null);
                    if (now != null && java.util.Objects.equals(now.claimed(), r.claimed()) && (r.claimed() == null || mine)) hq.run(v, "staff claim " + r.id());
                    drawReports(p, page);
                } else if (c.isShiftClick() && Bukkit.getPlayerExact(r.who()) != null) hq.run(v, "tp " + r.who());
                else player(v, r.who(), 0, null);
            });
        }
        if (all.isEmpty()) p.set(22, item(Material.LIME_STAINED_GLASS_PANE, "&aNo open reports", "&7All dealt with"), null);
        p.set(53, item(Material.BOOK, "&fReport log", "&7Every report of the last " + StaffHQ.ACTION_DAYS + " days", "", "&eClick &7to open"), c -> actions(v, 0, StaffHQ.Kind.REPORT));
        if (page > 0) p.set(48, item(Material.ARROW, "&f« Older"), c -> reports(v, page - 1));
        if (from + slots.length < all.size()) p.set(50, item(Material.ARROW, "&fNewer »"), c -> reports(v, page + 1));
    }

    // ================================================================ server health (3.5.0: its own page)

    void health(Player v) {
        Page p = new Page(v, "Health");
        p.live = () -> drawHealth(p);
        drawHealth(p);
        open(v, p);
    }

    private void drawHealth(Page p) {
        Player v = p.viewer;
        p.clear();
        frame(p, "Staff HQ", () -> home(v));
        int staffOn = 0, afk = 0;
        for (Player o : Bukkit.getOnlinePlayers())
            if (hq.isStaff(o)) {
                staffOn++;
                if (hq.afkNow.contains(o.getUniqueId())) afk++;
            }
        p.set(4, item(Material.CONDUIT, "&3&lServer health", healthLore(Bukkit.getOnlinePlayers().size(), staffOn, afk)), null);
        charts(p, 10, 10, "70 min", "10 minutes");
        charts(p, 28, 180, "21 hours", "3 hours");
    }

    /** Two rows of seven: the lowest TPS and the most players of each stretch of this many minutes, oldest left. */
    private void charts(Page p, int slot, int minutes, String all, String each) {
        List<double[]> h = new ArrayList<>(hq.health);
        long now = System.currentTimeMillis(), step = minutes * 60_000L;
        for (int col = 0; col < 7; col++) {
            long from = now - (7 - col) * step, to = from + step;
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
            p.set(slot + col, item(m, n == 0 ? "&8No data yet" : "&fLowest TPS &" + (tMin >= 19.5 ? "a" : tMin >= 18 ? "e" : "c") + String.format(Locale.ROOT, "%.1f", tMin),
                    "&7" + when + Alerts.tz(), n == 0 ? "&8Filled once a minute, from the restart on" : "&7Average MSPT &f" + String.format(Locale.ROOT, "%.1f", sum / n)), null);
            ItemStack ppl = item(n == 0 ? Material.LIGHT_GRAY_DYE : Material.LIGHT_BLUE_DYE, n == 0 ? "&8No data yet" : "&fUp to &b" + (int) pMax + " &fplayers", "&7" + when + Alerts.tz());
            ppl.setAmount((int) Math.max(1, Math.min(64, pMax)));
            p.set(slot + 9 + col, ppl, null);
        }
        p.set(slot - 1, item(Material.CLOCK, "&7TPS, last " + all, "&8Each pane is " + each, "&aGreen &719.5+  &eYellow &718+", "&6Orange &716+  &cRed &7below"), null);
        p.set(slot + 8, item(Material.CLOCK, "&7Players, last " + all, "&8Stack size = most online"), null);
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
                if (c.isShiftClick() && o != null) hq.run(v, "tp " + o.getName());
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
        int sort = sortBy.getOrDefault(v.getUniqueId(), 0);
        Map<UUID, Integer> flags = new HashMap<>();
        for (Alerts.Flag f : hq.g.alerts.recent) if (f.at() >= dayStart() && f.id() != null) flags.merge(f.id(), 1, Integer::sum);
        Comparator<Player> by = switch (sort) {
            case 1 -> Comparator.comparingInt(x -> -flags.getOrDefault(x.getUniqueId(), 0));
            case 2 -> Comparator.comparingLong(x -> -hq.joinedAt.getOrDefault(x.getUniqueId(), 0L));
            default -> (x, y) -> 0;
        };
        all.sort(by.thenComparing(Player::getName, String.CASE_INSENSITIVE_ORDER));
        int[] slots = inner();
        int from = page * slots.length;
        for (int i = 0; i < slots.length && from + i < all.size(); i++) {
            Player t = all.get(from + i);
            List<String> lore = new ArrayList<>();
            Long j = hq.joinedAt.get(t.getUniqueId());
            lore.add("&7Online " + (j == null ? "?" : StaffHQ.dur((System.currentTimeMillis() - j) / 1000)) + " &8| &7" + t.getPing() + " ms &8| &7" + t.getWorld().getName());
            if (hq.afkNow.contains(t.getUniqueId())) lore.add("&6AFK");
            if (hq.isStaff(t)) lore.add("&bStaff");
            int fl = flags.getOrDefault(t.getUniqueId(), 0);
            if (fl > 0) lore.add("&4" + fl + (fl == 1 ? " anti-cheat alert" : " anti-cheat alerts") + " &7today");
            List<StaffHQ.Event> ev = hq.events(t.getName(), 3);
            for (int k = ev.size() - 1; k >= 0; k--) lore.add(trim(StaffHQ.line(ev.get(k)), 60));
            lore.add("");
            lore.add("&eClick &7for their timeline");
            lore.add("&eShift-click &7to teleport");
            p.set(slots[i], head(t.getUniqueId(), "&f" + t.getName(), lore), c -> playerClick(v, t.getName(), c));
        }
        String[] names = {"by name", "most alerts first", "newest first"};
        p.set(46, item(Material.NAME_TAG, "&fFind a player", "&7Type a name in chat", "&7Works for players who left too", "", "&eClick &7to type a name"),
                c -> hq.ask(v, "Type a player's name", x -> player(v, x.split(" ")[0], 0, null)));
        p.set(47, item(Material.HOPPER, "&fSorted &b" + names[sort], "", "&eClick &7for " + names[(sort + 1) % 3]), c -> {
            sortBy.put(v.getUniqueId(), (sort + 1) % 3);
            players(v, 0);
        });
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
        v.sendMessage(Alerts.c("&3Staff HQ &8» &7Reading the last " + StaffHQ.ACTION_DAYS + " days of logs for &f" + name + "&7..."));
        Bukkit.getScheduler().runTaskAsynchronously(hq.g, () -> {
            List<StaffHQ.Event> disk = hq.fromDisk(name, StaffHQ.ACTION_DAYS, 2000);
            Bukkit.getScheduler().runTask(hq.g, () -> {
                if (!v.isOnline()) return;
                if (disk.isEmpty()) v.sendMessage(Alerts.c("&3Staff HQ &8» &7Nothing logged for &f" + name + " &7in the last " + StaffHQ.ACTION_DAYS + " days."));
                else showPlayer(v, name, disk, page, filter);
            });
        });
    }

    /** The same page with the last days' log files added: after a restart memory only has what came since. */
    private void fromLogs(Player v, String name, StaffHQ.Kind filter) {
        v.sendMessage(Alerts.c("&3Staff HQ &8» &7Reading the last " + StaffHQ.ACTION_DAYS + " days of logs for &f" + name + "&7..."));
        hq.flushLog(() -> {
            List<StaffHQ.Event> disk = hq.fromDisk(name, StaffHQ.ACTION_DAYS, 2000);
            Bukkit.getScheduler().runTask(hq.g, () -> {
                if (v.isOnline()) showPlayer(v, name, disk.isEmpty() ? hq.events(name, 10_000) : disk, 0, filter);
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
        StaffHQ.Kind[] fk = {null, StaffHQ.Kind.CHAT, StaffHQ.Kind.CMD, StaffHQ.Kind.PUNISH, StaffHQ.Kind.AC, StaffHQ.Kind.JOIN, StaffHQ.Kind.NOTE};
        String[] fn = {"Everything", "Chat", "Commands", "Punishments + reports", "Anti-cheat", "Joins + leaves", "Notes"};
        Material[] fm = {Material.HOPPER, Material.PAPER, Material.COMMAND_BLOCK, Material.IRON_AXE, Material.REDSTONE, Material.LIME_DYE, Material.BOOK};
        for (int i = 0; i < fk.length; i++) {
            StaffHQ.Kind k = fk[i];
            boolean sel = k == filter;
            ItemStack it = item(fm[i], (sel ? "&b&l» " : "&7") + fn[i], sel ? "&8Showing" : "&eClick &7to show only this");
            if (sel) {
                ItemMeta m = it.getItemMeta();
                m.setEnchantmentGlintOverride(true);
                it.setItemMeta(m);
            }
            p.set(new int[]{1, 2, 3, 5, 6, 7, 8}[i], it, c -> showPlayer(v, name, all, 0, k));
        }
        // 3.5.0: what you can do about them, down both sides
        boolean boss = v.hasPermission("evadehcf.admin");
        if (t != null) {
            p.set(9, item(Material.ENDER_PEARL, "&fTeleport", "&8/tp " + name), c -> hq.run(v, "tp " + name));
            p.set(18, item(Material.ENDER_EYE, "&fSpectate", "&7Spectator mode next to them", "&7The same command brings you back", "&8/guard spectate " + name), c -> {
                v.closeInventory();
                v.performCommand("guard spectate " + name);
            });
            if (boss && HcfLink.has("invsee")) p.set(27, item(Material.CHEST, "&fInventory", "&8/invsee " + name), c -> hq.run(v, "invsee " + name));
            if (boss && HcfLink.has("ecsee")) p.set(36, item(Material.ENDER_CHEST, "&fEnder chest", "&8/ecsee " + name), c -> hq.run(v, "ecsee " + name));
            p.set(17, item(Material.SHIELD, "&fAnti-cheat page", "&7Flags, AI scores, freeze, ghost"), c -> v.performCommand("guard menu " + name));
        }
        if (boss && HcfLink.has("punish")) p.set(26, item(Material.IRON_AXE, "&cPunish", "&7Opens the punishment ladder", "&8/punish " + name), c -> {
            v.closeInventory();
            v.performCommand("punish " + name);
        });
        if (boss && HcfLink.has("lookup")) p.set(35, item(Material.SPYGLASS, "&bLookup card", "&7Team, K/D, alts, history", "&8/lookup " + name), c -> {
            v.closeInventory();
            v.performCommand("lookup " + name);
        });
        p.set(44, item(Material.GRASS_BLOCK, "&fBlock history", "&7Last 30 minutes from CoreProtect", "&8/staffhq inspect " + name + " 30"), c -> {
            v.closeInventory();
            v.performCommand("staffhq inspect " + name + " 30");
        });
        p.set(46, item(Material.WRITABLE_BOOK, "&fAdd a note", "&7Staff see it on this page", "", "&eClick &7to type it in chat"), c -> hq.ask(v, "Type your note about " + name, n -> {
            hq.note(v, name, n);
            player(v, name, 0, StaffHQ.Kind.NOTE);
        }));
        p.set(52, item(Material.BOOKSHELF, "&fOlder days", "&7Adds the last " + StaffHQ.ACTION_DAYS + " days from the logs", "", "&eClick &7to load"), c -> fromLogs(v, name, filter));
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

    void actions(Player v, int page, StaffHQ.Kind filter) {
        Page p = new Page(v, "Action log");
        frame(p, "Staff HQ", () -> home(v));
        List<StaffHQ.Event> all = new ArrayList<>(hq.actions);
        java.util.Collections.reverse(all);
        if (filter != null) all.removeIf(e -> e.kind() != filter);
        StaffHQ.Kind[] fk = {null, StaffHQ.Kind.PUNISH, StaffHQ.Kind.KICK, StaffHQ.Kind.REPORT, StaffHQ.Kind.RANK};
        String[] fn = {"Everything", "Punishments", "Kicks", "Reports", "Rank changes"};
        for (int i = 0; i < fk.length; i++) {
            StaffHQ.Kind k = fk[i];
            boolean sel = k == filter;
            ItemStack it = item(k == null ? Material.HOPPER : icon(k), (sel ? "&b&l» " : "&7") + fn[i], sel ? "&8Showing" : "&eClick &7to show only this");
            p.set(2 + i, sel ? glow(it) : it, c -> actions(v, 0, k));
        }
        int[] slots = inner();
        int from = page * slots.length;
        for (int i = 0; i < slots.length && from + i < all.size(); i++) {
            StaffHQ.Event e = all.get(from + i);
            List<String> l = new ArrayList<>();
            l.add("&8" + StaffHQ.STAMP.format(Instant.ofEpochMilli(e.at())) + Alerts.tz() + " &7(" + StaffHQ.ago(e.at()) + ")");
            for (String part : wrap(e.text(), 40)) l.add("&f" + part);
            l.add("");
            l.add("&eClick &7for " + e.name() + "'s timeline");
            boolean on = Bukkit.getPlayerExact(e.name()) != null;
            if (on) l.add("&eShift-click &7to teleport");
            p.set(slots[i], item(icon(e.kind()), e.kind().col + cap(e.kind().word) + " &f" + e.name(), l), c -> {
                if (on) playerClick(v, e.name(), c);
                else player(v, e.name(), 0, null);
            });
        }
        if (all.isEmpty()) p.set(22, item(Material.LIGHT_GRAY_STAINED_GLASS_PANE, "&7Nothing here", "&8In the last " + StaffHQ.ACTION_DAYS + " days"), null);
        if (page > 0) p.set(48, item(Material.ARROW, "&f« Newer"), c -> actions(v, page - 1, filter));
        if (from + slots.length < all.size()) p.set(50, item(Material.ARROW, "&fOlder »"), c -> actions(v, page + 1, filter));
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

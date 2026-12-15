package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.io.File;
import java.util.*;

/**
 * KitPvP and Practice "plus" pack, from John's master guide (sections 3, 4 and 13): one profile for both modes
 * (/profile), player settings (/settings), more leaderboards (KDR, playtime, assists, combo, duel wins, FFA kills),
 * and the home of the other parts: achievements and titles (KpAchievements), the coin cosmetics shop
 * (KpCosmeticShop) and the weekly side (KpWeekly: weekly quests, Kit of the Week, the daily login streak).
 * All free and all earned: nothing here is sold, and nothing changes a fight.
 */
final class KpPlus implements Listener, CommandExecutor {
    static final Set<String> LABELS = Set.of("profile", "achievements", "achievement", "ach", "titles", "title", "settings", "kpsettings",
            "weekly", "kpweekly", "kpdaily", "kotw", "kitoftheweek", "leaderboards", "lb", "kpcosmetics");

    final EvadeHCF hcf;
    final KitPvp kp;
    final KpExtras ex;
    private final File file;
    final YamlConfiguration data;
    KpAchievements ach;
    KpCosmeticShop shop;
    KpWeekly weekly;
    /** When each online player last entered the KitPvP world (for the KitPvP playtime board). */
    private final Map<UUID, Long> since = new HashMap<>();
    /** Chat runs off the main thread, so it reads these copies (refreshed every 10 s and on every change), never the YAML. */
    private final Map<UUID, String> wornCache = new java.util.concurrent.ConcurrentHashMap<>();
    private final Set<UUID> titlesHidden = java.util.concurrent.ConcurrentHashMap.newKeySet();

    KpPlus(EvadeHCF hcf, KitPvp kp, KpExtras ex) {
        this.hcf = hcf;
        this.kp = kp;
        this.ex = ex;
        file = new File(hcf.getDataFolder(), "kitpvp-plus.yml");
        data = YamlConfiguration.loadConfiguration(file);
        ach = new KpAchievements(this);
        shop = new KpCosmeticShop(this);
        weekly = new KpWeekly(this);
        Bukkit.getPluginManager().registerEvents(this, hcf);
        Bukkit.getPluginManager().registerEvents(shop, hcf);
        Bukkit.getPluginManager().registerEvents(weekly, hcf);
        for (String c : List.of("profile", "achievements", "titles", "settings", "kpweekly", "leaderboards"))
            if (hcf.getCommand(c) != null) hcf.getCommand(c).setExecutor(this);
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 200L, 200L);
        hcf.getLogger().info("KitPvP plus ready: profile, settings, achievements, titles, coin cosmetics, weekly quests, Kit of the Week, login streak.");
    }

    void save() {
        SafeStore.mark(data, file);
    }

    String k(UUID u, String key) {
        return "players." + u + "." + key;
    }

    /** Every 10 s: KitPvP playtime, achievement checks and weekly quest progress for everyone in KitPvP or the hub. */
    private void tick() {
        long now = System.currentTimeMillis();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!KitPvp.realm(p.getWorld())) {
                since.remove(p.getUniqueId());
                continue;
            }
            if (kp.in(p)) {
                Long s = since.put(p.getUniqueId(), now);
                if (s != null) {
                    long add = Math.min(now - s, 20_000L);
                    data.set(k(p.getUniqueId(), "kp-ms"), data.getLong(k(p.getUniqueId(), "kp-ms"), 0) + add);
                }
            } else since.remove(p.getUniqueId());
            refreshChat(p.getUniqueId());
            try {
                ach.check(p);
                weekly.check(p);
            } catch (Throwable t) {
                hcf.getLogger().warning("KitPvP plus tick for " + p.getName() + ": " + t);
            }
        }
        save();
    }

    @EventHandler
    public void onJoin(org.bukkit.event.player.PlayerJoinEvent e) {
        refreshChat(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        wornCache.remove(e.getPlayer().getUniqueId());
        titlesHidden.remove(e.getPlayer().getUniqueId());
        Long s = since.remove(e.getPlayer().getUniqueId());
        if (s != null) {
            String key = k(e.getPlayer().getUniqueId(), "kp-ms");
            data.set(key, data.getLong(key, 0) + Math.min(System.currentTimeMillis() - s, 20_000L));
            save();
        }
    }

    /** Refreshes the chat copies of this player's worn title and "titles in chat" setting. Main thread. */
    void refreshChat(UUID u) {
        String t = ach.worn(u);
        if (t == null) wornCache.remove(u);
        else wornCache.put(u, t);
        if (data.getBoolean(k(u, "set.titles"), true)) titlesHidden.remove(u);
        else titlesHidden.add(u);
    }

    long kpMinutes(UUID u) {
        long ms = data.getLong(k(u, "kp-ms"), 0);
        Long s = since.get(u);
        if (s != null) ms += Math.min(System.currentTimeMillis() - s, 20_000L);
        return ms / 60_000L;
    }

    // ================================================================ stats helpers (kitpvp.yml)

    int stat(UUID u, String key) {
        return kp.statsFile().getInt("players." + u + "." + key, 0);
    }

    /** The best Elo across ladders where the player has finished their 10 placement games. */
    int bestElo(UUID u) {
        int best = 0;
        if (kp.duels == null) return 0;
        for (String kit : KpDuels.KITS.keySet())
            if (stat(u, "duels." + kit + ".games") >= 10) best = Math.max(best, kp.duels.elo(u, kit));
        return best;
    }

    // ================================================================ settings

    record Setting(String id, String name, Material icon, String about, boolean def) {}

    static final List<Setting> SETTINGS = List.of(
            new Setting("killmsgs", "&cKill messages", Material.SKELETON_SKULL, "Other players' kill lines in KitPvP chat. Your own always show.", true),
            new Setting("streaks", "&6Streak news", Material.BLAZE_POWDER, "\"X is on a 10 kill streak\" and \"ended X's streak\" lines.", true),
            new Setting("trails", "&bOther players' trails", Material.SPECTRAL_ARROW, "Arrow, pearl and potion trails of other players. Yours always show to you.", true),
            new Setting("titles", "&eTitles in chat", Material.NAME_TAG, "Achievement titles in front of names in KitPvP chat.", true),
            new Setting("achtoasts", "&aAchievement news", Material.GOLDEN_APPLE, "\"X unlocked Y\" lines when someone else gets an achievement.", true),
            new Setting("login", "&dDaily reward reminder", Material.CLOCK, "The line that reminds you of your KitPvP login reward.", true));

    boolean wants(Player p, String id) {
        for (Setting s : SETTINGS) if (s.id().equals(id)) return data.getBoolean(k(p.getUniqueId(), "set." + id), s.def());
        return true;
    }

    void openSettings(Player p) {
        Menu m = new Menu(45, "&8Your settings");
        frame(m);
        m.set(4, named(Material.COMPARATOR, 1, "&c&lSettings", "&7Change what KitPvP and Practice show you.", "&7Only changes what you see; it never changes a fight."), null);
        int[] slots = {19, 20, 21, 22, 23, 24};
        for (int i = 0; i < SETTINGS.size(); i++) {
            Setting s = SETTINGS.get(i);
            boolean on = wants(p, s.id());
            m.set(slots[i], named(on ? s.icon() : Material.GRAY_DYE, 1, s.name() + (on ? " &a&lON" : " &c&lOFF"), "&7" + s.about(), "", "&eClick to turn " + (on ? "off" : "on")), () -> {
                data.set(k(p.getUniqueId(), "set." + s.id()), !on);
                save();
                refreshChat(p.getUniqueId());
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, on ? 0.9f : 1.3f);
                openSettings(p);
            });
        }
        boolean req = kp.statsFile().getBoolean("players." + p.getUniqueId() + ".duels.requests", true);
        m.set(25, named(req ? Material.IRON_SWORD : Material.GRAY_DYE, 1, "&fDuel requests" + (req ? " &a&lON" : " &c&lOFF"), "&7Let other players send you /duel requests.", "", "&eClick to turn " + (req ? "off" : "on")), () -> {
            kp.statsFile().set("players." + p.getUniqueId() + ".duels.requests", !req);
            kp.save();
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.1f);
            openSettings(p);
        });
        if (hcf.staffPlus != null && hcf.staffPlus.settings != null)
            m.set(31, named(Material.COMPASS, 1, "&fMore settings", "&7Sidebar scoreboard, coordinates,", "&7death messages, streamer mode,", "&7friend requests.", "", "&eClick to open"),
                    () -> hcf.staffPlus.settings.open(p));
        m.set(40, named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    // ================================================================ profile

    @SuppressWarnings("deprecation")
    UUID find(String name) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) return online.getUniqueId();
        ConfigurationSection pl = kp.statsFile().getConfigurationSection("players");
        if (pl != null) for (String id : pl.getKeys(false))
            if (name.equalsIgnoreCase(pl.getString(id + ".name"))) try {
                return UUID.fromString(id);
            } catch (IllegalArgumentException ignored) {
            }
        return null;
    }

    String nameOf(UUID u) {
        String n = kp.statsFile().getString("players." + u + ".name");
        if (n == null) n = Bukkit.getOfflinePlayer(u).getName();
        return n == null ? "?" : n;
    }

    void openProfile(Player viewer, UUID u) {
        String name = nameOf(u);
        Menu m = new Menu(54, "&8Profile: " + name);
        frame(m);
        int kills = stat(u, "kills"), deaths = stat(u, "deaths");
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta sm) {
            OfflinePlayer op = Bukkit.getOfflinePlayer(u);
            sm.setOwningPlayer(op);
            head.setItemMeta(sm);
        }
        String title = ach.titleOf(u);
        int stars = kp.prestige == null ? 0 : kp.prestige.stars(u);
        dress(head, "&c&l" + name, "&7Title: " + (title == null ? "&8none" : title), "&7KitPvP level: &c" + ex.level(u) + (stars > 0 ? " &8• &6Prestige " + stars : ""),
                "&7Achievements: &a" + ach.count(u) + "&7/" + KpAchievements.ALL.size(), "&7Time in KitPvP: &f" + hm(kpMinutes(u)), "&7Coins: &e" + ex.coins(u));
        m.set(4, head, null);
        String kitBest = "none yet";
        int kb = 0;
        for (String kit : KitPvp.KITS.keySet()) {
            int n = stat(u, "mastery." + kit);
            if (n > kb) {
                kb = n;
                kitBest = EvadeHCF.strip(KitPvp.KITS.get(kit).name()) + " (" + n + " kills, mastery " + KitPvp.mastery(n) + ")";
            }
        }
        m.set(20, named(Material.IRON_SWORD, 1, "&c&lKitPvP", "&7Kills: &a" + kills + " &8• &7Deaths: &c" + deaths, "&7KDR: &f" + KitPvp.kdr(kills, deaths),
                "&7Assists: &f" + stat(u, "assists"), "&7Best streak: &e" + stat(u, "best"), "&7Best combo: &e" + stat(u, "combo") + " hits", "&7Most played kit: &f" + kitBest), null);
        List<String> duel = new ArrayList<>();
        if (kp.duels != null) {
            int g = kp.duels.globalElo(u);
            duel.add("&7Rating: &e" + g + " " + KpDuels.division(g));
            duel.add("&7Wins: &a" + stat(u, "duels.wins") + " &8• &7best win streak: &f" + stat(u, "duels.beststreak"));
            List<String[]> ladders = new ArrayList<>();
            for (var en : KpDuels.KITS.entrySet()) {
                int games = stat(u, "duels." + en.getKey() + ".games");
                int w = stat(u, "duels." + en.getKey() + ".wins"), l = stat(u, "duels." + en.getKey() + ".losses");
                if (games + w + l == 0) continue;
                int elo = kp.duels.elo(u, en.getKey());
                ladders.add(new String[]{String.valueOf(elo), "&8• " + en.getValue().name() + " &e" + elo + " " + KpDuels.tier(elo, games) + " &7" + w + "W " + l + "L"});
            }
            ladders.sort((x, y) -> Integer.parseInt(y[0]) - Integer.parseInt(x[0]));
            for (int i = 0; i < Math.min(6, ladders.size()); i++) duel.add(ladders.get(i)[1]);
            if (ladders.isEmpty()) duel.add("&8No duels yet. &7/queue &8to play.");
            int fk = stat(u, "ffa.kills"), fd = stat(u, "ffa.deaths");
            duel.add("&7FFA: &a" + fk + " &7kills, &c" + fd + " &7deaths");
            int cups = stat(u, "cup-wins");
            if (cups > 0) duel.add("&6Practice Cup wins: &f" + cups);
        }
        m.set(22, named(Material.DIAMOND_SWORD, 1, "&b&lPractice & Duels", duel.toArray(new String[0])), null);
        List<String> h = new ArrayList<>();
        int[] hs = hcf.progress == null ? null : hcf.progress.stats.get(u);
        if (hs != null) {
            h.add("&7Kills: &a" + hs[0] + " &8• &7Deaths: &c" + hs[1]);
            h.add("&7KDR: &f" + KitPvp.kdr(hs[0], hs[1]) + " &8• &7Best streak: &e" + hs[3]);
        } else h.add("&8No HCF stats this map.");
        Player online = Bukkit.getPlayer(u);
        if (online != null && hcf.team(online) != null) h.add("&7Team: &f" + hcf.team(online).name);
        m.set(24, named(Material.DIAMOND_CHESTPLATE, 1, "&4&lHCF", h.toArray(new String[0])), null);
        m.set(38, named(Material.GOLDEN_APPLE, 1, "&a&lAchievements", "&7" + ach.count(u) + " of " + KpAchievements.ALL.size() + " unlocked", "&eClick to see them all"), () -> ach.open(viewer, u, 0));
        m.set(40, named(Material.NAME_TAG, 1, "&e&lTitles", "&7Wear a title you've unlocked.", "&eClick to choose"), viewer.getUniqueId().equals(u) ? () -> ach.openTitles(viewer) : null);
        m.set(42, named(Material.OAK_SIGN, 1, "&6&lLeaderboards", "&7Kills, KDR, streaks, combos, assists,", "&7duel wins, FFA kills and playtime.", "&eClick to open"), () -> openBoards(viewer, "kdr"));
        if (viewer.getUniqueId().equals(u)) {
            m.set(46, named(Material.COMPARATOR, 1, "&7Settings", "&eClick to open"), () -> openSettings(viewer));
            m.set(52, named(Material.WRITABLE_BOOK, 1, "&b&lWeekly quests", "&eClick to open"), () -> weekly.open(viewer));
        }
        m.set(49, named(Material.BARRIER, 1, "&cClose"), viewer::closeInventory);
        viewer.openInventory(m.inv);
    }

    static String hm(long minutes) {
        return minutes >= 60 ? minutes / 60 + "h " + minutes % 60 + "m" : minutes + "m";
    }

    // ================================================================ leaderboards

    record Board(String id, String title, Material icon) {}

    static final List<Board> BOARDS = List.of(new Board("kills", "&cTop kills", Material.DIAMOND_SWORD), new Board("kdr", "&fTop KDR &8(50+ kills)", Material.IRON_SWORD),
            new Board("best", "&6Best streaks", Material.BLAZE_POWDER), new Board("combo", "&eBest combos", Material.FEATHER), new Board("assists", "&aTop assists", Material.LEAD),
            new Board("duels.wins", "&bDuel wins", Material.GOLDEN_SWORD), new Board("ffa.kills", "&5FFA kills", Material.SPLASH_POTION), new Board("playtime", "&dKitPvP playtime", Material.CLOCK),
            new Board("achievements", "&aMost achievements", Material.GOLDEN_APPLE));

    record Row(UUID u, String name, double v) {}

    List<Row> rows(String what) {
        List<Row> out = new ArrayList<>();
        ConfigurationSection pl = kp.statsFile().getConfigurationSection("players");
        Set<String> ids = new HashSet<>();
        if (pl != null) ids.addAll(pl.getKeys(false));
        ConfigurationSection mine = data.getConfigurationSection("players");
        if (mine != null && (what.equals("playtime") || what.equals("achievements"))) ids.addAll(mine.getKeys(false));
        for (String id : ids) {
            UUID u;
            try {
                u = UUID.fromString(id);
            } catch (IllegalArgumentException e) {
                continue;
            }
            double v = switch (what) {
                case "kdr" -> {
                    int k = stat(u, "kills"), d = stat(u, "deaths");
                    yield k < 50 ? 0 : k / (double) Math.max(1, d);
                }
                case "playtime" -> kpMinutes(u);
                case "achievements" -> ach.count(u);
                default -> stat(u, what);
            };
            if (v > 0) out.add(new Row(u, nameOf(u), v));
        }
        out.sort((a, b) -> Double.compare(b.v(), a.v()));
        return out;
    }

    String fmt(String what, double v) {
        return switch (what) {
            case "kdr" -> String.format(Locale.ROOT, "%.2f", v);
            case "playtime" -> hm((long) v);
            default -> String.valueOf((long) v);
        };
    }

    void openBoards(Player p, String sel) {
        Menu m = new Menu(54, "&8Leaderboards");
        frame(m);
        int[] slots = {10, 11, 12, 13, 14, 15, 16, 19, 20};
        Board cur = BOARDS.get(0);
        for (int i = 0; i < BOARDS.size(); i++) {
            Board b = BOARDS.get(i);
            if (b.id().equals(sel)) cur = b;
            m.set(slots[i], named(b.id().equals(sel) ? Material.LIME_DYE : b.icon(), 1, b.title(), b.id().equals(sel) ? "&aShowing" : "&eClick to show"), () -> openBoards(p, b.id()));
        }
        List<Row> rows = rows(cur.id());
        List<String> lines = new ArrayList<>();
        int mine = -1;
        for (int i = 0; i < rows.size(); i++) {
            if (rows.get(i).u().equals(p.getUniqueId())) mine = i;
            if (i < 10) lines.add("&8#" + (i + 1) + " &f" + rows.get(i).name() + " &7" + fmt(cur.id(), rows.get(i).v()));
        }
        if (lines.isEmpty()) lines.add("&7Nobody yet. Be the first!");
        lines.add("");
        lines.add(mine >= 0 ? "&7You: &e#" + (mine + 1) + " &7(" + fmt(cur.id(), rows.get(mine).v()) + ")" : "&7You're not on this board yet.");
        m.set(31, named(cur.icon(), 1, cur.title(), lines.toArray(new String[0])), null);
        m.set(49, named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        m.set(45, named(Material.ARROW, 1, "&7Back to your profile"), () -> openProfile(p, p.getUniqueId()));
        p.openInventory(m.inv);
    }

    // ================================================================ chat: the worn title

    @EventHandler(priority = EventPriority.NORMAL)
    public void onChat(io.papermc.paper.event.player.AsyncChatEvent e) {
        Player p = e.getPlayer();
        if (!kp.in(p)) return;
        String t = wornCache.get(p.getUniqueId());
        if (t == null) return;
        var tagC = EvadeHCF.c("&8[" + t + "&8] ");
        io.papermc.paper.chat.ChatRenderer old = e.renderer();
        e.renderer((src, name, msg, viewer) -> viewer instanceof Player vp && titlesHidden.contains(vp.getUniqueId()) ? old.render(src, name, msg, viewer) : tagC.append(old.render(src, name, msg, viewer)));
    }

    // ================================================================ hooks called by KitPvp

    /** KitPvp.died(): who gets the kill line. The killer and the victim always do; the rest by their setting. */
    boolean seesKill(Player viewer, Player killer, Player victim) {
        return viewer == killer || viewer == victim || wants(viewer, "killmsgs");
    }

    // ================================================================ commands

    @Override
    public boolean onCommand(CommandSender s, Command cmd, String label, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        String l = label.toLowerCase(Locale.ROOT);
        if (l.contains(":")) l = l.substring(l.indexOf(':') + 1);
        command(p, LABELS.contains(l) ? l : cmd.getName().toLowerCase(Locale.ROOT), a);
        return true;
    }

    void command(Player p, String l, String[] a) {
        switch (l) {
            case "profile" -> {
                UUID u = a.length > 0 ? find(a[0]) : p.getUniqueId();
                if (u == null) EvadeHCF.bad(p, "No KitPvP or Practice profile for " + a[0] + ".");
                else openProfile(p, u);
            }
            case "achievements", "achievement", "ach" -> {
                UUID u = a.length > 0 ? find(a[0]) : p.getUniqueId();
                if (u == null) EvadeHCF.bad(p, "Nobody called " + a[0] + " has played KitPvP.");
                else ach.open(p, u, 0);
            }
            case "titles", "title" -> ach.openTitles(p);
            case "settings", "kpsettings" -> openSettings(p);
            case "weekly", "kpweekly" -> weekly.open(p);
            case "kpdaily" -> weekly.openDaily(p);
            case "kotw", "kitoftheweek" -> EvadeHCF.msg(p, "Kit of the Week: " + KitPvp.KITS.get(weekly.kitOfWeek()).name() + " &7(+" + KpWeekly.KOTW_BONUS + "% coins and XP on kills with it, until Monday).");
            case "leaderboards", "lb" -> openBoards(p, a.length > 0 ? a[0].toLowerCase(Locale.ROOT) : "kills");
            case "kpcosmetics" -> shop.open(p);
            default -> EvadeHCF.msg(p, "&f/profile [name]&7, &f/achievements&7, &f/titles&7, &f/settings&7, &f/weekly&7, &f/kptop&7.");
        }
    }

    // ================================================================ menus

    static final class Menu implements InventoryHolder {
        final Inventory inv;
        final Map<Integer, Runnable> actions = new HashMap<>();

        Menu(int size, String title) {
            inv = Bukkit.createInventory(this, size, EvadeHCF.c(title));
        }

        void set(int slot, ItemStack it, Runnable r) {
            inv.setItem(slot, it);
            if (r != null) actions.put(slot, r);
            else actions.remove(slot);
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    static void frame(Menu m) {
        int size = m.inv.getSize();
        for (int i = 0; i < size; i++) {
            int row = i / 9, col = i % 9;
            if (row == 0 || row == size / 9 - 1 || col == 0 || col == 8)
                m.inv.setItem(i, named((row + col) % 2 == 0 ? Material.RED_STAINED_GLASS_PANE : Material.BLACK_STAINED_GLASS_PANE, 1, " "));
        }
    }

    static ItemStack named(Material mat, int n, String name, String... lore) {
        return dress(new ItemStack(mat, Math.max(1, Math.min(64, n))), name, lore);
    }

    static ItemStack dress(ItemStack it, String name, String... lore) {
        ItemMeta im = it.getItemMeta();
        im.displayName(EvadeHCF.c(name).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        List<net.kyori.adventure.text.Component> l = new ArrayList<>();
        for (String s : lore) l.add(EvadeHCF.c(s).decoration(net.kyori.adventure.text.format.TextDecoration.ITALIC, false));
        im.lore(l);
        im.addItemFlags(ItemFlag.values());
        it.setItemMeta(im);
        return it;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu m)) return;
        e.setCancelled(true);
        if (e.getClickedInventory() != e.getView().getTopInventory()) return;
        Runnable r = m.actions.get(e.getRawSlot());
        if (r != null) r.run();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }
}

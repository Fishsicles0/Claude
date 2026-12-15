package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;

/**
 * The weekly side of KitPvP (guide 3.2 "daily and weekly quests", 13 "daily login key"; plan X16):
 * - Weekly quests: three bigger goals each week (Monday 00:00 ET), counted from the stats KitPvP and Practice already
 *   keep, so nothing new is hooked into a fight. Each pays 150 coins and a Rare key, all three an Epic key.
 * - Kit of the Week: one of the seven KitPvP kits gives +25% coins and XP on kills, rotating every Monday.
 * - KitPvP login streak: the first visit to KitPvP each day (ET) gives 20 coins, +5 a day in a row up to 60;
 *   every 7th day in a row adds a Rare key and every 30th an Epic key. Miss a day and it starts again.
 */
final class KpWeekly implements Listener {
    static final ZoneId ET = ZoneId.of("America/New_York");
    static final int KOTW_BONUS = 25;
    private static final LocalDate EPOCH_MONDAY = LocalDate.of(2026, 1, 5);

    /** stat: a kitpvp.yml key, or "xp" (KitPvP XP) or "kpmins" (minutes in KitPvP). */
    record WQ(String id, String stat, int goal, String text, Material icon) {}

    static final List<WQ> POOL = List.of(
            new WQ("kills60", "kills", 60, "Get 60 KitPvP kills", Material.IRON_SWORD),
            new WQ("kills100", "kills", 100, "Get 100 KitPvP kills", Material.DIAMOND_SWORD),
            new WQ("assists25", "assists", 25, "Get 25 assists", Material.LEAD),
            new WQ("duels10", "duels.wins", 10, "Win 10 duels", Material.GOLDEN_SWORD),
            new WQ("duels20", "duels.wins", 20, "Win 20 duels", Material.GOLDEN_SWORD),
            new WQ("ffa30", "ffa.kills", 30, "Get 30 kills in Practice FFA", Material.SPLASH_POTION),
            new WQ("xp2500", "xp", 2500, "Earn 2,500 KitPvP XP", Material.EXPERIENCE_BOTTLE),
            new WQ("time180", "kpmins", 180, "Play 3 hours of KitPvP", Material.CLOCK));

    private final KpPlus pl;

    KpWeekly(KpPlus pl) {
        this.pl = pl;
    }

    static LocalDate today() {
        return LocalDate.now(ET);
    }

    static LocalDate monday() {
        return today().with(DayOfWeek.MONDAY);
    }

    static String weekId() {
        return monday().toString();
    }

    /** This week's three quests: one per stat, picked by the week so everyone gets the same three. */
    static List<WQ> quests() {
        Random r = new Random(monday().toEpochDay() * 6151L);
        List<WQ> pool = new ArrayList<>(POOL);
        Collections.shuffle(pool, r);
        List<WQ> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (WQ q : pool) {
            if (seen.add(q.stat())) out.add(q);
            if (out.size() == 3) break;
        }
        return out;
    }

    /** The Kit of the Week, by weeks since a fixed Monday, so it walks through every kit in turn. */
    String kitOfWeek() {
        List<String> ids = new ArrayList<>(KitPvp.KITS.keySet());
        String forced = pl.hcf.getConfig().getString("kitpvp-plus.kit-of-the-week", "");
        if (forced != null && ids.contains(forced)) return forced;
        long w = ChronoUnit.WEEKS.between(EPOCH_MONDAY, monday());
        return ids.get((int) Math.floorMod(w, ids.size()));
    }

    /** KpExtras.onKill: the extra percent of coins and XP for this kill (Kit of the Week). */
    int bonusPct(Player killer) {
        if (!pl.hcf.getConfig().getBoolean("kitpvp-plus.kit-of-the-week-enabled", true)) return 0;
        String kit = pl.kp.kitOf(killer);
        return kit != null && kit.equals(kitOfWeek()) ? KOTW_BONUS : 0;
    }

    private long value(UUID u, String stat) {
        return switch (stat) {
            case "xp" -> pl.ex.xp(u);
            case "kpmins" -> pl.kpMinutes(u);
            default -> pl.stat(u, stat);
        };
    }

    private String wk(UUID u, String rest) {
        return pl.k(u, "weekly." + weekId() + "." + rest);
    }

    long progress(UUID u, WQ q) {
        if (!pl.data.contains(wk(u, "base." + q.stat()))) return 0;
        return Math.max(0, value(u, q.stat()) - pl.data.getLong(wk(u, "base." + q.stat())));
    }

    /** Called every 10 s by KpPlus for players in KitPvP or the hub. */
    void check(Player p) {
        UUID u = p.getUniqueId();
        List<WQ> qs = quests();
        if (!pl.data.contains(pl.k(u, "weekly." + weekId()))) {
            pl.data.set(pl.k(u, "weekly"), null); // drop old weeks
            for (WQ q : qs) pl.data.set(wk(u, "base." + q.stat()), value(u, q.stat()));
            pl.save();
            return;
        }
        boolean any = false;
        for (WQ q : qs) {
            if (!pl.data.contains(wk(u, "base." + q.stat()))) pl.data.set(wk(u, "base." + q.stat()), value(u, q.stat()));
            if (pl.data.getBoolean(wk(u, "done." + q.id()), false) || progress(u, q) < q.goal()) continue;
            pl.data.set(wk(u, "done." + q.id()), true);
            pl.ex.addCoins(u, 150);
            pl.ex.giveKey(u, KpExtras.Key.RARE, 1);
            any = true;
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.1f);
            EvadeHCF.msg(p, "&b&lWeekly quest done: &f" + q.text() + " &7(+150 coins, Rare Key)");
            boolean all = true;
            for (WQ o : qs) if (!pl.data.getBoolean(wk(u, "done." + o.id()), false)) all = false;
            if (all) {
                pl.ex.giveKey(u, KpExtras.Key.EPIC, 1);
                EvadeHCF.msg(p, "&6&lAll weekly quests done! &7Bonus: an &5&lEpic Key&7. New ones on Monday.");
            }
        }
        if (any) {
            pl.ex.save();
            pl.save();
        }
    }

    void open(Player p) {
        UUID u = p.getUniqueId();
        check(p);
        KpPlus.Menu m = new KpPlus.Menu(45, "&8Weekly quests");
        KpPlus.frame(m);
        long days = ChronoUnit.DAYS.between(today(), monday().plusWeeks(1));
        m.set(4, KpPlus.named(Material.WRITABLE_BOOK, 1, "&b&lWeekly quests", "&7Three bigger goals, new every Monday (ET).", "&7Each: &e150 coins &7+ &9Rare Key&7. All three: &5Epic Key&7.",
                "&7New quests in &f" + days + " day" + (days == 1 ? "" : "s") + "&7."), null);
        int[] slots = {20, 22, 24};
        List<WQ> qs = quests();
        for (int i = 0; i < qs.size(); i++) {
            WQ q = qs.get(i);
            long have = Math.min(q.goal(), progress(u, q));
            boolean done = pl.data.getBoolean(wk(u, "done." + q.id()), false);
            m.set(slots[i], KpPlus.named(done ? Material.LIME_DYE : q.icon(), 1, (done ? "&a&l✔ " : "&b&l") + q.text(),
                    KpAchievements.bar(have, q.goal()) + " &7" + have + "/" + q.goal(), "&7Counts from when you first played this week."), null);
        }
        String kit = kitOfWeek();
        m.set(31, KpPlus.named(KitPvp.KITS.get(kit).icon(), 1, "&6&lKit of the Week: " + KitPvp.KITS.get(kit).name(), "&7Kills with it give &e+" + KOTW_BONUS + "% &7coins and XP.", "&7A new kit every Monday."), null);
        m.set(40, KpPlus.named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    // ================================================================ login streak

    @EventHandler
    public void onWorld(PlayerChangedWorldEvent e) {
        if (KitPvp.WORLD.equals(e.getPlayer().getWorld().getName())) later(e.getPlayer());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        later(e.getPlayer());
    }

    private void later(Player p) {
        Bukkit.getScheduler().runTaskLater(pl.hcf, () -> {
            if (p.isOnline() && KitPvp.WORLD.equals(p.getWorld().getName())) login(p);
        }, 60L);
    }

    void login(Player p) {
        if (!pl.hcf.getConfig().getBoolean("kitpvp-plus.login-streak", true)) return;
        UUID u = p.getUniqueId();
        String last = pl.data.getString(pl.k(u, "login.last"));
        LocalDate t = today();
        if (t.toString().equals(last)) return;
        int streak = last != null && LocalDate.parse(last).plusDays(1).equals(t) ? pl.data.getInt(pl.k(u, "login.streak"), 0) + 1 : 1;
        int coins = 20 + 5 * Math.min(streak - 1, 8);
        pl.data.set(pl.k(u, "login.last"), t.toString());
        pl.data.set(pl.k(u, "login.streak"), streak);
        pl.data.set(pl.k(u, "login.best"), Math.max(streak, pl.data.getInt(pl.k(u, "login.best"), 0)));
        pl.ex.addCoins(u, coins);
        StringBuilder extra = new StringBuilder();
        if (streak % 30 == 0) {
            pl.ex.giveKey(u, KpExtras.Key.EPIC, 1);
            extra.append(" &7and an &5&lEpic Key");
        } else if (streak % 7 == 0) {
            pl.ex.giveKey(u, KpExtras.Key.RARE, 1);
            extra.append(" &7and a &9&lRare Key");
        }
        pl.ex.save();
        pl.save();
        p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f, 1.5f);
        if (pl.wants(p, "login") || extra.length() > 0)
            EvadeHCF.msg(p, "&d&lDaily reward: &e+" + coins + " coins" + extra + " &8(day " + streak + " in a row, &f/kpdaily&8)");
        EvadeHCF.msg(p, "Kit of the Week: " + KitPvp.KITS.get(kitOfWeek()).name() + " &7(+" + KOTW_BONUS + "% coins and XP). Weekly quests: &f/weekly");
    }

    void openDaily(Player p) {
        UUID u = p.getUniqueId();
        int streak = pl.data.getInt(pl.k(u, "login.streak"), 0);
        String last = pl.data.getString(pl.k(u, "login.last"));
        boolean alive = last != null && !LocalDate.parse(last).plusDays(1).isBefore(today());
        if (!alive) streak = 0;
        KpPlus.Menu m = new KpPlus.Menu(36, "&8KitPvP daily reward");
        KpPlus.frame(m);
        m.set(4, KpPlus.named(Material.CLOCK, 1, "&d&lDay " + streak + " in a row", "&7Your first visit to KitPvP each day pays out.", "&7Best streak: &f" + pl.data.getInt(pl.k(u, "login.best"), 0),
                today().toString().equals(last) ? "&aToday's reward: claimed" : "&eToday's reward: waiting (join KitPvP)"), null);
        int base = streak - ((streak - 1) % 7 + 7) % 7; // first day of this 7-day row
        if (streak == 0) base = 1;
        for (int i = 0; i < 7; i++) {
            int day = base + i;
            int c = 20 + 5 * Math.min(day - 1, 8);
            String key = day % 30 == 0 ? "&5Epic Key" : day % 7 == 0 ? "&9Rare Key" : null;
            boolean got = day <= streak;
            m.set(19 + i, KpPlus.named(got ? Material.LIME_STAINED_GLASS_PANE : key != null ? Material.TRIPWIRE_HOOK : Material.PAPER, Math.min(64, day), (got ? "&a" : "&f") + "Day " + day,
                    "&e" + c + " coins" + (key != null ? " &7+ " + key : ""), got ? "&aClaimed" : "&7Coming up"), null);
        }
        m.set(31, KpPlus.named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }
}

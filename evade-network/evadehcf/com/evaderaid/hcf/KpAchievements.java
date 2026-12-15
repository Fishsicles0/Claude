package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.function.ToIntBiFunction;

/**
 * Achievements and titles for KitPvP and Practice (guide 13: "titles, achievements"). Every achievement reads the
 * stats the modes already keep (kitpvp.yml, levels, Elo), so nothing new is hooked into a fight and old progress
 * counts the moment this goes live. Unlocking pays coins (and a key for the big ones) and some give a chat title
 * you can wear in KitPvP. Titles are cosmetic and can only be earned, never bought.
 */
final class KpAchievements {
    /** need: the value to reach; value: how far the player is (from their stats). */
    record Ach(String id, String cat, String name, String about, Material icon, int need, ToIntBiFunction<KpPlus, UUID> value, int coins, KpExtras.Key key, String title) {}

    private static ToIntBiFunction<KpPlus, UUID> st(String key) {
        return (pl, u) -> pl.stat(u, key);
    }

    private static int mastered(KpPlus pl, UUID u, int lvl) {
        int n = 0;
        for (String kit : KitPvp.KITS.keySet()) if (KitPvp.mastery(pl.stat(u, "mastery." + kit)) >= lvl) n++;
        return n;
    }

    private static int rankedLadders(KpPlus pl, UUID u) {
        int n = 0;
        for (String kit : KpDuels.RANKED_KITS) if (pl.stat(u, "duels." + kit + ".games") >= 10) n++;
        return n;
    }

    static final List<Ach> ALL = List.of(
            // KitPvP
            new Ach("kills_1", "KitPvP", "&fFirst Blood", "Get your first KitPvP kill.", Material.WOODEN_SWORD, 1, st("kills"), 10, null, null),
            new Ach("kills_50", "KitPvP", "&fBrawler", "Get 50 KitPvP kills.", Material.STONE_SWORD, 50, st("kills"), 50, null, null),
            new Ach("kills_250", "KitPvP", "&cWarrior", "Get 250 KitPvP kills.", Material.IRON_SWORD, 250, st("kills"), 150, KpExtras.Key.RARE, "&cWarrior"),
            new Ach("kills_1000", "KitPvP", "&4Slayer", "Get 1,000 KitPvP kills.", Material.DIAMOND_SWORD, 1000, st("kills"), 400, KpExtras.Key.EPIC, "&4Slayer"),
            new Ach("kills_5000", "KitPvP", "&4&lReaper", "Get 5,000 KitPvP kills.", Material.NETHERITE_SWORD, 5000, st("kills"), 1000, KpExtras.Key.LEGENDARY, "&4&lReaper"),
            new Ach("streak_5", "KitPvP", "&6On Fire", "Reach a 5 kill streak.", Material.BLAZE_POWDER, 5, st("best"), 30, null, null),
            new Ach("streak_10", "KitPvP", "&6Unstoppable", "Reach a 10 kill streak.", Material.FIRE_CHARGE, 10, st("best"), 100, KpExtras.Key.RARE, "&6Unstoppable"),
            new Ach("streak_25", "KitPvP", "&6&lGodlike", "Reach a 25 kill streak.", Material.NETHER_STAR, 25, st("best"), 400, KpExtras.Key.EPIC, "&6&lGodlike"),
            new Ach("combo_5", "KitPvP", "&eCombo Starter", "Land a 5 hit combo.", Material.FEATHER, 5, st("combo"), 20, null, null),
            new Ach("combo_10", "KitPvP", "&eCombo King", "Land a 10 hit combo.", Material.RABBIT_FOOT, 10, st("combo"), 100, null, "&eCombo King"),
            new Ach("combo_15", "KitPvP", "&e&lUntouchable", "Land a 15 hit combo.", Material.PHANTOM_MEMBRANE, 15, st("combo"), 250, KpExtras.Key.RARE, "&e&lUntouchable"),
            new Ach("assists_100", "KitPvP", "&aWingman", "Get 100 assists.", Material.LEAD, 100, st("assists"), 100, null, "&aWingman"),
            new Ach("all_kits", "KitPvP", "&bJack of All Kits", "Get a kill with every KitPvP kit.", Material.CHEST, KitPvp.KITS.size(), (pl, u) -> {
                int n = 0;
                for (String kit : KitPvp.KITS.keySet()) if (pl.stat(u, "mastery." + kit) > 0) n++;
                return n;
            }, 75, KpExtras.Key.COMMON, null),
            new Ach("master_1", "KitPvP", "&dKit Master", "Max out the mastery of one kit.", Material.ENCHANTED_BOOK, 1, (pl, u) -> mastered(pl, u, 10), 200, KpExtras.Key.RARE, "&dKit Master"),
            new Ach("master_all", "KitPvP", "&d&lArsenal", "Max out the mastery of every kit.", Material.ENCHANTING_TABLE, KitPvp.KITS.size(), (pl, u) -> mastered(pl, u, 10), 1000, KpExtras.Key.LEGENDARY, "&d&lArsenal"),
            new Ach("level_10", "Levels", "&bRising", "Reach KitPvP level 10.", Material.EXPERIENCE_BOTTLE, 10, (pl, u) -> pl.ex.level(u), 25, null, null),
            new Ach("level_50", "Levels", "&bVeteran", "Reach KitPvP level 50.", Material.EXPERIENCE_BOTTLE, 50, (pl, u) -> pl.ex.level(u), 150, null, "&bVeteran"),
            new Ach("level_100", "Levels", "&b&lCenturion", "Reach KitPvP level 100.", Material.EXPERIENCE_BOTTLE, 100, (pl, u) -> pl.ex.level(u), 500, KpExtras.Key.EPIC, "&b&lCenturion"),
            new Ach("prestige_5", "Levels", "&6&lAscended", "Reach prestige 5.", Material.BEACON, 5, (pl, u) -> pl.kp.prestige == null ? 0 : pl.kp.prestige.stars(u), 1500, KpExtras.Key.LEGENDARY, "&6&lAscended"),
            new Ach("hours_10", "Levels", "&7Regular", "Spend 10 hours in KitPvP.", Material.CLOCK, 600, (pl, u) -> (int) pl.kpMinutes(u), 100, null, "&7Regular"),
            // Practice
            new Ach("duel_1", "Practice", "&fFirst Duel Win", "Win a duel.", Material.GOLDEN_SWORD, 1, st("duels.wins"), 10, null, null),
            new Ach("duel_50", "Practice", "&bDuelist", "Win 50 duels.", Material.GOLDEN_SWORD, 50, st("duels.wins"), 100, KpExtras.Key.RARE, "&bDuelist"),
            new Ach("duel_250", "Practice", "&b&lGladiator", "Win 250 duels.", Material.DIAMOND_SWORD, 250, st("duels.wins"), 400, KpExtras.Key.EPIC, "&b&lGladiator"),
            new Ach("dstreak_10", "Practice", "&3Streaker", "Win 10 duels in a row.", Material.SPECTRAL_ARROW, 10, st("duels.beststreak"), 200, KpExtras.Key.RARE, "&3Streaker"),
            new Ach("elo_gold", "Practice", "&6Gold Division", "Reach Gold (1075 Elo) on a ranked ladder.", Material.GOLD_INGOT, 1075, (pl, u) -> pl.bestElo(u), 75, null, null),
            new Ach("elo_diamond", "Practice", "&5Diamond Division", "Reach Diamond (1300 Elo) on a ranked ladder.", Material.DIAMOND, 1300, (pl, u) -> pl.bestElo(u), 250, KpExtras.Key.EPIC, "&5Diamond"),
            new Ach("elo_master", "Practice", "&c&lMaster Division", "Reach Master (1450 Elo) on a ranked ladder.", Material.NETHERITE_INGOT, 1450, (pl, u) -> pl.bestElo(u), 600, KpExtras.Key.LEGENDARY, "&c&lMaster"),
            new Ach("ladders_5", "Practice", "&aAll-Rounder", "Finish placements on 5 ranked ladders.", Material.BOOKSHELF, 5, KpAchievements::rankedLadders, 200, KpExtras.Key.RARE, "&aAll-Rounder"),
            new Ach("ffa_100", "Practice", "&5FFA Shark", "Get 100 kills in Practice FFA.", Material.SPLASH_POTION, 100, st("ffa.kills"), 150, null, "&5FFA Shark"),
            new Ach("cup_1", "Practice", "&6&lCup Winner", "Win the daily Practice Cup.", Material.GOLDEN_HELMET, 1, st("cup-wins"), 300, KpExtras.Key.EPIC, "&6&lCup Winner"));

    static Ach of(String id) {
        for (Ach a : ALL) if (a.id().equals(id)) return a;
        return null;
    }

    private final KpPlus pl;

    KpAchievements(KpPlus pl) {
        this.pl = pl;
    }

    boolean has(UUID u, Ach a) {
        return pl.data.getLong(pl.k(u, "ach." + a.id()), 0) > 0;
    }

    int count(UUID u) {
        int n = 0;
        for (Ach a : ALL) if (has(u, a)) n++;
        return n;
    }

    /** Unlocks anything newly reached. The first run for a player who already had progress unlocks it quietly in one line. */
    void check(Player p) {
        UUID u = p.getUniqueId();
        boolean first = !pl.data.contains(pl.k(u, "ach-seen"));
        List<Ach> got = new ArrayList<>();
        for (Ach a : ALL) {
            if (has(u, a)) continue;
            int v;
            try {
                v = a.value().applyAsInt(pl, u);
            } catch (Throwable t) {
                continue;
            }
            if (v >= a.need()) got.add(a);
        }
        pl.data.set(pl.k(u, "ach-seen"), true);
        if (got.isEmpty()) return;
        long now = System.currentTimeMillis();
        int coins = 0;
        for (Ach a : got) {
            pl.data.set(pl.k(u, "ach." + a.id()), now);
            coins += a.coins();
            if (a.key() != null) pl.ex.giveKey(u, a.key(), 1);
        }
        pl.ex.addCoins(u, coins);
        pl.ex.save();
        pl.save();
        if (first && got.size() > 1) {
            EvadeHCF.msg(p, "&a&lAchievements! &7Your past play unlocked &f" + got.size() + " &7achievements (&e+" + coins + " coins&7). &f/achievements");
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
            return;
        }
        for (Ach a : got) {
            p.showTitle(net.kyori.adventure.title.Title.title(EvadeHCF.c("&a&lACHIEVEMENT"), EvadeHCF.c(a.name()),
                    net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(150), java.time.Duration.ofMillis(1800), java.time.Duration.ofMillis(400))));
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.7f, 1.2f);
            EvadeHCF.msg(p, "&a&lAchievement: " + a.name() + " &7- " + a.about() + " &e+" + a.coins() + " coins"
                    + (a.key() != null ? " &7and a " + a.key().color + a.key().title + " Key" : "") + (a.title() != null ? " &7and the title &8[" + a.title() + "&8] &7(&f/titles&7)" : ""));
            if (a.coins() >= 150)
                for (Player o : Bukkit.getOnlinePlayers())
                    if (o != p && KitPvp.realm(o.getWorld()) && pl.wants(o, "achtoasts"))
                        o.sendMessage(EvadeHCF.c("&a&lACHIEVEMENT &8» &f" + p.getName() + " &7unlocked " + a.name() + "&7."));
        }
    }

    // ================================================================ titles

    /** The title the player wears, if they still own it. */
    String worn(UUID u) {
        String id = pl.data.getString(pl.k(u, "title"));
        if (id == null) return null;
        String t = titleById(u, id);
        return t;
    }

    String titleOf(UUID u) {
        return worn(u);
    }

    private String titleById(UUID u, String id) {
        if (id.startsWith("shop:")) return pl.shop.ownedTitle(u, id.substring(5));
        if (id.startsWith("vote:")) return Votes.instance == null ? null : Votes.instance.ownedTitle(u, id.substring(5));
        Ach a = of(id);
        return a != null && a.title() != null && has(u, a) ? a.title() : null;
    }

    void openTitles(Player p) {
        UUID u = p.getUniqueId();
        KpPlus.Menu m = new KpPlus.Menu(54, "&8Your titles");
        KpPlus.frame(m);
        String cur = pl.data.getString(pl.k(u, "title"));
        m.set(4, KpPlus.named(Material.NAME_TAG, 1, "&e&lTitles", "&7Shown in front of your name in KitPvP chat.", "&7Earn them from achievements, or buy", "&7cosmetic ones with coins in &f/kpcosmetics&7."), null);
        int s = 10;
        List<String[]> owned = new ArrayList<>();
        for (Ach a : ALL) if (a.title() != null) owned.add(new String[]{a.id(), a.title(), has(u, a) ? "1" : "0", "&7From: " + a.name() + " &8(" + a.about() + ")"});
        for (KpCosmeticShop.Item it : KpCosmeticShop.ITEMS)
            if (it.type().equals("title")) owned.add(new String[]{"shop:" + it.id(), it.value(), pl.shop.owns(u, it) ? "1" : "0", "&7From the coin shop (" + it.price() + " coins)"});
        if (Votes.instance != null) for (String[] t : Votes.TITLES)
            owned.add(new String[]{"vote:" + t[0], t[1], Votes.instance.owns(u, t[0]) ? "1" : "0", "&7From voting: " + t[2] + " &8(/vote)"});
        owned.sort((x, y) -> y[2].compareTo(x[2])); // titles you own first, so they never fall off a full page
        for (String[] t : owned) {
            if (s >= 44) break;
            boolean have = t[2].equals("1"), on = t[0].equals(cur);
            m.set(s, KpPlus.named(have ? (on ? Material.LIME_DYE : Material.NAME_TAG) : Material.GRAY_DYE, 1, "&8[" + t[1] + "&8]" + (on ? " &a&l(WEARING)" : ""), t[3],
                    have ? (on ? "&eClick to take off" : "&eClick to wear") : "&cLocked"), have ? () -> {
                pl.data.set(pl.k(u, "title"), on ? null : t[0]);
                pl.save();
                pl.refreshChat(u);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.7f, 1.2f);
                openTitles(p);
            } : null);
            s += s % 9 == 7 ? 3 : 1;
        }
        m.set(49, KpPlus.named(Material.BARRIER, 1, "&cClose"), p::closeInventory);
        p.openInventory(m.inv);
    }

    // ================================================================ the list

    void open(Player viewer, UUID u, int page) {
        String name = pl.nameOf(u);
        KpPlus.Menu m = new KpPlus.Menu(54, "&8Achievements: " + name);
        KpPlus.frame(m);
        m.set(4, KpPlus.named(Material.GOLDEN_APPLE, 1, "&a&l" + count(u) + "&7/" + ALL.size() + " &a&lunlocked", "&7KitPvP and Practice achievements.", "&7They count your past play too."), null);
        int per = 28, from = page * per;
        int s = 10;
        for (int i = from; i < Math.min(ALL.size(), from + per); i++) {
            Ach a = ALL.get(i);
            boolean have = has(u, a);
            int v;
            try {
                v = Math.min(a.need(), a.value().applyAsInt(pl, u));
            } catch (Throwable t) {
                v = 0;
            }
            List<String> lore = new ArrayList<>();
            lore.add("&8" + a.cat());
            lore.add("&7" + a.about());
            lore.add(have ? "&a&lUNLOCKED" : bar(v, a.need()) + " &7" + v + "/" + a.need());
            lore.add("&7Reward: &e" + a.coins() + " coins" + (a.key() != null ? " &7+ " + a.key().color + a.key().title + " Key" : ""));
            if (a.title() != null) lore.add("&7Title: &8[" + a.title() + "&8]");
            m.set(s, KpPlus.named(have ? a.icon() : Material.GRAY_DYE, 1, (have ? "&a✔ " : "&7") + EvadeHCF.strip(a.name()), lore.toArray(new String[0])), null);
            s += s % 9 == 7 ? 3 : 1;
        }
        if (page > 0) m.set(45, KpPlus.named(Material.ARROW, 1, "&7Previous page"), () -> open(viewer, u, page - 1));
        if (from + per < ALL.size()) m.set(53, KpPlus.named(Material.ARROW, 1, "&7Next page"), () -> open(viewer, u, page + 1));
        m.set(49, KpPlus.named(Material.BARRIER, 1, "&cClose"), viewer::closeInventory);
        viewer.openInventory(m.inv);
    }

    static String bar(long have, long of) {
        int filled = (int) Math.round(12.0 * have / Math.max(1, of));
        filled = Math.max(0, Math.min(12, filled));
        return "&a" + "|".repeat(filled) + "&8" + "|".repeat(12 - filled);
    }
}

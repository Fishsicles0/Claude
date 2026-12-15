package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.PlayerDeathEvent;

import java.io.File;
import java.io.IOException;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.IsoFields;
import java.util.*;

/**
 * Weekly team quests: every Monday three quests are drawn for the week. Each team that finishes one gets team points
 * and a Common key for every member online when it finishes (members offline get it in their /claim mailbox).
 */
final class TeamQuests implements Listener {

    record Quest(String id, String text, int goal) {}

    static final List<Quest> POOL = List.of(
            new Quest("koth", "Cap a KOTH", 1),
            new Quest("stairway", "Win Stairway to Heaven", 1),
            new Quest("dtc", "Win Destroy the Core", 1),
            new Quest("kills", "Get 50 kills as a team", 50),
            new Quest("wart", "Harvest 256 nether wart", 256),
            new Quest("diamonds", "Mine 128 diamond ore", 128),
            new Quest("iron", "Mine 512 iron ore", 512));

    private final EvadeHCF hcf;
    private final File file;
    private YamlConfiguration data;

    TeamQuests(EvadeHCF hcf) {
        this.hcf = hcf;
        this.file = new File(hcf.getDataFolder(), "teamquests.yml");
        this.data = YamlConfiguration.loadConfiguration(file);
    }

    private static String week() {
        ZonedDateTime et = ZonedDateTime.now(ZoneId.of("America/New_York"));
        return et.get(IsoFields.WEEK_BASED_YEAR) + "-W" + et.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR);
    }

    /** This week's three quests, drawn the first time they're needed each week (seeded by the week, so a restart keeps them). */
    List<Quest> current() {
        String w = week();
        if (!w.equals(data.getString("week"))) {
            List<Quest> pool = new ArrayList<>(POOL);
            Collections.shuffle(pool, new Random(w.hashCode() * 31L + hcf.sotwEnd));
            data = new YamlConfiguration();
            data.set("week", w);
            data.set("picks", pool.subList(0, 3).stream().map(Quest::id).toList());
            save();
        }
        List<Quest> out = new ArrayList<>();
        for (String id : data.getStringList("picks"))
            for (Quest q : POOL) if (q.id.equals(id)) out.add(q);
        return out;
    }

    private void save() {
        try {
            data.save(file);
        } catch (IOException ignored) {
        }
    }

    /** Progress for a team. Called from the event hooks (KOTH, Stairway, Core) and the listeners below. */
    void add(Team t, String id, int n) {
        if (t == null || hcf.sotw() || hcf.eotw) return;
        Quest q = null;
        for (Quest c : current()) if (c.id.equals(id)) q = c;
        if (q == null) return;
        String key = "teams." + t.id + "." + id;
        int before = data.getInt(key);
        if (before >= q.goal) return;
        int now = Math.min(q.goal, before + n);
        data.set(key, now);
        save();
        if (now >= q.goal) finish(t, q);
        else if (q.goal >= 50 && now * 4 / q.goal > before * 4 / q.goal) // a note at 25, 50, 75%
            tell(t, "&6&lTEAM QUEST &7" + q.text + ": &f" + now + "/" + q.goal);
    }

    private void finish(Team t, Quest q) {
        int pts = hcf.getConfig().getInt("team-quests.points", 10);
        hcf.extras.points.merge(t.id, pts, Integer::sum);
        for (UUID u : t.members.keySet()) {
            Player m = Bukkit.getPlayer(u);
            if (m != null) hcf.spawnExtras.giveKey(m, 0, 1, "Team quest: " + q.text);
        }
        tell(t, "&6&lTEAM QUEST DONE &f" + q.text + " &7(+" + pts + " team points, a Common key each for everyone online)");
        Bukkit.broadcast(EvadeHCF.c("&6&lTEAM QUEST &c" + t.name + " &7finished &f" + q.text + "&7."));
        hcf.save();
    }

    private void tell(Team t, String msg) {
        for (UUID u : t.members.keySet()) {
            Player m = Bukkit.getPlayer(u);
            if (m != null) EvadeHCF.msg(m, msg);
        }
    }

    /** /f quests */
    void show(Player p) {
        Team t = hcf.team(p);
        ZonedDateTime et = ZonedDateTime.now(ZoneId.of("America/New_York"));
        ZonedDateTime next = et.with(java.time.temporal.TemporalAdjusters.next(DayOfWeek.MONDAY)).withHour(0).withMinute(0).withSecond(0);
        p.sendMessage(EvadeHCF.c("&4&m        &r &6&lᴛᴇᴀᴍ Qᴜᴇꜱᴛꜱ &7(new ones in " + EvadeHCF.time(java.time.Duration.between(et, next).getSeconds()) + ") &4&m        "));
        for (Quest q : current()) {
            int n = t == null ? 0 : data.getInt("teams." + t.id + "." + q.id);
            p.sendMessage(EvadeHCF.c(" " + (n >= q.goal ? "&a✔ &7&m" : "&e• &f") + q.text + "&r &8(" + n + "/" + q.goal + ")"));
        }
        p.sendMessage(EvadeHCF.c(" &7Each one: &f+" + hcf.getConfig().getInt("team-quests.points", 10) + " team points &7and a &fCommon key &7for every member online."));
        if (t == null) p.sendMessage(EvadeHCF.c(" &cJoin or make a team (&f/f create&c) to take part."));
    }

    // ---------------------------------------------------------------- listeners

    @EventHandler(priority = EventPriority.MONITOR)
    public void onKill(PlayerDeathEvent e) {
        Player v = e.getEntity(), k = v.getKiller();
        if (k == null || k == v || !v.getWorld().equals(hcf.world())) return;
        Team kt = hcf.team(k);
        if (kt == null || kt == hcf.team(v)) return;
        if (k.getAddress() != null && v.getAddress() != null && k.getAddress().getAddress().equals(v.getAddress().getAddress())) return;
        add(kt, "kills", 1);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Player p = e.getPlayer();
        Block b = e.getBlock();
        if (!b.getWorld().equals(hcf.world())) return;
        Material m = b.getType();
        String id = switch (m) {
            case DIAMOND_ORE, DEEPSLATE_DIAMOND_ORE -> "diamonds";
            case IRON_ORE, DEEPSLATE_IRON_ORE -> "iron";
            case NETHER_WART -> b.getBlockData() instanceof Ageable a && a.getAge() >= a.getMaximumAge() ? "wart" : null;
            default -> null;
        };
        if (id == null) return;
        // silk-touched ore can be placed and mined again, so it doesn't count
        if (!id.equals("wart") && p.getInventory().getItemInMainHand().containsEnchantment(Enchantment.SILK_TOUCH)) return;
        add(hcf.team(p), id, 1);
    }
}

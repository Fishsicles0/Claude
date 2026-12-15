package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.*;

/**
 * K54: KitPvP seasons. A separate season ledger (kpseasons.yml) counts kills for the current season; lifetime stats,
 * levels and coins are never touched, so nobody loses progress. When a season ends (kitpvp-seasons.days, 90) the top
 * three get coins and a place in the archive, and a new season starts. Off until kitpvp-seasons.enabled is true.
 */
final class KpSeasons {
    private final EvadeHCF hcf;
    private final KitPvp kp;
    private final File file;
    private final YamlConfiguration y;
    private boolean dirty;

    KpSeasons(EvadeHCF hcf, KitPvp kp) {
        this.hcf = hcf;
        this.kp = kp;
        file = new File(hcf.getDataFolder(), "kpseasons.yml");
        y = YamlConfiguration.loadConfiguration(file);
        Bukkit.getScheduler().runTaskTimer(hcf, this::tick, 20L * 60, 20L * 60);
    }

    boolean enabled() {
        return hcf.getConfig().getBoolean("kitpvp-seasons.enabled", false);
    }

    private long length() {
        return Math.max(7, hcf.getConfig().getInt("kitpvp-seasons.days", 90)) * 86_400_000L;
    }

    private int number() {
        return y.getInt("season", 1);
    }

    private long endsAt() {
        if (!y.contains("started")) {
            y.set("started", System.currentTimeMillis());
            dirty = true;
        }
        return y.getLong("started") + length();
    }

    void kill(Player k, Player v) {
        if (!enabled()) return;
        if (Collector.ipKey(k).equals(Collector.ipKey(v))) return; // same connection: not a season kill
        endsAt();
        String b = "players." + k.getUniqueId();
        y.set(b + ".kills", y.getInt(b + ".kills") + 1);
        y.set(b + ".name", k.getName());
        dirty = true;
    }

    private List<Map.Entry<String, Integer>> top(int n) {
        ConfigurationSection pl = y.getConfigurationSection("players");
        List<Map.Entry<String, Integer>> l = new ArrayList<>();
        if (pl != null) for (String id : pl.getKeys(false)) l.add(Map.entry(id, pl.getInt(id + ".kills")));
        l.sort((a, b) -> b.getValue() - a.getValue());
        return l.subList(0, Math.min(n, l.size()));
    }

    private void tick() {
        practiceMonth();
        if (!enabled()) {
            if (dirty) save();
            return;
        }
        if (System.currentTimeMillis() >= endsAt()) roll();
        else if (dirty) save();
    }

    private void roll() {
        int s = number();
        int[] prize = {500, 300, 150};
        List<Map.Entry<String, Integer>> t = top(3);
        StringBuilder sb = new StringBuilder("&c&lKITPVP SEASON " + s + " IS OVER");
        for (int i = 0; i < t.size(); i++) {
            var e = t.get(i);
            if (e.getValue() <= 0) break;
            String name = y.getString("players." + e.getKey() + ".name", "?");
            y.set("archive." + s + "." + (i + 1), name + " (" + e.getValue() + " kills)");
            try {
                if (kp.extras != null) kp.extras.addCoins(UUID.fromString(e.getKey()), prize[i]);
            } catch (IllegalArgumentException ignored) {
            }
            sb.append("\n&7").append(i + 1).append(". &f").append(name).append(" &8- &a").append(e.getValue()).append(" kills &e+").append(prize[i]).append(" coins");
        }
        y.set("players", null);
        y.set("season", s + 1);
        y.set("started", System.currentTimeMillis());
        save();
        Bukkit.broadcast(EvadeHCF.c(sb + "\n&7Season " + (s + 1) + " starts now. Your levels and lifetime stats stay."));
    }

    void command(CommandSender s) {
        if (!enabled()) {
            EvadeHCF.msg(s, "KitPvP seasons aren't running yet.");
            return;
        }
        long left = endsAt() - System.currentTimeMillis();
        s.sendMessage(EvadeHCF.c("&c&lKITPVP SEASON " + number() + " &8» &7ends in &f" + Math.max(0, left / 86_400_000L) + "d " + Math.max(0, left / 3_600_000L % 24) + "h"));
        int n = 0;
        for (var e : top(10)) {
            if (e.getValue() <= 0) break;
            s.sendMessage(EvadeHCF.c("&7" + ++n + ". &f" + y.getString("players." + e.getKey() + ".name", "?") + " &8- &a" + e.getValue() + " &7kills"));
        }
        if (n == 0) s.sendMessage(EvadeHCF.c("&7No kills this season yet."));
        ConfigurationSection ar = y.getConfigurationSection("archive");
        if (ar != null) for (String past : ar.getKeys(false))
            s.sendMessage(EvadeHCF.c("&8Season " + past + " champion: &f" + ar.getString(past + ".1", "?")));
    }

    // ---------------------------------------------------------------- Practice monthly champions (no Elo reset)

    /** On the first check of each new month (ET), the top 3 of every ranked ladder go into the record. Elo stays as it is. */
    private void practiceMonth() {
        if (kp.duels == null) return;
        var now = java.time.LocalDate.now(hcf.extras == null ? java.time.ZoneId.of("America/New_York") : hcf.extras.zone);
        String last = y.getString("practice-last-month");
        String thisMonth = now.toString().substring(0, 7);
        if (last == null) { // first run: start counting from this month
            y.set("practice-last-month", thisMonth);
            dirty = true;
            return;
        }
        if (last.equals(thisMonth)) return;
        String month = last; // the month that just ended, as stored
        StringBuilder sb = new StringBuilder("&d&lPRACTICE &8» &7Champions for &f" + month + "&7:");
        boolean any = false;
        for (String kit : new TreeSet<>(KpDuels.RANKED_KITS)) {
            var top = kp.duels.monthTop(kit, 3, month, 10); // 10+ ranked games that month
            if (top.isEmpty() || !KpDuels.KITS.containsKey(kit)) continue;
            List<String> l = new ArrayList<>();
            for (var e : top) l.add(e.getKey() + " (" + e.getValue() + ")");
            y.set("practice-months." + month + "." + kit, l);
            sb.append("\n ").append(KpDuels.KITS.get(kit).name()).append(" &f").append(top.get(0).getKey()).append(" &e").append(top.get(0).getValue());
            any = true;
        }
        y.set("practice-last-month", thisMonth);
        save();
        if (any) Bukkit.broadcast(EvadeHCF.c(sb.toString()));
    }

    void champions(CommandSender s) {
        ConfigurationSection pm = y.getConfigurationSection("practice-months");
        if (pm == null || pm.getKeys(false).isEmpty()) {
            EvadeHCF.msg(s, "No monthly Practice champions yet. The top 3 of each ranked ladder are recorded at the start of every month.");
            return;
        }
        List<String> months = new ArrayList<>(pm.getKeys(false));
        Collections.sort(months, Collections.reverseOrder());
        for (String m : months.subList(0, Math.min(3, months.size()))) {
            s.sendMessage(EvadeHCF.c("&d&l" + m));
            for (String kit : pm.getConfigurationSection(m).getKeys(false))
                s.sendMessage(EvadeHCF.c(" " + (KpDuels.KITS.containsKey(kit) ? KpDuels.KITS.get(kit).name() : kit) + " &7" + String.join("&8, &7", pm.getStringList(m + "." + kit))));
        }
    }

    void save() {
        dirty = false;
        try {
            y.save(file);
        } catch (Exception e) {
            hcf.getLogger().warning("kpseasons.yml: " + e);
        }
    }
}

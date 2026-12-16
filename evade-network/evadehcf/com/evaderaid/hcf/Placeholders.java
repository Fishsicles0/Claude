package com.evaderaid.hcf;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.Statistic;
import org.bukkit.entity.Player;

/** %evadehcf_...% placeholders for the TAB scoreboard. Loaded only when PlaceholderAPI is installed. */
final class Placeholders extends PlaceholderExpansion {
    private final EvadeHCF hcf;

    Placeholders(EvadeHCF hcf) {
        this.hcf = hcf;
        // TAB asks from its own thread; answer from a cache that the main thread refreshes every second
        org.bukkit.Bukkit.getScheduler().runTaskTimer(hcf, () -> {
            for (String k : asked.keySet()) {
                int c = k.indexOf('|');
                java.util.UUID u = java.util.UUID.fromString(k.substring(0, c));
                OfflinePlayer op = org.bukkit.Bukkit.getOfflinePlayer(u);
                if (!op.isOnline()) {
                    asked.remove(k);
                    cache.remove(k);
                    continue;
                }
                try {
                    String v = compute(op, k.substring(c + 1));
                    cache.put(k, v == null ? "" : v);
                } catch (Throwable ignored) {
                }
            }
        }, 20L, 20L);
    }

    private final java.util.concurrent.ConcurrentHashMap<String, String> cache = new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentHashMap<String, Boolean> asked = new java.util.concurrent.ConcurrentHashMap<>();

    @Override
    public String onRequest(OfflinePlayer op, String id) {
        if (op == null) return "";
        String k = op.getUniqueId() + "|" + id;
        if (org.bukkit.Bukkit.isPrimaryThread()) {
            String v = compute(op, id);
            cache.put(k, v == null ? "" : v);
            asked.put(k, true);
            return v;
        }
        asked.put(k, true);
        return cache.getOrDefault(k, "");
    }

    static void hook(EvadeHCF hcf) {
        new Placeholders(hcf).register();
    }

    @Override
    public String getIdentifier() {
        return "evadehcf";
    }

    @Override
    public String getAuthor() {
        return "Evade Network";
    }

    @Override
    public String getVersion() {
        return hcf.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    private String compute(OfflinePlayer op, String id) {
        if (op == null) return "";
        Team t = hcf.team(op.getUniqueId());
        Player p = op.getPlayer();
        if (p != null && hcf.kitpvp != null && (id.startsWith("kp_") || id.equals("realm"))) return hcf.kitpvp.placeholder(p, id);
        if (p != null && hcf.ranks != null && (id.equals("rank") || id.equals("rank_tag") || id.equals("playtime") || id.equals("next_rank"))) return hcf.ranks.placeholder(p, id);
        switch (id) {
            case "team":
                return t == null ? "&7None &8(/f create)" : t.name;
            case "dtr":
                return t == null ? "&7-" : (t.raidable() ? "&c" : t.dtr < hcf.maxDtr(t) ? "&e" : "&a") + EvadeHCF.dtr(t.dtr) + "&7/" + EvadeHCF.dtr(hcf.maxDtr(t));
            case "team_online":
                return t == null ? "&7-" : hcf.onlineCount(t) + "/" + t.members.size();
            case "kills":
                return p == null ? "0" : String.valueOf(p.getStatistic(Statistic.PLAYER_KILLS));
            case "deaths":
                return p == null ? "0" : String.valueOf(p.getStatistic(Statistic.DEATHS));
            case "zone":
                return p == null ? "" : hcf.zoneName(p.getLocation());
            case "timers": {
                if (p == null) return "";
                StringBuilder b = new StringBuilder();
                if (hcf.sotw()) b.append("&aSOTW &f").append(EvadeHCF.time((hcf.sotwEnd - System.currentTimeMillis()) / 1000)).append(' ');
                Long c = hcf.combat.get(p.getUniqueId());
                if (c != null && c > System.currentTimeMillis()) b.append("&cCombat &f").append(EvadeHCF.time((c - System.currentTimeMillis()) / 1000 + 1)).append(' ');
                Long e = hcf.pearl.get(p.getUniqueId());
                if (e != null && e > System.currentTimeMillis()) b.append("&5Pearl &f").append(EvadeHCF.time((e - System.currentTimeMillis()) / 1000 + 1)).append(' ');
                if (hcf.hasPvpTimer(p)) b.append("&aPvP &f").append(EvadeHCF.time(hcf.pvpTimer.getOrDefault(p.getUniqueId(), 0)));
                String k = hcf.koth.hud();
                if (k != null) b.append(' ').append(k);
                return b.length() == 0 ? "&7None" : b.toString().trim();
            }
            default:
                return hcf.guide51 == null ? null : hcf.guide51.tab(op, p, t, id); // 1.61.0: HCF grid tab list
        }
    }
}

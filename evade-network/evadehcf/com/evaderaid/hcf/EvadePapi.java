package com.evaderaid.hcf;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.clip.placeholderapi.expansion.Relational;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.UUID;

/**
 * X7 smart tab list, done through TAB (which already owns the tab list). Gives TAB:
 * - %rel_evade_color% / %rel_evade_tag%: per viewer. Your teammates green, your team's focus light purple, enemies
 *   red in HCF, staff in staff mode blue, everyone else white. Used in TAB's tabprefix and tagprefix.
 * - %evade_tps%, %evade_mspt%, %evade_online_hcf%, %evade_online_kitpvp%, %evade_online_hub%, %evade_ping% for the
 *   header/footer, and %evade_realm_order% (1 HCF, 2 KitPvP, 3 hub) for sorting.
 */
final class EvadePapi extends PlaceholderExpansion implements Relational {
    private final StaffPlus sp;

    EvadePapi(StaffPlus sp) {
        this.sp = sp;
    }

    @Override
    public String getIdentifier() {
        return "evade";
    }

    @Override
    public String getAuthor() {
        return "Evade Network";
    }

    @Override
    public String getVersion() {
        return sp.hcf.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    private String realm(Player p) {
        if (sp.hcf.hub != null && sp.hcf.hub.in(p)) return "hub";
        if (sp.hcf.kitpvp != null && sp.hcf.kitpvp.in(p)) return "kitpvp";
        return "hcf";
    }

    @Override
    public String onRequest(OfflinePlayer op, String id) {
        id = id.toLowerCase(Locale.ROOT);
        switch (id) {
            case "tps" -> {
                double t = Math.min(20, Bukkit.getTPS()[0]);
                return (t >= 19 ? "&a" : t >= 17 ? "&e" : "&c") + String.format(Locale.ROOT, "%.1f", t);
            }
            case "mspt" -> {
                double m = Bukkit.getAverageTickTime();
                return (m <= 40 ? "&a" : m <= 50 ? "&e" : "&c") + String.format(Locale.ROOT, "%.1f", m);
            }
            case "online_hcf", "online_kitpvp", "online_hub" -> {
                String want = id.substring(7);
                int n = 0;
                for (Player p : Bukkit.getOnlinePlayers()) if (realm(p).equals(want) && !vanished(p)) n++;
                return String.valueOf(n);
            }
            default -> {
            }
        }
        Player p = op == null ? null : op.getPlayer();
        if (p == null) return "";
        return switch (id) {
            case "ping" -> {
                int ms = p.getPing();
                yield (ms < 80 ? "&a" : ms < 150 ? "&e" : "&c") + ms;
            }
            case "realm" -> realm(p);
            case "realm_order" -> switch (realm(p)) {
                case "hcf" -> "1";
                case "kitpvp" -> "2";
                default -> "3";
            };
            default -> null;
        };
    }

    private boolean vanished(Player p) {
        return sp.hcf.staffTools != null && sp.hcf.staffTools.vanished(p);
    }

    /** one = the viewer, two = the player being shown. */
    @Override
    public String onPlaceholderRequest(Player one, Player two, String id) {
        if (one == null || two == null) return "";
        id = id.toLowerCase(Locale.ROOT);
        String colour = colour(one, two);
        return switch (id) {
            case "color", "colour" -> colour;
            case "tag" -> {
                if (colour.equals("&a") && one != two) yield "&a[Team] ";
                if (colour.equals("&d")) yield "&d[Focus] ";
                yield "";
            }
            default -> null;
        };
    }

    private String colour(Player viewer, Player shown) {
        if (sp.staffMode != null && sp.staffMode.in(shown)) return "&b";
        if (!realm(shown).equals("hcf") || !realm(viewer).equals("hcf")) return "&f";
        Team vt = sp.hcf.team(viewer), st = sp.hcf.team(shown);
        if (vt != null && vt == st) return "&a";
        if (vt != null && sp.hcf.extras != null) {
            UUID f = sp.hcf.extras.focus.get(vt.id);
            if (shown.getUniqueId().equals(f)) return "&d";
        }
        return st != null ? "&c" : "&e";
    }
}

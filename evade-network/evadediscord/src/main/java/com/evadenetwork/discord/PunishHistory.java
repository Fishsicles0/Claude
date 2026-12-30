package com.evadenetwork.discord;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** 1.8.0: reads what /punish did to a player (plugins/EvadeHCF/punish-history.yml), for appeal tickets and /warnings. Read only. */
final class PunishHistory {
    private PunishHistory() {
    }

    static List<String> lines(File file, UUID player, int max) {
        return file.isFile() ? lines(YamlConfiguration.loadConfiguration(file), player, max) : List.of();
    }

    /** Newest first. Leaves out who gave it, because the player can read the ticket too. */
    static List<String> lines(YamlConfiguration y, UUID player, int max) {
        List<String> out = new ArrayList<>();
        for (Map<?, ?> m : y.getMapList("players." + player)) {
            if (!(m.get("at") instanceof Number at) || !(m.get("command") instanceof String cmd)) continue;
            String[] p = cmd.trim().split("\\s+");
            boolean timed = p.length > 2 && p[2].matches("\\d+[smhdwy]");
            String what = switch (p[0]) {
                case "ban" -> timed ? "Ban, " + p[2] : "Permanent ban";
                case "mute" -> timed ? "Mute, " + p[2] : "Permanent mute";
                case "warn" -> "Warning";
                case "kick" -> "Kick";
                default -> p[0];
            };
            out.add(0, "<t:" + at.longValue() / 1000 + ":d> **" + what + "** for " + String.valueOf(m.get("reason")).replaceAll("[*_`~|<>@]", "")
                    + (Boolean.TRUE.equals(m.get("undone")) ? " (undone)" : ""));
        }
        return out.size() > max ? out.subList(0, max) : out;
    }
}

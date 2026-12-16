package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.TextDisplay;

import java.util.List;
import java.util.Map;

/**
 * A live duels board floating at the KitPvP spawn: how many are fighting and queuing right now, the top three
 * ranked NoDebuff players, and how to join. Our own code; the spot can be moved with kitpvp.duel-board: x,y,z.
 */
final class DuelBoard {
    private static final String TAG = "evade_duel_board";
    private final EvadeHCF hcf;
    private final KitPvp kp;
    private TextDisplay board;
    private String top = "";
    private int ticks;

    DuelBoard(EvadeHCF hcf, KitPvp kp) {
        this.hcf = hcf;
        this.kp = kp;
        Bukkit.getScheduler().runTaskTimer(hcf, this::refresh, 100L, 100L);
    }

    private Location spot(World w) {
        String s = hcf.getConfig().getString("kitpvp.duel-board", "");
        if (s != null && !s.isBlank()) {
            try {
                String[] p = s.split(",");
                return new Location(w, Double.parseDouble(p[0].trim()), Double.parseDouble(p[1].trim()), Double.parseDouble(p[2].trim()));
            } catch (Throwable ignored) {
            }
        }
        Location sp = kp.spawn();
        return new Location(w, sp.getX(), sp.getY() + 3.2, sp.getZ() + 5);
    }

    private void refresh() {
        World w = Bukkit.getWorld(KitPvp.WORLD);
        if (w == null || kp.duels == null) return;
        Location at = spot(w);
        if (!w.isChunkLoaded(at.getBlockX() >> 4, at.getBlockZ() >> 4)) return;
        if (board == null || !board.isValid()) {
            for (Entity e : w.getNearbyEntities(at, 4, 4, 4)) if (e.getScoreboardTags().contains(TAG)) e.remove();
            board = w.spawn(at, TextDisplay.class, t -> {
                t.addScoreboardTag(TAG);
                t.setPersistent(false);
                t.setBillboard(Display.Billboard.CENTER);
                t.setShadowed(true);
                t.setBackgroundColor(Color.fromARGB(130, 0, 0, 0));
                t.setAlignment(TextDisplay.TextAlignment.CENTER);
                t.setLineWidth(260);
            });
        }
        if (ticks++ % 12 == 0) { // the ladder once a minute
            StringBuilder sb = new StringBuilder();
            List<Map.Entry<String, Integer>> t = kp.duels.top("nodebuff", 3);
            String[] medal = {"&6", "&7", "&c"};
            for (int i = 0; i < t.size(); i++)
                sb.append("\n").append(medal[i]).append(i + 1).append(". &f").append(t.get(i).getKey()).append(" &8(&e").append(t.get(i).getValue()).append("&8)");
            top = t.isEmpty() ? "\n&7No ranked players yet. Be the first!" : sb.toString();
        }
        int fighting = kp.duels.fighters(), queued = kp.duels.queuedPlayers();
        board.text(EvadeHCF.c("&c&l⚔ DUELS ⚔\n&f" + fighting + " &7fighting, &f" + queued + " &7in the queue.\n&8──────────\n&d&lTop NoDebuff" + top
                + "\n&8──────────\n&7Right-click the &c&lDuels &7gem,\n&7or type &f/duels&7."));
    }
}

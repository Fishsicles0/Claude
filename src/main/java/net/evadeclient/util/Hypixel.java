package net.evadeclient.util;

import net.evadeclient.module.misc.AutoTip;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Small read-only helpers for the Hypixel tools: whether the player is connected to Hypixel right now, and the
 * plain text of the sidebar scoreboard the server shows (title and lines, formatting codes stripped). Nothing here
 * sends anything. Client thread only.
 */
public final class Hypixel {
    private Hypixel() {}

    /** Whether the client is connected to Hypixel (a multiplayer server whose address is hypixel.net or a subdomain). */
    public static boolean connected() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null || mc.isLocalServer()) return false;
        return AutoTip.onHypixel(mc.getCurrentServer());
    }

    private static Objective sidebar() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        return mc.level.getScoreboard().getDisplayObjective(DisplaySlot.SIDEBAR);
    }

    /** The sidebar's title without formatting (e.g. "BED WARS"), or "" when there is no sidebar. */
    public static String sidebarTitle() {
        Objective o = sidebar();
        return o == null ? "" : strip(o.getDisplayName().getString());
    }

    /** The sidebar's lines top to bottom without formatting (team prefixes and suffixes included); empty when none. */
    public static List<String> sidebarLines() {
        Objective o = sidebar();
        if (o == null) return List.of();
        Scoreboard board = o.getScoreboard();
        List<PlayerScoreEntry> entries = new ArrayList<>(board.listPlayerScores(o));
        entries.removeIf(PlayerScoreEntry::isHidden);
        entries.sort(Comparator.comparingInt(PlayerScoreEntry::value).reversed()
                .thenComparing(PlayerScoreEntry::owner, String.CASE_INSENSITIVE_ORDER));
        List<String> out = new ArrayList<>(Math.min(15, entries.size()));
        for (int i = 0; i < entries.size() && i < 15; i++) {
            PlayerScoreEntry e = entries.get(i);
            out.add(strip(PlayerTeam.formatNameForTeam(board.getPlayersTeam(e.owner()), e.ownerName()).getString()));
        }
        return out;
    }

    /** {@code s} without § formatting codes and surrounding whitespace (null becomes ""). */
    public static String strip(String s) {
        if (s == null) return "";
        String plain = ChatFormatting.stripFormatting(s);
        return plain == null ? "" : plain.strip();
    }
}

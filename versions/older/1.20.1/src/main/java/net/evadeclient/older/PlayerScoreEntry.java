package net.evadeclient.older;

import java.util.Collection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;

/** One score on an objective. */
public record PlayerScoreEntry(String owner, int value, Component display, NumberFormat numberFormatOverride) {
    public boolean isHidden() { return owner == null || owner.startsWith("#"); }

    public Component ownerName() { return display != null ? display : Component.literal(owner); }

    public MutableComponent formatValue(NumberFormat otherwise) { return (numberFormatOverride != null ? numberFormatOverride : otherwise).format(value); }

    public static Collection<PlayerScoreEntry> of(Scoreboard board, Objective o) {
        return board.getPlayerScores(o).stream().map(s -> new PlayerScoreEntry(s.getOwner(), s.getScore(), null, null)).toList();
    }

    /** That player's score, or null when the server keeps none. */
    public static PlayerScoreEntry of(Scoreboard board, String who, Objective o) {
        return board.hasPlayerScore(who, o) ? new PlayerScoreEntry(who, board.getOrCreatePlayerScore(who, o).getScore(), null, null) : null;
    }
}

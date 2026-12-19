package com.evaderaid.guard;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;
import org.bukkit.Bukkit;

import java.util.List;
import java.util.Locale;

/**
 * Reads console lines (Matrix prints its alerts there) and, when one names an online player, adds it to that
 * player's EvadeGuard history and gives staff one line with [TP] [Replay] [Lookup] buttons. It only reads the
 * console; Matrix itself is untouched.
 */
final class MatrixBridge extends AbstractAppender {
    private final EvadeGuard g;

    private MatrixBridge(EvadeGuard g) {
        super("EvadeGuardMatrixBridge", null, null, false, Property.EMPTY_ARRAY);
        this.g = g;
    }

    static MatrixBridge attach(EvadeGuard g) {
        MatrixBridge b = new MatrixBridge(g);
        b.start();
        ((Logger) LogManager.getRootLogger()).addAppender(b);
        return b;
    }

    void detach() {
        ((Logger) LogManager.getRootLogger()).removeAppender(this);
        stop();
    }

    private static final java.util.regex.Pattern TOKEN = java.util.regex.Pattern.compile("[^a-z0-9_.]+");
    private static final java.util.regex.Pattern CHATLIKE = java.util.regex.Pattern.compile(
            "^(\\[not secure\\] )?<[^>]{1,40}>.*|.*issued server command:.*|.*\\bwhispers\\b.*|^\\[?[a-z0-9_.]{1,17}\\]? ?(»|>>|:) .*");

    /**
     * 1.6.0: hardened against chat injection. A player typing "matrix flag SomeName" used to become a Matrix flag on
     * SomeName (chat is written to the console). Now only lines from a logger whose name contains "matrix" count,
     * unless matrix.any-logger is true; and chat/command-looking lines are always ignored. Config is read from the
     * thread-safe snapshot (this runs on whatever thread logs), and names are matched by token, not one regex each.
     */
    @Override
    public void append(LogEvent ev) {
        String logger = ev.getLoggerName();
        String lg = logger == null ? "" : logger.toLowerCase(Locale.ROOT);
        if (lg.contains("evadeguard") || lg.contains("evadeac")) return;
        if (!lg.contains("matrix") && !g.cb("matrix.any-logger", false)) return;
        String raw = ev.getMessage() == null ? null : ev.getMessage().getFormattedMessage();
        if (raw == null || raw.length() > 400) return;
        String line = raw.replaceAll("(?i)§[0-9a-fk-orx]", "").replaceAll("\u001b\\[[;\\d]*m", "").trim();
        String low = line.toLowerCase(Locale.ROOT);
        if (low.contains("guard »") || low.contains("evadeac »")) return; // our own alert echoed to console
        if (CHATLIKE.matcher(low).matches()) return;
        String must = g.cs("matrix.contains", "matrix").toLowerCase(Locale.ROOT);
        if (!must.isEmpty() && !low.contains(must)) return;
        java.util.Set<String> words = g.cset("matrix.words");
        boolean hit = words.isEmpty();
        for (String w : words) if (low.contains(w)) hit = true;
        if (!hit) return;
        // 1.8.1: the player is the FIRST online name in the line (Matrix lines can also name a victim), and a player
        // whose name is one of the alert words ("matrix", "speed"...) is never matched by that word alone.
        java.util.Map<String, PData> online = new java.util.HashMap<>();
        for (PData d : g.all()) online.put(d.name.toLowerCase(Locale.ROOT), d);
        for (String tok : TOKEN.split(low)) {
            PData d = online.get(tok);
            if (d == null || tok.equals(must) || words.contains(tok)) continue;
            String detail = line.length() > 120 ? line.substring(0, 120) + "..." : line;
            Bukkit.getScheduler().runTask(g, () -> g.alerts.external(d, "Matrix", detail));
            return;
        }
    }
}

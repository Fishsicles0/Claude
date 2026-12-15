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

    @Override
    public void append(LogEvent ev) {
        String logger = ev.getLoggerName();
        if (logger != null && logger.contains("EvadeGuard")) return;
        String raw = ev.getMessage() == null ? null : ev.getMessage().getFormattedMessage();
        if (raw == null || raw.length() > 400) return;
        String line = raw.replaceAll("(?i)§[0-9a-fk-orx]", "").replaceAll("\u001b\\[[;\\d]*m", "").trim();
        String low = line.toLowerCase(Locale.ROOT);
        if (low.contains("guard »")) return; // our own alert echoed to console
        String must = g.getConfig().getString("matrix.contains", "matrix").toLowerCase(Locale.ROOT);
        if (!low.contains(must)) return;
        List<String> words = g.getConfig().getStringList("matrix.words");
        boolean hit = words.isEmpty();
        for (String w : words) if (low.contains(w.toLowerCase(Locale.ROOT))) hit = true;
        if (!hit) return;
        for (PData d : g.all()) {
            if (!low.matches(".*\\b" + java.util.regex.Pattern.quote(d.name.toLowerCase(Locale.ROOT)) + "\\b.*")) continue;
            String detail = line.length() > 120 ? line.substring(0, 120) + "..." : line;
            Bukkit.getScheduler().runTask(g, () -> g.alerts.external(d, "Matrix", detail));
            return;
        }
    }
}

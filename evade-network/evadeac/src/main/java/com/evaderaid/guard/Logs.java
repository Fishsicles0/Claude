package com.evaderaid.guard;

import java.io.File;
import java.time.LocalDate;

/** 1.8.1: deletes dated log files (YYYY-MM-DD...) older than a number of days. Runs off the main thread. */
final class Logs {
    private Logs() {
    }

    static int prune(EvadeGuard g, File dir, String suffix, long keepDays) {
        if (keepDays <= 0) return 0; // 0 = keep forever
        File[] fs = dir.listFiles((a, b) -> b.endsWith(suffix) && b.length() >= 10);
        if (fs == null) return 0;
        String cut = LocalDate.now(Alerts.ZONE).minusDays(keepDays).toString();
        int n = 0;
        for (File f : fs) {
            String day = f.getName().substring(0, 10);
            if (!day.matches("\\d{4}-\\d{2}-\\d{2}") || day.compareTo(cut) >= 0) continue;
            if (f.delete()) n++;
            else g.getLogger().warning("Couldn't delete old log " + f.getName());
        }
        if (n > 0) g.getLogger().info("Deleted " + n + " log file(s) older than " + keepDays + " days from " + dir.getName() + "/");
        return n;
    }
}

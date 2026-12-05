package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;

import java.util.ArrayList;
import java.util.List;

/**
 * Keep-going mode for slow machines (-Devade.keepgoing=true): a failed check is logged as "[gametest] FAIL: ..." and
 * the run goes on, so one run lists every failure. Off by default: the first failure stops the run.
 */
final class SoftChecks {
    private SoftChecks() {}

    static final List<String> FAILURES = new ArrayList<>();

    /** True when the failure was recorded and the run should go on. */
    static synchronized boolean recordFailure(String what) {
        if (!Boolean.getBoolean("evade.keepgoing")) return false;
        FAILURES.add(what);
        EvadeClient.LOG.error("[gametest] FAIL: {}", what);
        return true;
    }

    /** At the end of the run: fails it if anything failed along the way. */
    static synchronized void finish() {
        if (FAILURES.isEmpty()) return;
        throw new AssertionError(FAILURES.size() + " checks FAILED:\n - " + String.join("\n - ", FAILURES));
    }
}

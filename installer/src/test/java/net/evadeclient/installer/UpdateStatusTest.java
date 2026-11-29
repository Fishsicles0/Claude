package net.evadeclient.installer;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** The launcher never claims "Up to date" on a release list it couldn't refresh. */
class UpdateStatusTest {
    private static final long NOW = 1_800_000_000_000L, MIN = 60_000L;

    @Test
    void aFreshSuccessfulCheckIsTrusted() {
        assertFalse(UpdateStatus.stale(true, NOW - 3 * MIN, false, NOW));
        assertFalse(UpdateStatus.stale(true, NOW - 14 * MIN, false, NOW));
    }

    @Test
    void aFailedLatestCheckIsNotUpToDateEvenWithAnOldList() {
        // the owner's case: every recheck fails, the old list stays, and the launcher kept saying "Up to date"
        assertTrue(UpdateStatus.stale(true, NOW - 2 * MIN, true, NOW));
        assertTrue(UpdateStatus.stale(true, NOW - 120 * MIN, true, NOW));
    }

    @Test
    void anOldCheckIsStaleAfterFifteenMinutes() {
        assertTrue(UpdateStatus.stale(true, NOW - 16 * MIN, false, NOW));
        assertTrue(UpdateStatus.stale(true, NOW - UpdateStatus.STALE_AFTER - 1, false, NOW));
        assertFalse(UpdateStatus.stale(true, NOW - UpdateStatus.STALE_AFTER, false, NOW));
    }

    @Test
    void aListThatWasNeverCheckedIsStale() {
        assertTrue(UpdateStatus.stale(true, 0, false, NOW));
    }

    @Test
    void noListAtAllIsLeftToTheCheckingStates() {
        assertFalse(UpdateStatus.stale(false, 0, true, NOW));
    }

    @Test
    void linesSayWhenTheListWasLastChecked() {
        assertEquals("Couldn't check for updates  ·  last checked 2 h ago", UpdateStatus.staleLine(NOW - 125 * MIN, NOW));
        assertEquals("Couldn't check for updates  ·  never checked", UpdateStatus.staleLine(0, NOW));
        assertEquals("Latest: 2.9.2  ·  checked 3 min ago", UpdateStatus.latestLine("2.9.2", NOW - 3 * MIN, NOW));
        assertEquals("Latest: 2.9.2  ·  checked just now", UpdateStatus.latestLine("2.9.2", NOW - 10_000, NOW));
        assertNull(UpdateStatus.latestLine(null, NOW, NOW));
    }
}

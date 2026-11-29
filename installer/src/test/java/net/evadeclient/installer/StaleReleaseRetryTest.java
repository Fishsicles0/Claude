package net.evadeclient.installer;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The owner's bug: a stale release list (2.9.1 and its hash) while the site serves 2.9.2. The download fails its hash
 * check, so the list is fetched again once and the install retried with the fresh one; Try again no longer repeats the
 * same failure forever.
 */
class StaleReleaseRetryTest {
    private static InstallerCore.Release release(String version, String sha) {
        return new InstallerCore.Release(version, "https://evadeclient.com/downloads/evade-client-latest.jar", sha, "0.18.6", "0.141.6",
                "", "", "", null, List.of(), null, null, null, null, null, null, null, null, List.of(), null, Map.of(), Map.of());
    }

    private static final InstallerCore.Release OLD = release("2.9.1", "a".repeat(64)), NEW = release("2.9.2", "b".repeat(64));

    /** An install that only succeeds with the list the site serves now. */
    private static List<String> install(InstallerCore.Release r, List<String> tried) throws IOException {
        tried.add(r.evadeVersion());
        if (!r.evadeVersion().equals("2.9.2"))
            throw new InstallerCore.ChecksumMismatch("Download check failed for evade-client-" + r.evadeVersion() + ".jar (file was corrupted or changed). Try again.");
        return List.of();
    }

    @Test
    void aHashMismatchRefetchesTheListAndRetriesWithTheFreshOne() throws Exception {
        List<String> tried = new ArrayList<>();
        List<InstallerCore.Release> handed = new ArrayList<>();
        int[] fetches = {0};
        List<String> skipped = StaleReleaseRetry.run(OLD, r -> install(r, tried), () -> { fetches[0]++; return NEW; }, handed::add);
        assertEquals(List.of(), skipped);
        assertEquals(List.of("2.9.1", "2.9.2"), tried, "tried the stale list, then the fresh one");
        assertEquals(1, fetches[0], "the list is fetched again exactly once");
        assertEquals(List.of(NEW), handed, "the launcher takes the fresh list (status, notices, news)");
    }

    @Test
    void anUnchangedListShowsTheOriginalErrorWithoutRetrying() {
        List<String> tried = new ArrayList<>();
        IOException e = assertThrows(IOException.class, () -> StaleReleaseRetry.run(OLD, r -> install(r, tried), () -> OLD, r -> fail("not fresh")));
        assertTrue(e.getMessage().startsWith("Download check failed"));
        assertEquals(List.of("2.9.1"), tried);
    }

    @Test
    void aFailedRefetchShowsTheOriginalError() {
        List<String> tried = new ArrayList<>();
        IOException e = assertThrows(IOException.class, () -> StaleReleaseRetry.run(OLD, r -> install(r, tried),
                () -> { throw new IOException("Couldn't reach evadeclient.com"); }, r -> fail("not fresh")));
        assertTrue(e.getMessage().startsWith("Download check failed"), "the player sees the download error, not the refetch's");
        assertEquals(List.of("2.9.1"), tried);
    }

    @Test
    void aFreshListThatAlsoFailsShowsItsError() {
        InstallerCore.Release alsoBad = release("2.9.3", "c".repeat(64));
        List<String> tried = new ArrayList<>();
        IOException e = assertThrows(IOException.class, () -> StaleReleaseRetry.run(OLD, r -> install(r, tried), () -> alsoBad, r -> { }));
        assertTrue(e.getMessage().contains("2.9.3"));
        assertEquals(List.of("2.9.1", "2.9.3"), tried, "one retry only");
    }

    @Test
    void otherFailuresAreNotRetried() {
        int[] fetches = {0};
        assertThrows(IOException.class, () -> StaleReleaseRetry.run(OLD, r -> { throw new IOException("disk full"); },
                () -> { fetches[0]++; return NEW; }, r -> { }));
        assertEquals(0, fetches[0]);
    }

    @Test
    void aChangedHashAloneCountsAsChanged() {
        assertTrue(StaleReleaseRetry.changed(OLD, release("2.9.1", "d".repeat(64))));
        assertFalse(StaleReleaseRetry.changed(OLD, release("2.9.1", "a".repeat(64))));
        assertTrue(StaleReleaseRetry.isChecksumMismatch(new java.util.concurrent.ExecutionException(new InstallerCore.ChecksumMismatch("x"))));
    }
}

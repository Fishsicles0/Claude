package net.evadeclient.installer;

import java.util.function.Consumer;

/**
 * Recovering from a stale release list. A list fetched earlier can name a client version (and SHA-256) that the
 * site has since replaced: the download then fails its hash check, and retrying with the same list fails the same way
 * forever. When a download from the list fails its check, the list is fetched again (no cache) once; if the version
 * or hash changed, the install runs again with the fresh list. Only when the fresh list fails too (or nothing
 * changed, or it can't be fetched) does the player see the original error.
 */
final class StaleReleaseRetry {
    private StaleReleaseRetry() {}

    /** One install attempt with a given release list. */
    interface Attempt<T> { T run(InstallerCore.Release r) throws Exception; }

    /** Fetches the release list again (no cache). */
    interface Fetch { InstallerCore.Release fetch() throws Exception; }

    /** True when {@code e} (or what caused it) is a download that failed its hash check. */
    static boolean isChecksumMismatch(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) if (t instanceof InstallerCore.ChecksumMismatch) return true;
        return false;
    }

    /** True when the fresh list names a different client version or file hash than the old one. */
    static boolean changed(InstallerCore.Release old, InstallerCore.Release fresh) {
        if (old == null || fresh == null) return fresh != null;
        return !java.util.Objects.equals(old.evadeVersion(), fresh.evadeVersion())
                || !java.util.Objects.equals(old.evadeSha256(), fresh.evadeSha256());
    }

    /**
     * Runs {@code attempt} with {@code r}; on a hash-check failure, refetches the list once and, when it changed,
     * hands it to {@code onFresh} and runs {@code attempt} again with it. Otherwise rethrows the first failure.
     */
    static <T> T run(InstallerCore.Release r, Attempt<T> attempt, Fetch fetch, Consumer<InstallerCore.Release> onFresh) throws Exception {
        try {
            return attempt.run(r);
        } catch (Exception first) {
            if (!isChecksumMismatch(first)) throw first;
            InstallerCore.Release fresh;
            try { fresh = fetch.fetch(); } catch (Exception offline) { throw first; }
            if (fresh == null || !changed(r, fresh)) throw first;
            if (onFresh != null) onFresh.accept(fresh);
            return attempt.run(fresh);
        }
    }
}

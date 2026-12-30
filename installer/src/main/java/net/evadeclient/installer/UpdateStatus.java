package net.evadeclient.installer;

/**
 * Whether the launcher may say "Up to date". A release list is only trusted while it is fresh: when the last
 * successful check is older than {@link #STALE_AFTER} (the launcher re-checks every 10 minutes, so that means checks
 * have been failing) or the latest check failed, the Home status says so, with when it last checked, instead of
 * claiming the instance is current on old data.
 */
final class UpdateStatus {
    private UpdateStatus() {}

    /** A release list older than this (15 minutes) no longer counts as checked. */
    static final long STALE_AFTER = 15 * 60_000L;

    /**
     * True when the release list can't vouch for "Up to date": there is one, but the latest check failed or the last
     * successful check ({@code checkedAt}, 0 = never) is too old at {@code now}.
     */
    static boolean stale(boolean haveRelease, long checkedAt, boolean lastCheckFailed, long now) {
        if (!haveRelease) return false; // no list at all: the "checking" / "couldn't check" states cover it
        return lastCheckFailed || checkedAt <= 0 || now - checkedAt > STALE_AFTER;
    }

    /** "Couldn't check for updates · last checked 2 h ago" (or "· never checked"). */
    static String staleLine(long checkedAt, long now) {
        return "Couldn't check for updates  ·  " + (checkedAt <= 0 ? "never checked" : "last checked " + ago(checkedAt, now));
    }

    /** "Latest: 2.9.2 · checked 3 min ago": what the release list says, and how old it is. */
    static String latestLine(String latest, long checkedAt, long now) {
        if (latest == null) return null;
        return "Latest: " + latest + (checkedAt > 0 ? "  ·  checked " + ago(checkedAt, now) : "");
    }

    /** "just now", "3 min ago", "2 h ago", "4 d ago". */
    static String ago(long at, long now) {
        long m = Math.max(0, now - at) / 60_000;
        if (m < 1) return "just now";
        if (m < 60) return m + " min ago";
        if (m < 24 * 60) return (m / 60) + " h ago";
        return (m / 1440) + " d ago";
    }
}

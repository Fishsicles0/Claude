package net.evadeclient.installer;

/**
 * Start-up timing for developers: {@code -Devade.trace=true} prints how many milliseconds after the program started
 * each stage was reached (the last one is the first full painting of the window). Off, it costs one boolean check.
 */
final class StartTrace {
    private StartTrace() {}

    static final boolean ON = Boolean.getBoolean("evade.trace");
    private static final java.util.Set<String> SEEN = ON ? java.util.concurrent.ConcurrentHashMap.newKeySet() : null;

    /** Prints {@code stage} the first time it is reached. */
    static void mark(String stage) {
        if (!ON || !SEEN.add(stage)) return;
        long since = System.currentTimeMillis() - ProcessHandle.current().info().startInstant().map(java.time.Instant::toEpochMilli).orElse(0L);
        System.out.println("[start] " + since + " ms  " + stage);
    }
}

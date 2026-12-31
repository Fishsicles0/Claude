package net.evadeclient.older;

import java.net.UnknownHostException;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;

/**
 * How pinging a server is going. Later versions keep this on the server entry and say when the answer came; here the
 * entry only gets its ping time, so {@link #of} looks for that while a ping is out.
 */
public enum ServerState {
    INITIAL, PINGING, UNREACHABLE, INCOMPATIBLE, SUCCESSFUL;

    private static final class Entry { ServerState state = INITIAL; Runnable answered; }
    private static final Map<ServerData, Entry> ENTRIES = Collections.synchronizedMap(new WeakHashMap<>());

    private static Entry entry(ServerData server) { return ENTRIES.computeIfAbsent(server, s -> new Entry()); }

    public static ServerState of(ServerData server) {
        Entry e = entry(server);
        Runnable answered = e.answered;
        if (answered != null && e.state == PINGING && server.ping >= 0) {
            e.answered = null;
            answered.run();
        }
        return e.state;
    }

    public static void set(ServerData server, ServerState state) { entry(server).state = state; }

    /** Asks the server for its status; {@code icon} runs for a new favicon, {@code answered} once the ping is back. */
    public static void ping(ServerStatusPinger pinger, ServerData server, Runnable icon, Runnable answered) throws UnknownHostException {
        Entry e = entry(server);
        e.answered = null;
        server.ping = -1; // the last answer's time must not count as this one's
        e.answered = answered;
        pinger.pingServer(server, icon);
    }
}

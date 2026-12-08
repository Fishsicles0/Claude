package net.evadeclient.gui.title;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.misc.TitleScreenModule;
import net.evadeclient.util.Theme;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.EventLoopGroupHolder;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The servers the main menu offers to continue on: the last few joined (newest first, remembered by the Title
 * Screen module), then the top of the server list (servers.dat), up to {@link #MAX}. Each one gets its favicon from
 * servers.dat and a live status (players, ping) from the game's own {@link ServerStatusPinger}, pinged on a
 * small background pool exactly as the multiplayer screen does; the pinger's connections are ticked by the menu.
 * Results are kept for a minute, so going back and forth to the menu doesn't ping again.
 *
 * <p>One instance lives for the session (see {@link #get}). Render thread only, apart from the pings, which write the
 * ServerInfo's status fields from the network threads the way vanilla's do.
 */
public final class RecentServers {
    public static final int MAX = 3;
    private static final long REPING_MS = 60_000;
    private static final ExecutorService PINGS = Executors.newFixedThreadPool(2, new ThreadFactoryBuilder()
            .setNameFormat("Evade Title Pinger #%d").setDaemon(true).build());
    private static RecentServers instance;
    /** Whether status pings are on (Server Status, multiplayer allowed): otherwise rows show the address. */
    private static boolean live = true;

    /** One server on the menu: its list entry, favicon texture and when it was last pinged. */
    public static final class Entry {
        public final ServerData info;
        final FaviconTexture icon;
        private byte[] uploaded;
        private boolean hasIcon;
        long pingedAt = Long.MIN_VALUE / 2;
        /** Cached "1.2K online" (rebuilt only when the count changes). */
        private int shownOnline = -1, shownMax = -1;
        private long shownPing = -1;
        private String statusText = "", shortText = "";
        private ServerData.State shownStatus;

        Entry(ServerData info, FaviconTexture icon) {
            this.info = info;
            this.icon = icon;
        }

        /** The favicon texture, or null (the caller draws an icon instead). */
        public Identifier favicon() {
            return hasIcon ? icon.textureLocation() : null;
        }

        public String name() {
            if (info.name != null && !info.name.isBlank()) return info.name;
            // Streamer Mode's Hide Server Address: never put a raw address on the title screen.
            return net.evadeclient.module.misc.StreamerMode.hidesServerAddress() ? "Server" : info.ip;
        }

        /** Status line: "Pinging…", "1.2K online · 38 ms", "Offline", "Needs 1.21.4". */
        public String status() {
            ServerData.State st = info.state();
            int online = info.players == null ? -1 : info.players.online(), max = info.players == null ? -1 : info.players.max();
            if (!live && (st == ServerData.State.INITIAL || st == ServerData.State.PINGING))
                return net.evadeclient.module.misc.StreamerMode.hidesServerAddress() ? "Pinging…" : info.ip;
            if (st == shownStatus && online == shownOnline && max == shownMax && info.ping == shownPing) return statusText;
            shownStatus = st;
            shownOnline = online;
            shownMax = max;
            shownPing = info.ping;
            shortText = st == ServerData.State.SUCCESSFUL && online >= 0 ? TitleArt.compact(online) + " online"
                    : st == ServerData.State.UNREACHABLE ? "Offline" : "";
            statusText = switch (st) {
                case INITIAL, PINGING -> "Pinging…";
                case UNREACHABLE -> "Offline";
                case INCOMPATIBLE -> info.version == null ? "Incompatible" : "Runs " + info.version.getString();
                case SUCCESSFUL -> (online >= 0 ? TitleArt.compact(online) + " online" : "Online")
                        + (info.ping > 0 ? "  ·  " + info.ping + " ms" : "");
            };
            return statusText;
        }

        /** Short note for the Rejoin button: "1.2K online", or nothing while unknown. */
        public String shortStatus() {
            status();
            return shortText;
        }

        /** Status dot colour: green online, amber incompatible, red offline, grey (pulsing) while pinging. */
        public int dot() {
            return switch (info.state()) {
                case SUCCESSFUL -> Theme.OK;
                case INCOMPATIBLE -> Theme.WARN;
                case UNREACHABLE -> Theme.DANGER;
                default -> {
                    if (!live) yield Theme.TEXT_FAINT;
                    float p = 0.5f + 0.5f * (float) Math.sin(Intro.now() / 180.0);
                    yield Theme.alpha(0xFF8A8A96, 0.35f + 0.5f * p);
                }
            };
        }

        void syncIcon() {
            byte[] bytes = info.getIconBytes();
            if (Arrays.equals(bytes, uploaded) && (bytes == null) != hasIcon) return;
            uploaded = bytes;
            hasIcon = false;
            if (icon.isClosed()) return;
            try {
                if (bytes == null) icon.clear();
                else {
                    icon.upload(NativeImage.read(bytes));
                    hasIcon = true;
                }
            } catch (Throwable t) {
                EvadeClient.LOG.debug("Title screen: bad favicon for {}", info.ip, t);
            }
        }
    }

    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private final List<Entry> entries = new ArrayList<>(MAX);
    private ServerList list;

    private RecentServers() {}

    public static RecentServers get() {
        if (instance == null) instance = new RecentServers();
        return instance;
    }

    public List<Entry> entries() { return entries; }

    /** Re-reads servers.dat and the remembered servers, keeping the entries (and their status) that stay. */
    public void refresh(TitleScreenModule mod) {
        Minecraft mc = Minecraft.getInstance();
        try {
            list = new ServerList(mc);
            list.load();
        } catch (RuntimeException e) {
            EvadeClient.LOG.warn("Title screen couldn’t read the server list", e);
            list = null;
        }
        List<String[]> wanted = new ArrayList<>(MAX);
        if (mod != null) {
            for (String[] r : mod.recentServerEntries()) {
                if (wanted.size() >= MAX) break;
                if (!contains(wanted, r[1])) wanted.add(r);
            }
        }
        if (list != null) {
            for (int i = 0; i < list.size() && wanted.size() < MAX; i++) {
                ServerData s = list.get(i);
                if (s == null || s.ip == null || s.ip.isBlank() || !ServerAddress.isValidAddress(s.ip)) continue;
                if (!contains(wanted, s.ip)) wanted.add(new String[]{s.name, s.ip});
            }
        }
        List<Entry> next = new ArrayList<>(MAX);
        for (String[] w : wanted) {
            Entry keep = find(w[1]);
            if (keep != null) {
                ServerData fromList = list == null ? null : list.get(w[1]);
                if (fromList != null) {
                    keep.info.name = fromList.name;
                    if (fromList.getIconBytes() != null) keep.info.setIconBytes(fromList.getIconBytes());
                }
                next.add(keep);
                continue;
            }
            ServerData fromList = list == null ? null : list.get(w[1]);
            ServerData info = new ServerData(fromList != null ? fromList.name : w[0], w[1], ServerData.Type.OTHER);
            if (fromList != null) {
                info.setIconBytes(fromList.getIconBytes());
                info.setResourcePackStatus(fromList.getResourcePackStatus());
            }
            next.add(new Entry(info, FaviconTexture.forServer(mc.getTextureManager(), w[1])));
        }
        for (Entry e : entries) if (!next.contains(e)) e.icon.close();
        entries.clear();
        entries.addAll(next);
        for (Entry e : entries) e.syncIcon();
    }

    private static boolean contains(List<String[]> l, String address) {
        for (String[] s : l) if (s[1].equalsIgnoreCase(address)) return true;
        return false;
    }

    private Entry find(String address) {
        for (Entry e : entries) if (e.info.ip.equalsIgnoreCase(address)) return e;
        return null;
    }

    /** The entry for {@code address}, if it is one of the menu's. */
    public Entry entry(String address) {
        return address == null ? null : find(address);
    }

    /** Pings every entry not pinged in the last minute (or whose ping was cut off). */
    public void pingStale(boolean allowed) {
        live = allowed;
        if (!allowed) return;
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        for (Entry e : entries) {
            ServerData s = e.info;
            boolean stale = now - e.pingedAt > REPING_MS;
            if (!stale && s.state() != ServerData.State.INITIAL) continue;
            e.pingedAt = now;
            s.setState(ServerData.State.PINGING);
            EventLoopGroupHolder backend = EventLoopGroupHolder.remote(mc.options.useNativeTransport());
            PINGS.submit(() -> {
                try {
                    pinger.pingServer(s, () -> mc.execute(() -> onFavicon(e)), () -> s.setState(
                            s.protocol == SharedConstants.getCurrentVersion().protocolVersion()
                                    ? ServerData.State.SUCCESSFUL : ServerData.State.INCOMPATIBLE), backend);
                } catch (UnknownHostException ex) {
                    s.setState(ServerData.State.UNREACHABLE);
                } catch (Exception ex) {
                    s.setState(ServerData.State.UNREACHABLE);
                }
            });
        }
    }

    /** A ping brought a new favicon: show it and keep it in servers.dat, as the server list does. */
    private void onFavicon(Entry e) {
        e.syncIcon();
        if (list == null) return;
        ServerData inList = list.get(e.info.ip);
        if (inList != null) {
            inList.setIconBytes(e.info.getIconBytes());
            try {
                list.save();
            } catch (RuntimeException ex) {
                EvadeClient.LOG.debug("Title screen couldn’t save the server list", ex);
            }
        }
    }

    /** Ticks the pinger's connections (the menu's tick). A ping that ended without an answer reads as offline. */
    public void tick() {
        pinger.tick();
        for (Entry e : entries) {
            if (e.info.state() != ServerData.State.PINGING) continue;
            boolean failed = e.info.motd != null && e.info.motd.getContents() instanceof TranslatableContents t
                    && t.getKey().equals("multiplayer.status.cannot_connect");
            if (failed || System.currentTimeMillis() - e.pingedAt > 12_000) e.info.setState(ServerData.State.UNREACHABLE);
        }
    }

    /** The menu closed: drop open pings; the ones that didn't finish are pinged again next time. */
    public void cancel() {
        pinger.removeAll();
        for (Entry e : entries) {
            if (e.info.state() == ServerData.State.PINGING) {
                e.info.setState(ServerData.State.INITIAL);
                e.pingedAt = Long.MIN_VALUE / 2;
            }
        }
    }
}

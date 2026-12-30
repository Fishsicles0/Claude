package net.evadeclient.gui;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.EvadeClient;
import net.evadeclient.config.MenuState;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.EmptyState;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.PingBars;
import net.evadeclient.gui.kit.Segmented;
import net.evadeclient.gui.title.TitleArt;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DirectJoinServerScreen;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.gui.screens.ManageServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.server.LanServer;
import net.minecraft.client.server.LanServerDetection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.network.EventLoopGroupHolder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Servers: the multiplayer server list (servers.dat, the same list the game keeps) in an Evade window. Search by name,
 * address or message of the day; sort by your order, ping, players or name; star favourites so they stay on top;
 * see each server's icon, message, players and ping at a glance. Click a row to select it and double-click (or Enter,
 * or its Join button) to join. Add, Edit, Direct connect and Delete use the game's own forms, and a delete can be
 * undone from its toast. Worlds opened to LAN on your network show at the bottom; the game's own list is one click away (Classic list).
 *
 * <p>Pings run on a small background pool with the game's own status pinger, as the game's list does.
 */
public final class ServerBrowserScreen extends EvadePanelScreen {
    private static final int ROW_H = 46, FAV = 32;
    private static final List<String> SORTS = List.of("Your order", "Ping", "Players", "Name");
    private static final ExecutorService PINGS = Executors.newFixedThreadPool(3, new ThreadFactoryBuilder()
            .setNameFormat("Evade Server Pinger #%d").setDaemon(true).build());
    private static String sort = SORTS.get(0);
    private static final String NO_PROFILE = "No profile";

    private final ServerStatusPinger pinger = new ServerStatusPinger();
    private final Map<ServerData, Row> rows = new HashMap<>();
    private ServerList list;
    private List<Row> order = new ArrayList<>();
    private ServerData selected;
    private final LanServerDetection.LanServerList lanList = new LanServerDetection.LanServerList();
    private LanServerDetection.LanServerDetector lanDetector;
    private List<LanServer> lan = List.of();
    private String lastClick;
    private long lastClickAt;
    /** Test hook: how many rows the list shows now. */
    public int lastShown;

    /**
     * The first line of a server's message of the day, in Evade's font with the server's own colours (made readable on
     * the theme). Cut into runs of one colour once, then drawn from that until the message, width or theme changes.
     */
    private static final class Motd {
        private record Run(String text, int color, int x) {}

        private Component of;
        private int room, ground;
        private List<Run> runs = List.of();

        void draw(GuiGraphics ctx, net.minecraft.client.gui.Font font, Component motd, int x, float mid, int room, boolean smooth) {
            if (motd != of || room != this.room || ground != Tokens.N100) {
                of = motd;
                this.room = room;
                ground = Tokens.N100;
                build(ctx, font, smooth);
            }
            int y = Math.round(net.evadeclient.util.UiFont.centredY(Role.SMALL, mid, smooth));
            for (Run r : runs) net.evadeclient.util.UiFont.draw(ctx, font, r.text, x + r.x, y, r.color, Role.SMALL, smooth);
        }

        private void build(GuiGraphics ctx, net.minecraft.client.gui.Font font, boolean smooth) {
            List<Run> out = new ArrayList<>();
            StringBuilder sb = new StringBuilder();
            int[] color = {Tokens.N800}, x = {0};
            boolean[] started = {false};
            Runnable flush = () -> {
                if (sb.isEmpty() || x[0] >= room) return;
                String t = sb.toString();
                sb.setLength(0);
                int w = net.evadeclient.util.UiFont.width(ctx, font, t, Role.SMALL, smooth);
                while (x[0] + w > room && !t.isEmpty()) {
                    t = t.substring(0, t.offsetByCodePoints(t.length(), -1));
                    w = net.evadeclient.util.UiFont.width(ctx, font, t, Role.SMALL, smooth);
                }
                if (!t.isEmpty()) out.add(new Run(t, color[0], x[0]));
                x[0] += w;
            };
            net.minecraft.util.StringDecomposer.iterateFormatted(of, net.minecraft.network.chat.Style.EMPTY, (i, style, cp) -> {
                if (cp == '\n') return !started[0];
                if (!started[0] && Character.isWhitespace(cp)) return true; // centred with spaces for the game's font
                started[0] = true;
                int c = style.getColor() == null ? Tokens.N800 : Tokens.readable(0xFF000000 | style.getColor().getValue());
                if (Tokens.contrast(c, Tokens.N100) < Tokens.TEXT_CONTRAST) c = Tokens.N800; // white on paper, black on black
                if (c != color[0]) {
                    flush.run();
                    color[0] = c;
                }
                sb.appendCodePoint(cp);
                return true;
            });
            flush.run();
            runs = out;
        }
    }

    /** One server: its entry, favicon texture and when it was pinged. */
    private static final class Row {
        final ServerData info;
        final int index;
        final FaviconTexture icon;
        byte[] uploaded;
        boolean hasIcon;
        long pingedAt;
        final Motd motd = new Motd();
        private String initial, initialOf;

        String initial() {
            String n = name().strip();
            if (!n.equals(initialOf)) {
                initialOf = n;
                initial = n.isEmpty() ? "?" : new String(Character.toChars(Character.toUpperCase(n.codePointAt(0))));
            }
            return initial;
        }

        Row(ServerData info, int index, FaviconTexture icon) {
            this.info = info;
            this.index = index;
            this.icon = icon;
        }

        String name() { return info.name == null || info.name.isBlank() ? (net.evadeclient.module.misc.StreamerMode.hidesServerAddress() ? "Server" : info.ip) : info.name; }
    }

    public ServerBrowserScreen(Screen parent) {
        super("Servers", parent);
    }

    /** Opens the server list over {@code parent}. */
    public static void open(Screen parent) {
        Minecraft.getInstance().setScreen(new ServerBrowserScreen(parent));
    }

    @Override protected int prefWidth() { return 720; }
    @Override protected int prefHeight() { return 470; }
    @Override protected boolean shrinkToContent() { return false; }
    @Override protected boolean hasSearch() { return true; }
    @Override protected String searchHint() { return "Search servers"; }
    @Override protected String headerIcon() { return "server"; }
    @Override protected int footerHeight() { return FOOT_H; }

    @Override
    protected String subtitle() {
        int n = list == null ? 0 : list.size(), online = 0;
        for (Row r : rows.values()) if (r.info.state() == ServerData.State.SUCCESSFUL) online++;
        return n == 0 ? "Your multiplayer servers" : n + " server" + (n == 1 ? "" : "s") + (online > 0 ? ", " + online + " online" : "");
    }

    @Override
    protected void init() {
        super.init();
        var title = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class);
        if (title != null) recent = title.recentServerEntries();
        if (list == null) load();
        else pingAll(false);
        if (lanDetector == null) {
            try {
                lanDetector = new LanServerDetection.LanServerDetector(lanList);
                lanDetector.start();
            } catch (Exception e) {
                EvadeClient.LOG.debug("Servers: LAN discovery unavailable", e);
            }
        }
    }

    /** Reads servers.dat again, keeping the rows (and their status) of servers that stay. */
    private void load() {
        Minecraft mc = Minecraft.getInstance();
        Map<String, Row> old = new HashMap<>();
        for (Row r : rows.values()) old.put(r.info.ip, r);
        rows.clear();
        try {
            list = new ServerList(mc);
            list.load();
        } catch (RuntimeException e) {
            EvadeClient.LOG.warn("Servers: couldn't read the server list", e);
            list = null;
        }
        if (list != null) {
            for (int i = 0; i < list.size(); i++) {
                ServerData s = list.get(i);
                if (s == null) continue;
                Row keep = old.remove(s.ip);
                Row r = new Row(s, i, keep != null ? keep.icon : FaviconTexture.forServer(mc.getTextureManager(), s.ip));
                if (keep != null) {
                    copyStatus(keep.info, s);
                    r.pingedAt = keep.pingedAt;
                }
                rows.put(s, r);
                syncIcon(r);
            }
        }
        for (Row gone : old.values()) gone.icon.close();
        if (selected != null && !rows.containsKey(selected)) {
            ServerData same = list == null ? null : list.get(selected.ip);
            selected = same;
        }
        pingAll(false);
    }

    private static void copyStatus(ServerData from, ServerData to) {
        to.motd = from.motd;
        to.status = from.status;
        to.players = from.players;
        to.ping = from.ping;
        to.protocol = from.protocol;
        to.version = from.version;
        to.playerList = from.playerList;
        to.setState(from.state());
    }

    // ------------------------------------------------------------------ pings

    private void pingAll(boolean force) {
        Minecraft mc = Minecraft.getInstance();
        long now = System.currentTimeMillis();
        for (Row r : rows.values()) {
            ServerData s = r.info;
            if (!force && s.state() != ServerData.State.INITIAL && now - r.pingedAt < 60_000) continue;
            r.pingedAt = now;
            s.setState(ServerData.State.PINGING);
            s.motd = Component.empty();
            s.status = Component.empty();
            EventLoopGroupHolder backend = EventLoopGroupHolder.remote(mc.options.useNativeTransport());
            PINGS.submit(() -> {
                try {
                    pinger.pingServer(s, () -> mc.execute(() -> onFavicon(r)), () -> s.setState(
                            s.protocol == SharedConstants.getCurrentVersion().protocolVersion()
                                    ? ServerData.State.SUCCESSFUL : ServerData.State.INCOMPATIBLE), backend);
                } catch (Exception ex) {
                    s.setState(ServerData.State.UNREACHABLE);
                }
            });
        }
    }

    private void onFavicon(Row r) {
        syncIcon(r);
        if (list == null) return;
        try {
            list.save();
        } catch (RuntimeException e) {
            EvadeClient.LOG.debug("Servers: couldn't save the server list", e);
        }
    }

    private static void syncIcon(Row r) {
        byte[] bytes = r.info.getIconBytes();
        if (Arrays.equals(bytes, r.uploaded) && (bytes == null) != r.hasIcon) return;
        r.uploaded = bytes;
        r.hasIcon = false;
        if (r.icon.isClosed()) return;
        try {
            if (bytes == null) r.icon.clear();
            else {
                r.icon.upload(NativeImage.read(bytes));
                r.hasIcon = true;
            }
        } catch (Throwable t) {
            EvadeClient.LOG.debug("Servers: bad favicon for {}", r.info.ip, t);
        }
    }

    @Override
    public void tick() {
        super.tick();
        pinger.tick();
        List<LanServer> found = lanList.takeDirtyServers();
        if (found != null) lan = List.copyOf(found);
        for (Row r : rows.values()) {
            if (r.info.state() != ServerData.State.PINGING) continue;
            boolean failed = r.info.motd != null && r.info.motd.getContents() instanceof TranslatableContents t
                    && t.getKey().equals("multiplayer.status.cannot_connect");
            if (failed || System.currentTimeMillis() - r.pingedAt > 12_000) r.info.setState(ServerData.State.UNREACHABLE);
        }
    }

    @Override
    public void removed() {
        // Also called when a form (Add, Edit) opens over this list: keep the list, stop the pings.
        pinger.removeAll();
        for (Row r : rows.values()) if (r.info.state() == ServerData.State.PINGING) r.info.setState(ServerData.State.INITIAL);
        if (lanDetector != null) {
            lanDetector.interrupt();
            lanDetector = null;
        }
        super.removed();
    }

    @Override
    public void onClose() {
        release();
        super.onClose();
    }

    /** Leaving for good (or for a server): free the favicons; coming back reads the list again. */
    private void release() {
        pinger.removeAll();
        for (Row r : rows.values()) r.icon.close();
        rows.clear();
        list = null;
    }

    // ------------------------------------------------------------------ what shows

    /** The address as shown on screen (Streamer Mode can keep it off your stream). */
    private static String shownAddress(ServerData s) {
        return net.evadeclient.module.misc.StreamerMode.hidesServerAddress() ? "Address hidden by Streamer Mode" : s.ip;
    }

    private static boolean favourite(ServerData s) { return MenuState.isFavouriteServer(s.ip); }

    /** 0 favourites, 1 joined lately (only in your own order, with nothing searched), 2 the rest. */
    private int group(Row r) {
        if (favourite(r.info)) return 0;
        return sort.equals(SORTS.get(0)) && search.isBlank() && recentAt(r.info) >= 0 ? 1 : 2;
    }

    /** Whether the list is split into groups at all (one plain list needs no heading). */
    private boolean grouped() {
        for (Row r : order) if (group(r) != 2) return true;
        return false;
    }

    /** The servers joined lately, newest first (read once per visit). */
    private List<String[]> recent = List.of();

    private int recentAt(ServerData s) {
        for (int i = 0; i < Math.min(3, recent.size()); i++) if (recent.get(i)[1].equalsIgnoreCase(s.ip)) return i;
        return -1;
    }

    /** The rows that match the search, favourites first, then in the chosen order. */
    private List<Row> shown() {
        String q = search.strip().toLowerCase(Locale.ROOT);
        List<Row> out = new ArrayList<>();
        for (Row r : rows.values()) {
            if (!q.isEmpty()) {
                String hay = (r.name() + " " + r.info.ip + " " + (r.info.motd == null ? "" : r.info.motd.getString())).toLowerCase(Locale.ROOT);
                boolean all = true;
                for (String w : q.split("\\s+")) if (!hay.contains(w)) { all = false; break; }
                if (!all) continue;
            }
            out.add(r);
        }
        Comparator<Row> by = switch (sort) {
            case "Ping" -> Comparator.comparingLong(r -> r.info.state() == ServerData.State.SUCCESSFUL && r.info.ping >= 0 ? r.info.ping : Long.MAX_VALUE);
            case "Players" -> Comparator.comparingInt((Row r) -> r.info.players == null ? -1 : r.info.players.online()).reversed();
            case "Name" -> Comparator.comparing((Row r) -> r.name().toLowerCase(Locale.ROOT));
            default -> Comparator.comparingInt(r -> r.index);
        };
        out.sort(Comparator.comparingInt(this::group).thenComparingInt(r -> group(r) == 1 ? recentAt(r.info) : 0).thenComparing(by).thenComparingInt(r -> r.index));
        return out;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void renderHeaderRight(GuiGraphics ctx, int right, int y, int mx, int my) {
        int x = button("classic", "Classic list", "list", right, y, GHOST, b -> openClassic()) - Tokens.S1;
        button("refresh", "Refresh", "reset", x, y, GHOST, b -> refresh());
    }

    @Override
    protected void renderToolbar(GuiGraphics ctx, int x, int y, int right, int mx, int my) {
        int sw = Segmented.width(kit, SORTS);
        if (right - x < sw) return;
        Segmented.draw(kit, "sort", right - sw, y + 1, SORTS, sort, true, o -> { sort = o; restartEntrance(); });
    }

    @Override
    protected int renderContent(GuiGraphics ctx, int top, int mx, int my) {
        order = shown();
        lastShown = order.size();
        int y = top;
        if (order.isEmpty()) {
            boolean none = search.isBlank();
            int h = EmptyState.draw(kit, "empty", cx + cw / 2, y + 30, none ? "server" : "search",
                    none ? "No servers yet" : "Nothing matches “" + search.strip() + "”",
                    none ? "Add one by its address to see who’s online and join in one click." : "Try part of the name or the address.",
                    none ? "Add server" : null, this::add);
            y += h + 60;
            return renderLan(ctx, y, mx, my) - top;
        }
        // Favourites, then the servers you joined last, then the rest: each server shows once.
        int i = 0, group = -1;
        for (Row r : order) {
            int g = group(r);
            if (g != group && grouped()) {
                int n = 0;
                for (Row o : order) if (group(o) == g) n++;
                int lead = group < 0 ? 0 : 6;
                if (inView(y, 20 + lead)) section(g == 0 ? "Favourites" : g == 1 ? "Jump back in" : "All servers", String.valueOf(n), cx, y - 2 + lead);
                y += 20 + lead;
            }
            group = g;
            if (inView(y, ROW_H)) {
                float a = enter(i), fd = Theme.fade;
                Theme.fade = fd * a;
                try { renderRow(ctx, r, y + Math.round((1 - a) * 6), mx, my); } finally { Theme.fade = fd; }
            }
            i++;
            y += ROW_H + 4;
        }
        return renderLan(ctx, y, mx, my) - top + 4;
    }

    /** Worlds opened to LAN on this network (found the way the game's list finds them); returns the y below. */
    private int renderLan(GuiGraphics ctx, int y, int mx, int my) {
        if (lan.isEmpty()) return y;
        if (inView(y, 20)) section("On your network", String.valueOf(lan.size()), cx, y + 4);
        y += 26;
        for (LanServer l : lan) {
            if (inView(y, ROW_H)) {
                String id = "lan:" + l.getAddress();
                int y2 = y + ROW_H;
                boolean hv = mouseIn(mx, my, cx, y, cx + cw, y2);
                float h = hover(id, hv);
                rowSurface(cx, y, cx + cw, y2, h, false);
                float mid = (y + y2) / 2f;
                int fx = cx + 28, fy = Math.round(mid - FAV / 2f);
                Paint.rect(ctx, fx, fy, fx + FAV, fy + FAV, Tokens.R_XS, Tokens.N250);
                Icons.draw(ctx, "server", fx + 8, fy + 8, 16, Tokens.N800);
                int tx = fx + FAV + Tokens.S4;
                String motd = l.getMotd() == null || l.getMotd().isBlank() ? "LAN world" : l.getMotd();
                String name = ellipsize(motd, Role.STRONG, cw - 200);
                kit.textCentredY(name, tx, mid - 8, Tokens.N950, Role.STRONG);
                Badge.draw(kit, tx + width(name, Role.STRONG) + Tokens.S3, Math.round(mid - 8 - Badge.H / 2f), "LAN", Badge.Tone.INFO);
                kit.textCentredY(l.getAddress(), tx, mid + 8, Tokens.N600, Role.SMALL);
                contentHit(id, cx, y, cx + cw, y2, b -> joinLan(l));
                if (h > 0.02f || kit.isFocused(id)) button("join:" + id, "Join", null, cx + cw - 10, Math.round(mid - 10), SECONDARY, b -> joinLan(l));
            }
            y += ROW_H + 4;
        }
        return y;
    }

    private void joinLan(LanServer l) {
        join(new ServerData(l.getMotd(), l.getAddress(), ServerData.Type.LAN));
    }

    private void renderRow(GuiGraphics ctx, Row r, int y, int mx, int my) {
        ServerData s = r.info;
        int y2 = y + ROW_H;
        String id = "srv:" + s.ip + "#" + r.index;
        boolean sel = s == selected;
        boolean hv = mouseIn(mx, my, cx, y, cx + cw, y2);
        boolean focus = kit.isFocused(id) || kit.isFocused("join:" + id);
        float h = hover(id, hv);
        rowSurface(cx, y, cx + cw, y2, h, sel);
        float mid = (y + y2) / 2f;
        contentHit(id, cx, y, cx + cw, y2, b -> click(r, id, b));
        if (kit.speaking(id)) kit.describe(id, r.name() + ", " + statusText(s));

        // Star: always shown on favourites, on hover for the rest.
        int sx = cx + 8;
        boolean fav = favourite(s);
        String starId = "star:" + id;
        if (fav || h > 0.02f || sel) {
            boolean over = kit.hovered(starId);
            int col = fav ? Tokens.WARN : over ? Tokens.N900 : Theme.alpha(Tokens.N600, Math.max(h, sel ? 1f : 0f));
            Icons.draw(ctx, "star", sx, Math.round(mid - 6), 12, col);
            contentHit(starId, sx - 3, Math.round(mid - 9), sx + 15, Math.round(mid + 9), b -> toggleFavourite(s));
            kit.tooltip(starId, fav ? "Remove from favourites" : "Add to favourites (stays on top)", null, sx - 3, Math.round(mid - 9), sx + 15, Math.round(mid + 9));
        }

        // Favicon.
        int fx = sx + 20, fy = Math.round(mid - FAV / 2f);
        Paint.rect(ctx, fx - 1, fy - 1, fx + FAV + 1, fy + FAV + 1, Tokens.R_XS, Tokens.N100);
        if (r.hasIcon) {
            ctx.blit(RenderPipelines.GUI_TEXTURED, r.icon.textureLocation(), fx, fy, 0, 0, FAV, FAV, 64, 64, 64, 64, Theme.fa(0xFFFFFFFF));
        } else {
            // No picture from the server: its first letter, as on the main menu.
            String letter = r.initial();
            kit.textCentredY(letter, fx + (FAV - width(letter, Role.TITLE)) / 2, mid, Tokens.N800, Role.TITLE);
        }

        // Right side: players, ping, and Join on hover / focus / selection.
        int right = cx + cw - 10;
        boolean quick = group(r) == 1; // joined lately: Join is always there
        boolean showJoin = h > 0.02f || focus || sel || quick;
        if (showJoin) {
            float fd = Theme.fade;
            Theme.fade = fd * Math.max(h, focus || sel || quick ? 1f : 0f);
            try {
                right = button("join:" + id, "Join", null, right, Math.round(mid - 10), SECONDARY, b -> join(s)) - Tokens.S4;
            } finally {
                Theme.fade = fd;
            }
        }
        right = drawPing(ctx, s, right, mid) - Tokens.S4;
        String players = playersText(s);
        if (!players.isEmpty()) {
            int pw = mono(ctx, players, right, mid, Tokens.N700);
            right -= pw + Tokens.S4;
        }
        // The Evade profile this server switches to when you join (per-server profiles), picked right here.
        var pm = EvadeClient.profiles;
        String linked = pm == null ? null : pm.linkedProfile(s.ip);
        if (pm != null && (linked != null || h > 0.02f || sel) && right - (fx + FAV) > 360) {
            List<String> opts = new ArrayList<>();
            opts.add(NO_PROFILE);
            opts.addAll(pm.list());
            int dw = 132;
            String pid = "prof:" + id;
            float fd = Theme.fade;
            Theme.fade = fd * (linked != null ? 1f : Math.max(h, sel ? 1f : 0f));
            try {
                net.evadeclient.gui.kit.Dropdown.draw(kit, pid, right - dw, Math.round(mid - net.evadeclient.gui.kit.Dropdown.H / 2f), dw, opts,
                        linked == null ? NO_PROFILE : linked, true, o -> {
                            pm.linkServer(s.ip, o.equals(NO_PROFILE) ? null : o);
                            Notifications.push(r.name(), o.equals(NO_PROFILE) ? "No profile switch when you join" : "Joining switches to " + o, true);
                        });
                kit.tooltip(pid, "Profile on join", "Evade switches to this profile when you join, and back when you leave.",
                        right - dw, Math.round(mid - 12), right, Math.round(mid + 12));
            } finally {
                Theme.fade = fd;
            }
            right -= dw + Tokens.S4;
        }

        // Name (and a badge), then the message of the day in the server's own colours.
        int tx = fx + FAV + Tokens.S4;
        int room = Math.max(40, right - tx);
        String name = ellipsize(r.name(), Role.STRONG, room);
        kit.textCentredY(name, tx, mid - 8, Tokens.N950, Role.STRONG);
        int bx = tx + width(name, Role.STRONG) + Tokens.S3;
        String badge = switch (s.state()) {
            case INCOMPATIBLE -> s.version == null ? "Other version" : s.version.getString();
            case UNREACHABLE -> "Offline";
            default -> null;
        };
        if (badge != null && bx + 60 < right) {
            badge = ellipsize(badge, Role.TINY, Math.max(30, right - bx - 12));
            Badge.draw(kit, bx, Math.round(mid - 8 - Badge.H / 2f), badge, s.state() == ServerData.State.UNREACHABLE ? Badge.Tone.NEUTRAL : Badge.Tone.WARN);
        }
        Component motd = s.motd;
        if (s.state() == ServerData.State.PINGING || s.state() == ServerData.State.INITIAL) {
            kit.textCentredY("Pinging…", tx, mid + 8, Tokens.N600, Role.SMALL);
        } else if (s.state() == ServerData.State.UNREACHABLE) {
            kit.textCentredY(ellipsize(shownAddress(s), Role.SMALL, room), tx, mid + 8, Tokens.N600, Role.SMALL);
        } else if (motd != null && !motd.getString().isBlank()) {
            r.motd.draw(ctx, font, motd, tx, mid + 8, room, smooth);
        } else {
            kit.textCentredY(ellipsize(shownAddress(s), Role.SMALL, room), tx, mid + 8, Tokens.N600, Role.SMALL);
        }
        if (hv && s.playerList != null && !s.playerList.isEmpty() && s.state() == ServerData.State.SUCCESSFUL) {
            StringBuilder who = new StringBuilder();
            for (int k = 0; k < Math.min(8, s.playerList.size()); k++) who.append(k == 0 ? "" : ", ").append(s.playerList.get(k).getString());
            if (s.playerList.size() > 8) who.append(" …");
            kit.tooltip(id, "Online now", who.toString(), cx, y, cx + cw, y2);
        }
    }

    /** The milliseconds and the live signal bars; returns the left edge. */
    private int drawPing(GuiGraphics ctx, ServerData s, int right, float mid) {
        int x = right - PingBars.WIDTH;
        PingBars.draw(ctx, x, mid, s.state(), s.ping);
        if (s.state() != ServerData.State.SUCCESSFUL || s.ping < 0) return x;
        return x - Tokens.S3 - mono(ctx, s.ping + " ms", x - Tokens.S3, mid, Tokens.N800);
    }

    /** A number in the mono font, right-aligned at {@code right}; returns its width. */
    private int mono(GuiGraphics ctx, String s, int right, float mid, int color) {
        int w = net.evadeclient.util.UiFont.tabularWidth(font, s, Role.SMALL, smooth);
        net.evadeclient.util.UiFont.drawTabular(ctx, font, s, right - w, Math.round(net.evadeclient.util.UiFont.centredY(Role.SMALL, mid, smooth)), color, Role.SMALL, smooth);
        return w;
    }

    private static String playersText(ServerData s) {
        if (s.state() != ServerData.State.SUCCESSFUL || s.players == null) return "";
        return TitleArt.compact(s.players.online()) + " / " + TitleArt.compact(s.players.max());
    }

    private static String statusText(ServerData s) {
        return switch (s.state()) {
            case SUCCESSFUL -> (s.players == null ? "online" : s.players.online() + " players") + (s.ping >= 0 ? ", " + s.ping + " ms" : "");
            case UNREACHABLE -> "offline";
            case INCOMPATIBLE -> "needs another version";
            default -> "pinging";
        };
    }

    @Override
    protected void renderFooter(GuiGraphics ctx, int x1, int y, int x2, int mx, int my) {
        int by = y + (FOOT_H - 20) / 2;
        int x = x1;
        x += drawButton("add", "Add server", "plus", x, by, 0, Button.Size.SM, SECONDARY, true, b -> add()) + Tokens.S2;
        drawButton("direct", "Direct connect", "link", x, by, 0, Button.Size.SM, GHOST, true, b -> direct());
        boolean has = selected != null;
        int r = x2;
        int jw = Button.width(kit, "Join server", Button.Size.SM, null, false);
        drawButton("joinsel", "Join server", null, r - jw, by, jw, Button.Size.SM, PRIMARY, has, b -> { if (selected != null) join(selected); });
        r -= jw + Tokens.S2;
        int ew = Button.width(kit, "Edit", Button.Size.SM, "pencil", false);
        drawButton("edit", "Edit", "pencil", r - ew, by, ew, Button.Size.SM, GHOST, has, b -> edit());
        r -= ew + Tokens.S1;
        int dw = Button.width(kit, "Delete", Button.Size.SM, "trash", false);
        drawButton("delete", "Delete", "trash", r - dw, by, dw, Button.Size.SM, GHOST_DANGER, has, b -> delete());
        r -= dw + Tokens.S1;
        int cw2 = Button.width(kit, "Copy address", Button.Size.SM, "copy", false);
        if (r - cw2 > x1 + 260) drawButton("copyip", "Copy address", "copy", r - cw2, by, cw2, Button.Size.SM, GHOST, has, b -> copyAddress());
    }

    // ------------------------------------------------------------------ actions

    private void click(Row r, String id, int button) {
        if (button == InputConstants.MOUSE_BUTTON_RIGHT) { selected = r.info; return; }
        long now = System.currentTimeMillis();
        boolean dbl = id.equals(lastClick) && now - lastClickAt < 350 && selected == r.info;
        lastClick = id;
        lastClickAt = now;
        selected = r.info;
        if (dbl) join(r.info);
    }

    private void toggleFavourite(ServerData s) {
        boolean on = MenuState.toggleFavouriteServer(s.ip);
        Notifications.push(s.name == null || s.name.isBlank() ? shownAddress(s) : s.name, on ? "Added to favourites" : "Removed from favourites", on);
    }

    /** Joins {@code s}, coming back here if the connection fails. */
    public void join(ServerData s) {
        if (minecraft == null || s == null) return;
        release();
        ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(s.ip), s, false, null);
    }

    private void refresh() {
        pinger.removeAll();
        load();
        pingAll(true);
    }

    private void add() {
        ServerData fresh = new ServerData(net.minecraft.client.resources.language.I18n.get("selectServer.defaultName"), "", ServerData.Type.OTHER);
        minecraft.setScreen(new ManageServerScreen(this, Component.translatable("selectServer.add"), ok -> {
            if (ok && list != null) {
                ServerData hidden = list.unhide(fresh.ip);
                if (hidden != null) {
                    hidden.copyNameIconFrom(fresh);
                    list.save();
                } else {
                    list.add(fresh, false);
                    list.save();
                }
                load();
                selected = list == null ? null : list.get(fresh.ip);
            }
            minecraft.setScreen(this);
        }, fresh));
    }

    private void edit() {
        ServerData s = selected;
        if (s == null || list == null) return;
        ServerData copy = new ServerData(s.name, s.ip, ServerData.Type.OTHER);
        copy.copyFrom(s);
        minecraft.setScreen(new ManageServerScreen(this, Component.translatable("selectServer.edit"), ok -> {
            if (ok && list != null) {
                String was = s.ip;
                s.copyNameIconFrom(copy);
                s.ip = copy.ip;
                s.setResourcePackStatus(copy.getResourcePackStatus());
                list.save();
                if (!was.equals(s.ip) && MenuState.isFavouriteServer(was)) {
                    MenuState.toggleFavouriteServer(was);
                    MenuState.toggleFavouriteServer(s.ip);
                }
                var pm = EvadeClient.profiles;
                String linked = was.equals(s.ip) || pm == null ? null : pm.linkedProfile(was);
                if (linked != null) { // the profile this server switches to follows its new address too
                    pm.linkServer(was, null);
                    pm.linkServer(s.ip, linked);
                }
                load();
                pingAll(true);
            }
            minecraft.setScreen(this);
        }, copy));
    }

    private void direct() {
        ServerData d = new ServerData(net.minecraft.client.resources.language.I18n.get("selectServer.defaultName"), "", ServerData.Type.OTHER);
        minecraft.setScreen(new DirectJoinServerScreen(this, ok -> {
            if (ok) join(d);
            else minecraft.setScreen(this);
        }, d));
    }

    /** Deletes the selected server at once, with Undo on the toast (puts it back where it was). */
    private void delete() {
        ServerData s = selected;
        if (s == null || list == null) return;
        int at = -1;
        for (int i = 0; i < list.size(); i++) if (list.get(i) == s) at = i;
        list.remove(s);
        list.save();
        selected = null;
        load();
        final int index = at;
        String name = s.name == null || s.name.isBlank() ? shownAddress(s) : s.name;
        Notifications.push("Deleted " + name, shownAddress(s), Notifications.Level.INFO, 6000, List.of(new Notifications.Action("Undo", () -> restore(s, index))));
    }

    private void restore(ServerData s, int index) {
        ServerList l = new ServerList(Minecraft.getInstance());
        l.load();
        if (l.get(s.ip) != null) return;
        l.add(s, false);
        for (int i = l.size() - 1; i > Math.max(0, index) && i > 0; i--) l.swap(i, i - 1);
        l.save();
        if (Minecraft.getInstance().screen == this) {
            load();
            selected = list == null ? null : list.get(s.ip);
        }
    }

    private void copyAddress() {
        if (selected == null || minecraft == null) return;
        minecraft.keyboardHandler.setClipboard(selected.ip);
        Notifications.push("Address copied", shownAddress(selected), true);
    }

    private void openClassic() {
        if (minecraft == null) return;
        release();
        minecraft.setScreen(new JoinMultiplayerScreen(parent));
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        int key = input.key();
        if (!searchFocused()) {
            if (key == InputConstants.KEY_F5) { refresh(); return true; }
            if ((key == InputConstants.KEY_DOWN || key == InputConstants.KEY_UP) && !order.isEmpty()) {
                int i = -1;
                for (int k = 0; k < order.size(); k++) if (order.get(k).info == selected) i = k;
                i = key == InputConstants.KEY_DOWN ? Math.min(order.size() - 1, i + 1) : Math.max(0, i - 1);
                selected = order.get(i).info;
                scrollTo(i);
                return true;
            }
            if ((key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) && selected != null && kit.focused() == null) {
                join(selected);
                return true;
            }
            if (key == InputConstants.KEY_DELETE && selected != null) { delete(); return true; }
        }
        return super.keyPressed(input);
    }

    /** Scroll so row {@code i} is in view (rows are evenly spaced, plus the section headers). */
    private void scrollTo(int i) {
        int favs = 0;
        for (Row r : order) if (favourite(r.info)) favs++;
        int y = i * (ROW_H + 4) + (favs > 0 ? 20 + (i >= favs ? 26 : 0) : 0);
        if (y < scrollTarget) scrollTarget = y;
        else if (y + ROW_H > scrollTarget + ch) scrollTarget = y + ROW_H - ch + 4;
    }

    // ------------------------------------------------------------------ tests

    /** Test hook: the selected server's address, or null. */
    public String selectedForTest() { return selected == null ? null : selected.ip; }

    /** Test hook: the addresses in the order shown. */
    public List<String> shownForTest() {
        List<String> out = new ArrayList<>();
        for (Row r : shown()) out.add(r.info.ip);
        return out;
    }

    /** Test hook: select the server at {@code address}. */
    public void selectForTest(String address) {
        for (Row r : rows.values()) if (r.info.ip.equals(address)) selected = r.info;
    }

    /** Test hook: delete the selected server as the Delete button does. */
    public void deleteForTest() { delete(); }

    /** Test hook: show a LAN world as if it had been found on the network. */
    public void lanForTest(String motd, String address) { lan = List.of(new LanServer(motd, address)); }

    /** Test hook: every server but the last answers, each slower than the one before. */
    public void answerForTest() {
        int n = 0;
        for (Row r : order) {
            ServerData s = r.info;
            if (++n == order.size()) { s.setState(ServerData.State.UNREACHABLE); continue; }
            s.ping = 18L * n * n;
            s.players = new net.minecraft.network.protocol.status.ServerStatus.Players(5000, 1284 / n, List.of());
            s.motd = Component.literal("   \u00a7c\u00a7lSeason 4\u00a7r \u00a77is live \u00a7f\u00bb \u00a7eNew map \u00a70and events\nplay now");
            s.setState(ServerData.State.SUCCESSFUL);
        }
    }

    /** Test hook: set the sort. */
    public static void sortForTest(String s) { sort = s; }
}

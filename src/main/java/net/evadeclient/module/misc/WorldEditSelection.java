package net.evadeclient.module.misc;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.render.RenderContext;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * WorldEdit's selection drawn in the world, like the WorldEditCUI mod: on a server (or in a world) running WorldEdit,
 * the client says it can show selections on WorldEdit's own {@code worldedit:cui} channel ("v|4"), and WorldEdit then
 * sends the selection as it changes: its shape ("s|cuboid"), its points ("p|0|x|y|z|area", "p2|0|x|z|area"), the
 * height of a polygon or cylinder ("mm|min|max"), an ellipsoid's centre and radii ("e|0|x|y|z", "e|1|rx|ry|rz") and a
 * cylinder's ("cyl|x|y|z|rx|rz"). Only drawing: nothing is sent but the hello, and nothing in the world changes.
 */
public class WorldEditSelection extends Module {
    public static final Identifier CHANNEL = Identifier.fromNamespaceAndPath("worldedit", "cui");
    /** The CUI protocol version WorldEdit 7 speaks. */
    static final int PROTOCOL = 4;

    /** WorldEdit's plugin message: plain UTF-8 text, no length prefix. */
    public record CuiPayload(String text) implements CustomPacketPayload {
        public static final Type<CuiPayload> ID = new Type<>(CHANNEL);
        public static final StreamCodec<FriendlyByteBuf, CuiPayload> CODEC = StreamCodec.ofMember(
                (p, buf) -> buf.writeBytes(p.text().getBytes(StandardCharsets.UTF_8)),
                buf -> {
                    byte[] b = new byte[Math.min(buf.readableBytes(), 32768)];
                    buf.readBytes(b);
                    buf.skipBytes(buf.readableBytes());
                    return new CuiPayload(new String(b, StandardCharsets.UTF_8));
                });
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    private final ColorSetting boxColor = add(new ColorSetting("Outline Color", 0xE0FFD21F)
            .describe("Colour of the selection's outline."));
    private final ColorSetting pointColor = add(new ColorSetting("Point Color", 0xE029D3F0)
            .describe("Colour of the boxes around the points you clicked."));
    private final BooleanSetting showPoints = add(new BooleanSetting("Show Points", true)
            .describe("Outline the blocks you picked as corners or polygon points."));
    private final BooleanSetting grid = add(new BooleanSetting("Show Grid", false)
            .describe("Draw a line every block across the faces of a cuboid selection (up to 64 blocks a side)."));

    /** The selection as WorldEdit last described it. Render thread only. */
    final Selection sel = new Selection();
    private boolean helloSent;

    public WorldEditSelection() {
        super("WorldEdit Selection", "Shows your WorldEdit selection as an outline, on servers and worlds running WorldEdit.", Category.MISC);
        setEnabled(true);
    }

    /**
     * The hello and its check, by way of WorldEdit's own protocol library when that is loaded (WorldEdit installed for
     * singleplayer brings it, and it owns the channel then); null until {@link #register} ran.
     */
    private static java.util.function.Supplier<Boolean> canSend;
    private static Runnable sendHello;

    /** Registers the channel (once, at start-up). With the WorldEditCUI mod itself installed, it draws: this stays quiet. */
    public static void register() {
        var loader = net.fabricmc.loader.api.FabricLoader.getInstance();
        if (loader.isModLoaded("worldeditcui")) return;
        try {
            if (loader.isModLoaded("worldeditcui_protocol")) registerThroughLibrary();
            else registerOwn();
        } catch (Throwable e) {
            canSend = null;
            EvadeClient.LOG.warn("WorldEdit Selection: couldn't listen on {}", CHANNEL, e);
            return;
        }
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            WorldEditSelection m = get();
            if (m != null) { m.sel.clear(); m.helloSent = false; }
        }));
    }

    private static void registerOwn() {
        PayloadTypeRegistry.playS2C().register(CuiPayload.ID, CuiPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(CuiPayload.ID, CuiPayload.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(CuiPayload.ID, (payload, ctx) -> ctx.client().execute(() -> deliver(payload.text())));
        canSend = () -> ClientPlayNetworking.canSend(CuiPayload.ID);
        sendHello = () -> ClientPlayNetworking.send(new CuiPayload("v|" + PROTOCOL));
    }

    /** WorldEdit's library already registered worldedit:cui: listen and say hello through it (by reflection, it's optional). */
    private static void registerThroughLibrary() throws ReflectiveOperationException {
        Class<?> packet = Class.forName("org.enginehub.worldeditcui.protocol.CUIPacket");
        Class<?> handler = Class.forName("org.enginehub.worldeditcui.protocol.CUIPacketHandler");
        var multi = packet.getMethod("multi");
        var type = packet.getMethod("eventType");
        var args = packet.getMethod("args");
        Object instance = handler.getMethod("instance").invoke(null);
        java.util.function.BiConsumer<Object, Object> listener = (p, ctx) -> {
            try {
                StringBuilder b = new StringBuilder((Boolean) multi.invoke(p) ? "+" : "").append(type.invoke(p));
                for (Object a : (List<?>) args.invoke(p)) b.append('|').append(a);
                String text = b.toString();
                net.minecraft.client.Minecraft.getInstance().execute(() -> deliver(text));
            } catch (ReflectiveOperationException ignored) {
            }
        };
        handler.getMethod("registerClientboundHandler", java.util.function.BiConsumer.class).invoke(instance, listener);
        @SuppressWarnings("unchecked")
        var id = (CustomPacketPayload.Type<? extends CustomPacketPayload>) packet.getField("TYPE").get(null);
        var make = packet.getConstructor(String.class, String[].class);
        canSend = () -> ClientPlayNetworking.canSend(id);
        sendHello = () -> {
            try {
                ClientPlayNetworking.send((CustomPacketPayload) make.newInstance("v", new String[]{String.valueOf(PROTOCOL)}));
            } catch (ReflectiveOperationException e) {
                EvadeClient.LOG.warn("WorldEdit Selection: couldn't say hello", e);
            }
        };
    }

    private static void deliver(String text) {
        WorldEditSelection m = get();
        if (m != null) m.sel.accept(text);
    }

    /** A message from WorldEdit (render thread). Public for tests. */
    public void onMessage(String text) { sel.accept(text); }

    /** The selection in a line, for tests: "cuboid 0,64,0 4,70,9" and the like. */
    public String summary() {
        StringBuilder b = new StringBuilder(sel.shape);
        for (int[] p : sel.points.values()) b.append(' ').append(p[0]).append(',').append(p[1]).append(',').append(p[2]);
        for (int[] p : sel.points2d.values()) b.append(' ').append(p[0]).append(',').append(p[1]);
        if (sel.hasHeight) b.append(" y").append(sel.minY).append('-').append(sel.maxY);
        if (sel.center != null) b.append(" c").append(sel.center[0]).append(',').append(sel.center[1]).append(',').append(sel.center[2]);
        if (sel.radii != null) b.append(" r").append(sel.radii[0]).append(',').append(sel.radii[1]).append(',').append(sel.radii[2]);
        return b.toString();
    }

    public static WorldEditSelection get() {
        return EvadeClient.modules == null ? null : EvadeClient.modules.get(WorldEditSelection.class);
    }

    @Override
    public void onTick() {
        // Say hello once per connection, as soon as the server has said it listens on the channel.
        if (helloSent || canSend == null || mc.getConnection() == null || mc.player == null) return;
        if (!canSend.get()) return;
        helloSent = true;
        sendHello.run();
    }

    @Override
    protected void onDisable() {
        // Turned back on, WorldEdit is asked again so it sends the current selection.
        helloSent = false;
    }

    @Override
    public void onRender(RenderContext ctx) {
        Selection s = sel;
        int c = boxColor.get(), pc = pointColor.get();
        switch (s.shape) {
            case "cuboid" -> {
                int[] a = s.points.get(0), b = s.points.get(1);
                if (a != null && b != null) {
                    double x1 = Math.min(a[0], b[0]), y1 = Math.min(a[1], b[1]), z1 = Math.min(a[2], b[2]);
                    double x2 = Math.max(a[0], b[0]) + 1, y2 = Math.max(a[1], b[1]) + 1, z2 = Math.max(a[2], b[2]) + 1;
                    ctx.boxOutline(x1, y1, z1, x2, y2, z2, c, 2f);
                    if (grid.get()) grid(ctx, x1, y1, z1, x2, y2, z2, c & 0x60FFFFFF);
                }
            }
            case "polygon2d" -> {
                List<int[]> pts = new ArrayList<>(s.points2d.values());
                if (pts.size() >= 2 && s.hasHeight) {
                    double lo = s.minY, hi = s.maxY + 1;
                    for (int i = 0; i < pts.size(); i++) {
                        int[] p = pts.get(i), q = pts.get((i + 1) % pts.size());
                        double px = p[0] + 0.5, pz = p[1] + 0.5, qx = q[0] + 0.5, qz = q[1] + 0.5;
                        ctx.line(px, lo, pz, qx, lo, qz, c, 2f);
                        ctx.line(px, hi, pz, qx, hi, qz, c, 2f);
                        ctx.line(px, lo, pz, px, hi, pz, c, 2f);
                    }
                }
                if (showPoints.get()) for (int[] p : pts) {
                    double y = s.hasHeight ? s.minY : mc.player == null ? 0 : Math.floor(mc.player.getY());
                    ctx.boxOutline(p[0], y, p[1], p[0] + 1, y + 1, p[1] + 1, pc, 1.5f);
                }
                return;
            }
            case "ellipsoid" -> {
                if (s.center != null && s.radii != null) {
                    double cx = s.center[0] + 0.5, cy = s.center[1] + 0.5, cz = s.center[2] + 0.5;
                    ring(ctx, cx, cy, cz, s.radii[0] + 0.5, s.radii[2] + 0.5, 'y', c);
                    ring(ctx, cx, cy, cz, s.radii[0] + 0.5, s.radii[1] + 0.5, 'z', c);
                    ring(ctx, cx, cy, cz, s.radii[2] + 0.5, s.radii[1] + 0.5, 'x', c);
                }
            }
            case "cylinder" -> {
                if (s.center != null && s.radii != null && s.hasHeight) {
                    double cx = s.center[0] + 0.5, cz = s.center[2] + 0.5, rx = s.radii[0] + 0.5, rz = s.radii[2] + 0.5;
                    ring(ctx, cx, s.minY, cz, rx, rz, 'y', c);
                    ring(ctx, cx, s.maxY + 1, cz, rx, rz, 'y', c);
                    for (int i = 0; i < 4; i++) {
                        double t = i * Math.PI / 2, x = cx + Math.cos(t) * rx, z = cz + Math.sin(t) * rz;
                        ctx.line(x, s.minY, z, x, s.maxY + 1, z, c, 2f);
                    }
                }
            }
            default -> { }
        }
        if (showPoints.get()) {
            for (int[] p : s.points.values()) ctx.boxOutline(p[0], p[1], p[2], p[0] + 1, p[1] + 1, p[2] + 1, pc, 1.5f);
            if (s.center != null && !s.shape.equals("cuboid"))
                ctx.boxOutline(s.center[0], s.center[1], s.center[2], s.center[0] + 1, s.center[1] + 1, s.center[2] + 1, pc, 1.5f);
        }
    }

    /** Lines every block across a cuboid's six faces (skipped when a side is over 64 blocks: it would be a wall of lines). */
    private static void grid(RenderContext ctx, double x1, double y1, double z1, double x2, double y2, double z2, int c) {
        if (x2 - x1 > 64 || y2 - y1 > 64 || z2 - z1 > 64) return;
        for (double x = x1 + 1; x < x2; x++) {
            ctx.line(x, y1, z1, x, y2, z1, c, 1f); ctx.line(x, y1, z2, x, y2, z2, c, 1f);
            ctx.line(x, y1, z1, x, y1, z2, c, 1f); ctx.line(x, y2, z1, x, y2, z2, c, 1f);
        }
        for (double y = y1 + 1; y < y2; y++) {
            ctx.line(x1, y, z1, x2, y, z1, c, 1f); ctx.line(x1, y, z2, x2, y, z2, c, 1f);
            ctx.line(x1, y, z1, x1, y, z2, c, 1f); ctx.line(x2, y, z1, x2, y, z2, c, 1f);
        }
        for (double z = z1 + 1; z < z2; z++) {
            ctx.line(x1, y1, z, x2, y1, z, c, 1f); ctx.line(x1, y2, z, x2, y2, z, c, 1f);
            ctx.line(x1, y1, z, x1, y2, z, c, 1f); ctx.line(x2, y1, z, x2, y2, z, c, 1f);
        }
    }

    /** An ellipse around (cx, cy, cz) with radii {@code a} and {@code b}, in the plane at right angles to {@code axis}. */
    private static void ring(RenderContext ctx, double cx, double cy, double cz, double a, double b, char axis, int c) {
        int n = 48;
        double px = 0, py = 0, pz = 0;
        for (int i = 0; i <= n; i++) {
            double t = i * 2 * Math.PI / n, u = Math.cos(t) * a, v = Math.sin(t) * b;
            double x, y, z;
            switch (axis) {
                case 'x' -> { x = cx; y = cy + v; z = cz + u; }
                case 'z' -> { x = cx + u; y = cy + v; z = cz; }
                default -> { x = cx + u; y = cy; z = cz + v; }
            }
            if (i > 0) ctx.line(px, py, pz, x, y, z, c, 2f);
            px = x; py = y; pz = z;
        }
    }

    /** What WorldEdit has said about the selection. */
    static final class Selection {
        String shape = "";
        /** "p" points by id: x, y, z. */
        final Map<Integer, int[]> points = new TreeMap<>();
        /** "p2" polygon points by id: x, z. */
        final Map<Integer, int[]> points2d = new TreeMap<>();
        int[] center, radii;
        int minY, maxY;
        boolean hasHeight;

        void clear() {
            shape = "";
            points.clear();
            points2d.clear();
            center = radii = null;
            hasHeight = false;
        }

        /** One CUI message. Anything that can't be read is ignored. */
        void accept(String text) {
            if (text == null || text.isEmpty()) return;
            String t = text.startsWith("+") ? text.substring(1) : text; // "+": a multi-selection part (shown the same)
            String[] f = t.split("\\|", -1);
            try {
                switch (f[0]) {
                    case "s" -> { clear(); shape = f.length > 1 ? f[1].toLowerCase(Locale.ROOT) : ""; }
                    case "p" -> points.put(Integer.parseInt(f[1]), new int[]{num(f[2]), num(f[3]), num(f[4])});
                    case "p2" -> points2d.put(Integer.parseInt(f[1]), new int[]{num(f[2]), num(f[3])});
                    case "mm" -> { minY = num(f[1]); maxY = num(f[2]); hasHeight = true; }
                    case "e" -> {
                        int[] v = {num(f[2]), num(f[3]), num(f[4])};
                        if (f[1].equals("0")) center = v; else radii = v;
                    }
                    case "cyl" -> { center = new int[]{num(f[1]), num(f[2]), num(f[3])}; radii = new int[]{num(f[4]), 0, num(f[5])}; }
                    default -> { } // "u" (update), "grid", "col" and newer messages: nothing to draw
                }
            } catch (RuntimeException ignored) {
                // A short or odd message: keep what we had.
            }
        }

        /** WorldEdit sends whole numbers, but some versions send "12.0" or a radius like "4.5". */
        private static int num(String s) { return (int) Math.floor(Double.parseDouble(s)); }
    }
}

package net.evadeclient.serverui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.serverui.CatalogScreen;
import net.evadeclient.gui.serverui.CrateScreen;
import net.evadeclient.gui.serverui.ServerChestScreen;
import net.evadeclient.gui.serverui.ServerScreen;
import net.evadeclient.gui.serverui.TreeScreen;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.module.misc.StreamerMode;
import net.evadeclient.util.Lang;
import net.fabricmc.fabric.api.client.networking.v1.C2SPlayChannelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;

import java.nio.charset.StandardCharsets;

/**
 * Menus a server draws with Evade's own screens instead of a chest, over one channel ({@code evade:core}) both ways. The
 * server sends what is on the screen; this side draws it and sends back only the id of the button that was pressed.
 * Prices, cooldowns and rules stay on the server. A server that doesn't use the channel is not affected.
 *
 * <p>A menu can only be opened by the server you are on, always says so in its footer, has no text entry except
 * search, and Esc always closes it.
 */
public final class ServerUi {
    public static final Identifier CHANNEL = Identifier.fromNamespaceAndPath("evade", "core");
    public static final int PROTOCOL = 1;
    static final int S_OPEN = 3, S_PATCH = 4, S_CLOSE = 5, S_SKIN = 6, C_HELLO = 1, C_ACTION = 3, C_CLOSED = 4;
    /** A chest that should be restyled opens right after its notice, so the notice goes stale quickly. */
    private static final long SKIN_MS = 3000;

    public record CorePayload(byte[] body) implements CustomPacketPayload {
        public static final Type<CorePayload> ID = new Type<>(CHANNEL);
        public static final StreamCodec<FriendlyByteBuf, CorePayload> CODEC = StreamCodec.ofMember(
                (p, buf) -> buf.writeBytes(p.body()),
                buf -> { byte[] b = new byte[Math.min(buf.readableBytes(), UiWire.MAX_S2C)]; buf.readBytes(b); buf.skipBytes(buf.readableBytes()); return new CorePayload(b); });
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    private static boolean told, toldOn;
    private static String skinTitle;
    private static int skinSize;
    private static long skinAt;
    private static int warnings;

    private ServerUi() {}

    public static void register() {
        try {
            PayloadTypeRegistry.playS2C().register(CorePayload.ID, CorePayload.CODEC);
            PayloadTypeRegistry.playC2S().register(CorePayload.ID, CorePayload.CODEC);
            // On the game thread already, and in order with the packets round it: a chest's notice must land before the chest.
            ClientPlayNetworking.registerGlobalReceiver(CorePayload.ID, (payload, ctx) -> handle(payload.body()));
        } catch (Exception e) {
            EvadeClient.LOG.warn("Server menus: couldn't register {}", CHANNEL, e);
            return;
        }
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> { reset(); hello(); }));
        C2SPlayChannelEvents.REGISTER.register((handler, sender, client, channels) -> {
            if (channels.contains(CHANNEL)) client.execute(ServerUi::hello);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(ServerUi::reset));
        // Tells the server when the setting is switched mid-game.
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> { if (told && toldOn != enabled()) hello(); });
    }

    private static void reset() {
        told = false;
        skinTitle = null;
        warnings = 0;
        UiData.forgetItems();
    }

    public static boolean enabled() {
        ClientSettings s = EvadeClient.modules == null ? null : EvadeClient.modules.get(ClientSettings.class);
        return s != null && s.serverMenus.get();
    }

    /** Says whether this client draws server menus: once per connection, and again when the setting changes. */
    public static void hello() {
        boolean on = enabled();
        if (told && toldOn == on || Minecraft.getInstance().getConnection() == null || !ClientPlayNetworking.canSend(CorePayload.ID)) return;
        told = true;
        toldOn = on;
        JsonObject o = new JsonObject();
        o.addProperty("v", PROTOCOL);
        o.addProperty("ui", on);
        send(C_HELLO, o);
        if (!on) net.evadeclient.api.ServerLook.offer();
    }

    /** The last thing said to the server, its packet id first (for tests). */
    public static String lastSentForTest = "";

    private static void send(int id, JsonObject o) {
        lastSentForTest = id + " " + o;
        if (Minecraft.getInstance().getConnection() == null || !ClientPlayNetworking.canSend(CorePayload.ID)) return;
        byte[] f = UiWire.encode(id, o.toString().getBytes(StandardCharsets.UTF_8));
        if (f.length <= UiWire.MAX_C2S) ClientPlayNetworking.send(new CorePayload(f));
    }

    public static void action(long token, int seq, String action, JsonObject args) {
        JsonObject o = new JsonObject();
        o.addProperty("token", token);
        o.addProperty("seq", seq);
        o.addProperty("action", action);
        if (args != null) o.add("args", args);
        send(C_ACTION, o);
    }

    public static void closed(long token) {
        JsonObject o = new JsonObject();
        o.addProperty("token", token);
        send(C_CLOSED, o);
    }

    // ------------------------------------------------------------------ from the server

    /** Handles one frame. Game thread. Anything malformed is dropped. */
    public static void handle(byte[] body) {
        UiWire w = UiWire.decode(body, UiWire.MAX_S2C);
        if (w == null || !enabled()) return;
        try {
            JsonObject o = JsonParser.parseString(new String(w.payload, StandardCharsets.UTF_8)).getAsJsonObject();
            Minecraft mc = Minecraft.getInstance();
            ServerScreen open = mc.screen instanceof ServerScreen s ? s : null;
            long token = (long) UiData.num(o, "token", -1);
            switch (w.id) {
                case S_OPEN -> open(mc, o, token);
                case S_PATCH -> {
                    JsonObject p = UiData.obj(o, "patch");
                    if (open != null && open.token() == token && p != null) open.patch(p, (long) UiData.num(o, "now", 0));
                }
                case S_CLOSE -> {
                    if (open != null && open.token() == token) open.closeQuietly();
                }
                case S_SKIN -> {
                    skinTitle = o.get("title").getAsString();
                    skinSize = (int) UiData.num(o, "size", 0);
                    skinAt = System.currentTimeMillis();
                }
                default -> { }
            }
        } catch (RuntimeException | StackOverflowError e) {
            if (warnings++ < 3) EvadeClient.LOG.warn("Server menus: ignored a message that couldn't be read: {}", e.toString());
        }
    }

    private static void open(Minecraft mc, JsonObject o, long token) {
        JsonObject screen = UiData.obj(o, "screen");
        // Never over something you are typing in or a screen that isn't part of the game: the server is told it's closed.
        if (screen == null || mc.player == null || mc.screen != null && !(mc.screen instanceof ServerScreen) && !(mc.screen instanceof ServerChestScreen)
                && !(mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>)) {
            closed(token);
            return;
        }
        UiData.forgetItems();
        long skew = (long) UiData.num(o, "now", System.currentTimeMillis()) - System.currentTimeMillis();
        Screen s = switch (UiData.id(screen, "layout")) {
            case "catalog" -> new CatalogScreen(token, skew, screen);
            case "tree" -> new TreeScreen(token, skew, screen);
            case "crate" -> new CrateScreen(token, skew, screen);
            default -> null;
        };
        if (s == null) closed(token);
        else mc.setScreen(s);
    }

    /** From the menu factory: true when this chest was announced as one to restyle, and our screen opened instead. */
    public static boolean chest(MenuType<?> type, Minecraft mc, int id, Component title) {
        String want = skinTitle;
        if (want == null) return false;
        skinTitle = null;
        int rows = type == MenuType.GENERIC_9x1 ? 1 : type == MenuType.GENERIC_9x2 ? 2 : type == MenuType.GENERIC_9x3 ? 3
                : type == MenuType.GENERIC_9x4 ? 4 : type == MenuType.GENERIC_9x5 ? 5 : type == MenuType.GENERIC_9x6 ? 6 : 0;
        if (rows == 0 || rows * 9 != skinSize || !enabled() || mc.player == null || System.currentTimeMillis() - skinAt > SKIN_MS || !want.equals(title.getString())) return false;
        ChestMenu menu = (ChestMenu) type.create(id, mc.player.getInventory());
        mc.player.containerMenu = menu;
        mc.setScreen(new ServerChestScreen(menu, title));
        return true;
    }

    /** "Menu from play.example.com" in the footer, so it's always clear who is asking (Streamer Mode hides the address). */
    public static String from() {
        var s = Minecraft.getInstance().getCurrentServer();
        String here = Lang.tr("this server");
        String who = s == null || s.ip == null || s.ip.isBlank() ? here
                : StreamerMode.hidesServerAddress() ? StreamerMode.serverName(s, here) : s.ip;
        return Lang.fmt("Menu from {0}", UiData.clean(who, 60));
    }
}

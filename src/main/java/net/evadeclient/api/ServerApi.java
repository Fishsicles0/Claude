package net.evadeclient.api;

import net.evadeclient.util.GameUi;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.render.RenderContext;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.ServerRules;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.C2SPlayChannelEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Locale;

/**
 * The Evade Server API: lets a server show things to Evade players, all purely visual or informational and all
 * chosen by the server. One plugin channel, {@code evade:api} (server to client), carries a raw UTF-8 JSON body
 * (no length prefix, like {@code evade:rules}): one message {@code {"type": "...", ...}} or an array of them.
 * When the player joins, and the server has registered {@code evade:hello}, Evade sends one hello on it so the server
 * knows Evade is there: {@code {"client":"evade","version":"2.0.1","api":1,"features":[...]}}.
 *
 * <p>Message types: {@code waypoint.add/remove/clear}, {@code cooldown.set/clear}, {@code notification},
 * {@code title}, {@code team.set/clear}, {@code border.set/clear}, {@code beam.add/remove},
 * {@code hologram.add/remove}, {@code rules}, {@code discord} and {@code reset}; since v2.5 also {@code prompt.input},
 * {@code prompt.transfer} (answered on {@code evade:reply}, see {@link ApiPrompts}), {@code economy.set/clear},
 * {@code timer.set/clear} ({@link ApiWidgets}) and {@code interaction.add/remove/clear} (player-card entries,
 * {@link ApiInteractions}); since v3.10 {@code team.status} ({@link ApiTeamStatus}), {@code meter.set/clear} (a bar such
 * as a class's energy) and {@code challenge} ({@link net.evadeclient.guard.BuildProof}). Everything is forgotten when the player disconnects or the network moves them to another
 * server.
 *
 * <p>Nothing here can show more than the player could see for themselves: team markers and holograms need a clear
 * line of sight, the minimap only shows team mates the client already has loaded or the server itself placed for their
 * own team, and no message can switch a mod on.
 */
public final class ServerApi {
    public static final Identifier CHANNEL = Identifier.fromNamespaceAndPath("evade", "api");
    public static final Identifier HELLO_CHANNEL = Identifier.fromNamespaceAndPath("evade", "hello");
    /** Version of the message format; bumped only for changes that old servers would misread. */
    public static final int API_VERSION = 1;
    /** What this client understands, as sent in the hello. */
    public static final List<String> FEATURES = List.of("waypoint", "cooldown", "notification", "title", "team",
            "border", "beam", "hologram", "rules", "settings", "discord", "prompt", "transfer", "economy", "timer", "interaction", "paste", "teamstatus", "meter", "proof");
    /** Most messages handled from one plugin message (an array). */
    static final int MAX_BATCH = 128;
    /** Server notifications: at most this many in {@link #NOTIFY_WINDOW_MS}. */
    private static final int NOTIFY_BURST = 4;
    private static final long NOTIFY_WINDOW_MS = 2000;

    /** S2C {@code evade:api}: plain bytes, no length prefix, so any server plugin can send it. */
    public record ApiPayload(byte[] body) implements CustomPacketPayload {
        public static final Type<ApiPayload> ID = new Type<>(CHANNEL);
        public static final StreamCodec<FriendlyByteBuf, ApiPayload> CODEC = StreamCodec.ofMember(
                (p, buf) -> buf.writeBytes(p.body()),
                buf -> { byte[] b = new byte[Math.min(buf.readableBytes(), 65536)]; buf.readBytes(b); buf.skipBytes(buf.readableBytes()); return new ApiPayload(b); });
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** C2S {@code evade:hello}: the same raw UTF-8 JSON format. */
    public record HelloPayload(byte[] body) implements CustomPacketPayload {
        public static final Type<HelloPayload> ID = new Type<>(HELLO_CHANNEL);
        public static final StreamCodec<FriendlyByteBuf, HelloPayload> CODEC = StreamCodec.ofMember(
                (p, buf) -> buf.writeBytes(p.body()),
                buf -> { byte[] b = new byte[Math.min(buf.readableBytes(), 65536)]; buf.readBytes(b); buf.skipBytes(buf.readableBytes()); return new HelloPayload(b); });
        @Override public Type<? extends CustomPacketPayload> type() { return ID; }
    }

    /** The connection the hello went out on (one hello per connection, however often channels are registered). */
    private static final net.evadeclient.util.Held<ClientPacketListener> helloSentOn = new net.evadeclient.util.Held<>();
    /** A hello is to be sent on the next tick. */
    private static boolean helloDue;
    /** Server-provided Discord status, for a Discord presence mod to read; null when the server sent none. */
    private static String discordText, discordDetails;
    private static final ArrayDeque<Long> recentNotifications = new ArrayDeque<>();
    /** Bad messages logged on this connection (only the first few are). */
    private static int warnings;
    /** Drawing or tick steps that have failed once (logged once each, then left alone). */
    private static final java.util.Set<String> failed = new java.util.HashSet<>();

    private ServerApi() {}

    /** Registers the channels, connection events, tick and render hooks. Call once from the mod initializer. */
    public static void register() {
        try {
            PayloadTypeRegistry.playS2C().register(ApiPayload.ID, ApiPayload.CODEC);
            PayloadTypeRegistry.playC2S().register(HelloPayload.ID, HelloPayload.CODEC);
            ApiPrompts.register();
            ApiPaste.register();
            ApolloWaypoints.register();
            ClientPlayNetworking.registerGlobalReceiver(ApiPayload.ID, (payload, ctx) -> ctx.client().execute(() -> handle(payload.body())));
        } catch (Exception e) {
            EvadeClient.LOG.warn("Server API: couldn't register {} / {}", CHANNEL, HELLO_CHANNEL, e);
        }
        // A new play connection (a join, or the network moving you to another server) starts clean and says hello.
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> client.execute(() -> {
            clear();
            helloDue = true;
        }));
        // Servers often register their channels just after the join: say hello then (still only once).
        C2SPlayChannelEvents.REGISTER.register((handler, sender, client, channels) -> {
            if (channels.contains(HELLO_CHANNEL)) client.execute(() -> helloDue = true);
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> client.execute(() -> {
            clear();
            helloDue = false;
            helloSentOn.set(null);
        }));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            // Not from the events themselves: they run before the game tells the server which channels Evade listens
            // on, and what a server sent straight back (its rules, the build check, a welcome) was dropped there.
            if (helloDue && client.player != null) {
                helloDue = false;
                sendHello(client.getConnection());
            }
            try {
                ApiTeams.tick();
                ApiHolograms.tick();
                ApiPrompts.tick();
                ApiPaste.tick();
            } catch (Exception e) {
                failed("tick", e);
            }
        });
        // Markers and holograms sit with Evade's other world labels (under chat); the title where vanilla's goes.
        HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, Identifier.fromNamespaceAndPath("evade", "server_api"),
                (ctx, tc) -> renderHud(ctx, tc.getGameTimeDeltaPartialTick(true)));
        HudElementRegistry.attachElementAfter(VanillaHudElements.TITLE_AND_SUBTITLE, Identifier.fromNamespaceAndPath("evade", "server_title"),
                (ctx, tc) -> renderTitle(ctx));
        net.evadeclient.render.WorldHooks.onWorld(ServerApi::renderWorld);
    }

    // ------------------------------------------------------------------ hello

    /** The hello body: {@code {"client":"evade","version":"…","api":1,"features":[…],"guard":{…}}}. */
    public static String helloJson() {
        JsonObject o = new JsonObject();
        o.addProperty("client", "evade");
        o.addProperty("version", EvadeClient.VERSION);
        o.addProperty("api", API_VERSION);
        JsonArray f = new JsonArray();
        for (String s : FEATURES) f.add(s);
        o.add("features", f);
        o.add("guard", guardJson(net.evadeclient.guard.InjectionGuard.tripReason()));
        return o.toString();
    }

    /**
     * The injection guard's state for servers: {@code {"v":1,"on":true,"tripped":false}}, or with
     * {@code "tripped":true,"reason":"…"} once it found a cheat tool (the Evade plugin can kick on that).
     */
    static JsonObject guardJson(String reason) {
        JsonObject g = new JsonObject();
        g.addProperty("v", 1);
        g.addProperty("on", net.evadeclient.guard.InjectionGuard.active());
        g.addProperty("tripped", reason != null);
        if (reason != null) g.addProperty("reason", reason.length() > 200 ? reason.substring(0, 200) : reason);
        return g;
    }

    /** Tells the server the guard tripped: one more hello, now with {@code guard.tripped}. Game thread. */
    public static void sendGuardTrip(String reason) {
        try {
            if (Minecraft.getInstance().getConnection() == null || !ClientPlayNetworking.canSend(HelloPayload.ID)) return;
            ClientPlayNetworking.send(new HelloPayload(helloJson().getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            EvadeClient.LOG.warn("Server API: couldn't send the guard report", e);
        }
    }

    /** Sends one more hello on the current connection (the server answers it again). False if it couldn't. */
    public static boolean helloAgain() {
        try {
            // Only where the server took a hello before (it runs the Evade plugin).
            if (Minecraft.getInstance().getConnection() == null || helloSentOn.get() != Minecraft.getInstance().getConnection()) return false;
            ClientPlayNetworking.send(new HelloPayload(helloJson().getBytes(StandardCharsets.UTF_8)));
            return true;
        } catch (Exception e) {
            EvadeClient.LOG.warn("Server API: couldn't send hello", e);
            return false;
        }
    }

    /** Sends the hello on {@code handler}'s connection once, and only if the server registered the channel. */
    private static void sendHello(ClientPacketListener handler) {
        if (handler == null || helloSentOn.get() == handler) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != handler) return;
        try {
            if (!ClientPlayNetworking.canSend(HelloPayload.ID)) return;
            ClientPlayNetworking.send(new HelloPayload(helloJson().getBytes(StandardCharsets.UTF_8)));
            helloSentOn.set(handler);
        } catch (Exception e) {
            EvadeClient.LOG.warn("Server API: couldn't send hello", e);
        }
    }

    // ------------------------------------------------------------------ messages

    /** Handles a raw {@code evade:api} body (render thread). Returns how many messages were accepted. */
    public static int handle(byte[] body) {
        return handle(new String(body, StandardCharsets.UTF_8));
    }

    /**
     * Handles one message or an array of them, as JSON text (render thread). Returns how many were accepted; bad
     * JSON, unknown types and messages missing what they need are skipped.
     */
    public static int handle(String json) {
        JsonElement root;
        try {
            root = JsonParser.parseString(json);
        } catch (Exception e) {
            warn("ignored a message that isn't valid JSON");
            return 0;
        }
        if (root.isJsonObject()) return handle(root.getAsJsonObject()) ? 1 : 0;
        if (!root.isJsonArray()) {
            warn("ignored a message that isn't a JSON object or array");
            return 0;
        }
        int n = 0, seen = 0;
        for (JsonElement e : root.getAsJsonArray()) {
            if (++seen > MAX_BATCH) break;
            if (e.isJsonObject() && handle(e.getAsJsonObject())) n++;
        }
        return n;
    }

    /** Handles one message object (render thread). Returns whether it was accepted. */
    public static boolean handle(JsonObject o) {
        String type = ApiJson.str(o, "type", "", 32).toLowerCase(Locale.ROOT);
        try {
            boolean ok = switch (type) {
                case "waypoint.add", "waypoint.remove", "waypoint.clear" -> ApiWaypoints.handle(type, o);
                case "cooldown.set", "cooldown.clear" -> ApiCooldowns.handle(type, o);
                case "team.set", "team.clear" -> ApiTeams.handle(type, o);
                case "team.status" -> ApiTeamStatus.handle(o);
                case "challenge" -> net.evadeclient.guard.BuildProof.handle(o, ApiPrompts::send);
                case "border.set", "border.clear" -> ApiBorder.handle(type, o);
                case "beam.add", "beam.remove" -> ApiBeams.handle(type, o);
                case "hologram.add", "hologram.remove" -> ApiHolograms.handle(type, o);
                case "notification" -> notification(o);
                case "title" -> ApiTitle.handle(o);
                case "rules" -> rules(o);
                case "discord" -> discord(o);
                case "prompt.input", "prompt.transfer" -> ApiPrompts.handle(type, o);
                case "economy.set", "economy.clear", "timer.set", "timer.clear", "meter.set", "meter.clear" -> ApiWidgets.handle(type, o);
                case "interaction.add", "interaction.remove", "interaction.clear" -> ApiInteractions.handle(type, o);
                case "paste.allowed", "paste.status" -> ApiPaste.handle(type, o);
                case "reset" -> { clear(); yield true; }
                default -> {
                    warn("ignored a message of unknown type \"" + type + "\"");
                    yield false;
                }
            };
            return ok;
        } catch (RuntimeException e) {
            warn("ignored a \"" + type + "\" message it couldn't read (" + e.getMessage() + ")");
            return false;
        }
    }

    /** {@code notification}: title, text, seconds (default 4, up to 15) and level (info, success or warn). */
    private static boolean notification(JsonObject o) {
        String title = ApiJson.str(o, "title", "", ApiJson.MAX_NAME);
        String text = ApiJson.str(o, "text", "", ApiJson.MAX_TEXT);
        if (title.isEmpty() && text.isEmpty()) return false;
        long now = System.currentTimeMillis();
        while (!recentNotifications.isEmpty() && now - recentNotifications.peekFirst() > NOTIFY_WINDOW_MS) recentNotifications.pollFirst();
        if (recentNotifications.size() >= NOTIFY_BURST) return false; // a flood: dropped
        recentNotifications.addLast(now);
        Notifications.Level level = switch (ApiJson.str(o, "level", "info", 16).toLowerCase(Locale.ROOT)) {
            case "success", "good", "ok" -> Notifications.Level.SUCCESS;
            case "warn", "warning", "error" -> Notifications.Level.WARN;
            default -> Notifications.Level.INFO;
        };
        double secs = ApiJson.num(o, "seconds", 4);
        Notifications.push(title, text, level, Math.round(secs * 1000));
        return true;
    }

    /**
     * {@code rules}: {@code "disable"} works exactly like an {@code evade:rules} message; {@code "settings"} limits
     * number settings for this session (see {@link ApiSettings}). Either may be left out to keep what was set before.
     */
    private static boolean rules(JsonObject o) {
        boolean any = false;
        JsonElement disable = o.get("disable");
        if (disable != null && disable.isJsonArray()) {
            JsonObject r = new JsonObject();
            r.add("disable", disable);
            ServerRules.apply(r.toString().getBytes(StandardCharsets.UTF_8));
            any = true;
        }
        JsonElement settings = o.get("settings");
        if (settings != null && settings.isJsonObject()) {
            int n = ApiSettings.apply(settings.getAsJsonObject());
            if (n > 0) Notifications.push("Server rules", n + (n == 1 ? " setting is" : " settings are") + " limited by this server", false);
            any = true;
        }
        return any;
    }

    /** {@code discord}: status text (and optional details) for the Discord presence; empty text clears it. */
    private static boolean discord(JsonObject o) {
        String text = ApiJson.str(o, "text", "", 128);
        String details = ApiJson.str(o, "details", "", 128);
        discordText = text.isEmpty() ? null : text;
        discordDetails = text.isEmpty() || details.isEmpty() ? null : details;
        return true;
    }

    /** The server's Discord status text, or null. */
    public static String discordText() { return discordText; }

    /** The server's Discord details line, or null. */
    public static String discordDetails() { return discordDetails; }

    private static void failed(String where, Exception e) {
        if (failed.add(where)) EvadeClient.LOG.warn("Server API: {} failed", where, e);
    }

    private static void warn(String what) {
        if (warnings++ < 5) EvadeClient.LOG.warn("Server API: {}", what);
    }

    /** Forgets everything the server sent (leaving, a new connection, or a {@code reset} message). */
    public static void clear() {
        ApiPaste.clear();
        ApiWaypoints.clear();
        ApiCooldowns.clear();
        ApiTeams.clear();
        ApiTeamStatus.clear();
        ApiBorder.clear();
        ApiBeams.clear();
        ApiHolograms.clear();
        ApiTitle.clear();
        ApiSettings.clear();
        ApiPrompts.clear();
        ApiWidgets.clear();
        ApiInteractions.clear();
        discordText = discordDetails = null;
        recentNotifications.clear();
        warnings = 0;
    }

    // ------------------------------------------------------------------ drawing

    private static void renderHud(GuiGraphics ctx, float td) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || GameUi.hudHidden()) return;
        try {
            ApiHolograms.render(ctx);
            ApiTeams.render(ctx, td);
            ApiWidgets.render(ctx);
        } catch (Exception e) {
            failed("HUD drawing", e);
        }
    }

    private static void renderTitle(GuiGraphics ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || GameUi.hudHidden()) return;
        try {
            ApiTitle.render(ctx);
        } catch (Exception e) {
            failed("title drawing", e);
        }
    }

    private static void renderWorld(RenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || (!ApiBorder.active() && ApiBeams.count() == 0)) return;
        try {
            ApiBorder.render(ctx);
            ApiBeams.render(ctx);
        } catch (Exception e) {
            failed("world drawing", e);
        }
        ctx.flush();
    }
}

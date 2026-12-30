package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.api.ApiWaypoints;
import net.evadeclient.api.ApolloWaypoints;
import net.evadeclient.api.ServerApi;
import net.evadeclient.module.visuals.Waypoints;
import net.evadeclient.setting.BooleanSetting;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

/**
 * Waypoints from servers that use Apollo. {@link #run} feeds messages written by Apollo's own library (1.3.0) to the
 * reader; {@link #live} joins a real server with the Apollo plugin ({@code -Devade.apollolive=127.0.0.1:25570}).
 */
final class ApolloWaypointsTest {
    private static final String KOTH = "0a49747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e776179706f696e742e76312e446973706c6179576179706f696e744d65737361676512360a044b4f5448120f0a05776f726c6410f303187720d8041a0b08ffabd5faffffffffff013001380145000080404a0708012d0000803f";
    private static final String NO_BEAM = "0a49747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e776179706f696e742e76312e446973706c6179576179706f696e744d65737361676512240a0453686f70120d0a05776f726c641014187720141a0b0880fe83f8ffffffffff013801";
    private static final String OLD = "0a49747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e776179706f696e742e76312e446973706c6179576179706f696e744d65737361676512210a034f6c64120d0a05776f726c641028187720281a0b088080fcffffffffffff01";
    private static final String HIDDEN = "0a49747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e776179706f696e742e76312e446973706c6179576179706f696e744d65737361676512280a06536563726574120d0a05776f726c64100a1877200a1a0b08ffffffffffffffffff0128013001";
    private static final String NETHER = "0a49747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e776179706f696e742e76312e446973706c6179576179706f696e744d65737361676512330a0b4e6574686572204b4f544812150a0c776f726c645f6e6574686572103c188001203c1a0b088080a8fdffffffffff013001";
    private static final String SHOW = "0a46747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e776179706f696e742e76312e53686f77576179706f696e744d65737361676512080a06536563726574";
    private static final String HIDE = "0a46747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e776179706f696e742e76312e48696465576179706f696e744d65737361676512080a06536563726574";
    private static final String REMOVE = "0a48747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e776179706f696e742e76312e52656d6f7665576179706f696e744d65737361676512060a044b4f5448";
    private static final String RESET = "0a48747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e776179706f696e742e76312e5265736574576179706f696e74734d657373616765";
    private static final String WORLD = "0a49747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e706c617965722e76312e557064617465506c61796572576f726c644d65737361676512070a05776f726c64";
    private static final String WORLD_NETHER = "0a49747970652e676f6f676c65617069732e636f6d2f6c756e6172636c69656e742e61706f6c6c6f2e706c617965722e76312e557064617465506c61796572576f726c644d657373616765120e0a0c776f726c645f6e6574686572";

    private ApolloWaypointsTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static String names() { return ApiWaypoints.all().stream().map(ApiWaypoints.ServerWaypoint::name).sorted().collect(Collectors.joining(",")); }

    private static String after(ClientGameTestContext ctx, String... hex) {
        return ctx.computeOnClient(c -> {
            for (String h : hex) ApolloWaypoints.handle(HexFormat.of().parseHex(h));
            return names();
        });
    }

    private static BooleanSetting setting(Waypoints w) {
        return (BooleanSetting) w.getSettings().stream().filter(s -> s.getName().equals("Server Waypoints")).findFirst().orElseThrow();
    }

    static void run(ClientGameTestContext ctx) {
        Waypoints wp = EvadeClient.modules.get(Waypoints.class);
        boolean was = ctx.computeOnClient(c -> { boolean b = wp.isEnabled(); wp.setEnabled(true); ApiWaypoints.newConnection(); return b; }); // earlier suites used the Evade API here
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> ApolloWaypoints.announced()), "Apollo: the channel is announced while Waypoints is on");
        String first = after(ctx, RESET, KOTH);
        check(first.equals("KOTH"), "Apollo: a waypoint arrives (" + first + ")");
        var k = ctx.computeOnClient(c -> ApiWaypoints.all().iterator().next());
        check(k.x() == -250 && k.y() == -60 && k.z() == 300 && k.color() == 0xFF5555FF && k.beam(), "Apollo: position, colour and beam are read right (" + k + ")");
        check(ctx.computeOnClient(c -> wp.visible().stream().anyMatch(s -> s.server() && s.point().name().equals("KOTH"))), "Apollo: Waypoints draws it");
        check(ctx.computeOnClient(c -> wp.here().stream().noneMatch(p -> p.name().equals("KOTH"))), "Apollo: it isn't saved with the player's own points");
        after(ctx, NO_BEAM, OLD);
        check(ctx.computeOnClient(c -> ApiWaypoints.all().stream().filter(w -> !w.beam()).map(w -> w.name()).toList()).equals(List.of("Shop")), "Apollo: only the point that asked for no beam has none");
        check(after(ctx, KOTH).equals("KOTH,Old,Shop"), "Apollo: the same name again replaces the point");
        check(after(ctx, HIDDEN).equals("KOTH,Old,Shop"), "Apollo: a hidden point stays hidden");
        check(after(ctx, SHOW).equals("KOTH,Old,Secret,Shop") && after(ctx, HIDE).equals("KOTH,Old,Shop"), "Apollo: show and hide work");
        check(after(ctx, REMOVE).equals("Old,Shop"), "Apollo: remove works");
        check(after(ctx, NETHER, WORLD).equals("Old,Shop"), "Apollo: another world's points don't show");
        check(after(ctx, WORLD_NETHER).equals("Nether KOTH"), "Apollo: they show once the player is in that world");
        String broken = ctx.computeOnClient(c -> {
            String before = names();
            byte[] good = HexFormat.of().parseHex(HIDDEN);
            for (int n = 0; n < good.length; n++) ApolloWaypoints.handle(Arrays.copyOf(good, n)); // cut short anywhere
            Random r = new Random(7);
            for (int i = 0; i < 20000; i++) {
                byte[] b = good.clone();
                for (int j = 0; j <= r.nextInt(4); j++) b[r.nextInt(b.length)] = (byte) r.nextInt(256);
                ApolloWaypoints.handle(b);
            }
            return before.equals("Nether KOTH") && ApiWaypoints.all().size() <= 256 ? "ok" : before + " " + ApiWaypoints.all().size();
        });
        check(broken.equals("ok"), "Apollo: 20,000 broken messages do no harm (" + broken + ")");
        check(after(ctx, RESET, WORLD, KOTH).equals("KOTH"), "Apollo: reset clears them");
        String both = ctx.computeOnClient(c -> { ServerApi.handle("{\"type\":\"waypoint.add\",\"id\":\"koth\",\"name\":\"KOTH\",\"x\":1,\"y\":2,\"z\":3}"); return ApiWaypoints.all().size() + " " + ApiWaypoints.all().iterator().next().x(); });
        check(both.equals("1 1"), "Apollo: a server that uses the Evade Server API shows each point once (" + both + ")");
        ctx.runOnClient(c -> { ServerApi.handle("{\"type\":\"waypoint.clear\"}"); setting(wp).set(false); });
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> !ApolloWaypoints.announced() && ApiWaypoints.all().isEmpty()), "Apollo: switching the setting off takes the channel back");
        ctx.runOnClient(c -> { setting(wp).set(true); wp.setEnabled(was); ApiWaypoints.newConnection(); });
    }

    // ------------------------------------------------------------------ a real server

    private static boolean until(ClientGameTestContext ctx, String want) {
        for (int i = 0; i < 100; i++) {
            if (ctx.computeOnClient(c -> names()).equals(want)) return true;
            ctx.waitTicks(1);
        }
        return false;
    }

    private static void step(ClientGameTestContext ctx, String cmd, String want) {
        if (cmd != null) ServerUiLive.rcon("ap " + cmd);
        boolean ok = until(ctx, want);
        check(ok, "Apollo live: " + cmd + " -> " + ctx.computeOnClient(c -> names()));
    }

    private static void join(ClientGameTestContext ctx, String address) {
        ctx.runOnClient(c -> ConnectScreen.startConnecting(new TitleScreen(), c, ServerAddress.parseString(address), new ServerData("Apollo", address, ServerData.Type.OTHER), false, null));
        for (int i = 0; i < 1200 && ctx.computeOnClient(c -> c.player == null || c.screen != null); i++) ctx.waitTicks(1);
        ctx.waitTicks(20);
    }

    private static void leave(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> { c.disconnectFromWorld(net.minecraft.network.chat.Component.literal("done")); c.setScreen(new TitleScreen()); });
        ctx.waitTicks(10);
    }

    static void live(ClientGameTestContext ctx, String address) {
        Waypoints wp = EvadeClient.modules.get(Waypoints.class);
        ctx.runOnClient(c -> wp.setEnabled(true));
        join(ctx, address);
        if (Boolean.getBoolean("evade.apollohcf")) { // Evade Network's own plugins: each point once, from the Evade API
            ctx.runOnClient(c -> c.player.connection.sendCommand("hcf join"));
            ctx.waitTicks(160);
            var all = ctx.computeOnClient(c -> List.copyOf(ApiWaypoints.all()));
            check(!all.isEmpty() && all.stream().noneMatch(w -> w.id().startsWith("apollo:")), "Evade Network live: only Evade's own points show " + all);
            check(all.stream().map(ApiWaypoints.ServerWaypoint::name).distinct().count() == all.size(), "Evade Network live: no point twice");
            leave(ctx);
            return;
        }
        step(ctx, null, "Spawn"); // Apollo's own default waypoint
        check(ServerUiLive.rcon("ap who").contains("apollo=1"), "Apollo live: the server sees a player it can send waypoints to");
        step(ctx, "reset", "");
        step(ctx, "add", "Home,KOTH Castle");
        ctx.runOnClient(c -> { c.player.setYRot(0); c.player.setXRot(-5); });
        ctx.waitTicks(200); // the toasts of a first join are gone
        ctx.waitTicks(30);
        ctx.takeScreenshot("apollo-waypoints");
        step(ctx, "show", "Home,KOTH Castle,Secret");
        step(ctx, "hide", "Home,KOTH Castle");
        step(ctx, "remove", "KOTH Castle");
        step(ctx, "nether", "Nether KOTH");
        step(ctx, "world", "KOTH Castle");
        ctx.runOnClient(c -> setting(wp).set(false));
        ctx.waitTicks(20);
        check(ServerUiLive.rcon("ap who").contains("apollo=0"), "Apollo live: setting off, the server no longer counts the player");
        check(ctx.computeOnClient(c -> names()).isEmpty(), "Apollo live: setting off, nothing left on screen");
        ctx.runOnClient(c -> setting(wp).set(true));
        step(ctx, null, "Spawn");
        leave(ctx);
        String left = ctx.computeOnClient(c -> names() + (c.getConnection() == null ? "" : " (still connected)"));
        check(left.isEmpty(), "Apollo live: nothing left after leaving " + left);
        join(ctx, address);
        step(ctx, null, "Spawn");
        leave(ctx);
    }
}

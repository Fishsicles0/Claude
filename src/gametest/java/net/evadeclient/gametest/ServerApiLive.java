package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.api.ApiTeamStatus;
import net.evadeclient.api.ApiWidgets;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/**
 * Team HUD, energy bar and build check against a real Paper server with the Evade Server API:
 * {@code -Devade.serverapilive=127.0.0.1:25599}, RCON as in {@link ServerUiLive}, and a test plugin whose {@code rig}
 * command ({@code team, noteam, meter, nometer, build}, then the player) calls EvadeApi. Not part of the normal suite.
 */
final class ServerApiLive {
    private ServerApiLive() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, String address) {
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.runOnClient(c -> { c.options.guiScale().set(3); c.options.renderDistance().set(4); c.resizeDisplay(); });
        ctx.runOnClient(c -> ConnectScreen.startConnecting(new TitleScreen(), c, ServerAddress.parseString(address), new ServerData("Test", address, ServerData.Type.OTHER), false, null));
        for (int i = 0; i < 1200 && ctx.computeOnClient(c -> c.player == null || c.level == null); i++) ctx.waitTicks(1);
        String me = ctx.computeOnClient(c -> c.player.getGameProfile().name());
        ctx.waitTicks(100);
        String build = ServerUiLive.rcon("rig build " + me) + " (answered " + ctx.computeOnClient(c -> net.evadeclient.api.ApiPrompts.lastReplyForTest()) + ")";
        check(build.contains("OTHER") || build.contains("UNKNOWN"), "The server asked for the build check and a development build isn’t a published one (" + build.strip() + ")");
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isDevelopmentEnvironment()) { // a finished jar: the server works its answer out from the file
            String jar = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("evade").orElseThrow().getOrigin().getPaths().getFirst().toAbsolutePath().toString();
            String proof = ServerUiLive.rcon("rig proof " + me + " " + jar);
            check(proof.contains("right"), "The finished jar answers the build check right (" + proof.strip() + ")");
        }
        String team = ServerUiLive.rcon("rig team " + me), meter = ServerUiLive.rcon("rig meter " + me);
        ctx.waitTicks(20);
        check(team.contains("true") && meter.contains("true"), "The server knows this client takes the team list and the energy bar (" + team.strip() + ", " + meter.strip() + ")");
        check(ctx.computeOnClient(c -> ApiTeamStatus.mates().size() == 3 && ApiWidgets.meters().size() == 1), "The team list and the energy bar arrive from a real server");
        check(ctx.computeOnClient(c -> ApiTeamStatus.range() == 20 && ApiWidgets.meters().getFirst().marks().equals(java.util.List.of(30.0, 40.0, 45.0))), "With the class's range and what its abilities cost");
        ctx.takeScreenshot("server-api-live");
        double first = ctx.computeOnClient(c -> ApiWidgets.meters().getFirst().now(System.currentTimeMillis()));
        ctx.waitTicks(60);
        check(ctx.computeOnClient(c -> ApiWidgets.meters().getFirst().now(System.currentTimeMillis())) > first + 1.5, "The energy bar fills by itself");
        ServerUiLive.rcon("rig noteam " + me);
        ServerUiLive.rcon("rig nometer " + me);
        ctx.waitTicks(20);
        check(ctx.computeOnClient(c -> ApiTeamStatus.mates().isEmpty() && ApiWidgets.meters().isEmpty()), "Both go when the server takes them away");
        ctx.runOnClient(c -> c.disconnectFromWorld(net.minecraft.network.chat.Component.literal("Done")));
        ctx.waitTicks(20);
    }
}

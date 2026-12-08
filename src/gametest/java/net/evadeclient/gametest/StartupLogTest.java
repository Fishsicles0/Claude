package net.evadeclient.gametest;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.loader.api.FabricLoader;

/**
 * The start-up log has none of the errors a player's 3.5.1 log showed: an Evade mixin Mixin refused (it's dropped
 * silently, and its feature stops working), or a shader pipeline compiled before the game had loaded any shader
 * source ("Couldn't find source for ... shader", "Couldn't compile pipeline").
 */
public final class StartupLogTest {
    private StartupLogTest() {}

    public static void run(ClientGameTestContext ctx) {
        Path log = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("latest.log");
        List<String> bad = new ArrayList<>();
        int lines = 0;
        try {
            for (String line : Files.readAllLines(log, StandardCharsets.UTF_8)) {
                lines++;
                boolean mixin = line.contains("/ERROR]") && line.contains("evade.mixins.json:");
                boolean shader = line.contains("Couldn't find source for") || line.contains("Couldn't compile pipeline");
                if (mixin || shader) bad.add(line.length() > 200 ? line.substring(0, 200) : line);
            }
        } catch (Exception e) {
            bad.add("could not read " + log + ": " + e);
        }
        check(lines > 0 && bad.isEmpty(), "Start-up log: no refused Evade mixin, no shader compiled before shaders loaded ("
                + lines + " lines" + (bad.isEmpty() ? "" : "; " + bad.size() + " bad, first: " + bad.get(0)) + ")");
    }

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        net.evadeclient.EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }
}

package net.evadeclient.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.gui.serverui.CatalogScreen;
import net.evadeclient.gui.serverui.CrateScreen;
import net.evadeclient.gui.serverui.ServerScreen;
import net.evadeclient.gui.serverui.TreeScreen;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.serverui.ServerUi;
import net.evadeclient.serverui.UiWire;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import com.mojang.blaze3d.platform.InputConstants;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;

/**
 * Menus a server draws with Evade's screens, without a server: frames recorded from a real EvadeHCF server
 * (gametest resources, serverui/) go in, and what the client would send back is checked. ServerUiLive is the same
 * thing against that server.
 */
final class ServerUiTest {
    private ServerUiTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static ClientGameTestContext ctx;
    private static long token = 100;

    private static JsonObject recorded(String name) {
        try (InputStream in = ServerUiTest.class.getResourceAsStream("/serverui/" + name + ".json")) {
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void frame(int id, JsonObject o) {
        byte[] f = UiWire.encode(id, o.toString().getBytes(StandardCharsets.UTF_8));
        ctx.runOnClient(c -> ServerUi.handle(f));
    }

    private static void open(JsonObject screen) {
        JsonObject o = new JsonObject();
        o.addProperty("token", ++token);
        o.addProperty("now", System.currentTimeMillis());
        o.add("screen", screen);
        frame(3, o);
        ctx.waitTicks(12);
    }

    private static void patch(long to, String json) {
        JsonObject o = new JsonObject();
        o.addProperty("token", to);
        o.addProperty("now", System.currentTimeMillis());
        o.add("patch", JsonParser.parseString(json));
        frame(4, o);
        ctx.waitTicks(2);
    }

    private static String sent() { return ctx.computeOnClient(c -> ServerUi.lastSentForTest); }
    private static boolean on(Class<?> screen) { return ctx.computeOnClient(c -> screen == null ? c.screen == null : screen.isInstance(c.screen)); }

    static void run(ClientGameTestContext context) {
        ctx = context;
        ctx.runOnClient(c -> { if (c.screen != null) c.setScreen(null); });
        int scale = ctx.computeOnClient(c -> c.options.guiScale().get());

        open(recorded("kits"));
        check(on(CatalogScreen.class), "Server menus: the kits screen opens");
        String first = ctx.computeOnClient(c -> ((CatalogScreen) c.screen).selectedForTest());
        ctx.getInput().pressKey(InputConstants.KEY_RIGHT);
        ctx.waitTicks(3);
        String second = ctx.computeOnClient(c -> ((CatalogScreen) c.screen).selectedForTest());
        check(first != null && !first.equals(second), "Server menus: the arrow keys pick the next kit (" + first + ", " + second + ")");
        ctx.getInput().pressKey(InputConstants.KEY_RETURN);
        ctx.waitTicks(2);
        String press = sent();
        check(press.startsWith("3 ") && press.contains("equip:" + second) && press.contains("\"token\":" + token) && press.contains("\"seq\":1"),
                "Server menus: Enter sends the button's id, the menu's token and a count, nothing else decided here (" + press + ")");
        ctx.takeScreenshot("serverui-test-kits");
        ctx.getInput().pressKey(InputConstants.KEY_ESCAPE);
        ctx.waitTicks(3);
        check(on(null) && sent().equals("4 {\"token\":" + token + "}"), "Server menus: Esc closes the screen and tells the server once");

        open(recorded("shop"));
        patch(token, "{\"funds\":77,\"balance\":[{\"label\":\"Shards\",\"value\":\"77\"}],\"entries\":{\"$ids\":{\"buy:0\":{\"cost\":99}}}}");
        boolean[] merged = new boolean[2];
        ctx.runOnClient(c -> ((ServerScreen) c.screen).forTest(d -> {
            merged[0] = d.get("funds").getAsInt() == 77;
            for (var e : d.getAsJsonArray("entries")) if (e.getAsJsonObject().get("id").getAsString().equals("buy:0")) merged[1] = e.getAsJsonObject().get("cost").getAsInt() == 99;
        }));
        check(merged[0] && merged[1], "Server menus: a change updates only what it names");
        patch(token - 1, "{\"funds\":5}");
        ctx.runOnClient(c -> ((ServerScreen) c.screen).forTest(d -> merged[0] = d.get("funds").getAsInt() == 77));
        check(merged[0], "Server menus: a change for a menu that isn't open is ignored");

        ctx.runOnClient(c -> {
            Random r = new Random(7);
            for (int i = 0; i < 400; i++) {
                byte[] b = new byte[r.nextInt(80)];
                r.nextBytes(b);
                if (i % 2 == 0 && b.length > 5) { b[0] = (byte) 0xE7; b[1] = 1; }
                ServerUi.handle(b);
            }
            ServerUi.handle(UiWire.encode(4, "[".repeat(5000).getBytes(StandardCharsets.UTF_8)));
            ServerUi.handle(UiWire.encode(3, "{\"token\":1,\"screen\":{\"layout\":\"nonsense\"}}".getBytes(StandardCharsets.UTF_8)));
        });
        ctx.waitTicks(3);
        check(on(CatalogScreen.class), "Server menus: 402 broken messages change nothing");
        JsonObject close = new JsonObject();
        close.addProperty("token", token);
        frame(5, close);
        ctx.waitTicks(3);
        check(on(null), "Server menus: the server can close its own menu");

        open(recorded("events"));
        check(on(TreeScreen.class), "Server menus: the events screen opens");
        JsonObject deep = new JsonObject();
        JsonObject at = deep;
        for (int i = 0; i < 60; i++) { JsonObject n = new JsonObject(); n.addProperty("type", "Container"); com.google.gson.JsonArray a = new com.google.gson.JsonArray(); a.add(n); at.add("children", a); if (i == 0) at.addProperty("type", "Container"); at = n; }
        JsonObject bad = new JsonObject();
        bad.addProperty("layout", "tree"); bad.addProperty("title", "Deep"); bad.add("root", deep);
        open(bad);
        check(on(TreeScreen.class), "Server menus: a menu nested 60 deep doesn't hurt");

        // Every layout at every size a player can have: nothing throws, and the shots show nothing cut off.
        JsonObject spun = recorded("crate");
        for (int s = 1; s <= 4; s++) {
            int gs = s;
            ctx.runOnClient(c -> c.options.guiScale().set(gs));
            ctx.waitTicks(3);
            for (String name : new String[]{"kits", "shop", "events", "crate"}) {
                open(recorded(name));
                check(ctx.computeOnClient(c -> c.screen instanceof ServerScreen), "Server menus: " + name + " at GUI scale " + s);
                ctx.takeScreenshot("serverui-test-" + name + "-gui" + s);
            }
        }
        ctx.runOnClient(c -> c.options.guiScale().set(scale));
        ctx.waitTicks(3);

        open(spun);
        ctx.getInput().pressKey(InputConstants.KEY_RETURN);
        ctx.waitTicks(2);
        check(sent().contains("\"action\":\"open\""), "Server menus: Enter opens the crate");
        patch(token, recorded("crate-spin").toString());
        check(ctx.computeOnClient(c -> ((CrateScreen) c.screen).running()), "Server menus: the reels turn once the server has drawn the prizes");
        ctx.getInput().pressKey(InputConstants.KEY_SPACE);
        ctx.waitTicks(6);
        check(!ctx.computeOnClient(c -> ((CrateScreen) c.screen).running()) && sent().contains("\"action\":\"done\""), "Server menus: Space skips to the prizes and says so");
        ctx.takeScreenshot("serverui-test-crate-won");

        // Reels with words, lists and nothing where the prize numbers go: drawn as empty cells, and the menu stays.
        open(spun);
        patch(token, "{\"spin\":{\"n\":2,\"ms\":800,\"gap\":100,\"rails\":[{\"cells\":[\"x\",[],null,{},1e99,-4],\"stop\":2},{\"cells\":[[1]],\"stop\":0}]}}");
        ctx.waitTicks(40);
        check(ctx.computeOnClient(c -> c.screen instanceof CrateScreen s && !s.brokenForTest()), "Server menus: reels without real prize numbers still draw");
        // Anything else in a server's menu that can't be drawn closes that menu, not the game.
        ctx.runOnClient(c -> c.setScreen(new ServerScreen(++token, 0, new JsonObject()) {
            @Override protected int renderContent(net.minecraft.client.gui.GuiGraphics g, int top, int mx, int my) { throw new IllegalStateException("a menu that can't be drawn (this test's own)"); }
        }));
        ctx.waitTicks(5);
        check(on(null), "Server menus: a menu that can't be drawn closes and the game goes on");

        ctx.runOnClient(c -> { c.setScreen(null); EvadeClient.modules.get(ClientSettings.class).serverMenus.set(false); });
        open(recorded("kits"));
        check(on(null), "Server menus: nothing opens with the setting off");
        ctx.runOnClient(c -> EvadeClient.modules.get(ClientSettings.class).serverMenus.set(true));
    }
}

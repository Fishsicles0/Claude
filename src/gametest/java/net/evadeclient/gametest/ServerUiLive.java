package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.serverui.CatalogScreen;
import net.evadeclient.gui.serverui.CrateScreen;
import net.evadeclient.gui.serverui.ServerChestScreen;
import net.evadeclient.gui.serverui.ServerScreen;
import net.evadeclient.gui.serverui.TreeScreen;
import net.evadeclient.module.client.ClientSettings;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import com.mojang.blaze3d.platform.InputConstants;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Server menus against a real Paper server running EvadeHCF: {@code -Devade.serveruilive=127.0.0.1:25599}, RCON on
 * 25598 with password "test". Not part of the normal suite (it needs that server); ServerUiTest is.
 */
final class ServerUiLive {
    private ServerUiLive() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static String rcon(String cmd) {
        try (Socket s = new Socket("127.0.0.1", 25598)) {
            s.setSoTimeout(10000);
            packet(s, 3, "test");
            return packet(s, 2, cmd);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String packet(Socket s, int type, String body) throws IOException {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        ByteBuffer o = ByteBuffer.allocate(b.length + 14).order(ByteOrder.LITTLE_ENDIAN);
        o.putInt(b.length + 10).putInt(1).putInt(type).put(b).put((byte) 0).put((byte) 0);
        s.getOutputStream().write(o.array());
        DataInputStream in = new DataInputStream(s.getInputStream());
        byte[] r = new byte[Integer.reverseBytes(in.readInt())];
        in.readFully(r);
        return new String(r, 8, r.length - 10, StandardCharsets.UTF_8);
    }

    private static ClientGameTestContext ctx;

    private static void cmd(String c) { ctx.runOnClient(mc -> mc.player.connection.sendCommand(c)); }

    private static String screen() { return ctx.computeOnClient(c -> c.screen == null ? "none" : c.screen.getClass().getSimpleName() + " '" + c.screen.getTitle().getString() + "'"); }

    private static void shot(String name) {
        ctx.waitTicks(14);
        ctx.takeScreenshot("serverui-" + name);
        EvadeClient.LOG.info("[gametest] shot {} on {}", name, screen());
    }

    private static boolean open(String c, Class<?> want, String name) {
        ctx.runOnClient(mc -> { if (mc.screen != null) mc.screen.onClose(); });
        ctx.waitTicks(12);
        cmd(c);
        for (int i = 0; i < 60; i++) {
            ctx.waitTicks(1);
            if (ctx.computeOnClient(mc -> want.isInstance(mc.screen))) break;
        }
        boolean ok = ctx.computeOnClient(mc -> want.isInstance(mc.screen));
        if (ok || ctx.computeOnClient(mc -> mc.screen != null)) shot(name);
        check(ok, "/" + c + " opens " + want.getSimpleName() + " (" + screen() + ")");
        return ok;
    }

    private static int pearls() {
        return ctx.computeOnClient(c -> { int n = 0; for (int i = 0; i < 36; i++) { var s = c.player.getInventory().getItem(i); if (s.is(net.minecraft.world.item.Items.ENDER_PEARL)) n += s.getCount(); } return n; });
    }

    /** Opens one crate for real: the reels run, stop on what the server decided, and the prize arrives. */
    private static void spin(String open, String name, String me) {
        if (!open(open, CrateScreen.class, name)) return;
        String before = rcon("data get entity " + me + " Inventory");
        key(InputConstants.KEY_RETURN);
        for (int i = 0; i < 40 && !ctx.computeOnClient(c -> c.screen instanceof CrateScreen s && s.running()); i++) ctx.waitTicks(1);
        check(ctx.computeOnClient(c -> c.screen instanceof CrateScreen s && s.running()), name + ": Enter starts the reel (" + screen() + ")");
        ctx.waitTicks(8);
        ctx.takeScreenshot("serverui-" + name + "-1");
        ctx.waitTicks(40);
        ctx.takeScreenshot("serverui-" + name + "-2");
        for (int i = 0; i < 260 && ctx.computeOnClient(c -> c.screen instanceof CrateScreen s && s.running()); i++) ctx.waitTicks(1);
        shot(name + "-won");
        String after = rcon("data get entity " + me + " Inventory");
        EvadeClient.LOG.info("[gametest] INV {} | {}", before, after);
        key(InputConstants.KEY_RETURN);
        ctx.waitTicks(10);
        key(InputConstants.KEY_SPACE);
        check(ctx.computeOnClient(c -> c.screen instanceof CrateScreen s && !s.running()), name + ": Space skips the next one");
        shot(name + "-skipped");
    }

    private static void key(int k) { ctx.getInput().pressKey(k); ctx.waitTicks(6); }

    static void run(ClientGameTestContext context, String address) {
        ctx = context;
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.runOnClient(c -> { c.options.guiScale().set(2); c.options.renderDistance().set(4); c.resizeDisplay(); });
        ctx.runOnClient(c -> ConnectScreen.startConnecting(new TitleScreen(), c, ServerAddress.parseString(address), new ServerData("Evade Network", address, ServerData.Type.OTHER), false, null));
        for (int i = 0; i < 1200 && ctx.computeOnClient(c -> c.player == null || c.level == null); i++) ctx.waitTicks(1);
        check(ctx.computeOnClient(c -> c.player != null), "joined the server (" + screen() + ")");
        String me = ctx.computeOnClient(c -> c.player.getGameProfile().name());
        rcon("op " + me);
        ctx.waitTicks(80);
        cmd("hcf menus");
        ctx.waitTicks(10);
        rcon("kpkeys give " + me + " legendary 3");
        rcon("givekey " + me + " kitpvp legendary 3");
        rcon("givekey " + me + " hcf legendary 5");
        String part = System.getProperty("evade.serveruipart", "");
        if (part.isEmpty() || part.contains("hub")) {
            cmd("hub");
            ctx.waitTicks(60);
            ctx.runOnClient(c -> c.setScreen(null));
            ctx.runOnClient(c -> { c.player.getInventory().setSelectedSlot(4); });
            ctx.waitTicks(5);
            ctx.getInput().pressKey(o -> o.keyUse);
            ctx.waitTicks(20);
            shot("realms");
            check(ctx.computeOnClient(c -> c.screen instanceof TreeScreen), "the Hub's compass opens the realm picker (" + screen() + ")");
        }
        if (part.isEmpty() || part.contains("kit")) {
            cmd("kitpvp");
            ctx.waitTicks(20);
            rcon("execute at " + me + " run fill ~-3 ~-2 ~-3 ~3 ~-2 ~3 stone");
            rcon("execute at " + me + " run tp " + me + " ~ ~1 ~");
            ctx.waitTicks(60);
            if (open("kits", CatalogScreen.class, "kits")) {
                key(InputConstants.KEY_RIGHT);
                key(InputConstants.KEY_RIGHT);
                key(InputConstants.KEY_DOWN);
                shot("kits-moved");
                ctx.getInput().typeChars("arch");
                shot("kits-search");
                EvadeClient.LOG.info("[gametest] picked {}", (String) ctx.computeOnClient(c -> ((CatalogScreen) c.screen).selectedForTest()));
                key(InputConstants.KEY_RETURN);
                ctx.waitTicks(20);
                shot("kits-equipped");
                int worn = ctx.computeOnClient(c -> c.player.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.CHEST).isEmpty() ? 0 : 1);
                check(worn == 1, "Enter on a kit puts it on");
            }
            open("kpshop", CatalogScreen.class, "kpshop");
            open("kpstats", TreeScreen.class, "kpstats");
            open("events", TreeScreen.class, "kp-events");
            for (String k : new String[]{"COMMON", "LEGENDARY"}) open("hcf menus open kpcrate:" + k, CrateScreen.class, "kpcrate-" + k.toLowerCase());
            open("cosmetics", ServerChestScreen.class, "kp-cosmetics");
        }
        if (part.isEmpty() || part.contains("spin")) {
            cmd("kitpvp");
            ctx.waitTicks(10);
            rcon("execute in minecraft:kitpvp run tp " + me + " 37 152 -31");
            rcon("execute at " + me + " run fill ~-1 151 ~-1 ~1 151 ~1 stone");
            rcon("execute in minecraft:kitpvp run tp " + me + " 37 152 -31");
            ctx.waitTicks(40);
            spin("hcf menus open kpcrate:LEGENDARY", "kpspin", me);
        }
        if (part.isEmpty() || part.contains("hcf")) {
            cmd("server hcf");
            ctx.waitTicks(40);
            EvadeClient.LOG.info("[gametest] AT {}", rcon("data get entity " + me + " Pos") + rcon("data get entity " + me + " Dimension"));
            cmd("redeem create TESTA 5 shards 500");
            ctx.waitTicks(5);
            cmd("redeem TESTA");
            cmd("givekey " + me + " hcf legendary 5");
            ctx.waitTicks(10);
            if (open("shop", CatalogScreen.class, "shop")) {
                int pearls = pearls();
                key(InputConstants.KEY_RETURN);
                ctx.waitTicks(20);
                shot("shop-bought");
                check(pearls() == pearls + 4, "Enter buys the picked offer once (" + pearls + " -> " + pearls() + " pearls)");
                key(InputConstants.KEY_ESCAPE);
                check(ctx.computeOnClient(c -> c.screen == null), "Esc closes the menu");
            }
            open("classes", CatalogScreen.class, "classes");
            if (open("schedule", TreeScreen.class, "events")) {
                ctx.getInput().setCursorPos(1590, 316); // "Today on HCF", right above the cards (1920x1080, GUI scale 2)
                ctx.waitTicks(4);
                ctx.getInput().pressMouse(0);
                ctx.waitTicks(20);
                shot("today");
                check(ctx.computeOnClient(c -> c.screen instanceof net.evadeclient.gui.serverui.ServerChestScreen), "the Today button opens the Today page (" + screen() + ")");
            }
            open("warp", TreeScreen.class, "warps");
            open("hcf menus open crate:2:0", CrateScreen.class, "crate");
            spin("hcf menus open crate:2:0", "spin", me);
            open("hcf menus open example", TreeScreen.class, "example");
        }
        if (part.isEmpty() || part.contains("chest")) {
            for (String c : new String[]{"guide", "missions", "settings", "ranks", "challenges", "profile", "titles", "enchants", "leaderboards", "daily", "sell", "weekly", "settings", "ranks", "abilities", "bounty", "punish " + me, "f map", "f top", "f", "f find", "f land", "f menu", "dash top", "webstats", "duel"}) {
                ctx.runOnClient(mc -> { if (mc.screen != null) mc.screen.onClose(); });
                ctx.waitTicks(10);
                cmd(c);
                ctx.waitTicks(16);
                if (ctx.computeOnClient(mc -> mc.screen != null)) shot("chest-" + c.replace(" ", "-"));
                boolean plain = ctx.computeOnClient(mc -> mc.screen instanceof ContainerScreen);
                EvadeClient.LOG.info("[gametest] CHEST /{} -> {}{}", c, screen(), plain ? " PLAIN" : "");
            }
        }
        if (part.isEmpty() || part.contains("hud")) {
            ctx.runOnClient(mc -> { if (mc.screen != null) mc.screen.onClose(); });
            cmd("server hcf");
            ctx.waitTicks(20);
            rcon("execute in minecraft:overworld run tp " + me + " 0 90 8");
            ctx.waitTicks(20);
            cmd("koth start nether");
            ctx.waitTicks(10);
            open("events", TreeScreen.class, "events-koth");
            ctx.runOnClient(mc -> { if (mc.screen != null) mc.screen.onClose(); });
            ctx.waitTicks(120); // a bot (holder.js) holds the Nether KOTH; this player is far away from it
            String timers = ctx.computeOnClient(mc -> net.evadeclient.api.ApiWidgets.timers().toString());
            EvadeClient.LOG.info("[gametest] TIMERS {}", timers);
            shot("hud-koth");
            cmd("server kitpvp");
            ctx.waitTicks(60);
            shot("hud-kitpvp");
        }
        if (part.isEmpty() || part.contains("off")) {
            ctx.runOnClient(c -> { if (c.screen != null) c.screen.onClose(); EvadeClient.modules.get(ClientSettings.class).serverMenus.set(false); });
            ctx.waitTicks(20);
            open("shop", ContainerScreen.class, "off-shop");
            ctx.runOnClient(c -> { c.screen.onClose(); EvadeClient.modules.get(ClientSettings.class).serverMenus.set(true); });
        }
        ctx.runOnClient(c -> { c.disconnectFromWorld(net.minecraft.network.chat.Component.literal("done")); c.setScreen(new TitleScreen()); });
        ctx.waitTicks(20);
    }
}

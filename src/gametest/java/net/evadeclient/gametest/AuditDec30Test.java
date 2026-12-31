package net.evadeclient.gametest;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.config.CloudSync;
import net.evadeclient.cosmetics.CosmeticsApi;
import net.evadeclient.cosmetics.Loadout;
import net.evadeclient.cosmetics.Slot;
import net.evadeclient.cosmetics.Wardrobe;
import net.evadeclient.map.MapStore;
import net.evadeclient.module.hud.FpsHud;
import net.evadeclient.module.mods.Zoom;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.SafeStart;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** The Dec 30 client audit: loadout codes and the bugs it fixed. -Devade.dec30only=true runs only these. */
final class AuditDec30Test {
    private AuditDec30Test() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> c.setScreen(null));
        profiles(ctx);
        newDefaults(ctx);
        lookIsAChoice(ctx);
        loadouts(ctx);
        wardrobe(ctx);
        cloudSync(ctx);
        gameSettings(ctx);
        savedState(ctx);
        streamer(ctx);
        small(ctx);
        skins(ctx);
        targetHud(ctx, sp);
        map(ctx, sp);
        together(ctx);
    }

    /** A private static field or method of the client (these fixes sit deep inside; no hooks for them in the client). */
    private static java.lang.reflect.Field field(Class<?> c, String name) {
        try {
            var f = c.getDeclaredField(name);
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static Object call(Class<?> c, Object on, String name, Class<?>[] types, Object... args) {
        try {
            var m = c.getDeclaredMethod(name, types);
            m.setAccessible(true);
            return m.invoke(on, args);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    /** Auto Sync never replaces what another PC saved before you answer, nor uploads a Safe Start's switched-off mods. */
    private static void cloudSync(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var zoom = EvadeClient.modules.get(Zoom.class);
            boolean was = zoom.isEnabled(), offline = CloudSync.offlineForTests;
            StringBuilder out = new StringBuilder();
            var dir = field(SafeStart.class, "dir");
            try {
                CloudSync.offlineForTests = true;
                CloudSync.disable();
                CloudSync.enableForTests("correct horse battery".toCharArray());
                out.append(CloudSync.pushForTests(true).join());
                CloudSync.offerForTests(java.util.Map.of("config.json", "{}".getBytes()));
                zoom.setEnabled(!was);
                EvadeClient.config.save();
                out.append(CloudSync.pushForTests(true).join()).append('/');
                CloudSync.disable();
                CloudSync.enableForTests("correct horse battery".toCharArray());
                zoom.setEnabled(false);
                Object before = dir.get(null);
                Path tmp = Files.createTempDirectory("evade-safe");
                dir.set(null, tmp);
                Files.writeString(tmp.resolve(SafeStart.STATE), "{\"modules\":[\"" + zoom.getName() + "\"]}");
                out.append(CloudSync.pushForTests(true).join());
                SafeStart.finish();
                out.append(CloudSync.pushForTests(true).join());
                dir.set(null, before);
            } catch (Exception e) { out.append(e); }
            CloudSync.disable();
            CloudSync.offlineForTests = offline;
            zoom.setEnabled(was);
            EvadeClient.config.save();
            net.evadeclient.util.Notifications.clear();
            return out.toString();
        });
        check(r.equals("10/01"), "Auto Sync: nothing is uploaded while it asks about your other PC, or during a Safe Start (" + r + ")");
    }

    private static void gameSettings(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.client.ProfileGameSettings.class);
            double sens = c.options.sensitivity().get();
            int fov = c.options.fov().get();
            StringBuilder out = new StringBuilder();
            c.options.fov().set(75);
            m.setPacks.set(false);
            m.setSensitivity.set(true);
            m.sensitivity.set(40.0);
            m.setFov.set(true);
            m.fov.set(95.0);
            m.setEnabled(true);
            m.applyForTests();
            out.append(c.options.fov().get()).append('/');
            m.setFov.set(false); // the next profile sets the sensitivity only
            m.applyForTests();
            out.append(c.options.fov().get()).append('/');
            c.options.fov().set(80);
            m.setEnabled(false);
            out.append(c.options.fov().get()).append('/').append(Math.abs(c.options.sensitivity().get() - sens) < 1e-6);
            m.sensitivity.reset();
            m.fov.reset();
            m.setSensitivity.reset();
            c.options.fov().set(fov);
            return out.toString();
        });
        check(r.equals("95/75/80/true"), "Profile Game Settings: a value the next profile doesn't set goes back to yours, and one you change yourself stays (" + r + ")");
    }

    /** Mods that are on (or off) only for the moment are saved the way the player left them. */
    private static void savedState(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var zoom = EvadeClient.modules.get(Zoom.class);
            var fog = EvadeClient.modules.get(net.evadeclient.module.visuals.NoFog.class);
            var fps = EvadeClient.modules.get(FpsHud.class);
            boolean holdBind = false, z = zoom.isEnabled(), f = fog.isEnabled(), h = fps.isEnabled();
            StringBuilder out = new StringBuilder();
            var noFog = field(net.evadeclient.replay.ReplayOverrides.class, "noFogBefore");
            var phase = field(net.evadeclient.util.FpsDoctor.class, "phase");
            var step = field(net.evadeclient.util.FpsDoctor.class, "step");
            var plan = field(net.evadeclient.util.FpsDoctor.class, "plan");
            Path tmp = null;
            try {
                tmp = Files.createTempFile("evade", ".json");
                @SuppressWarnings("unchecked") var held = (List<Object>) field(net.evadeclient.module.ModuleManager.class, "heldOn").get(EvadeClient.modules);
                holdBind = zoom.isHoldBind();
                zoom.setHoldBind(true);
                zoom.setEnabled(true);
                held.add(zoom);
                fog.setEnabled(true);
                noFog.set(null, false);
                fps.setEnabled(false);
                Object idle = phase.get(null);
                @SuppressWarnings("unchecked") var planned = (List<Object>) plan.get(null);
                planned.add(0, fps); // ahead of what an earlier check left there
                int at = step.getInt(null);
                step.setInt(null, 1);
                phase.set(null, phase.getType().getEnumConstants()[1]);
                EvadeClient.config.saveTo(tmp);
                phase.set(null, idle);
                step.setInt(null, at);
                planned.remove(fps);
                held.remove(zoom);
                noFog.set(null, null);
                JsonObject o = JsonParser.parseString(Files.readString(tmp)).getAsJsonObject();
                for (var m : List.of(zoom, fog, fps)) out.append(o.getAsJsonObject(m.getName()).get("enabled").getAsBoolean()).append(' ');
                Files.delete(tmp);
            } catch (Exception e) { out.append(e); }
            zoom.setHoldBind(holdBind);
            zoom.setEnabled(z);
            fog.setEnabled(f);
            fps.setEnabled(h);
            EvadeClient.config.save();
            return out.toString().strip();
        });
        check(r.equals("false false true"), "Saving: a mod held on by its key, or by a replay scene, is saved off, and one the FPS Doctor paused is saved on (" + r + ")");
    }

    private static void streamer(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var s = EvadeClient.modules.get(net.evadeclient.module.misc.StreamerMode.class);
            var sch = EvadeClient.modules.get(net.evadeclient.module.misc.Schematics.class);
            boolean on = s.isEnabled();
            boolean nick = s.nickHider.get();
            s.nickHider.set(false);
            s.setEnabled(false);
            StringBuilder out = new StringBuilder();
            Class<?>[] axis = {net.evadeclient.module.misc.Schematics.class, int.class};
            for (int i = 0; i < 2; i++) {
                s.setEnabled(i == 1);
                out.append(net.evadeclient.util.Placeholders.resolve("x").equals("?"))
                        .append(((String) call(net.evadeclient.module.misc.Schematics.class, null, "spot", new Class<?>[]{net.minecraft.core.BlockPos.class}, new net.minecraft.core.BlockPos(12345, 1, 2))).contains("12345"))
                        .append(i == 1 && ((String) call(net.evadeclient.gui.SchematicBrowserScreen.class, null, "shownCoord", axis, sch, 0)).isEmpty()).append('/');
            }
            s.setEnabled(on);
            s.nickHider.set(nick);
            net.evadeclient.util.Notifications.clear();
            return out.toString();
        });
        String n = ctx.computeOnClient(c -> {
            var s = EvadeClient.modules.get(net.evadeclient.module.misc.StreamerMode.class);
            boolean on = s.isEnabled(), nick = s.nickHider.get();
            s.nickHider.set(false);
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < 2; i++) {
                s.setEnabled(i == 1);
                for (String name : new String[]{"My Server", "", "Play.Example.net", "play.example.net:25565"})
                    out.append(net.evadeclient.module.misc.StreamerMode.serverName(new net.minecraft.client.multiplayer.ServerData(name,
                            "play.example.net", net.minecraft.client.multiplayer.ServerData.Type.OTHER), "Server")).append('/');
            }
            s.setEnabled(on);
            s.nickHider.set(nick);
            net.evadeclient.util.Notifications.clear();
            return out.toString();
        });
        check(n.equals("My Server/play.example.net/Play.Example.net/play.example.net:25565/My Server/Server/Server/Server/"),
                "Streamer Mode: a server whose name in your list is its address doesn't give the address away (" + n + ")");
        check(r.equals("falsetruefalse/truefalsetrue/"), "Streamer Mode: custom text, schematic replies and the position boxes don't give your coordinates away (" + r + ")");
    }

    /** 3.9.1: where the new parts meet older ones (Streamer Mode, support details, leaving a world, replays). */
    private static void together(ClientGameTestContext ctx) {
        String from = ctx.computeOnClient(c -> {
            var s = EvadeClient.modules.get(net.evadeclient.module.misc.StreamerMode.class);
            boolean on = s.isEnabled(), nick = s.nickHider.get();
            var conn = c.getConnection();
            var was = conn == null ? null : conn.getServerData();
            s.nickHider.set(false);
            StringBuilder out = new StringBuilder();
            try {
                for (int i = 0; i < 2; i++) {
                    s.setEnabled(i == 1);
                    for (String name : new String[]{"My Server", "play.example.net"}) {
                        setServer(conn, new net.minecraft.client.multiplayer.ServerData(name, "play.example.net", net.minecraft.client.multiplayer.ServerData.Type.OTHER));
                        out.append(net.evadeclient.serverui.ServerUi.from()).append('/');
                    }
                }
            } finally {
                setServer(conn, was);
                s.setEnabled(on);
                s.nickHider.set(nick);
                net.evadeclient.util.Notifications.clear();
            }
            return out.toString();
        });
        check(from.equals("Menu from play.example.net/Menu from play.example.net/Menu from My Server/Menu from this server/"),
                "Server menus: the footer names the server, and Streamer Mode keeps its address out of it (" + from + ")");

        check(ctx.computeOnClient(c -> { String d = net.evadeclient.util.SupportInfo.text(); return !d.contains("Auto Clicker") && !d.contains(c.getUser().getName()); }),
                "Copy my details: nothing about one player's own account");

        String plain = ctx.computeOnClient(c -> {
            StringBuilder strong = new StringBuilder();
            for (var m : EvadeClient.modules.all())
                for (Class<?> k = m.getClass(); k != null && k != Object.class; k = k.getSuperclass())
                    for (var f : k.getDeclaredFields())
                        if (net.minecraft.world.level.Level.class.isAssignableFrom(f.getType())) strong.append(m.getName()).append('.').append(f.getName()).append(' ');
            return strong.toString();
        });
        check(plain.isEmpty(), "No mod keeps the world you left in a plain field (" + plain + ")");
    }

    /** The connection's own ServerData, found by its type: a finished jar runs on names other than the source's. */
    private static void setServer(Object o, net.minecraft.client.multiplayer.ServerData value) {
        for (Class<?> k = o.getClass(); k != null; k = k.getSuperclass())
            for (var f : k.getDeclaredFields()) {
                if (f.getType() != net.minecraft.client.multiplayer.ServerData.class) continue;
                try {
                    f.setAccessible(true);
                    f.set(o, value);
                    return;
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException(e);
                }
            }
        throw new IllegalStateException("no server data on " + o.getClass());
    }

    private static void small(ClientGameTestContext ctx) {
        String version = ctx.computeOnClient(c -> net.evadeclient.mods.ModrinthApi.GAME_VERSION + "/" + net.minecraft.SharedConstants.getCurrentVersion().name());
        check(version.split("/")[0].equals(version.split("/")[1]), "Mod browser: looks for mods for the Minecraft version that's running (" + version + ")");

        // every block different, with more kinds than fit in one byte: the biggest a paste can get for its size
        short[] noisy = new short[4096];
        for (int i = 0; i < noisy.length; i++) noisy[i] = (short) (20_000 + i);
        boolean same;
        try {
            same = java.util.Arrays.equals(noisy, net.evadeclient.api.PasteCodec.decode(net.evadeclient.api.PasteCodec.encode(noisy), noisy.length, 32_000));
        } catch (IllegalArgumentException e) { same = false; }
        check(same, "Server paste: a build where every block differs is read back whole");

        String queue = ctx.computeOnClient(c -> {
            Class<?> q = net.evadeclient.replay.RenderQueue.class;
            Path a = Path.of("audit-a.evreplay"), b = Path.of("audit-b.evreplay");
            net.evadeclient.replay.RenderQueue.add(a, true);
            call(q, null, "moved", new Class<?>[]{Path.class, Path.class}, a, b);
            boolean moved = net.evadeclient.replay.RenderQueue.jobs().stream().anyMatch(j -> j.replay().equals(b) && j.share());
            boolean left = net.evadeclient.replay.RenderQueue.jobs().stream().anyMatch(j -> j.replay().equals(a));
            net.evadeclient.replay.RenderQueue.remove(b);
            return moved + "/" + left;
        });
        check(queue.equals("true/false"), "Render queue: a renamed replay keeps its place and share link (" + queue + ")");
    }

    /** A damaged skin list is rebuilt from the skins themselves instead of starting empty. */
    private static void skins(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            Path old = net.evadeclient.skins.SkinLibrary.dirForTests;
            try {
                Path dir = Files.createTempDirectory("evade-skins");
                net.evadeclient.skins.SkinLibrary.dirForTests = dir;
                net.evadeclient.skins.SkinLibrary.resetForTests();
                try (var img = new com.mojang.blaze3d.platform.NativeImage(64, 64, true)) {
                    img.fillRect(0, 0, 64, 64, 0xFF336699);
                    img.writeToFile(dir.resolve("0123456789abcdef0123456789abcdef01234567.png"));
                }
                Files.writeString(dir.resolve("library.json"), "{\"skins\":[{\"id\":");
                int n = net.evadeclient.skins.SkinLibrary.all().size();
                return n + "/" + Files.exists(dir.resolve("library.json.damaged"));
            } catch (Exception e) {
                return e.toString();
            } finally {
                net.evadeclient.skins.SkinLibrary.dirForTests = old;
                net.evadeclient.skins.SkinLibrary.resetForTests();
            }
        });
        check(r.equals("1/true"), "Skin library: a damaged list is rebuilt from the saved skins (" + r + ")");
    }

    /** Save To Disk ticked later in a visit adds to the saved map instead of writing over it. */
    /** Target HUD: only a player you can see, and only the health the server shows. */
    private static void targetHud(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        final int botId = 9_120_301;
        var hud = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.TargetHud.class));
        boolean on = ctx.computeOnClient(c -> hud.isEnabled());
        check(!ctx.computeOnClient(c -> EvadeClient.config.defaultEnabled(hud)), "Target HUD: off until you turn it on");
        sp.getServer().runCommand("tp @a 8.5 -60 8.5 0 0");
        ctx.waitFor(c -> c.player.distanceToSqr(8.5, -60, 8.5) < 1, 100); // an earlier test may have left you far away
        sp.getClientWorld().waitForChunksRender();
        sp.getServer().runCommand("fill 6 -60 9 11 -57 13 minecraft:air");
        sp.getClientWorld().waitForChunksRender();
        ctx.runOnClient(c -> {
            c.setScreen(null);
            c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
            var bot = new net.minecraft.client.player.RemotePlayer(c.level, new com.mojang.authlib.GameProfile(java.util.UUID.fromString("c0a8f3e2-0000-4000-8000-0000000d3001"), "TargetBot"));
            bot.setId(botId);
            bot.snapTo(8.5, -60, 11.5, 180f, 0f);
            bot.xo = 8.5; bot.yo = -60; bot.zo = 11.5;
            bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_HELMET));
            bot.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.NETHERITE_CHESTPLATE));
            c.level.addEntity(bot);
            hud.setEnabled(true);
            hud.onAttack(bot);
        });
        ctx.waitTicks(4);
        String seen = ctx.computeOnClient(c -> {
            var bot = (net.minecraft.world.entity.player.Player) c.level.getEntity(botId);
            boolean none = net.evadeclient.module.hud.TargetHud.serverHealth(bot) == null;
            var sb = c.level.getScoreboard();
            var o = sb.addObjective("evade_hp", net.minecraft.world.scores.criteria.ObjectiveCriteria.DUMMY, net.minecraft.network.chat.Component.literal("health"),
                    net.minecraft.world.scores.criteria.ObjectiveCriteria.RenderType.INTEGER, false, null);
            sb.setDisplayObjective(net.minecraft.world.scores.DisplaySlot.BELOW_NAME, o);
            sb.getOrCreatePlayerScore(bot, o).set(17);
            var shown = net.evadeclient.module.hud.TargetHud.serverHealth(bot);
            return (hud.target() == bot) + "/" + none + "/" + (shown == null ? null : shown.getString());
        });
        check(seen.equals("true/true/17 health"), "Target HUD: the player you hit is on the card, with health only when the server shows it (" + seen + ")");
        ctx.waitTicks(3);
        ctx.takeScreenshot("dec30-target-hud");
        String size = ctx.computeOnClient(c -> hud.isShowing() + " " + hud.getWidth() + "x" + hud.getHeight());
        check(size.startsWith("true"), "Target HUD: the card draws (" + size + ")");
        sp.getServer().runCommand("fill 6 -60 10 11 -57 10 minecraft:stone");
        ctx.waitTicks(15);
        boolean behindWall = ctx.computeOnClient(c -> { hud.onAttack(c.level.getEntity(botId)); return hud.target() == null; });
        sp.getServer().runCommand("fill 6 -60 10 11 -57 10 minecraft:air");
        ctx.waitTicks(5);
        String gone = ctx.computeOnClient(c -> {
            var bot = c.level.getEntity(botId);
            hud.onAttack(bot);
            boolean back = hud.target() == bot;
            bot.setInvisible(true);
            for (int i = 0; i < 8; i++) hud.onTick();
            boolean invisible = hud.target() == null;
            var sb = c.level.getScoreboard();
            sb.removeObjective(sb.getObjective("evade_hp"));
            c.level.removeEntity(botId, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            hud.setEnabled(on);
            return back + "/" + invisible;
        });
        check(behindWall && gone.equals("true/true"), "Target HUD: gone behind a wall and while invisible (" + behindWall + "/" + gone + ")");
    }

    private static void map(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var wm = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.visuals.WorldMap.class));
        var save = (net.evadeclient.setting.BooleanSetting) wm.getSettings().stream().filter(x -> x.getName().equals("Save To Disk")).findFirst().orElseThrow();
        boolean on = ctx.computeOnClient(c -> { boolean was = wm.isEnabled(); wm.setEnabled(true); save.set(true); return was; });
        sp.getServer().runCommand("tp @a 8 -60 8 0 90");
        sp.getClientWorld().waitForChunksRender();
        ctx.waitTicks(60);
        int home = ctx.computeOnClient(c -> MapStore.column(8, 8));
        sp.getServer().runCommand("tp @a 440 -60 8 0 90"); // far enough that home unloads, still in the same map file
        sp.getClientWorld().waitForChunksRender();
        ctx.waitTicks(60);
        ctx.runOnClient(c -> { MapStore.flushForTest(); save.set(false); });
        ctx.waitTicks(3);
        ctx.runOnClient(c -> MapStore.reloadForTest());
        sp.getServer().runCommand("setblock 440 -58 8 minecraft:gold_block"); // something to map while it isn't saving
        ctx.waitTicks(30);
        int without = ctx.computeOnClient(c -> MapStore.column(8, 8));
        ctx.runOnClient(c -> save.set(true));
        ctx.waitTicks(3);
        ctx.runOnClient(c -> MapStore.settleForTest());
        ctx.waitTicks(3);
        ctx.runOnClient(c -> { MapStore.flushForTest(); MapStore.reloadForTest(); MapStore.column(8, 8); });
        ctx.waitTicks(3);
        ctx.runOnClient(c -> MapStore.settleForTest());
        int after = ctx.computeOnClient(c -> MapStore.column(8, 8));
        sp.getServer().runCommand("setblock 440 -58 8 minecraft:air");
        sp.getServer().runCommand("tp @a 8 -60 8 0 0");
        ctx.runOnClient(c -> { save.reset(); wm.setEnabled(on); });
        ctx.waitTicks(20);
        check(home != 0 && without == 0 && after == home, "World Map: turning on Save To Disk keeps what was saved before (" + home + "/" + without + "/" + after + ")");
    }

    private static void profiles(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var pm = EvadeClient.profiles;
            var fps = EvadeClient.modules.get(FpsHud.class);
            var zoom = EvadeClient.modules.get(Zoom.class);
            String was = pm.active();
            boolean on = fps.isEnabled();
            StringBuilder out = new StringBuilder();
            try {
                // A profile from before the FPS widget had this setting, and before Zoom existed.
                pm.delete("Old One");
                EvadeClient.config.saveTo(pm.file("Old One"));
                JsonObject o = JsonParser.parseString(Files.readString(pm.file("Old One"))).getAsJsonObject();
                o.remove(zoom.getName());
                o.getAsJsonObject(fps.getName()).getAsJsonObject("settings").remove(fps.scale.getName());
                Files.writeString(pm.file("Old One"), o.toString());
                fps.scale.set(2.0);
                zoom.setEnabled(!EvadeClient.config.defaultEnabled(zoom));
                EvadeClient.config.save();
                pm.switchTo("Old One");
                out.append(fps.scale.isDefault()).append(zoom.isEnabled() == EvadeClient.config.defaultEnabled(zoom));
                pm.switchTo(was);
                out.append(fps.scale.get() == 2.0);
            } catch (java.io.IOException e) { out.append(e); }
            pm.switchTo(was);
            fps.scale.reset();
            fps.setEnabled(on);
            zoom.setEnabled(EvadeClient.config.defaultEnabled(zoom));
            pm.delete("Old One");
            EvadeClient.config.save();
            return out.toString();
        });
        check(r.equals("truetruetrue"), "Profiles: what an old profile doesn't mention goes to default instead of leaking from the last one (" + r + ")");
    }

    /** Settings saved by 3.8 and earlier: the mods 3.9 turned on by default come on once, unless they had been set up. */
    private static void newDefaults(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var pm = EvadeClient.profiles;
            var bar = EvadeClient.modules.get(net.evadeclient.module.visuals.Scoreboard.class);
            var boss = EvadeClient.modules.get(net.evadeclient.module.visuals.BossBar.class);
            String was = pm.active(), coords = EvadeClient.modules.get(net.evadeclient.module.hud.CoordsHud.class).getName();
            EvadeClient.config.save();
            StringBuilder out = new StringBuilder();
            try {
                for (String kind : new String[]{"untouched", "set up", "on", "code"}) {
                    pm.delete("Old Look");
                    EvadeClient.config.saveTo(pm.file("Old Look"));
                    JsonObject o = JsonParser.parseString(Files.readString(pm.file("Old Look"))).getAsJsonObject();
                    o.addProperty("_format", 3);
                    JsonObject b = o.getAsJsonObject(bar.getName()), s = new JsonObject();
                    b.addProperty("enabled", kind.equals("on"));
                    b.add("settings", s);
                    s.addProperty("Vanilla Look", true);
                    s.addProperty("Numbers", "Hidden");
                    s.addProperty("Background Style", "Evade");
                    s.addProperty(bar.maxLines.getName(), kind.equals("set up") ? 7 : bar.maxLines.getDefault());
                    if (kind.equals("code")) { // a share code from 3.8: only what was changed
                        b.remove("enabled");
                        b.add("settings", s = new JsonObject());
                        s.addProperty(bar.maxLines.getName(), 7);
                    }
                    o.getAsJsonObject(boss.getName()).addProperty("enabled", false);
                    o.getAsJsonObject(coords).getAsJsonObject("settings").addProperty("Label Color", 0xFFB8B8C0);
                    Files.writeString(pm.file("Old Look"), o.toString());
                    pm.switchTo("Old Look");
                    JsonObject now = JsonParser.parseString(Files.readString(pm.file("Old Look"))).getAsJsonObject();
                    boolean label = now.getAsJsonObject(coords).getAsJsonObject("settings").get("Label Color").getAsInt() != 0xFFB8B8C0;
                    out.append(bar.isEnabled() ? "on" : "off").append(bar.vanillaLook.get() ? " vanilla " : " new ").append(bar.numbers.get())
                            .append(boss.isEnabled() ? " boss" : "").append(label ? " label" : "").append('/');
                    pm.switchTo(was);
                }
            } catch (Exception e) { out.append(e); }
            pm.switchTo(was);
            pm.delete("Old Look");
            return out.toString();
        });
        check(r.equals("on new Auto boss label/off vanilla Hidden boss label/on vanilla Hidden boss label/off vanilla Hidden boss label/"),
                "Settings from before 3.9: the new Scoreboard, Boss Bar and label colours come on once, a mod you had set up stays as it was (" + r + ")");
    }

    /** Settings from 3.10.0 and before: Evade's in-game look goes off once, what is picked afterwards stays, waypoints aren't touched. */
    private static void lookIsAChoice(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var pm = EvadeClient.profiles;
            String was = pm.active();
            EvadeClient.config.save();
            StringBuilder out = new StringBuilder(EvadeClientGameTest.serverLook()).append('/');
            try {
                pm.delete("Before 3101");
                EvadeClient.config.saveTo(pm.file("Before 3101"));
                JsonObject o = JsonParser.parseString(Files.readString(pm.file("Before 3101"))).getAsJsonObject();
                o.addProperty("_format", 4);
                o.getAsJsonObject("Client Settings").getAsJsonObject("settings").remove("Server Timers");
                Files.writeString(pm.file("Before 3101"), o.toString());
                pm.switchTo("Before 3101");
                out.append(EvadeClientGameTest.serverLook()).append('/');
                net.evadeclient.api.ServerLook.all(true);
                EvadeClient.config.save();
                pm.switchTo(was);
                pm.switchTo("Before 3101");
                out.append(EvadeClientGameTest.serverLook());
            } catch (Exception e) { out.append(e); }
            pm.switchTo(was);
            pm.delete("Before 3101");
            return out.toString();
        });
        check(r.equals("on on on on on waypoints/off off off off off waypoints/on on on on off waypoints"),
                "Settings from before 3.10.1: Evade's in-game look goes off once, and stays on when you pick it (" + r + ")");
        String tip = ctx.computeOnClient(c -> {
            var cs = EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
            net.evadeclient.api.ServerLook.all(false);
            cs.serverLookTip.set(true);
            Notifications.clear();
            String team = "{\"type\":\"meter.set\",\"id\":\"t\",\"label\":\"Bard Energy\",\"value\":40,\"max\":100}";
            net.evadeclient.api.ServerApi.handle(team);
            boolean told = !cs.serverLookTip.get();
            return told + " " + EvadeClientGameTest.serverLook();
        });
        ctx.waitTicks(15);
        ctx.takeScreenshot("server-look-tip");
        ctx.runOnClient(c -> { Notifications.clear(); net.evadeclient.api.ServerApi.clear(); net.evadeclient.api.ServerLook.all(true); });
        check(tip.equals("true off off off off on waypoints"), "A server with something for Evade says so once and switches nothing on (" + tip + ")");
        StringBuilder cut = new StringBuilder();
        for (String lang : new String[]{"en", "es", "pt", "de", "fr", "pl", "ru"}) {
            ctx.runOnClient(c -> {
                net.evadeclient.util.Lang.forceForTest(lang.equals("en") ? null : lang);
                EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class).serverLookTip.set(true);
                Notifications.clear();
                net.evadeclient.api.ServerLook.offer();
                Notifications.shortenedForTest = null;
            });
            ctx.waitTicks(12);
            ctx.takeScreenshot("server-look-tip-" + lang);
            if (Notifications.shortenedForTest != null) cut.append(lang).append(": ").append(Notifications.shortenedForTest).append("; ");
        }
        ctx.runOnClient(c -> { net.evadeclient.util.Lang.forceForTest(null); Notifications.clear(); });
        check(cut.isEmpty(), "The tip fits its card in every language (" + cut + ")");

        String code = ctx.computeOnClient(c -> {
            var t = EvadeClient.modules.get(net.evadeclient.module.misc.TitleScreenModule.class);
            boolean on = t.isEnabled(), pause = t.pauseMenu.get();
            t.pauseMenu.set(true);
            String shared = net.evadeclient.config.ModShare.code(t);
            t.setEnabled(false);
            t.pauseMenu.set(false);
            boolean ok = net.evadeclient.config.ModShare.apply(shared, t).ok();
            net.evadeclient.module.misc.TitleScreenModule.applyPending();
            String out = ok + " " + t.pauseMenu.get() + " " + t.isEnabled();
            t.setEnabled(on);
            t.pauseMenu.set(pause);
            return out;
        });
        check(code.equals("true true false"), "A Title Screen share code brings its settings and leaves the title screen off if you had it off (" + code + ")");
    }

    private static void loadouts(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var pm = EvadeClient.profiles;
            var fps = EvadeClient.modules.get(FpsHud.class);
            String was = pm.active();
            boolean test = Wardrobe.testMode();
            Loadout wore = Wardrobe.equipped();
            Wardrobe.setTestMode(true);
            StringBuilder out = new StringBuilder();
            var cape = net.evadeclient.cosmetics.CosmeticsCatalog.all().stream().filter(i -> i.slot == Slot.CAPE && Wardrobe.owns(i.id)).findFirst().orElseThrow();
            Wardrobe.wear(Loadout.EMPTY.with(Slot.CAPE, new Loadout.Worn(cape.id, -1)));
            int x = fps.x;
            fps.x = 77;
            fps.scale.set(1.5);
            EvadeClient.config.save();
            String code = pm.loadoutCode(was), plain = pm.shareCode(was);
            fps.x = x;
            fps.scale.reset();
            EvadeClient.config.save();
            Wardrobe.wear(Loadout.EMPTY);
            var res = pm.importProfile("my setup: " + code + " enjoy");
            out.append(res.ok()).append(res.hasLook()).append(fps.x == x).append(Wardrobe.equipped().isEmpty()).append('/');
            boolean used = pm.use(res);
            out.append(used).append(fps.x == 77).append(fps.scale.get() == 1.5)
                    .append(Wardrobe.equipped().get(Slot.CAPE) != null && Wardrobe.equipped().get(Slot.CAPE).id().equals(cape.id)).append('/');
            var p2 = pm.importProfile(plain);
            out.append(p2.ok()).append(!p2.hasLook());
            pm.switchTo(was);
            pm.delete(res.name());
            pm.delete(p2.name());
            for (int i = 0; i < Wardrobe.OUTFITS; i++) if (Wardrobe.outfit(i) != null && Wardrobe.outfit(i).name().equals(res.name())) { out.append("/outfit"); Wardrobe.clearOutfit(i); }
            Wardrobe.wear(wore);
            Wardrobe.setTestMode(test);
            EvadeClient.LOG.info("[gametest] loadout code: {} characters", code.length());
            return out.toString();
        });
        check(r.equals("truetruetruetrue/truetruetruetrue/truetrue/outfit"), "Loadout codes: one code brings back the HUD, a mod's settings and the cape, and only when used (" + r + ")");
        String any = ctx.computeOnClient(c -> {
            var pm = EvadeClient.profiles;
            boolean hud = pm.importAny("look " + net.evadeclient.hud.HudLayout.shareCode());
            boolean theme = pm.importAny(net.evadeclient.util.ThemeStudio.export(EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class)) + " nice");
            boolean mod = pm.importAny(net.evadeclient.config.ModShare.code(EvadeClient.modules.get(Zoom.class)));
            boolean junk = pm.importAny("hello") || pm.importAny("") || pm.importAny(null);
            net.evadeclient.util.Notifications.clear();
            return hud + "/" + theme + "/" + mod + "/" + junk;
        });
        check(any.equals("true/true/true/false"), "Import reads HUD, theme and mod codes too, and refuses anything else (" + any + ")");
    }

    /** A cosmetic picked while signed out, or while an older answer is on its way, isn't put back by evadeclient.com. */
    private static void wardrobe(ClientGameTestContext ctx) {
        List<String> sent = new ArrayList<>();
        List<CompletableFuture<JsonObject>> me = new ArrayList<>();
        boolean[] down = {true};
        var net0 = CosmeticsApi.transport;
        boolean[] test = new boolean[1];
        Loadout[] wore = new Loadout[1];
        String[] cape = new String[1];
        ctx.runOnClient(c -> {
            test[0] = Wardrobe.testMode();
            wore[0] = Wardrobe.equipped();
            Wardrobe.setTestMode(false);
            cape[0] = net.evadeclient.cosmetics.CosmeticsCatalog.all().stream().filter(i -> i.slot == Slot.CAPE && i.free()).findFirst().orElseThrow().id;
            CosmeticsApi.transport = (method, path, body, token) -> {
                if (path.equals("equip")) {
                    if (down[0]) return CompletableFuture.failedFuture(new java.io.IOException("offline"));
                    sent.add(body.get("slot").getAsString());
                    return CompletableFuture.completedFuture(JsonParser.parseString("{\"ok\":true}").getAsJsonObject());
                }
                CompletableFuture<JsonObject> f = new CompletableFuture<>();
                if (path.equals("me")) me.add(f);
                return f;
            };
            Wardrobe.equip(Slot.CAPE, cape[0], -1);
        });
        ctx.waitTicks(2);
        String r = ctx.computeOnClient(c -> {
            boolean waiting = Wardrobe.unsentForTest().contains(Slot.CAPE);
            down[0] = false;
            Wardrobe.applyMe(JsonParser.parseString("{\"owned\":[],\"equipped\":{}}").getAsJsonObject());
            var w = Wardrobe.equipped().get(Slot.CAPE);
            return waiting + "/" + (w != null && w.id().equals(cape[0])) + "/" + sent;
        });
        ctx.waitTicks(2);
        r += "/" + ctx.computeOnClient(c -> Wardrobe.unsentForTest().isEmpty());
        ctx.runOnClient(c -> {
            CosmeticsApi.transport = net0;
            for (var f : me) f.cancel(true);
            Wardrobe.setTestMode(true);
            Wardrobe.wear(wore[0]);
            Wardrobe.setTestMode(test[0]);
            net.evadeclient.util.Notifications.clear();
        });
        ctx.waitTicks(2);
        check(r.equals("true/true/[CAPE]/true"), "Wardrobe: a cape picked while evadeclient.com was unreachable stays on and is sent later (" + r + ")");
    }
}

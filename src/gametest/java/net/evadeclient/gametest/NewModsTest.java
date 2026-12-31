package net.evadeclient.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.visuals.SkinLayers3D;
import net.evadeclient.util.GameUi;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;

import java.util.List;
import java.util.UUID;

/**
 * The mods added to match and beat the other big clients (Dec 2026): 3D Skin Layers, Mount HUD, Pickup Feed, Hotbar
 * Keys, Chat Peek and Height Limit. Run alone with {@code JAVA_TOOL_OPTIONS=-Devade.newmodsonly=true}; screenshots go
 * to build/run/clientGameTest/screenshots/newmods-*.png.
 */
public final class NewModsTest {
    private static final UUID BOT = UUID.fromString("1a2b3c4d-0b0a-4909-8807-0605040302aa");
    private static final int BOT_ID = 917_411;

    private NewModsTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("gamemode creative @a");
        server.runCommand("tp @a 2400 -60 2400 0 0");
        ctx.waitTicks(30);
        server.runCommand("fill 2390 -61 2390 2410 -61 2410 smooth_stone");
        server.runCommand("fill 2390 -60 2390 2410 -50 2410 air");
        server.runCommand("time set noon");
        ctx.waitTicks(10);
        skinLayers(ctx);
        mountHud(ctx, sp);
        pickupFeed(ctx, sp);
        hotbarKeys(ctx);
        chatPeek(ctx);
        heightLimit(ctx, sp);
        inventorySearch(ctx, sp);
        potionBars(ctx, sp);
        nowPlaying(ctx);
        check(ctx.computeOnClient(c -> net.evadeclient.util.Guard.CAUGHT.stream().noneMatch(w ->
                        w.startsWith("3D Skin Layers") || w.startsWith("Mount HUD") || w.startsWith("Pickup Feed")
                                || w.startsWith("Hotbar Keys") || w.startsWith("Height Limit") || w.startsWith("Better Chat") || w.startsWith("Inventory Search") || w.startsWith("Now Playing") || w.startsWith("Potion Effects"))),
                "New mods: none of them threw while running (" + ctx.computeOnClient(c -> net.evadeclient.util.Guard.CAUGHT.toString()) + ")");
    }

    // ------------------------------------------------------------------ Mount HUD

    private static void mountHud(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        double[] maths = ctx.computeOnClient(c -> new double[]{
                net.evadeclient.module.hud.MountHud.jumpHeight(1.0, 0.08), net.evadeclient.module.hud.MountHud.jumpHeight(0.4, 0.08)});
        // vanilla jump physics by hand: rise by v, then v = (v - 0.08) * 0.98; strength 1.0 peaks at 5.92, 0.4 at 1.15
        check(Math.abs(maths[0] - 5.92) < 0.01, "Mount HUD: the strongest horse (jump strength 1.0) peaks at 5.92 blocks (" + String.format("%.3f", maths[0]) + ")");
        check(Math.abs(maths[1] - 1.15) < 0.01, "Mount HUD: the weakest horse (jump strength 0.4) peaks at 1.15 blocks (" + String.format("%.3f", maths[1]) + ")");

        server.runCommand("gamemode survival @a");
        server.runCommand("tp @a 2400 -60 2400 0 0");
        server.runCommand("xp set @a 5 levels");
        server.runCommand("effect give @a minecraft:hunger 2 255 true");
        server.runCommand("summon horse 2400 -60 2403 {Tame:1b,Rotation:[180f,0f],NoAI:1b,Health:22f,"
                + "attributes:[{id:\"minecraft:max_health\",base:30d},{id:\"minecraft:movement_speed\",base:0.3d},{id:\"minecraft:jump_strength\",base:0.9d}],"
                + "equipment:{saddle:{id:\"minecraft:saddle\",count:1}}}");
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(net.evadeclient.module.hud.MountHud.class).setEnabled(true);
            c.player.setYRot(0f);
            c.player.setXRot(10f);
            c.options.setCameraType(CameraType.FIRST_PERSON);
        });
        ctx.waitTicks(20);
        ctx.runOnClient(c -> { c.player.setYRot(0f); c.player.setXRot(25f); });
        ctx.waitTicks(3);
        List<String> looked = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.MountHud.class).textForTest());
        check(looked.size() == 3 && looked.get(0).matches("Health: 2[2-9] / 30") && looked.get(1).equals("Speed: 12.6 b/s")
                && looked.get(2).startsWith("Jump: 4."), "Mount HUD: a horse you look at shows health, speed and jump " + looked
                + ctx.computeOnClient(c -> " [player " + c.player.position() + " rot " + c.player.getYRot() + "/" + c.player.getXRot()
                + " pick " + c.crosshairPickEntity + " hit " + c.hitResult + " horses " + c.level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                c.player.getBoundingBox().inflate(8), e -> e != c.player) + "]"));
        ctx.takeScreenshot("newmods-mount-looked-at");

        server.runCommand("ride @p mount @e[type=horse,limit=1,sort=nearest]");
        ctx.waitTicks(20);
        boolean riding = ctx.computeOnClient(c -> c.player.getVehicle() != null);
        check(riding, "Mount HUD: test player is riding the horse");
        List<String> ridden = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.MountHud.class).textForTest());
        check(ridden.size() == 3 && ridden.subList(1, 3).equals(looked.subList(1, 3)) && ridden.get(0).endsWith("/ 30"), "Mount HUD: riding shows the same stats (horses heal over time) " + ridden);
        ctx.takeScreenshot("newmods-mount-riding");   // hunger bar kept, horse hearts a row up, XP bar kept
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.MountHud.class);
            m.keepHunger.set(false);
            m.keepXp.set(false);
        });
        ctx.waitTicks(3);
        ctx.takeScreenshot("newmods-mount-riding-vanilla");
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.MountHud.class);
            m.keepHunger.reset();
            m.keepXp.reset();
        });

        ctx.getInput().pressKey(o -> o.keyInventory);
        ctx.waitTicks(15);
        boolean mountScreen = ctx.computeOnClient(c -> c.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractMountInventoryScreen<?>);
        check(mountScreen, "Mount HUD: the horse's inventory opens while riding");
        ctx.takeScreenshot("newmods-mount-inventory");
        ctx.runOnClient(c -> c.setScreen(null));
        server.runCommand("ride @p dismount");
        server.runCommand("kill @e[type=horse]");
        server.runCommand("gamemode creative @a");
        ctx.waitTicks(5);
    }

    // ------------------------------------------------------------------ Pickup Feed

    private static void pickupFeed(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("gamemode survival @a");
        server.runCommand("clear @a");
        server.runCommand("kill @e[type=item]");
        server.runCommand("tp @a 2400.5 -60 2400.5");
        ctx.waitTicks(10);
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.PickupFeedHud.class);
            m.setEnabled(true);
            m.duration.set(15.0); // real seconds: a slow machine needs more than the usual 4 for the steps below
            m.clearForTest();
        });
        server.runCommand("summon item 2400.5 -60 2400.5 {PickupDelay:0s,Item:{id:\"minecraft:oak_log\",count:12}}");
        server.runCommand("summon item 2400.5 -60 2400.5 {PickupDelay:0s,Item:{id:\"minecraft:diamond\",count:2}}");
        server.runCommand("summon experience_orb 2400.5 -60 2400.5 {Value:7}");
        ctx.waitTicks(30);
        List<String> lines = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.PickupFeedHud.class).linesForTest());
        check(lines.contains("+12 Oak Log") && lines.contains("+2 Diamond") && lines.contains("+7 XP"),
                "Pickup Feed: lists the logs, diamonds and experience you picked up " + lines);
        server.runCommand("summon item 2400.5 -60 2400.5 {PickupDelay:0s,Item:{id:\"minecraft:oak_log\",count:4}}");
        ctx.waitTicks(20);
        lines = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.PickupFeedHud.class).linesForTest());
        check(!lines.isEmpty() && lines.get(0).equals("+16 Oak Log"), "Pickup Feed: more of the same item adds to its line and moves it to the top " + lines);
        server.runCommand("give @p minecraft:stick 5");
        ctx.waitTicks(10);
        lines = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.PickupFeedHud.class).linesForTest());
        check(lines.stream().noneMatch(l -> l.contains("Stick")) || lines.get(0).startsWith("+5 Stick"),
                "Pickup Feed: /give shows only if the server animates it as a pickup " + lines);
        ctx.takeScreenshot("newmods-pickup-feed");
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.PickupFeedHud.class);
            m.duration.reset();
            m.setEnabled(false);
        });
        server.runCommand("gamemode creative @a");
    }

    // ------------------------------------------------------------------ Hotbar Keys

    private static void hotbarKeys(ClientGameTestContext ctx) {
        String[] names = ctx.computeOnClient(c -> new String[]{
                net.evadeclient.module.hud.HotbarKeys.shortName("1"), net.evadeclient.module.hud.HotbarKeys.shortName("Left Shift"),
                net.evadeclient.module.hud.HotbarKeys.shortName("Mouse Button 4"), net.evadeclient.module.hud.HotbarKeys.shortName("Caps Lock"),
                net.evadeclient.module.hud.HotbarKeys.shortName("q")});
        check(names[0].equals("1") && names[1].equals("LSh") && names[2].equals("M4") && names[3].equals("Cap") && names[4].equals("Q"),
                "Hotbar Keys: key names fit a slot corner " + java.util.Arrays.toString(names));
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.HotbarKeys.class);
            m.setEnabled(true);
            c.options.keyHotbarSlots[3].setKey(com.mojang.blaze3d.platform.InputConstants.getKey(new net.minecraft.client.input.KeyEvent(com.mojang.blaze3d.platform.InputConstants.KEY_F, 0, 0)));
            net.minecraft.client.KeyMapping.resetMapping();
            for (int i = 0; i < 9; i++) c.player.getInventory().setItem(i, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE, i + 1));
        });
        ctx.waitTicks(3);
        String[] labels = ctx.computeOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.HotbarKeys.class);
            return new String[]{m.label(0), m.label(3), m.label(8)};
        });
        check(labels[0].equals("1") && labels[1].equals("F") && labels[2].equals("9"), "Hotbar Keys: slots show their keys, a rebound slot its new key " + java.util.Arrays.toString(labels));
        ctx.takeScreenshot("newmods-hotbar-keys");
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.HotbarKeys.class);
            m.onlyRebound.set(true);
        });
        String only = ctx.computeOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.HotbarKeys.class);
            return m.label(0) + "|" + m.label(3);
        });
        check(only.equals("|F"), "Hotbar Keys: Only Changed Keys shows just the rebound slot (" + only + ")");
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.HotbarKeys.class);
            m.onlyRebound.reset();
            m.setEnabled(false);
            c.options.keyHotbarSlots[3].setKey(c.options.keyHotbarSlots[3].getDefaultKey());
            net.minecraft.client.KeyMapping.resetMapping();
            c.player.getInventory().clearContent();
        });
    }

    // ------------------------------------------------------------------ Chat Peek

    private static void chatPeek(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            var b = EvadeClient.modules.get(net.evadeclient.module.misc.BetterChat.class);
            b.setEnabled(true);
            b.peekKey.set(com.mojang.blaze3d.platform.InputConstants.KEY_NUMPAD0);
            for (int i = 1; i <= 12; i++) c.gui.getChat().addMessage(net.minecraft.network.chat.Component.literal("Peek test line " + i));
        });
        ctx.waitTicks(260);   // vanilla fades unopened chat out after 10 s
        check(!ctx.computeOnClient(c -> net.evadeclient.module.misc.BetterChat.peeking()), "Chat Peek: not peeking while the key is up");
        ctx.takeScreenshot("newmods-chat-peek-off");
        ctx.getInput().holdKey(com.mojang.blaze3d.platform.InputConstants.KEY_NUMPAD0);
        ctx.waitTicks(2);
        check(ctx.computeOnClient(c -> net.evadeclient.module.misc.BetterChat.peeking() && c.screen == null),
                "Chat Peek: holding the key shows chat without opening the chat screen" + ctx.computeOnClient(c -> {
                    var b = EvadeClient.modules.get(net.evadeclient.module.misc.BetterChat.class);
                    return " [screen " + c.screen + " on " + b.isEnabled() + " active " + (net.evadeclient.module.misc.BetterChat.active() != null)
                            + " key " + b.peekKey.get() + " down " + b.peekKey.isDown() + " raw " + net.evadeclient.util.Keys.keyDown(b.peekKey.get()) + "]";
                }));
        ctx.takeScreenshot("newmods-chat-peek-on");
        ctx.getInput().releaseKey(com.mojang.blaze3d.platform.InputConstants.KEY_NUMPAD0);
        ctx.waitTicks(2);
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.BetterChat.class).peekKey.reset());
    }

    // ------------------------------------------------------------------ Inventory Search

    private static void inventorySearch(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        boolean[] logic = ctx.computeOnClient(c -> {
            var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
            var log = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_LOG);
            var stoneSword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STONE_SWORD);
            return new boolean[]{
                    net.evadeclient.module.mods.InventorySearch.matches(sword, "sword", false),
                    !net.evadeclient.module.mods.InventorySearch.matches(log, "sword", false),
                    net.evadeclient.module.mods.InventorySearch.matches(log, "sword | log", false),
                    !net.evadeclient.module.mods.InventorySearch.matches(stoneSword, "sword & !stone", false),
                    net.evadeclient.module.mods.InventorySearch.matches(sword, "sword & !stone", false),
                    net.evadeclient.module.mods.InventorySearch.matches(log, "OAK", false)};
        });
        check(logic[0] && logic[1] && logic[2] && logic[3] && logic[4] && logic[5],
                "Inventory Search: name, | (or), & (and), ! (not) and any case match " + java.util.Arrays.toString(logic));
        server.runCommand("gamemode survival @a");
        server.runCommand("setblock 2401 -60 2401 chest");
        server.runCommand("item replace block 2401 -60 2401 container.0 with minecraft:diamond_sword");
        server.runCommand("item replace block 2401 -60 2401 container.1 with minecraft:oak_log 32");
        server.runCommand("item replace block 2401 -60 2401 container.2 with minecraft:stone_sword");
        server.runCommand("item replace block 2401 -60 2401 container.3 with minecraft:enchanted_book[stored_enchantments={\"minecraft:sharpness\":5}]");
        ctx.waitTicks(5);
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(net.evadeclient.module.mods.InventorySearch.class).setEnabled(true);
            c.gameMode.useItemOn(c.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(
                    new net.minecraft.world.phys.Vec3(2401.5, -59.5, 2401.5), net.minecraft.core.Direction.UP, new net.minecraft.core.BlockPos(2401, -60, 2401), false));
        });
        ctx.waitTicks(10);
        boolean open = ctx.computeOnClient(c -> c.screen instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen
                && net.evadeclient.module.mods.InventorySearch.box() != null);
        check(open, "Inventory Search: a chest opens with the search box");
        ctx.runOnClient(c -> net.evadeclient.module.mods.InventorySearch.setQueryForTest("sharpness | log"));
        ctx.waitTicks(2);
        boolean[] dim = ctx.computeOnClient(c -> {
            var menu = ((net.minecraft.client.gui.screens.inventory.ContainerScreen) c.screen).getMenu();
            return new boolean[]{
                    net.evadeclient.module.mods.InventorySearch.dims(menu.getSlot(0).getItem()),
                    net.evadeclient.module.mods.InventorySearch.dims(menu.getSlot(1).getItem()),
                    net.evadeclient.module.mods.InventorySearch.dims(menu.getSlot(3).getItem())};
        });
        check(dim[0] && !dim[1] && !dim[2], "Inventory Search: \"sharpness | log\" dims the sword, keeps the logs and the Sharpness book (tooltip) " + java.util.Arrays.toString(dim));
        ctx.takeScreenshot("newmods-inventory-search");
        // typing "e" into the focused box must not close the chest
        ctx.runOnClient(c -> {
            var b = net.evadeclient.module.mods.InventorySearch.box();
            c.screen.setFocused(b);
            b.setFocused(true);
        });
        ctx.getInput().pressKey(com.mojang.blaze3d.platform.InputConstants.KEY_E);
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> c.screen instanceof net.minecraft.client.gui.screens.inventory.ContainerScreen),
                "Inventory Search: pressing E while typing in the box keeps the chest open");
        ctx.runOnClient(c -> { net.evadeclient.module.mods.InventorySearch.setQueryForTest(""); c.setScreen(null); });
        server.runCommand("setblock 2401 -60 2401 air");
        server.runCommand("gamemode creative @a");
        ctx.waitTicks(3);
    }

    // ------------------------------------------------------------------ Potion Effects: Duration Bar

    private static void potionBars(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        server.runCommand("effect clear @a");
        server.runCommand("effect give @a minecraft:speed 20 1");
        server.runCommand("effect give @a minecraft:night_vision infinite 0 true");
        ctx.waitTicks(5);
        float start = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.PotionHud.class)
                .barForTest(net.minecraft.world.effect.MobEffects.SPEED));
        ctx.waitTicks(100);
        float later = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.PotionHud.class)
                .barForTest(net.minecraft.world.effect.MobEffects.SPEED));
        float perm = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.PotionHud.class)
                .barForTest(net.minecraft.world.effect.MobEffects.NIGHT_VISION));
        check(start > 0.97f && later > 0.7f && later < 0.8f && perm == 1f,
                "Potion Effects Duration Bar: full at the start, about 3/4 after 5 of 20 s, full for permanent effects ("
                        + start + ", " + later + ", " + perm + ")");
        server.runCommand("effect give @a minecraft:speed 40 1");
        ctx.waitTicks(3);
        float refreshed = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.PotionHud.class)
                .barForTest(net.minecraft.world.effect.MobEffects.SPEED));
        check(refreshed > 0.97f, "Potion Effects Duration Bar: drinking again refills the bar (" + refreshed + ")");
        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.PotionHud.class);
            m.setEnabled(true);
            m.getSettings().stream().filter(st -> st.getName().equals("Duration Bar")).forEach(st -> ((net.evadeclient.setting.BooleanSetting) st).set(true));
        });
        ctx.waitTicks(3);
        ctx.takeScreenshot("newmods-potion-bars");
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.PotionHud.class).getSettings().stream()
                .filter(st -> st.getName().equals("Duration Bar")).forEach(st -> st.reset()));
        server.runCommand("effect clear @a");
    }

    // ------------------------------------------------------------------ Now Playing

    private static void nowPlaying(ClientGameTestContext ctx) {
        String[] apps = ctx.computeOnClient(c -> new String[]{
                net.evadeclient.util.MediaSession.appName("Spotify.exe"),
                net.evadeclient.util.MediaSession.appName("SpotifyAB.SpotifyMusic_zpdnekdrzrea0!Spotify"),
                net.evadeclient.util.MediaSession.appName("chrome.exe"),
                net.evadeclient.util.MediaSession.appName("308046B0AF4A39CB"),
                net.evadeclient.util.MediaSession.appName("Microsoft.ZuneMusic_8wekyb3d8bbwe!Microsoft.ZuneMusic")});
        check(String.join(",", apps).equals("Spotify,Spotify,Chrome,Firefox,Media Player"), "Now Playing: player names read well " + String.join(",", apps));
        List<String> lines = ctx.computeOnClient(c -> {
            var m = EvadeClient.modules.get(net.evadeclient.module.hud.NowPlayingHud.class);
            m.setEnabled(true);
            long now = System.currentTimeMillis();
            net.evadeclient.util.MediaSession.accept("Windows PowerShell banner text");
            net.evadeclient.util.MediaSession.accept("{\"title\":\"Midnight City\",\"artist\":\"M83\",\"app\":\"Spotify.exe\",\"status\":\"Playing\",\"pos\":61000,\"dur\":244000,\"at\":" + (now - 2000) + "}");
            return m.textForTest();
        });
        check(lines.size() == 3 && lines.get(0).equals("Midnight City") && lines.get(1).equals("M83") && lines.get(2).startsWith("1:03 / 4:04"),
                "Now Playing: a reading shows title, artist and the time moving on while it plays " + lines);
        ctx.takeScreenshot("newmods-now-playing");
        List<String> paused = ctx.computeOnClient(c -> {
            net.evadeclient.util.MediaSession.accept("{\"title\":\"Midnight City\",\"artist\":\"M83\",\"app\":\"Spotify.exe\",\"status\":\"Paused\",\"pos\":61000,\"dur\":244000,\"at\":1}");
            return EvadeClient.modules.get(net.evadeclient.module.hud.NowPlayingHud.class).textForTest();
        });
        check(paused.size() == 3 && paused.get(2).equals("1:01 / 4:04  Paused"), "Now Playing: paused stays put and says Paused " + paused);
        List<String> none = ctx.computeOnClient(c -> {
            net.evadeclient.util.MediaSession.accept("{\"none\":true}");
            return EvadeClient.modules.get(net.evadeclient.module.hud.NowPlayingHud.class).textForTest();
        });
        check(none.isEmpty(), "Now Playing: hidden when nothing is playing " + none);
        boolean notWindows = ctx.computeOnClient(c -> !net.evadeclient.util.MediaSession.SUPPORTED);
        check(notWindows, "Now Playing: this test machine isn't Windows, so no PowerShell was started");
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.NowPlayingHud.class).setEnabled(false));
    }

    // ------------------------------------------------------------------ Height Limit

    private static void heightLimit(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.HeightLimitHud.class).setEnabled(true));
        server.runCommand("tp @a 2400 -60 2400");
        ctx.waitTicks(10);
        List<String> low = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.HeightLimitHud.class).textForTest());
        check(low.equals(List.of("Bottom: 3 blocks")), "Height Limit: on a superflat floor (feet at -60, world bottom -64) the bottom is 3 blocks down " + low);
        server.runCommand("setblock 2400 99 2400 glass");
        server.runCommand("tp @a 2400 100 2400");
        ctx.waitTicks(10);
        List<String> far = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.HeightLimitHud.class).textForTest());
        check(far.isEmpty(), "Height Limit: nothing shows far from the limits " + far);
        server.runCommand("setblock 2400 99 2400 air");
        server.runCommand("setblock 2400 315 2400 glass");
        server.runCommand("tp @a 2400 316 2400");
        ctx.waitTicks(10);
        List<String> top = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.HeightLimitHud.class).textForTest());
        check(top.equals(List.of("Build limit: 3 blocks")), "Height Limit: three blocks below the top limit (319) says so " + top);
        ctx.takeScreenshot("newmods-height-limit");
        server.runCommand("setblock 2400 315 2400 air");
        server.runCommand("tp @a 2400 -60 2400");
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.HeightLimitHud.class).setEnabled(false));
        ctx.waitTicks(10);
    }

    // ------------------------------------------------------------------ 3D Skin Layers

    private static void skinLayers(ClientGameTestContext ctx) {
        // ---- meshes from pixels: a full hat, one pixel, nothing
        float[][] info = ctx.computeOnClient(c -> {
            float[][] r = new float[3][];
            r[0] = SkinLayers3D.hatInfoForTest(testSkin(c, "full", img -> fill(img, 32, 0, 32, 16, 0xFF3366CC)));
            // texel (40,8) is the front face of the hat (u0 + depth, v0 + depth): its block sits in front of the face
            r[1] = SkinLayers3D.hatInfoForTest(testSkin(c, "one", img -> img.setPixel(40, 8, 0xFFFF0000)));
            r[2] = SkinLayers3D.hatInfoForTest(testSkin(c, "none", img -> {}));
            return r;
        });
        check(info[0] != null && info[0][0] == 576, "3D Skin Layers: a full hat is 384 outer faces + 192 edge faces = 576 quads (" + (info[0] == null ? "null" : (int) info[0][0]) + ")");
        check(info[1] != null && info[1][0] == 5, "3D Skin Layers: one hat pixel is one block with 5 faces, none against the head (" + (info[1] == null ? "null" : (int) info[1][0]) + ")");
        check(info[1] != null && info[1][1] == -5f, "3D Skin Layers: the front-face pixel stands in front of the face (z -5 px, " + (info[1] == null ? "null" : info[1][1]) + ")");
        check(info[2] != null && info[2][2] == 0, "3D Skin Layers: a skin with an empty outer layer draws nothing in 3D");

        // ---- a second player wearing a bold test skin, in front of you
        Identifier botTex = ctx.computeOnClient(c -> DefaultPlayerSkin.get(BOT).body().texturePath());
        ctx.runOnClient(c -> {
            SkinLayers3D.clearCache();     // the bot keeps its built-in skin: read from resources, not a downloaded texture
            RemotePlayer bot = new RemotePlayer(c.level, new GameProfile(BOT, "SkinBot"));
            bot.setId(BOT_ID);
            showAllSkinParts(bot);
            double x = c.player.getX(), y = c.player.getY(), z = c.player.getZ() + 2.2;
            bot.snapTo(x, y, z, 180f, 0f);
            bot.xo = x; bot.yo = y; bot.zo = z;
            bot.setYBodyRot(160f);
            bot.setYHeadRot(170f);
            c.level.addEntity(bot);
            c.player.setYRot(0f);
            c.player.setXRot(8f);
            c.options.setCameraType(CameraType.FIRST_PERSON);
            GameUi.setHudHidden(true);
            EvadeClient.modules.get(SkinLayers3D.class).setEnabled(false);
        });
        ctx.waitTicks(5);
        ctx.takeScreenshot("newmods-skin-layers-flat");
        long before = ctx.computeOnClient(c -> SkinLayers3D.quadsDrawn);
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> SkinLayers3D.quadsDrawn) == before, "3D Skin Layers: off draws no 3D layers");

        ctx.runOnClient(c -> EvadeClient.modules.get(SkinLayers3D.class).setEnabled(true));
        ctx.waitTicks(5);
        long a = ctx.computeOnClient(c -> SkinLayers3D.quadsDrawn);
        ctx.waitTicks(3);
        long b = ctx.computeOnClient(c -> SkinLayers3D.quadsDrawn);
        check(b > a, "3D Skin Layers: on draws the 3D layers every frame (" + (b - a) + " quads in 3 ticks)");
        ctx.takeScreenshot("newmods-skin-layers-3d");

        // side and back views of the same player
        ctx.runOnClient(c -> { var bot = c.level.getEntity(BOT_ID); bot.setYBodyRot(250f); ((RemotePlayer) bot).setYHeadRot(250f); });
        ctx.waitTicks(3);
        ctx.takeScreenshot("newmods-skin-layers-3d-side");
        ctx.runOnClient(c -> { var bot = c.level.getEntity(BOT_ID); bot.setYBodyRot(0f); ((RemotePlayer) bot).setYHeadRot(0f); });
        ctx.waitTicks(3);
        ctx.takeScreenshot("newmods-skin-layers-3d-back");

        // out of range: flat again
        ctx.runOnClient(c -> {
            EvadeClient.modules.get(SkinLayers3D.class).range.set(4.0);
            var bot = c.level.getEntity(BOT_ID);
            bot.snapTo(bot.getX(), bot.getY(), c.player.getZ() + 6, 0f, 0f);
            bot.xo = bot.getX(); bot.yo = bot.getY(); bot.zo = bot.getZ();
        });
        ctx.waitTicks(3);
        long r0 = ctx.computeOnClient(c -> SkinLayers3D.quadsDrawn);
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> SkinLayers3D.quadsDrawn) == r0, "3D Skin Layers: players beyond Range keep the flat layer");

        // cost: building every mesh for a skin, and drawing one player
        long buildNs = ctx.computeOnClient(c -> {
            SkinLayers3D.clearCache();
            long t0 = System.nanoTime();
            SkinLayers3D.hatInfoForTest(botTex);
            return System.nanoTime() - t0;
        });
        check(buildNs < 50_000_000L, "3D Skin Layers: building one skin's meshes takes " + buildNs / 1000 + " us (under 50 ms, once per skin)");

        ctx.runOnClient(c -> {
            var m = EvadeClient.modules.get(SkinLayers3D.class);
            m.range.reset();
            m.setEnabled(false);
            c.level.removeEntity(BOT_ID, net.minecraft.world.entity.Entity.RemovalReason.DISCARDED);
            SkinLayers3D.clearCache();
            GameUi.setHudHidden(false);
        });
        ctx.waitTicks(2);
    }

    /** A fake player starts with every outer layer hidden (no client settings sent): show them all, as players do. */
    private static void showAllSkinParts(RemotePlayer bot) {
        // Avatar's two synced bytes are the shown-parts mask (0 on a fresh player) and the main hand (1 = right);
        // field names are obfuscated at run time, so pick by type and starting value.
        try {
            for (java.lang.reflect.Field f : net.minecraft.world.entity.Avatar.class.getDeclaredFields()) {
                if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType() != net.minecraft.network.syncher.EntityDataAccessor.class) continue;
                f.setAccessible(true);
                @SuppressWarnings("unchecked")
                var key = (net.minecraft.network.syncher.EntityDataAccessor<Object>) f.get(null);
                if ((Object) key.serializer() == net.minecraft.network.syncher.EntityDataSerializers.BYTE
                        && Byte.valueOf((byte) 0).equals(bot.getEntityData().get(key))) {
                    bot.getEntityData().set(key, (byte) 0x7F);
                    return;
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
        throw new AssertionError("no skin-parts byte on Avatar");
    }

    private static Identifier testSkin(net.minecraft.client.Minecraft c, String name, java.util.function.Consumer<NativeImage> paint) {
        NativeImage img = new NativeImage(64, 64, true);
        fill(img, 0, 0, 64, 64, 0);
        paint.accept(img);
        Identifier id = Identifier.fromNamespaceAndPath("evade", "test/skin_layers_" + name);
        c.getTextureManager().register(id, new DynamicTexture(() -> "evade-test-" + name, img));
        return id;
    }

    private static void fill(NativeImage img, int x, int y, int w, int h, int argb) {
        for (int i = x; i < x + w; i++) for (int j = y; j < y + h; j++) img.setPixel(i, j, argb);
    }
}

package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.module.Module;
import net.evadeclient.module.SettingLayout;
import net.evadeclient.module.hud.PingHud;
import net.evadeclient.module.hud.ReachHud;
import net.evadeclient.module.mods.SoundTweaks;
import net.evadeclient.module.mods.Zoom;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.setting.StringSetting;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;

import java.util.ArrayList;
import java.util.List;

/**
 * The Dec 8 overnight audit of every mod: menu sections and parent switches for every mod (SettingLayout), Sound
 * Tweaks' new groups and mute list, Reach Display and Ping options, Damage Tint, Notifier's death message.
 * -Devade.auditonly=true runs only these.
 */
public final class AuditTest {
    private AuditTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static Setting<?> setting(Module m, String name) {
        for (Setting<?> s : m.getSettings()) if (s.getName().equals(name)) return s;
        throw new AssertionError("no setting " + name + " in " + m.getName());
    }

    /** 1.7 Animations' 1.7 Rod turns a held fishing rod around; off (or a sword) leaves vanilla's pose alone. */
    private static void oldPoses(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var o = EvadeClient.modules.get(net.evadeclient.module.visuals.OldAnimations.class);
            boolean was = o.isEnabled(), rodWas = o.oldRod.get();
            var rod = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.FISHING_ROD);
            var sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
            java.util.function.Function<net.minecraft.world.item.ItemStack, Boolean> moved = item -> {
                var m = new com.mojang.blaze3d.vertex.PoseStack();
                net.evadeclient.module.visuals.OldPoses.apply(m, c.player, net.minecraft.world.InteractionHand.MAIN_HAND, item, true, 0f);
                return !m.last().pose().equals(new org.joml.Matrix4f(), 1e-5f);
            };
            o.setEnabled(true);
            o.oldRod.set(true);
            boolean rodOn = moved.apply(rod), swordOn = moved.apply(sword);
            o.oldRod.set(false);
            boolean rodOff = moved.apply(rod);
            o.oldRod.set(rodWas);
            o.setEnabled(was);
            return rodOn + "/" + swordOn + "/" + rodOff;
        });
        check(r.equals("true/false/false"), "1.7 Animations: 1.7 Rod turns the held rod, nothing else moves (" + r + ")");
    }

    /** Replay's Keep Up To (GB): the oldest replays go first, never one with editor work or the one just saved. */
    private static void replayPrune() {
        String r;
        try {
            java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("evade-replay-prune");
            String ext = "." + net.evadeclient.replay.ReplayFile.EXT;
            java.nio.file.Path a = dir.resolve("a" + ext), b = dir.resolve("b" + ext), c = dir.resolve("c" + ext), d = dir.resolve("d" + ext);
            long t = System.currentTimeMillis() - 100_000;
            for (java.nio.file.Path p : java.util.List.of(a, b, c, d)) {
                java.nio.file.Files.write(p, new byte[100]);
                java.nio.file.Files.setLastModifiedTime(p, java.nio.file.attribute.FileTime.fromMillis(t += 1000));
            }
            java.nio.file.Files.writeString(net.evadeclient.replay.ReplayPlayer.projectFile(a), "{}"); // oldest, but edited
            int none = net.evadeclient.replay.ReplayRecorder.prune(dir, 0, d);
            int n = net.evadeclient.replay.ReplayRecorder.prune(dir, 250, d);
            r = none + "/" + n + "/" + java.nio.file.Files.exists(a) + java.nio.file.Files.exists(b) + java.nio.file.Files.exists(c) + java.nio.file.Files.exists(d);
        } catch (java.io.IOException e) {
            r = e.toString();
        }
        check(r.equals("0/2/truefalsefalsetrue"), "Replay: Keep Up To deletes the oldest unedited replays only (" + r + ")");
    }

    /** WorldEdit Selection reads WorldEdit's CUI messages into a shape it can draw, and draws a cuboid without error. */
    private static void worldEdit(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("worldedit")) {
            // WorldEdit is in this test run: select with its own commands and read back what it sent.
            // WorldEdit's commands need operator rights (singleplayer has no /op).
            sp.getServer().runOnServer(s -> {
                s.getPlayerList().setAllowCommandsForAllPlayers(true);
                for (var p : s.getPlayerList().getPlayers()) {
                    s.getPlayerList().op(new net.minecraft.server.players.NameAndId(p.getGameProfile()));
                    s.getPlayerList().sendPlayerPermissionLevel(p);
                }
            });
            ctx.waitTicks(10);
            ctx.runOnClient(c -> {
                c.player.connection.sendCommand("/pos1 2,-60,3");
                c.player.connection.sendCommand("/pos2 6,-57,9");
            });
            String live = "";
            for (int i = 0; i < 100 && !live.equals("cuboid 2,-60,3 6,-57,9"); i++) {
                ctx.waitTick();
                live = ctx.computeOnClient(c -> net.evadeclient.module.misc.WorldEditSelection.get().summary());
            }
            check(live.equals("cuboid 2,-60,3 6,-57,9"), "WorldEdit Selection: shows the selection WorldEdit itself sends (" + live + ")");
            // Step back and look at it.
            sp.getServer().runCommand("tp @a 4 -60 -7 0 -12");
            ctx.runOnClient(c -> c.gui.getChat().clearMessages(false));
            ctx.waitTicks(20);
            ctx.takeScreenshot("audit-worldedit-selection");
        }
        String r = ctx.computeOnClient(c -> {
            var w = net.evadeclient.module.misc.WorldEditSelection.get();
            StringBuilder out = new StringBuilder();
            for (String m : new String[]{"s|cuboid", "p|0|0|64|0|1", "p|1|4|70|9|350"}) w.onMessage(m);
            out.append(w.summary());
            for (String m : new String[]{"s|polygon2d", "p2|0|1|2|1", "p2|1|5|2|2", "p2|2|5|8|3", "mm|60|65"}) w.onMessage(m);
            out.append('/').append(w.summary());
            for (String m : new String[]{"s|ellipsoid", "e|0|10|64|10", "e|1|3.0|2|4", "bogus|x", "p|zz"}) w.onMessage(m);
            out.append('/').append(w.summary());
            for (String m : new String[]{"s|cylinder", "cyl|1|64|1|5|6", "mm|64|70"}) w.onMessage(m);
            out.append('/').append(w.summary());
            w.onMessage("s|cuboid"); w.onMessage("p|0|0|64|0|1"); w.onMessage("p|1|4|70|9|350");
            return out.toString();
        });
        check(r.equals("cuboid 0,64,0 4,70,9/polygon2d 1,2 5,2 5,8 y60-65/ellipsoid c10,64,10 r3,2,4/cylinder y64-70 c1,64,1 r5,0,6"),
                "WorldEdit Selection: reads cuboid, polygon, ellipsoid and cylinder selections (" + r + ")");
        ctx.waitTicks(3); // a frame with the cuboid drawn
        ctx.runOnClient(c -> net.evadeclient.module.misc.WorldEditSelection.get().onMessage("s|"));
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> c.setScreen(null)); // the test before may leave a screen open, which pauses the world
        ctx.waitTicks(5);
        layout(ctx);
        soundTweaks(ctx);
        reachAndPing(ctx);
        notifier(ctx);
        killEffects(ctx, sp);
        hitboxes(ctx);
        streamerF3(ctx);
        clearWater(ctx);
        wornTools(ctx);
        subtitles(ctx);
        oldPoses(ctx);
        replayPrune();
        worldEdit(ctx, sp);
        untested(ctx, sp);
        settingsShots(ctx);
    }

    /** Every name in the layout table is a real setting, and sections and parent switches land where they should. */
    private static void layout(ClientGameTestContext ctx) {
        List<String> problems = ctx.computeOnClient(c -> SettingLayout.problems());
        check(problems.isEmpty(), "Settings layout: every listed setting exists " + problems);
        List<String> unlisted = ctx.computeOnClient(c -> SettingLayout.unlisted(EvadeClient.modules.all()));
        EvadeClient.LOG.info("[gametest] AUDIT unlisted settings ({}): {}", unlisted.size(), unlisted);
        String[] r = ctx.computeOnClient(c -> {
            Zoom z = EvadeClient.modules.get(Zoom.class);
            Setting<?> step = setting(z, "Scroll Step %");
            String zoom = step.getGroup() + "|" + (step.getDependsOn() == null ? "-" : step.getDependsOn().getName());
            // A mode condition: Fixed Sensitivity % only matters with Sensitivity Mode: Fixed.
            Setting<?> fixed = setting(z, "Fixed Sensitivity %");
            ModeSetting sensMode = (ModeSetting) setting(z, "Sensitivity Mode");
            boolean scaledLive = fixed.isLive();
            sensMode.set("Fixed");
            boolean fixedLive = fixed.isLive();
            sensMode.reset();
            zoom += "|" + scaledLive + "/" + fixedLive + "/" + fixed.isDependent();
            // Every HUD widget: Scale in Look; no setting of any mod is left in a section by kind of control.
            List<String> odd = new ArrayList<>();
            int grouped = 0, dependent = 0;
            for (Module m : EvadeClient.modules.all()) {
                for (Setting<?> s : m.getSettings()) {
                    if (s.getGroup() != null) grouped++;
                    if (s.getDependsOn() != null) dependent++;
                }
                if (m instanceof HudElementModule && !"Look".equals(setting(m, "Scale").getGroup())) odd.add(m.getName());
            }
            return new String[]{zoom, String.join(",", odd), String.valueOf(grouped), String.valueOf(dependent)};
        });
        check(r[0].equals("Scrolling|Scroll To Zoom|false/true/true"),
                "Settings layout: Zoom's Scroll Step % sits under Scroll To Zoom; Fixed Sensitivity % is live only in Fixed mode (" + r[0] + ")");
        check(r[1].isEmpty(), "Settings layout: every HUD widget has its Scale in Look (" + r[1] + ")");
        check(Integer.parseInt(r[2]) > 900 && Integer.parseInt(r[3]) > 100,
                "Settings layout: most settings have a section (" + r[2] + ") and many a parent switch (" + r[3] + ")");
    }

    private static float vol(String path) { return SoundTweaks.volume(Identifier.withDefaultNamespace(path)); }

    /** The new sliders scale only their own sounds; Muted Sounds silences any sound by part of its id. */
    private static void soundTweaks(ClientGameTestContext ctx) {
        float[] v = ctx.computeOnClient(c -> {
            SoundTweaks st = EvadeClient.modules.get(SoundTweaks.class);
            boolean was = st.isEnabled();
            st.setEnabled(true);
            NumberSetting hurt = (NumberSetting) setting(st, "Hurt Sounds"), idle = (NumberSetting) setting(st, "Mob Idle Sounds"),
                    villagers = (NumberSetting) setting(st, "Villagers"), xp = (NumberSetting) setting(st, "XP & Level Up"),
                    caves = (NumberSetting) setting(st, "Cave Ambience");
            StringSetting muted = (StringSetting) setting(st, "Muted Sounds");
            hurt.set(0.0);
            idle.set(50.0);
            villagers.set(20.0);
            xp.set(30.0);
            caves.set(0.0);
            muted.set("entity.bat, minecraft:block.lava.pop");
            float[] out = {vol("entity.player.hurt"), vol("entity.zombie.hurt_drown"), vol("entity.zombie.ambient"),
                    vol("entity.villager.ambient"), vol("entity.experience_orb.pickup"), vol("ambient.cave"),
                    vol("entity.bat.ambient"), vol("block.lava.pop"), vol("block.stone.break"), vol("entity.player.attack.crit")};
            for (String n : List.of("Hurt Sounds", "Mob Idle Sounds", "Villagers", "XP & Level Up", "Cave Ambience", "Muted Sounds"))
                setting(st, n).reset();
            st.setEnabled(was);
            return out;
        });
        String s = java.util.Arrays.toString(v);
        check(v[0] == 0f && v[1] == 0f, "Sound Tweaks: Hurt Sounds covers player and mob hurt sounds " + s);
        check(Math.abs(v[2] - 0.5f) < 1e-4 && Math.abs(v[3] - 0.2f) < 1e-4, "Sound Tweaks: idle mob noise and villagers have their own sliders " + s);
        check(Math.abs(v[4] - 0.3f) < 1e-4 && v[5] == 0f, "Sound Tweaks: XP and cave ambience sliders work " + s);
        check(v[6] == 0f && v[7] == 0f, "Sound Tweaks: Muted Sounds silences sounds by part of their id " + s);
        check(v[8] == 1f && v[9] == 1f, "Sound Tweaks: sounds no slider covers stay at full volume " + s);
    }

    /** Reach Display's average, best, suffix and label; Ping's label and singleplayer hiding. */
    private static void reachAndPing(ClientGameTestContext ctx) {
        String[] r = ctx.computeOnClient(c -> {
            ReachHud reach = EvadeClient.modules.get(ReachHud.class);
            reach.resetForTest();
            ArmorStand a = new ArmorStand(EntityType.ARMOR_STAND, c.level), b = new ArmorStand(EntityType.ARMOR_STAND, c.level);
            var eye = c.player.getEyePosition();
            // Armour stands are 0.5 wide: their near face is 2.75 and 3.25 blocks away along x.
            a.setPos(eye.x + 3.0, eye.y - 1, eye.z);
            b.setPos(eye.x + 3.5, eye.y - 1, eye.z);
            reach.onAttack(a);
            reach.onAttack(b);
            String last = reach.textForTest().get(0);
            ((ModeSetting) setting(reach, "Show")).set("Average");
            ((NumberSetting) setting(reach, "Decimals")).set(1.0);
            ((ModeSetting) setting(reach, "Suffix")).set("b");
            String avg = reach.textForTest().get(0);
            ((ModeSetting) setting(reach, "Show")).set("Last + Best");
            ((ModeSetting) setting(reach, "Label")).set("Reach:");
            String best = reach.textForTest().get(0);
            ((BooleanSetting) setting(reach, "Players Only")).set(true);
            reach.onAttack(a);
            String afterMob = reach.textForTest().get(0);
            for (String n : List.of("Show", "Decimals", "Suffix", "Label", "Players Only")) setting(reach, n).reset();
            reach.resetForTest();

            PingHud ping = EvadeClient.modules.get(PingHud.class);
            ((ModeSetting) setting(ping, "Label")).set("Ping:");
            String labelled = ping.textForTest().get(0);
            ((BooleanSetting) setting(ping, "Hide In Singleplayer")).set(true);
            int hidden = ping.textForTest().size();
            setting(ping, "Label").reset();
            setting(ping, "Hide In Singleplayer").reset();
            String plain = ping.textForTest().get(0);
            return new String[]{last, avg, best, afterMob, labelled, String.valueOf(hidden), plain};
        });
        check(r[0].equals("3.25 blocks"), "Reach Display: shows the last hit (" + r[0] + ")");
        check(r[1].equals("3.0b"), "Reach Display: Average of the last hits, 1 decimal, short suffix (" + r[1] + ")");
        check(r[2].equals("Reach: 3.3b  (best 3.3b)"), "Reach Display: Last + Best with a label (" + r[2] + ")");
        check(r[3].equals(r[2]), "Reach Display: Players Only ignores hits on mobs (" + r[3] + ")");
        check(r[4].equals("Ping: Local") && r[5].equals("0") && r[6].equals("Local"),
                "Ping: label, Hide In Singleplayer, plain by default (" + r[4] + ", " + r[5] + ", " + r[6] + ")");
    }

    private static void notifier(ClientGameTestContext ctx) {
        String s = ctx.computeOnClient(c -> String.join("|",
                net.evadeclient.module.misc.Notifier.dimensionName(Identifier.withDefaultNamespace("the_nether")),
                net.evadeclient.module.misc.Notifier.dimensionName(Identifier.withDefaultNamespace("overworld")),
                net.evadeclient.module.misc.Notifier.dimensionName(Identifier.fromNamespaceAndPath("mymod", "moon"))));
        check(s.equals("the Nether|the Overworld|mymod:moon"), "Notifier: the death message names the dimension in words (" + s + ")");
    }

    /** A real kill: a 1-health husk you hit dies; with Kill Effect On Mobs your Wardrobe kill effect answers it. */
    private static void killEffects(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        var server = sp.getServer();
        // An open screen pauses the singleplayer server: nothing would die while we wait.
        ctx.runOnClient(c -> c.setScreen(null));
        ctx.waitTicks(5);
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.misc.Cosmetics.class).killEffectMobs.set(true));
        int before = ctx.computeOnClient(c -> net.evadeclient.cosmetics.CosmeticFx.mobKills);
        server.runCommand("kill @e[type=husk]");
        server.runCommand("execute as @p at @s run summon husk ^ ^ ^2 {NoAI:1b,Health:0.1f,Tags:[\"evadeaudit\"]}");
        ctx.waitFor(c -> c.level.getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class,
                c.player.getBoundingBox().inflate(6)).size() > 0, 100);
        ctx.waitTicks(20); // a full attack charge, so the hit isn't a weak spam click
        ctx.runOnClient(c -> {
            for (var e : c.level.entitiesForRendering())
                if (e instanceof net.minecraft.world.entity.monster.zombie.Husk h) { c.gameMode.attack(c.player, h); break; }
        });
        ctx.waitTicks(10);
        int after = ctx.computeOnClient(c -> {
            int n = net.evadeclient.cosmetics.CosmeticFx.mobKills;
            for (var e : c.level.entitiesForRendering())
                if (e instanceof net.minecraft.world.entity.monster.zombie.Husk h)
                    EvadeClient.LOG.info("[gametest] AUDIT husk after the hit: health {}, dying {}", h.getHealth(), h.isDeadOrDying());
            EvadeClient.modules.get(net.evadeclient.module.misc.Cosmetics.class).killEffectMobs.reset();
            return n;
        });
        check(after == before + 1, "Cosmetics: Kill Effect On Mobs answers a mob you killed (" + before + " -> " + after + ")");
    }

    /** Turning Hitboxes on shows the hitbox view, turning it off hides it again; F3+B already on is left alone. */
    private static void hitboxes(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var h = EvadeClient.modules.get(net.evadeclient.module.visuals.Hitboxes.class);
            boolean was = h.isEnabled();
            h.setEnabled(false);
            boolean before = net.evadeclient.module.visuals.Hitboxes.viewOn();
            h.setEnabled(true);
            boolean on = net.evadeclient.module.visuals.Hitboxes.viewOn();
            h.setEnabled(false);
            boolean off = net.evadeclient.module.visuals.Hitboxes.viewOn();
            h.setEnabled(was);
            return before + "/" + on + "/" + off;
        });
        check(r.equals("false/true/false"), "Hitboxes: turning the mod on shows hitboxes, off hides them (" + r + ")");
    }

    //#if MC1218
    //$$ private static boolean f3Position(net.minecraft.client.Minecraft c) {
    //$$     try {
    //$$         var lines = net.minecraft.client.gui.components.DebugScreenOverlay.class.getDeclaredMethod("getGameInformation");
    //$$         lines.setAccessible(true);
    //$$         return ((java.util.List<?>) lines.invoke(c.getDebugOverlay())).stream().anyMatch(l -> String.valueOf(l).startsWith("XYZ:"));
    //$$     } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    //$$ }
    //#endif

    /** Streamer Mode hides F3's position lines while it is on and leaves the saved F3 setup as it was. */
    private static void streamerF3(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            //#if MC1218
            //$$ var s = EvadeClient.modules.get(net.evadeclient.module.misc.StreamerMode.class);
            //$$ boolean was = s.isEnabled();
            //$$ s.setEnabled(false);
            //$$ boolean before = f3Position(c);
            //$$ s.setEnabled(true);
            //$$ boolean hidden = !f3Position(c);
            //$$ s.setEnabled(false);
            //$$ boolean back = f3Position(c);
            //$$ s.setEnabled(was);
            //$$ return before + "/" + hidden + "/true/" + back; // no saved F3 setup before 1.21.9
            //#else
            var dbg = c.debugEntries;
            var pos = net.minecraft.client.gui.components.debug.DebugScreenEntries.PLAYER_POSITION;
            var fps = net.minecraft.client.gui.components.debug.DebugScreenEntries.FPS;
            var oldPos = dbg.getStatus(pos);
            var oldFps = dbg.getStatus(fps);
            dbg.setStatus(pos, net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON);
            dbg.setStatus(fps, net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON);
            var s = EvadeClient.modules.get(net.evadeclient.module.misc.StreamerMode.class);
            boolean was = s.isEnabled();
            s.setEnabled(false);
            boolean before = dbg.getCurrentlyEnabled().contains(pos);
            s.setEnabled(true);
            boolean hidden = !dbg.getCurrentlyEnabled().contains(pos) && !dbg.isCurrentlyEnabled(pos)
                    && dbg.getCurrentlyEnabled().contains(fps);
            boolean saved = dbg.getStatus(pos) == net.minecraft.client.gui.components.debug.DebugScreenEntryStatus.ALWAYS_ON;
            s.setEnabled(false);
            boolean back = dbg.getCurrentlyEnabled().contains(pos);
            s.setEnabled(was);
            dbg.setStatus(pos, oldPos);
            dbg.setStatus(fps, oldFps);
            return before + "/" + hidden + "/" + saved + "/" + back;
            //#endif
        });
        check(r.equals("true/true/true/true"), "Streamer Mode: F3 position line hidden while on, FPS kept, F3 setup untouched (" + r + ")");
    }

    /** Clear Water's Clarity: 100 removes the fog, 50 moves it part of the way out, always further than vanilla's. */
    private static void clearWater(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var w = EvadeClient.modules.get(net.evadeclient.module.visuals.ClearWater.class);
            double old = w.clarity.get();
            w.clarity.set(100.0);
            float[] full = w.fog(-8, 96, 192);
            w.clarity.set(50.0);
            float[] half = w.fog(-8, 96, 192);
            w.clarity.set(old);
            return (full[1] > 1e5f) + "/" + (half[0] > -8 && half[0] < 192 && half[1] > 96 && half[1] < 384);
        });
        check(r.equals("true/true"), "Clear Water: Clarity 100 removes the fog, 50 keeps some haze (" + r + ")");
    }

    /** Break Guard's Save Worn Tools: a pickaxe with 2 uses left is held back, a fresh one and an unbreakable stick aren't. */
    private static void wornTools(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var g = EvadeClient.modules.get(net.evadeclient.module.mods.BreakGuard.class);
            var save = (net.evadeclient.setting.BooleanSetting) setting(g, "Save Worn Tools");
            boolean was = save.get();
            var worn = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
            worn.setDamageValue(worn.getMaxDamage() - 2);
            var fresh = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND_PICKAXE);
            var stick = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STICK);
            save.set(false);
            boolean off = g.worn(worn);
            save.set(true);
            String out = off + "/" + g.worn(worn) + "/" + g.worn(fresh) + "/" + g.worn(stick);
            save.set(was);
            return out;
        });
        check(r.equals("false/true/false/false"), "Break Guard: Save Worn Tools holds back only a nearly broken tool (" + r + ")");
    }

    /** The Subtitles widget switches the game's subtitles on, and back off when it turned them on. */
    private static void subtitles(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var h = EvadeClient.modules.get(net.evadeclient.module.hud.SoundSubtitlesHud.class);
            boolean was = h.isEnabled(), subs = c.options.showSubtitles().get();
            h.setEnabled(false);
            c.options.showSubtitles().set(false);
            h.setEnabled(true);
            boolean on = c.options.showSubtitles().get();
            h.setEnabled(false);
            boolean off = c.options.showSubtitles().get();
            c.options.showSubtitles().set(subs);
            h.setEnabled(was);
            return on + "/" + off;
        });
        check(r.equals("true/false"), "Subtitles widget: turns the game's subtitles on, and off again after (" + r + ")");
    }

    /** The mods no test touched before: Speed (walking), Damage Tint (low health), Block Outline (a block in view). */
    private static void untested(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        // Open flat ground: earlier tests dig and build around the spawn (the full suite left the player in a pit at y -61).
        sp.getServer().runCommand("tp @a 300.5 -60 300.5 0 10");
        ctx.waitTicks(40);
        // FeaturesV25Test builds a closed stone room here (296..304); the removed Auto Clicker test used to clear it.
        sp.getServer().runCommand("fill 294 -62 294 306 -62 312 stone");
        sp.getServer().runCommand("fill 294 -61 294 306 -54 312 air");
        sp.getServer().runCommand("tp @a 300.5 -61 300.5 0 10");
        ctx.waitTicks(10);
        ctx.runOnClient(c -> {
            if (c.screen != null) EvadeClient.LOG.info("[gametest] AUDIT closing {} before the walk", c.screen.getClass().getSimpleName());
            c.setScreen(null); // a screen left open stops the walk (and pauses the world)
            EvadeClient.modules.get(net.evadeclient.module.hud.SpeedHud.class).setEnabled(true);
            c.player.setYRot(0);
            c.player.setXRot(10);
        });
        ctx.waitTicks(5);
        ctx.getInput().holdKey(com.mojang.blaze3d.platform.InputConstants.KEY_W);
        ctx.waitTicks(40);
        double moving = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.SpeedHud.class).speed());
        ctx.runOnClient(c -> EvadeClient.LOG.info("[gametest] AUDIT walk: speed {}, paused {}, screen {}, W down {}, forward {}, pos {}, alive {}, mode {}",
                EvadeClient.modules.get(net.evadeclient.module.hud.SpeedHud.class).speed(), c.isPaused(), c.screen, c.options.keyUp.isDown(),
                c.player.input.getMoveVector(), c.player.position(), c.player.isAlive(), c.gameMode == null ? null : c.gameMode.getPlayerMode()));
        ctx.getInput().releaseKey(com.mojang.blaze3d.platform.InputConstants.KEY_W);
        ctx.waitTicks(30);
        double still = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.hud.SpeedHud.class).speed());
        check(moving > 3 && moving < 7.5 && Math.abs(still) < 0.05,
                String.format(java.util.Locale.ROOT, "Speed: about 4-6 blocks/s walking, 0 standing (%.2f, %.2f)", moving, still));

        ctx.runOnClient(c -> {
            EvadeClient.modules.get(net.evadeclient.module.visuals.DamageTint.class).setEnabled(true);
            c.player.setHealth(3f);
        });
        ctx.waitTicks(3);
        int low = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.visuals.DamageTint.class).lastAlphaForTest());
        ctx.takeScreenshot("audit-damage-tint");
        ctx.runOnClient(c -> c.player.setHealth(20f));
        ctx.waitTicks(3);
        int full = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.visuals.DamageTint.class).lastAlphaForTest());
        ctx.runOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.visuals.DamageTint.class).setEnabled(false));
        check(low > 40 && full == 0, "Damage Tint: tints at low health, not at full (" + low + ", " + full + ")");

        ctx.runOnClient(c -> {
            EvadeClient.modules.get(net.evadeclient.module.mods.BlockOutline.class).setEnabled(true);
            c.player.setXRot(70); // looking at the ground in front of you
        });
        int before = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.mods.BlockOutline.class).drawCallsForTest());
        ctx.waitTicks(5);
        int after = ctx.computeOnClient(c -> EvadeClient.modules.get(net.evadeclient.module.mods.BlockOutline.class).drawCallsForTest());
        ctx.takeScreenshot("audit-block-outline");
        ctx.runOnClient(c -> { EvadeClient.modules.get(net.evadeclient.module.mods.BlockOutline.class).setEnabled(false); c.player.setXRot(10); });
        check(after > before, "Block Outline: draws the outline of the block you look at (" + before + " -> " + after + ")");
    }

    /** Screenshots of a few mods' settings pages in their new sections. */
    private static void settingsShots(ClientGameTestContext ctx) {
        for (Class<? extends Module> type : List.<Class<? extends Module>>of(Zoom.class, SoundTweaks.class,
                net.evadeclient.module.hud.FpsHud.class, net.evadeclient.module.misc.BetterChat.class)) {
            ctx.runOnClient(c -> c.setScreen(EvadeMenu.open(EvadeClient.modules.get(type))));
            ctx.waitTicks(12);
            ctx.takeScreenshot("audit-settings-" + type.getSimpleName().toLowerCase(java.util.Locale.ROOT));
        }
        ctx.setScreen(() -> null);
        ctx.waitTicks(2);
    }
}

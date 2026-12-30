package net.evadeclient.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import net.evadeclient.EvadeClient;
import net.evadeclient.cosmetics.CosmeticDraw;
import net.evadeclient.cosmetics.CosmeticFinish;
import net.evadeclient.cosmetics.CosmeticLod;
import net.evadeclient.cosmetics.CosmeticSync;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.evadeclient.cosmetics.CosmeticsPerf;
import net.evadeclient.cosmetics.Loadout;
import net.evadeclient.cosmetics.PlayerCosmetics;
import net.evadeclient.cosmetics.Slot;
import net.evadeclient.cosmetics.StudioView;
import net.evadeclient.cosmetics.WardrobePreview;
import net.evadeclient.module.misc.Cosmetics;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Entity;

import java.util.UUID;

/** Detail levels, material finishes, garbage per frame, and a crowd of 100 players in full sets. */
final class CosmeticSystemTest {
    private static final int CROWD = 100, CROWD_ID = 918_000;

    private CosmeticSystemTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    /** An elytra carries the cape's art: standing, sneaking and gliding, and the game's own when the setting is off. */
    private static void elytra(ClientGameTestContext ctx, UUID bot, int botId) {
        String[] capes = {"evade_network_cloak", "hearthfire_cape", "neon_horizon"};
        String[] poses = {"stand", "sneak", "glide"};
        for (String cape : capes) for (String pose : poses) {
            if (!cape.equals(capes[0]) && pose.equals("sneak")) continue;
            ctx.runOnClient(c -> {
                PlayerCosmetics.putForTest(bot, Loadout.EMPTY.with(Slot.CAPE, new Loadout.Worn(cape, -1)));
                c.options.setCameraType(CameraType.FIRST_PERSON);
                net.minecraft.world.entity.LivingEntity b = (net.minecraft.world.entity.LivingEntity) c.level.getEntity(botId);
                net.minecraft.world.item.ItemStack wings = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ELYTRA);
                b.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, wings);
                b.setShiftKeyDown(pose.equals("sneak"));
                b.setPose(pose.equals("sneak") ? net.minecraft.world.entity.Pose.CROUCHING
                        : pose.equals("glide") ? net.minecraft.world.entity.Pose.FALL_FLYING : net.minecraft.world.entity.Pose.STANDING);
                ElytraFlag.set(b, pose.equals("glide"));
                b.snapTo(c.player.getX(), c.player.getY() + (pose.equals("glide") ? 1 : 0), c.player.getZ() + 2.8, 8f, 0f);
                b.xo = b.getX(); b.yo = b.getY(); b.zo = b.getZ();
                b.setYBodyRot(8f); b.setYHeadRot(8f);
            });
            ctx.waitTicks(30);
            check(ctx.computeOnClient(c -> { var d = CosmeticsEngine.dataFor(bot); return d != null && d.capeElytra; }),
                    "Cosmetics: the elytra carries " + cape + " (" + pose + ")");
            ctx.takeScreenshot("elytra-" + cape + "-" + pose);
        }
        ctx.runOnClient(c -> {
            Cosmetics.get().capeOnElytra.set(false);
            net.minecraft.world.entity.LivingEntity b = (net.minecraft.world.entity.LivingEntity) c.level.getEntity(botId);
            b.setPose(net.minecraft.world.entity.Pose.STANDING);
            ElytraFlag.set(b, false);
        });
        ctx.waitTicks(20);
        check(ctx.computeOnClient(c -> !CosmeticsEngine.dataFor(bot).capeElytra), "Cosmetics: Cape On Elytra off leaves the game's own elytra");
        ctx.takeScreenshot("elytra-setting-off");
        ctx.runOnClient(c -> {
            Cosmetics.get().capeOnElytra.set(true);
            ((net.minecraft.world.entity.LivingEntity) c.level.getEntity(botId)).setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, net.minecraft.world.item.ItemStack.EMPTY);
        });
        ctx.waitTicks(2);
    }

    /** The gliding flag, which only the server sets in play. */
    private static final class ElytraFlag {
        static void set(net.minecraft.world.entity.LivingEntity e, boolean on) {
            try {
                for (Class<?> k = e.getClass(); k != null; k = k.getSuperclass())
                    for (java.lang.reflect.Method m : k.getDeclaredMethods())
                        if (m.getName().equals("setSharedFlag") && m.getParameterCount() == 2) { m.setAccessible(true); m.invoke(e, 7, on); return; }
            } catch (ReflectiveOperationException x) { throw new AssertionError(x); }
        }
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp, UUID bot, int botId) {
        elytra(ctx, bot, botId);
        if (Boolean.getBoolean("evade.elytraonly")) return;
        // ---- detail levels
        check(CosmeticLod.of(CosmeticLod.FULL, 10, 1) == CosmeticLod.FULL && CosmeticLod.of(CosmeticLod.FULL, 26, 1) == CosmeticLod.LITE
                && CosmeticLod.of(CosmeticLod.LITE, 33, 1) == CosmeticLod.FROZEN, "Cosmetics: full, lite and frozen detail by distance");
        check(CosmeticLod.of(CosmeticLod.FULL, 23.5, 1) == CosmeticLod.FULL && CosmeticLod.of(CosmeticLod.LITE, 23.5, 1) == CosmeticLod.LITE
                && CosmeticLod.of(CosmeticLod.FROZEN, 31, 1) == CosmeticLod.FROZEN, "Cosmetics: detail levels hold on the line instead of flickering");
        check(CosmeticLod.of(CosmeticLod.FULL, 14, 100) == CosmeticLod.LITE && CosmeticLod.of(CosmeticLod.FULL, 7, 100_000) == CosmeticLod.FULL,
                "Cosmetics: a crowd pulls the detail distances in, never closer than 8 blocks");

        // ---- finishes: the wire format, and each one drawn
        Loadout.Worn metal = new Loadout.Worn("dragon_knight", 0x33CCFF, CosmeticFinish.METAL);
        Loadout l = Loadout.EMPTY.with(Slot.OUTFIT, metal);
        check(Loadout.fromJson(l.toJson()).equals(l), "Cosmetics: a finish survives the wire format " + l);
        check(CosmeticFinish.parse("something_new") == CosmeticFinish.STANDARD
                && !Loadout.EMPTY.with(Slot.HAT, new Loadout.Worn("x", -1)).toString().contains("finish"), "Cosmetics: an unknown finish reads as standard, standard isn't sent");
        for (CosmeticFinish f : CosmeticFinish.values()) {
            ctx.runOnClient(c -> {
                PlayerCosmetics.putForTest(bot, Loadout.EMPTY.with(Slot.OUTFIT, new Loadout.Worn("dragon_knight", -1, f))
                        .with(Slot.WINGS, new Loadout.Worn("mecha_wings", -1, f)));
                c.options.setCameraType(CameraType.FIRST_PERSON);
                Entity b = c.level.getEntity(botId);
                b.snapTo(c.player.getX(), c.player.getY(), c.player.getZ() + 2.6, 205f, 0f);
                b.xo = b.getX(); b.yo = b.getY(); b.zo = b.getZ();
                b.setYBodyRot(205f); b.setYHeadRot(200f);
                CosmeticsPerf.takeDrawn();
            });
            ctx.waitTicks(20);
            check(ctx.computeOnClient(c -> CosmeticsPerf.takeDrawn()) > 0, "Cosmetics: finish " + f.label + " draws");
            ctx.takeScreenshot("finish-" + f.name().toLowerCase());
        }
        //#if MC26
        //$$ // Improved Transparency draws see-through things in passes of its own: glass still has to show, and not throw.
        //$$ boolean improvedWas = ctx.computeOnClient(c -> { boolean was = c.options.improvedTransparency().get(); c.options.improvedTransparency().set(true); return was; });
        //$$ ctx.runOnClient(c -> PlayerCosmetics.putForTest(bot, Loadout.EMPTY.with(Slot.OUTFIT, new Loadout.Worn("dragon_knight", -1, CosmeticFinish.GLASS))
        //$$         .with(Slot.WINGS, new Loadout.Worn("mecha_wings", -1, CosmeticFinish.GLASS))));
        //$$ ctx.waitTicks(20);
        //$$ ctx.runOnClient(c -> CosmeticsPerf.takeDrawn());
        //$$ ctx.waitTicks(5);
        //$$ check(ctx.computeOnClient(c -> CosmeticsPerf.takeDrawn()) > 0, "Cosmetics: glass draws with Improved Transparency on");
        //$$ ctx.takeScreenshot("finish-glass-improved");
        //$$ ctx.runOnClient(c -> c.options.improvedTransparency().set(improvedWas));
        //#endif

        // ---- real time: events apply only for players near you, only for real emotes, and end when the player moves
        ctx.runOnClient(c -> {
            CosmeticSync.watchForTest(java.util.Set.of());
            CosmeticSync.receiveForTest("cos.worn", event(bot, "equipped", "{\"HAT\":{\"id\":\"star_halo\",\"finish\":\"holo\"}}"));
        });
        check(ctx.computeOnClient(c -> PlayerCosmetics.get(bot).get(Slot.HAT)) == null, "Cosmetics: an event about someone you don't watch is dropped");
        ctx.runOnClient(c -> {
            CosmeticSync.watchForTest(java.util.Set.of(bot));
            CosmeticSync.receiveForTest("cos.worn", event(bot, "equipped", "{\"HAT\":{\"id\":\"star_halo\",\"finish\":\"holo\"}}"));
            CosmeticSync.receiveForTest("cos.emote", event(bot, "id", "\"star_halo\""));
        });
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> PlayerCosmetics.get(bot).get(Slot.HAT).finish()) == CosmeticFinish.HOLO, "Cosmetics: a pushed change shows at once, finish and all");
        check(ctx.computeOnClient(c -> CosmeticsEngine.dataFor(bot).emote) == null, "Cosmetics: a hat sent as an emote is ignored");
        ctx.runOnClient(c -> CosmeticSync.receiveForTest("cos.emote", event(bot, "id", "\"disco\"")));
        ctx.waitTicks(16);
        check(ctx.computeOnClient(c -> CosmeticsEngine.dataFor(bot).emote) != null,
                "Cosmetics: another player's emote plays on your screen (" + CosmeticSync.lastEnd + ")");
        ctx.takeScreenshot("sync-emote");
        ctx.runOnClient(c -> { Entity b = c.level.getEntity(botId); b.setPos(b.getX() + 0.5, b.getY(), b.getZ()); });
        ctx.waitTicks(3);
        check(ctx.computeOnClient(c -> CosmeticsEngine.dataFor(bot).emote) == null, "Cosmetics: another player's emote ends when they move");
        ctx.runOnClient(c -> CosmeticSync.watchForTest(java.util.Set.of()));

        // ---- cape cloth: off by default; on, a cape seen from behind bends when its owner runs
        check(ctx.computeOnClient(c -> Cosmetics.get().capeMotion.get()).equals("Rigid"), "Cosmetics: capes are rigid unless you pick Cloth");
        for (String mode : new String[]{"Rigid", "Cloth"}) {
            ctx.runOnClient(c -> {
                Cosmetics.get().capeMotion.set(mode);
                PlayerCosmetics.putForTest(bot, Loadout.EMPTY.with(Slot.CAPE, new Loadout.Worn("moonlit_sea_cape", -1)));
                Entity b = c.level.getEntity(botId);
                b.snapTo(c.player.getX() - 4.6, c.player.getY(), c.player.getZ() + 2.6, 270f, 0f);
                b.setYBodyRot(270f); b.setYHeadRot(270f);
            });
            for (int i = 0; i < 24; i++) {
                ctx.runOnClient(c -> {
                    Entity b = c.level.getEntity(botId);
                    // as the server's position packets do, so it moves inside the tick like a real player
                    b.moveOrInterpolateTo(new net.minecraft.world.phys.Vec3(b.getX() + 0.45, b.getY(), b.getZ()), 270f, 0f);
                });
                ctx.waitTicks(1);
            }
            ctx.takeScreenshot("cape-" + mode.toLowerCase());
        }
        ctx.runOnClient(c -> Cosmetics.get().capeMotion.set("Rigid"));

        // ---- the Wardrobe's studio: every light, pose and angle
        StudioView v = new StudioView();
        v.turn(200f);
        v.look(StudioView.Angle.FRONT);
        for (int i = 0; i < 240; i++) v.step(1 / 60f, false);
        check(Math.abs(v.yaw() - 360f) < 0.5f, "Cosmetics: the studio turns the short way round to an angle (" + v.yaw() + ")");
        v.wheel(100);
        for (int i = 0; i < 240; i++) v.step(1 / 60f, false);
        check(Math.abs(v.zoom() - StudioView.MAX_ZOOM) < 0.01f, "Cosmetics: the studio's zoom stops at its limit (" + v.zoom() + ")");
        ctx.setScreen(StudioShot::new);
        ctx.waitTicks(5);
        ctx.takeScreenshot("studio-views");
        ctx.setScreen(() -> null);

        // ---- garbage: drawing one player's full set, 20,000 times
        String bytes = ctx.computeOnClient(c -> {
            PlayerCosmetics.putForTest(bot, full(0));
            RemotePlayer b = (RemotePlayer) c.level.getEntity(botId);
            var r = (AvatarRenderer<RemotePlayer>) (Object) c.getEntityRenderDispatcher().getRenderer(b);
            AvatarRenderState s = r.createRenderState(b, 1f);
            var d = CosmeticsEngine.data(s);
            if (d == null) return "no data";
            int[] parts = {0};
            CosmeticDraw.Sink sink = (part, m, layer, light, color, glint) -> parts[0]++;
            PoseStack m = new PoseStack();
            for (int i = 0; i < 3000; i++) CosmeticDraw.player(d, r.getModel(), s, m, sink, 0xF000F0);
            var mx = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
            parts[0] = 0;
            long up0 = CosmeticsPerf.textureUploads;
            long a = mx.getCurrentThreadAllocatedBytes(), t = System.nanoTime();
            for (int i = 0; i < 20_000; i++) CosmeticDraw.player(d, r.getModel(), s, m, sink, 0xF000F0);
            long moved = CosmeticsPerf.textureUploads - up0;
            long ns = System.nanoTime() - t, used = mx.getCurrentThreadAllocatedBytes() - a;
            return used / 20_000 + " bytes, " + parts[0] / 20_000 + " parts, " + String.format("%.1f", ns / 20_000 / 1000.0) + " us per player, " + moved + " texture frames uploaded meanwhile";
        });
        check(bytes.matches("\\d+ bytes.*") && Integer.parseInt(bytes.substring(0, bytes.indexOf(' '))) < 256, "Cosmetics: posing a full set makes next to no garbage (" + bytes + ")");

        // ---- a packed lobby: 100 players in full sets, 3 to 32 blocks away
        ctx.runOnClient(c -> {
            for (int i = 0; i < CROWD; i++) {
                UUID id = new UUID(0x4556414445L, i);
                RemotePlayer p = new RemotePlayer(c.level, new GameProfile(id, "Crowd" + i));
                p.setId(CROWD_ID + i);
                int row = i / 10, col = i % 10;
                double x = c.player.getX() + (col - 4.5) * (0.9 + row * 0.35), z = c.player.getZ() + 3 + row * 3;
                p.snapTo(x, c.player.getY(), z, 180f, 0f);
                p.xo = x; p.yo = c.player.getY(); p.zo = z;
                p.setYBodyRot(180f); p.setYHeadRot(180f);
                c.level.addEntity(p);
                PlayerCosmetics.putForTest(id, full(i));
            }
            CosmeticLod.offForTest = true;
        });
        ctx.waitTicks(20);
        double[] all = cost(ctx);
        ctx.takeScreenshot("crowd-every-detail");
        ctx.runOnClient(c -> CosmeticLod.offForTest = false);
        ctx.waitTicks(20);
        double[] lod = cost(ctx);
        ctx.takeScreenshot("crowd-detail-levels");
        ctx.runOnClient(c -> { for (int i = 0; i < CROWD; i++) PlayerCosmetics.putForTest(new UUID(0x4556414445L, i), Loadout.EMPTY); });
        ctx.waitTicks(20);
        double[] none = cost(ctx);
        EvadeClient.LOG.info("[gametest] CROWD of 100: cosmetics {} us a frame at full detail, {} us with detail levels; frame {} / {} / {} ms (full / levels / no cosmetics)",
                Math.round(all[0]), Math.round(lod[0]), String.format("%.1f", all[1]), String.format("%.1f", lod[1]), String.format("%.1f", none[1]));
        check(lod[0] < all[0], "Cosmetics: detail levels make a crowd of 100 cheaper (" + Math.round(all[0]) + " -> " + Math.round(lod[0]) + " us a frame)");
        ctx.runOnClient(c -> {
            for (int i = 0; i < CROWD; i++) c.level.removeEntity(CROWD_ID + i, Entity.RemovalReason.DISCARDED);
            PlayerCosmetics.putForTest(bot, Loadout.EMPTY);
            Entity b = c.level.getEntity(botId);
            b.snapTo(c.player.getX() + 1.6, c.player.getY(), c.player.getZ() + 0.4, 160f, 0f);
            c.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        });
    }

    private static com.google.gson.JsonObject event(UUID who, String key, String json) {
        com.google.gson.JsonObject o = new com.google.gson.JsonObject();
        o.addProperty("uuid", who.toString().replace("-", ""));
        o.add(key, com.google.gson.JsonParser.parseString(json));
        return o;
    }

    private static final String[] CAPES = {"tidal_weave"}, WINGS = {"mecha_wings", "nebula_wings", "blaze_wings", "prism_wings"},
            HATS = {"star_halo", "cat_ears", "campfire_hat"};

    private static Loadout full(int i) {
        return Loadout.EMPTY.with(Slot.CAPE, new Loadout.Worn(CAPES[i % CAPES.length], -1)).with(Slot.WINGS, new Loadout.Worn(WINGS[i % WINGS.length], -1))
                .with(Slot.HAT, new Loadout.Worn(HATS[i % HATS.length], -1));
    }

    /** {cosmetics microseconds per frame, frame milliseconds} over 3 seconds. */
    private static double[] cost(ClientGameTestContext ctx) {
        long[] f0 = ctx.computeOnClient(c -> { CosmeticsPerf.takeTotalMicros(); return new long[]{CosmeticsEngine.frames(), System.nanoTime(), CosmeticsPerf.textureNanos, CosmeticsPerf.textureUploads}; });
        ctx.waitTicks(60);
        return ctx.computeOnClient(c -> {
            double n = Math.max(1, CosmeticsEngine.frames() - f0[0]);
            EvadeClient.LOG.info("[gametest] COST textures {} us a frame, {} uploads a frame, {} frames", Math.round((CosmeticsPerf.textureNanos - f0[2]) / 1000.0 / n), String.format("%.1f", (CosmeticsPerf.textureUploads - f0[3]) / n), n);
            return new double[]{CosmeticsPerf.takeTotalMicros() / n, (System.nanoTime() - f0[1]) / 1e6 / n};
        });
    }

    /** Eight stages side by side: the four lights with the four poses, then the angles. */
    private static final class StudioShot extends net.minecraft.client.gui.screens.Screen {
        private final StudioView[] views = new StudioView[8];

        StudioShot() {
            super(net.minecraft.network.chat.Component.literal("studio"));
            for (int i = 0; i < 8; i++) {
                StudioView v = views[i] = new StudioView();
                v.light(StudioView.Light.values()[i % 4]);
                v.pose(i < 4 ? StudioView.Pose.values()[i] : StudioView.Pose.IDLE);
                v.look(i < 4 ? StudioView.Angle.SIDE : StudioView.Angle.values()[new int[]{0, 2, 3, 4}[i - 4]]);
                if (i < 4) v.turn(35f);
                for (int k = 0; k < 200; k++) v.step(1 / 60f, false);
            }
        }

        @Override
        public void render(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float dt) {
            Loadout l = Loadout.EMPTY.with(Slot.CAPE, new Loadout.Worn("moonlit_sea_cape", -1)).with(Slot.WINGS, new Loadout.Worn("mecha_wings", -1))
                    .with(Slot.HAT, new Loadout.Worn("star_halo", -1));
            int w = width / 4, h = height / 2;
            for (int i = 0; i < 8; i++) {
                int x = i % 4 * w, y = i / 4 * h;
                StudioView v = views[i];
                g.fillGradient(x, y, x + w - 2, y + h - 2, 0xFF000000 | v.light().skyTop, 0xFF000000 | v.light().skyBottom);
                WardrobePreview.draw(g, i == 6 ? l.with(Slot.WINGS, null) : l, null, v, -6f, 1.3f, x + 4, y + 14, x + w - 6, y + h - 8, null);
                g.drawString(font, i < 4 ? v.light().label + ", " + v.pose().label : v.light().label, x + 6, y + 6, 0xFFFFFFFF);
            }
        }

        @Override public void renderBackground(net.minecraft.client.gui.GuiGraphics g, int mx, int my, float dt) {}
    }
}

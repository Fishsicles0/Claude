package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * Films real Minecraft gameplay for the Evade Clips screenshots and site: a few staged PvP scenes in a normal world,
 * played from the player's view with the real HUD. Every frame is rendered on its own (with in-between tick
 * positions for smooth 30 fps), so the footage is smooth however slow the machine is.
 * <p>
 * Run with {@code scripts/film-footage.sh}; frames go to build/footage/&lt;scene&gt;/ and are encoded to MP4 there.
 * Opponents are mannequins (player-shaped, with the game's built-in skins) moved by commands.
 */
final class Footage {
    private static final int W = Integer.getInteger("evade.footage.w", 1280), H = Integer.getInteger("evade.footage.h", 720);
    /** Frames per game tick: 1.5 = 30 fps (default), 3 = 60 fps. */
    private boolean sixty;
    private final ClientGameTestContext ctx;
    private final TestSingleplayerContext sp;
    private final Path root = Path.of(System.getProperty("evade.footage.dir", "../footage")).toAbsolutePath();
    private Path dir;
    private int frame, tick;

    private Footage(ClientGameTestContext ctx, TestSingleplayerContext sp) { this.ctx = ctx; this.sp = sp; }

    static void film(ClientGameTestContext ctx) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
            c.setSeed("evadeclips");
            c.setAllowCommands(true);
            c.setGenerateStructures(false);
        }).create()) {
            new Footage(ctx, sp).run();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ------------------------------------------------------------------ helpers

    void cmd(String c) {
        try { sp.getServer().runCommand(c); } catch (Throwable t) { System.out.println("[footage] command failed: " + c + " (" + t.getMessage() + ")"); }
    }

    /** A flat, open spot in the plains nearest (x, z): no trees overhead, no water, no terrain edits needed. */
    BlockPos spot(int x0, int z0) {
        BlockPos p = sp.getServer().computeOnServer(server -> {
            var w = server.overworld();
            var found = w.findClosestBiome3d(b -> b.is(net.minecraft.world.level.biome.Biomes.PLAINS)
                    || b.is(net.minecraft.world.level.biome.Biomes.SUNFLOWER_PLAINS)
                    || b.is(net.minecraft.world.level.biome.Biomes.MEADOW), new BlockPos(x0, 80, z0), 3000, 32, 64);
            BlockPos c = found != null ? found.getFirst() : new BlockPos(x0, 80, z0);
            BlockPos best = null;
            int bestScore = Integer.MAX_VALUE;
            for (int dx0 = -64; dx0 <= 64; dx0 += 8) for (int dz0 = -64; dz0 <= 64; dz0 += 8) {
                int x = c.getX() + dx0, z = c.getZ() + dz0;
                int y = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                int lo = y, hi = y;
                boolean bad = false;
                for (int dx = -12; dx <= 12 && !bad; dx += 3) for (int dz = -12; dz <= 12 && !bad; dz += 3) {
                    int yy = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
                    BlockPos g = new BlockPos(x + dx, yy - 1, z + dz);
                    bad = !w.getBlockState(g).is(Blocks.GRASS_BLOCK) || !w.getFluidState(g).isEmpty()
                            || w.getHeight(Heightmap.Types.MOTION_BLOCKING, x + dx, z + dz) != yy; // leaves overhead
                    lo = Math.min(lo, yy); hi = Math.max(hi, yy);
                }
                if (!bad && hi - lo < bestScore) { bestScore = hi - lo; best = new BlockPos(x, y, z); }
            }
            System.out.println("[footage] spot near " + x0 + "," + z0 + ": " + best + " (height range " + bestScore + ")");
            return best != null ? best : c.atY(w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()));
        });
        // short grass and flowers stay; only clear the few blocks where the action is
        return p;
    }

    void player(BlockPos p, float yaw, String time) {
        cmd("kill @e[type=!player]");
        cmd("time set " + time);
        cmd(String.format("tp @p %d.5 %d %d.5 %.1f 5", p.getX(), p.getY(), p.getZ(), yaw));
        cmd("clear @p");
        cmd("effect clear @p");
        String[][] armor = {{"head", "netherite_helmet"}, {"chest", "netherite_chestplate"}, {"legs", "netherite_leggings"}, {"feet", "netherite_boots"}};
        for (String[] a : armor) cmd("item replace entity @p armor." + a[0] + " with " + a[1] + "[enchantments={protection:4}]");
        cmd("item replace entity @p hotbar.0 with netherite_sword[enchantments={sharpness:5}]");
        cmd("item replace entity @p hotbar.1 with ender_pearl 16");
        cmd("item replace entity @p hotbar.2 with end_crystal 64");
        cmd("item replace entity @p hotbar.3 with obsidian 64");
        cmd("item replace entity @p hotbar.4 with golden_apple 23");
        cmd("item replace entity @p hotbar.5 with white_wool 64");
        cmd("item replace entity @p hotbar.6 with cooked_beef 48");
        cmd("item replace entity @p hotbar.7 with water_bucket");
        cmd("item replace entity @p hotbar.8 with totem_of_undying");
        cmd("item replace entity @p weapon.offhand with totem_of_undying");
        cmd("effect give @p resistance infinite 4 true");
        cmd("effect give @p regeneration infinite 2 true");
        cmd("effect give @p saturation infinite 0 true");
        sp.getServer().runOnServer(server -> {
            for (var pl : server.getPlayerList().getPlayers()) {
                pl.setHealth(pl.getMaxHealth());
                pl.getFoodData().setFoodLevel(20);
            }
        });
        ctx.runOnClient(c -> { c.player.getInventory().setSelectedSlot(0); release(c); });
        ctx.waitTicks(5);
        ctx.waitTicks(140); // let the terrain around the new spot finish building
        ctx.runOnClient(c -> c.gui.getChat().clearMessages(false));
    }

    /** A player-shaped opponent. */
    void foe(double x, double y, double z, String name, String skin, String armor, boolean totem) {
        String eq = String.format("head:{id:\"%1$s_helmet\",count:1},chest:{id:\"%1$s_chestplate\",count:1},legs:{id:\"%1$s_leggings\",count:1},feet:{id:\"%1$s_boots\",count:1},mainhand:{id:\"%2$s_sword\",count:1}",
                armor, armor.equals("netherite") ? "netherite" : "diamond");
        if (totem) eq += ",offhand:{id:\"totem_of_undying\",count:1}";
        cmd(String.format(java.util.Locale.ROOT, "summon mannequin %.2f %.2f %.2f {Tags:[\"foe\"],CustomName:\"%s\",CustomNameVisible:1b,hide_description:1b,"
                + "profile:{texture:\"entity/player/wide/%s\"},attributes:[{id:\"minecraft:max_health\",base:44}],Health:44f,equipment:{%s}}", x, y, z, name, skin, eq));
    }

    /** Opponents face you and walk towards you until they're in sword range. */
    private int chaseTick;
    boolean foesHit = true;

    void chase(double speed) {
        if (++chaseTick % 17 == 0 && foesHit) cmd("execute as @e[tag=foe,sort=nearest,limit=1] at @s if entity @p[distance=..3.3] run damage @p 3 minecraft:mob_attack by @s");
        cmd("execute as @e[tag=foe] at @s run rotate @s facing entity @p eyes");
        if (speed > 0) cmd("execute as @e[tag=foe] at @s if entity @p[distance=3.1..] facing entity @p feet run tp @s ^ ^ ^" + speed);
        else if (foesHit) cmd("execute as @e[tag=foe] at @s if entity @p[distance=..2.2] facing entity @p feet run tp @s ^ ^ ^-0.08");
    }

    static void release(Minecraft c) {
        c.options.keyUp.setDown(false);
        c.options.keyDown.setDown(false);
        c.options.keyLeft.setDown(false);
        c.options.keyRight.setDown(false);
        c.options.keyJump.setDown(false);
        c.options.keySprint.setDown(false);
    }

    static List<LivingEntity> foes(Minecraft c) {
        return c.level.getEntitiesOfClass(LivingEntity.class, c.player.getBoundingBox().inflate(40),
                e -> e.getType() == EntityType.MANNEQUIN && e.isAlive() && e.getHealth() > 0);
    }

    /** Turns the camera towards a point, at most {@code step} degrees per tick (like a mouse flick). */
    static float aim(Minecraft c, Vec3 at, float step) {
        Vec3 eye = c.player.getEyePosition();
        Vec3 d = at.subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * 180 / Math.PI) - 90f;
        float pitch = (float) -(Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * 180 / Math.PI);
        float dy = Mth.wrapDegrees(yaw - c.player.getYRot());
        float dp = pitch - c.player.getXRot();
        c.player.setYRot(c.player.getYRot() + Mth.clamp(dy * 0.45f, -step, step));
        c.player.setXRot(c.player.getXRot() + Mth.clamp(dp * 0.45f, -step, step));
        return Math.abs(dy);
    }

    /** One tick of fighting the nearest opponent: chase, strafe, jump for crits and swing when the sword is charged. */
    void fight(Minecraft c, int t) {
        var all = foes(c);
        if (all.isEmpty()) { release(c); return; }
        LivingEntity f = all.stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(c.player))).get();
        double dist = Math.sqrt(f.distanceToSqr(c.player));
        float off = aim(c, f.getEyePosition().add(0, -0.15, 0), 20f);
        boolean far = dist > 3.6;
        c.options.keyUp.setDown(dist > 3.0);
        c.options.keyDown.setDown(dist < 2.3);
        c.options.keySprint.setDown(far);
        boolean close = dist < 4.5;
        c.options.keyLeft.setDown(close && (t / 14) % 2 == 0);
        c.options.keyRight.setDown(close && (t / 14) % 2 == 1);
        float cd = c.player.getAttackStrengthScale(0);
        c.options.keyJump.setDown(close && cd > 0.55f && cd < 0.8f && c.player.onGround());
        if (dist < 3.6 && off < 20 && cd >= 0.95f && !c.player.onGround() && c.player.getDeltaMovement().y < 0 || dist < 3.4 && off < 20 && cd >= 1f && t % 4 == 0) {
            c.gameMode.attack(c.player, f);
            c.player.swing(InteractionHand.MAIN_HAND);
        }
    }

    /** Films {@code ticks} game ticks to frames, calling {@code each} before every tick. 3 frames per 2 ticks = 30 fps. */
    private boolean stopWhenClear = true;

    private void shoot(String name, int ticks, IntConsumer each) throws Exception {
        dir = root.resolve(name);
        Files.createDirectories(dir);
        try (var old = Files.list(dir)) { for (Path f : old.toList()) Files.delete(f); }
        frame = 0;
        long t0 = System.currentTimeMillis();
        int quiet = 0;
        for (tick = 0; tick < ticks && quiet < 32; tick++) {
            if (tick > 40 && stopWhenClear) quiet = ctx.computeOnClient(c -> foes(c).isEmpty()) ? quiet + 1 : 0;
            each.accept(tick);
            if (sixty) {
                // Taking a screenshot runs one game tick, so here one tick is one frame: the world is slowed to a third
                // (walk speed) and the cosmetics clock steps 1/60 s per frame, which plays back at real speed at 60 fps.
                FootageClock.on = true;
                FootageClock.nanos = 1_000_000_000L + frame * 1_000_000_000L / 60;
                ctx.takeScreenshot(TestScreenshotOptions.of(String.format("f%05d", frame++)).disableCounterPrefix()
                        .withDestinationDir(dir).withSize(W, H).withTickDelta(1f));
                continue;
            }
            ctx.waitTick();
            float[] deltas = sixty ? new float[]{0f, 0.3333f, 0.6667f} : tick % 2 == 0 ? new float[]{0f, 0.6667f} : new float[]{0.3333f};
            for (float d : deltas) {
                ctx.takeScreenshot(TestScreenshotOptions.of(String.format("f%05d", frame++)).disableCounterPrefix()
                        .withDestinationDir(dir).withSize(W, H).withTickDelta(d));
            }
        }
        FootageClock.on = false;
        ctx.runOnClient(Footage::release);
        System.out.println("[footage] " + name + ": " + frame + " frames in " + (System.currentTimeMillis() - t0) / 1000 + " s");
    }

    // ------------------------------------------------------------------ scenes

    private void run() throws Exception {
        cmd("gamerule doDaylightCycle false");
        cmd("gamerule advance_time false");
        cmd("gamerule doWeatherCycle false");
        cmd("gamerule advance_weather false");
        cmd("gamerule doMobSpawning false");
        cmd("gamerule spawn_mobs false");
        cmd("gamerule doImmediateRespawn true");
        cmd("gamerule sendCommandFeedback false");
        cmd("gamerule send_command_feedback false");
        cmd("gamerule commandBlockOutput false");
        cmd("gamerule command_block_output false");
        cmd("gamerule logAdminCommands false");
        cmd("gamerule log_admin_commands false");
        cmd("weather clear");
        cmd("difficulty peaceful");
        ctx.runOnClient(c -> {
            var perf = EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
            if (perf != null) perf.setEnabled(false);
            // The plain game HUD: hotbar, hearts and armor (the FPS counter would show this headless renderer's speed).
            for (var m : EvadeClient.modules.all())
                if (m.getCategory() == net.evadeclient.module.Category.HUD && m.isEnabled()) m.setEnabled(false);
            for (String n : new String[]{"ToggleSprint", "Toggle Sprint", "Keystrokes", "CPS", "FPS", "Coordinates", "ArrayList", "Module List"}) {
                var m = EvadeClient.modules.get(n);
                if (m != null && m.isEnabled()) m.setEnabled(false);
            }
            c.options.fov().set(90);
            c.options.renderDistance().set(8);
            c.options.bobView().set(true);
        });
        // Film at the window's real size, so the HUD and crosshair are laid out for 1280x720.
        ctx.getInput().resizeWindow(W, H);
        ctx.waitTicks(20);
        System.out.println("[footage] window " + ctx.computeOnClient(c -> c.getWindow().getWidth() + "x" + c.getWindow().getHeight()));
        String only = System.getProperty("evade.footage.only", "");

        if (only.contains("ad_")) { new FootageAds(this, ctx, sp, root).run(only); return; } // ad videos (FootageAds)

        if (only.isEmpty() || only.contains("clutch")) clutch();
        if (only.isEmpty() || only.contains("crystal")) crystal();
        if (only.isEmpty() || only.contains("bridge")) bridge();
        if (only.isEmpty() || only.contains("pearl")) pearl();
        if (only.isEmpty() || only.contains("totem")) totem();
        if (only.isEmpty() || only.contains("sunset")) sunset();
        if (only.contains("cape999")) cape999(); // only on request: a showcase of the 999 cape, not Clips footage
    }

    /** 1v3: three players rush you; you take them one at a time. */
    private void clutch() throws Exception {
        BlockPos p = spot(0, 0);
        player(p, 0, "1500");
        foe(p.getX() - 3.5, p.getY(), p.getZ() + 8, "Kai", "kai", "iron", false);
        foe(p.getX() + 0.5, p.getY(), p.getZ() + 10, "Zuri", "zuri", "iron", false);
        foe(p.getX() + 4.5, p.getY(), p.getZ() + 9, "Efe", "efe", "iron", false);
        shoot("clutch", 300, t -> { chase(0.2); ctx.runOnClient(c -> fight(c, t)); });
    }

    /** Crystal PvP: a crystal on the obsidian between you, popped the moment it lands; their totems go, then they do. */
    private void crystal() throws Exception {
        BlockPos p = spot(400, 0);
        player(p, 0, "3000");
        int x = p.getX(), y = p.getY(), z = p.getZ();
        cmd(String.format("fill %d %d %d %d %d %d obsidian", x - 3, y - 1, z - 2, x + 3, y - 1, z + 6));
        cmd(String.format("fill %d %d %d %d %d %d air", x - 3, y, z - 2, x + 3, y + 3, z + 6));
        foe(x + 0.5, y, z + 4.2, "Steve", "steve", "netherite", true);
        BlockPos pad = new BlockPos(x, y - 1, z + 2);
        double homeZ = z + 0.5;
        shoot("crystal", 230, t -> {
            chase(0.14);
            if (t % 46 == 45 && t < 180) cmd("item replace entity @e[tag=foe] weapon.offhand with totem_of_undying");
            int cycle = t % 46;
            ctx.runOnClient(c -> {
                var foes = foes(c);
                // walk back to your spot after the blast pushes you
                c.options.keyUp.setDown(c.player.getZ() < homeZ - 0.4 && cycle > 24);
                Vec3 look = cycle < 20 ? Vec3.atCenterOf(pad).add(0, 0.5, 0) : foes.isEmpty() ? Vec3.atCenterOf(pad).add(0, 1, 0) : foes.get(0).getEyePosition();
                aim(c, look, 18f);
                if (cycle == 12) c.player.getInventory().setSelectedSlot(2);
                else if (cycle == 18) {
                    c.gameMode.useItemOn(c.player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(pad).add(0, 0.5, 0), Direction.UP, pad, false));
                    c.player.swing(InteractionHand.MAIN_HAND);
                } else if (cycle == 19) c.player.getInventory().setSelectedSlot(0);
                else if (cycle >= 20 && cycle <= 30 && cycle % 2 == 0) {
                    var crystals = c.level.getEntitiesOfClass(EndCrystal.class, c.player.getBoundingBox().inflate(8), e -> true);
                    if (!crystals.isEmpty()) {
                        c.gameMode.attack(c.player, crystals.get(0));
                        c.player.swing(InteractionHand.MAIN_HAND);
                    }
                } else if (cycle > 32 && !foes.isEmpty() && foes.get(0).distanceToSqr(c.player) < 13 && c.player.getAttackStrengthScale(0) >= 1f) {
                    c.gameMode.attack(c.player, foes.get(0));
                    c.player.swing(InteractionHand.MAIN_HAND);
                }
            });
        });
    }

    /** A bridge fight high above the ground: they come at you across the bridge and get knocked off. */
    private void bridge() throws Exception {
        BlockPos g = spot(-400, 200);
        BlockPos p = g.above(34);
        cmd(String.format("fill %d %d %d %d %d %d white_wool", p.getX(), p.getY() - 1, p.getZ() - 4, p.getX(), p.getY() - 1, p.getZ() + 26));
        cmd(String.format("fill %d %d %d %d %d %d red_wool", p.getX() - 2, p.getY() - 1, p.getZ() + 27, p.getX() + 2, p.getY() - 1, p.getZ() + 31));
        cmd(String.format("fill %d %d %d %d %d %d blue_wool", p.getX() - 2, p.getY() - 1, p.getZ() - 9, p.getX() + 2, p.getY() - 1, p.getZ() - 5));
        player(p, 0, "2000");
        cmd("item replace entity @p hotbar.0 with netherite_sword[enchantments={sharpness:5,knockback:2}]");
        foe(p.getX() + 0.5, p.getY(), p.getZ() + 14.5, "Alex", "alex", "diamond", false);
        foesHit = false; // one knock and you'd be off the bridge yourself
        shoot("bridge", 170, t -> {
            chase(0.18);
            ctx.runOnClient(c -> {
                var foes = foes(c);
                if (foes.isEmpty() || foes.get(0).getY() < c.player.getY() - 3) {
                    release(c);
                    if (!foes.isEmpty()) aim(c, foes.get(0).getEyePosition(), 6f); // watch them fall
                    return;
                }
                LivingEntity f = foes.get(0);
                double dist = Math.sqrt(f.distanceToSqr(c.player));
                // stay on the bridge: walk straight, aim slightly to the side so hits knock them off it
                boolean walk = dist > 3.3;
                aim(c, f.getEyePosition().add(walk ? 0 : 1.6, -0.3, 0), 14f);
                c.options.keyUp.setDown(walk);
                c.options.keySprint.setDown(dist > 5);
                c.player.setPos(p.getX() + 0.5, c.player.getY(), c.player.getZ()); // stay on the 1-wide bridge
                c.player.setDeltaMovement(0, c.player.getDeltaMovement().y, c.player.getDeltaMovement().z);
                float cd = c.player.getAttackStrengthScale(0);
                if (!walk && cd >= 1f) {
                    c.gameMode.attack(c.player, f);
                    c.player.swing(InteractionHand.MAIN_HAND);
                }
            });
        });
    }

    /** Three on you: pearl away over open ground, then look back at them coming. */
    private void pearl() throws Exception {
        foesHit = true;
        BlockPos p = spot(0, -400);
        // throw towards the most open direction (no trees or hills for 30 blocks)
        float away = sp.getServer().computeOnServer(server -> {
            var w = server.overworld();
            float best = 0;
            int bestScore = Integer.MIN_VALUE;
            for (int deg = 0; deg < 360; deg += 15) {
                double r = Math.toRadians(deg);
                int score = 0;
                for (int d = 4; d <= 32; d += 2) {
                    int x = p.getX() + (int) Math.round(-Math.sin(r) * d), z = p.getZ() + (int) Math.round(Math.cos(r) * d);
                    int top = w.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
                    score -= Math.max(0, top - p.getY()) * 3 + Math.abs(top - p.getY());
                }
                if (score > bestScore) { bestScore = score; best = deg; }
            }
            return best;
        });
        float toward = away + 180;
        player(p, toward, "5000");
        double fr = Math.toRadians(toward);
        double fx = -Math.sin(fr), fz = Math.cos(fr), sx = Math.cos(fr), sz = Math.sin(fr);
        foe(p.getX() + 0.5 + fx * 6 - sx * 2.5, p.getY(), p.getZ() + 0.5 + fz * 6 - sz * 2.5, "Kai", "kai", "diamond", false);
        foe(p.getX() + 0.5 + fx * 7.5, p.getY(), p.getZ() + 0.5 + fz * 7.5, "Noor", "noor", "diamond", false);
        foe(p.getX() + 0.5 + fx * 6 + sx * 2.5, p.getY(), p.getZ() + 0.5 + fz * 6 + sz * 2.5, "Sunny", "sunny", "diamond", false);
        shoot("pearl", 170, t -> {
            chase(t < 60 ? 0.12 : 0.22);
            ctx.runOnClient(c -> {
                if (t < 30) { fight(c, t); return; }
                release(c);
                if (t < 48) { // spin round to the open side and aim up a little
                    c.player.setYRot(c.player.getYRot() + Mth.clamp(Mth.wrapDegrees(away - c.player.getYRot()) * 0.35f, -16f, 16f));
                    c.player.setXRot(Mth.lerp(0.3f, c.player.getXRot(), -14f));
                    if (t == 40) c.player.getInventory().setSelectedSlot(1);
                } else if (t == 48) {
                    c.gameMode.useItem(c.player, InteractionHand.MAIN_HAND);
                    c.player.swing(InteractionHand.MAIN_HAND);
                } else if (t < 90) {
                    var pearls = c.level.getEntitiesOfClass(net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl.class, c.player.getBoundingBox().inflate(64), e -> true);
                    if (!pearls.isEmpty()) aim(c, pearls.get(0).position(), 6f);
                    else c.player.setXRot(Mth.lerp(0.2f, c.player.getXRot(), 5f));
                    if (t == 70) c.player.getInventory().setSelectedSlot(0);
                } else {
                    var foes = foes(c);
                    if (!foes.isEmpty()) aim(c, foes.get(1 % foes.size()).getEyePosition(), 9f);
                }
            });
        });
    }

    /** Their totems keep popping; you keep swinging. */
    private void totem() throws Exception {
        BlockPos p = spot(-400, -400);
        player(p, 0, "4000");
        foe(p.getX() + 0.5, p.getY(), p.getZ() + 5.5, "Noor", "noor", "diamond", true);
        shoot("totem", 240, t -> {
            chase(0.1);
            if (t > 0 && t % 40 == 0 && t < 150) cmd("item replace entity @e[tag=foe] weapon.offhand with totem_of_undying");
            ctx.runOnClient(c -> fight(c, t));
        });
    }

    /** A duel at sunset. */
    private void sunset() throws Exception {
        BlockPos p = spot(400, 400);
        player(p, -90, "12150");
        foe(p.getX() + 9.5, p.getY(), p.getZ() + 0.5, "Ari", "ari", "diamond", false);
        foe(p.getX() + 12.5, p.getY(), p.getZ() + 4.5, "Makena", "makena", "iron", false);
        shoot("sunset", 260, t -> { chase(0.17); ctx.runOnClient(c -> fight(c, t)); });
    }

    /**
     * A 5-second showcase of the 999 cape (vinyl_party_road_cape): third person from behind, walking into a sunset in
     * the plains at 60 fps. The cape is a site-hosted item, so its files are put in the cosmetics cache from site/
     * (they match the catalog's hashes, so nothing is downloaded).
     */
    private static final float YAW = Float.parseFloat(System.getProperty("evade.footage.yaw", "72"));

    private static final float PITCH = Float.parseFloat(System.getProperty("evade.footage.pitch", "5"));

    private void cape999() throws Exception {
        String id = "vinyl_party_road_cape";
        Path site = Path.of(System.getProperty("user.dir")).toAbsolutePath();
        while (site != null && !Files.isDirectory(site.resolve("site/cosmetics/" + id))) site = site.getParent();
        if (site == null) throw new AssertionError("site/cosmetics/" + id + " not found from " + System.getProperty("user.dir"));
        Path src = site.resolve("site/cosmetics/" + id);
        Path cache = net.evadeclient.cosmetics.CosmeticAssets.cacheDir().resolve(id);
        Files.createDirectories(cache);
        try (var fs = Files.list(src)) { for (Path f : fs.toList()) Files.copy(f, cache.resolve(f.getFileName()), java.nio.file.StandardCopyOption.REPLACE_EXISTING); }
        var root = com.google.gson.JsonParser.parseString(Files.readString(site.resolve("site/cosmetics/catalog.json"))).getAsJsonObject();
        var items = new com.google.gson.JsonArray();
        for (var e : root.getAsJsonArray("items")) {
            var o = e.getAsJsonObject();
            if (!o.get("id").getAsString().equals(id)) continue;
            o.getAsJsonObject("assets").addProperty("base", "https://evadeclient.com/cosmetics/" + id + "/");
            items.add(o);
        }
        root.add("items", items);

        // load the area first: on unloaded chunks the plains search finds nothing and the height reads as the void
        cmd("effect give @p slow_falling 30 0 true");
        cmd("tp @p 1136 160 1136");
        ctx.waitTicks(200);
        BlockPos p = spot(1136, 1136);
        if (p.getY() < 40) throw new AssertionError("cape999: no ground found at " + p);
        player(p, YAW, "12250");
        cmd("clear @p");
        cmd("effect clear @p");
        for (String a : new String[]{"head", "chest", "legs", "feet"}) cmd("item replace entity @p armor." + a + " with air");
        cmd("item replace entity @p weapon.offhand with air");
        cmd("item replace entity @p hotbar.0 with netherite_sword");
        cmd("item replace entity @p hotbar.1 with ender_pearl 16");
        cmd("item replace entity @p hotbar.2 with golden_apple 12");
        cmd("item replace entity @p hotbar.3 with cooked_beef 48");
        cmd("attribute @p minecraft:movement_speed base set 0.028");   // one game tick per 60 fps frame: an easy walk on playback (short of the ledge ~21 blocks on)
        // tall grass right behind the player fills the third-person camera: clear it (and short grass) along the walk
        for (String b : new String[]{"tall_grass", "short_grass", "large_fern", "fern", "bush", "tall_dry_grass", "short_dry_grass", "firefly_bush", "sweet_berry_bush", "dead_bush"})
            for (int x = p.getX() - 96; x <= p.getX() + 8; x += 8) // the walk goes ~75 blocks west-south-west and ~25 down
                cmd(String.format("fill %d %d %d %d %d %d air replace %s", x, p.getY() - 32, p.getZ() - 16, x + 7, p.getY() + 6, p.getZ() + 56, b));
        ctx.runOnClient(c -> {
            net.evadeclient.cosmetics.Wardrobe.setTestMode(true);
            net.evadeclient.cosmetics.Wardrobe.resetForTest();
            net.evadeclient.cosmetics.CosmeticsApi.transport = (method, path, body, token) -> {
                var r = new com.google.gson.JsonObject();
                if (path.equals("me")) r = com.google.gson.JsonParser.parseString("{\"owned\":[],\"equipped\":{}}").getAsJsonObject();
                else if (path.startsWith("players")) r.add("players", new com.google.gson.JsonObject());
                else r.addProperty("ok", true);
                return java.util.concurrent.CompletableFuture.completedFuture(r);
            };
            net.evadeclient.cosmetics.CosmeticsCatalog.ignoreRemoteForTest = false;
            net.evadeclient.cosmetics.CosmeticsCatalog.loadBundled();
            net.evadeclient.cosmetics.CosmeticsCatalog.mergeRemote(root);
            var m = net.evadeclient.module.misc.Cosmetics.get();
            m.setEnabled(true);
            m.showMine.set(true);
            m.hideInCombat.set(false);
            boolean ok = net.evadeclient.cosmetics.Wardrobe.equip(net.evadeclient.cosmetics.Slot.CAPE, id, -1);
            System.out.println("[footage] cape999: equip " + ok);
            net.evadeclient.cosmetics.CosmeticAssets.request(net.evadeclient.cosmetics.CosmeticsCatalog.get(id));
            c.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
            var clip = EvadeClient.modules.get(net.evadeclient.module.visuals.CameraClip.class);
            if (clip != null && clip.isEnabled()) clip.setEnabled(false);   // the plain vanilla camera, 4 blocks back
            c.options.fov().set(Integer.getInteger("evade.footage.fov", 42));
            c.options.bobView().set(false);
            c.options.fovEffectScale().set(0.0);   // the slowed walk would otherwise narrow the FOV (zoom in)
            c.player.setYRot(YAW);
            c.player.setXRot(PITCH); // the camera sits higher behind, clear of the slope; the ground it looks at is out of reach (no block outline)
            if (!Boolean.getBoolean("evade.footage.hud")) net.evadeclient.util.GameUi.setHudHidden(true);
            c.options.autoJump().set(true);
        });
        for (int i = 0; i < 100; i++) {
            ctx.waitTick();
            var st = ctx.computeOnClient(c -> net.evadeclient.cosmetics.CosmeticAssets.state(net.evadeclient.cosmetics.CosmeticsCatalog.get(id)));
            if (st == net.evadeclient.cosmetics.CosmeticAssets.State.READY) break;
        }
        System.out.println("[footage] cape999: " + ctx.computeOnClient(c -> net.evadeclient.cosmetics.CosmeticAssets.state(net.evadeclient.cosmetics.CosmeticsCatalog.get(id))
                + " " + net.evadeclient.cosmetics.CosmeticAssets.error(net.evadeclient.cosmetics.CosmeticsCatalog.get(id))));
        // a few steps first, so the walk (and the cape's swing) is already going when the shot starts
        boolean still = !Boolean.getBoolean("evade.footage.walk");   // John: the player stands still (walking made it worse)
        if (!still) ctx.runOnClient(c -> c.options.keyUp.setDown(true));
        ctx.waitTicks(still ? 40 : 6);   // short: ~300 frames later the path drops off a ledge, which pulls the camera in
        sixty = true;
        stopWhenClear = false;
        int ticks = Integer.getInteger("evade.footage.ticks", 306);
        shoot("cape999", ticks, t -> ctx.runOnClient(c -> {
            if (still) {
                c.options.keyUp.setDown(false);
                c.player.setYRot(YAW);
                c.player.setXRot(PITCH);
                // standing still the body lags the head: square it up so the cape faces the camera
                c.player.setYBodyRot(YAW);
                c.player.yBodyRotO = YAW;
                c.player.setYHeadRot(YAW);
                c.player.yHeadRotO = YAW;
                return;
            }
            c.options.keyUp.setDown(true);
            float k = t / (float) ticks;
            // a slow, eased turn left then back, so the sunset sky slides behind the cape
            c.player.setYRot(YAW - 16f * k);
            c.player.setXRot(PITCH - 2f * k);
            if (t % 60 == 0) System.out.println("[footage] cape999 t=" + t + " pos=" + c.player.position() + " clientTicks=" + c.level.getGameTime());
        }));
        sixty = false;
        System.out.println("[footage] cape999: from " + p + " to " + ctx.computeOnClient(c -> c.player.blockPosition()));
    }
}

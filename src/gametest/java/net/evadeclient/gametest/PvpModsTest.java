package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.EvadeMenu;
import net.evadeclient.module.Module;
import net.evadeclient.module.client.CooldownHud;
import net.evadeclient.module.hud.ComboHud;
import net.evadeclient.module.hud.JumpTimingHud;
import net.evadeclient.module.hud.ReachHud;
import net.evadeclient.module.mods.Crosshair;
import net.evadeclient.module.mods.HitDirection;
import net.evadeclient.module.mods.HitSound;
import net.evadeclient.module.visuals.DamageNumbers;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.Setting;
import net.evadeclient.util.Combat;
import net.evadeclient.util.HitConfirm;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;

import java.util.Optional;

/** The PvP mods' Dec 30 round, against real hits on the built-in server. -Devade.suites=PvpModsTest runs only this. */
final class PvpModsTest {
    private PvpModsTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static Setting<?> setting(Module m, String name) {
        return m.getSettings().stream().filter(s -> s.getName().equals(name)).findFirst().orElseThrow();
    }

    private static <T extends Module> T mod(Class<T> c) { return EvadeClient.modules.get(c); }

    private static Entity golem(Minecraft c) {
        for (Entity e : c.level.entitiesForRendering()) if (e instanceof IronGolem) return e;
        return null;
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> {
            c.setScreen(null);
            c.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        });
        sp.getServer().runCommand("kill @e[type=!player]");
        sp.getServer().runCommand("gamemode survival @a");
        sp.getServer().runCommand("fill 4 -60 4 14 -55 16 minecraft:air");
        sp.getServer().runCommand("fill 4 -61 4 14 -61 16 minecraft:grass_block");
        sp.getServer().runCommand("tp @a 8.5 -60 8.5 0 8");
        ctx.waitFor(c -> c.player.distanceToSqr(8.5, -60, 8.5) < 1, 100);
        sp.getServer().runCommand("summon iron_golem 8.5 -60 10.8 {NoAI:1b,Silent:1b,Rotation:[180f,0f]}");
        ctx.waitFor(c -> golem(c) != null, 60);
        hits(ctx, sp);
        oldServers(ctx);
        taken(ctx, sp);
        serverCooldowns(ctx);
        rules(ctx, sp);
        jumps(ctx, sp);
        shots(ctx, sp);
        sp.getServer().runCommand("kill @e[type=!player]");
        sp.getServer().runCommand("clear @a");
        sp.getServer().runCommand("gamemode creative @a");
        ctx.runOnClient(c -> HitConfirm.clear());
    }

    private static float golemHealth(TestSingleplayerContext sp) {
        return sp.getServer().computeOnServer(s -> {
            for (var e : s.overworld().getAllEntities()) if (e instanceof IronGolem g) return ((LivingEntity) g).getHealth();
            return -1f;
        });
    }

    /** One fully charged swing at the golem; returns {what the server took off, what Damage Numbers says}. */
    private static float[] swing(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.waitTicks(30);
        float before = golemHealth(sp);
        ctx.runOnClient(c -> { HitConfirm.clear(); c.gameMode.attack(c.player, golem(c)); });
        ctx.waitTicks(5);
        float shown = ctx.computeOnClient(c -> { var r = HitConfirm.recent(3000); return r.isEmpty() ? -1f : r.getLast().damage(); });
        return new float[]{before - golemHealth(sp), shown};
    }

    private static void hits(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> {
            mod(HitSound.class).setEnabled(true);
            mod(HitSound.class).takePlayedForTest();
            mod(ReachHud.class).setEnabled(true);
            mod(ReachHud.class).resetForTest();
            ((ModeSetting) setting(mod(ReachHud.class), "Count")).set("Registered Hits");
            mod(DamageNumbers.class).setEnabled(false); // everything else must work without it
        });
        sp.getServer().runCommand("item replace entity @a weapon.mainhand with diamond_sword[enchantments={sharpness:5}]");
        float[] sword = swing(ctx, sp);
        check(sword[0] > 5 && Math.abs(sword[0] - sword[1]) < 0.05f, "Damage Numbers: a Sharpness V sword's number is what the server took off (" + sword[0] + ", shown " + sword[1] + ")");
        float pitch = ctx.computeOnClient(c -> mod(HitSound.class).takePlayedForTest());
        check(pitch == 1f, "Hit Sound: plays when the server confirms the hit (pitch " + pitch + ")");
        String reach = ctx.computeOnClient(c -> mod(ReachHud.class).textForTest().get(0));
        double real = ctx.computeOnClient(c -> ReachHud.distanceTo(golem(c)));
        check(reach.equals(String.format(java.util.Locale.ROOT, "%.2f blocks", real)), "Reach Display: Registered Hits shows the distance of the confirmed hit (" + reach + ", really " + real + ")");

        sp.getServer().runCommand("item replace entity @a weapon.mainhand with diamond_axe");
        sp.getServer().runCommand("effect give @a strength 30 1");
        float[] axe = swing(ctx, sp);
        check(axe[0] > 14 && Math.abs(axe[0] - axe[1]) < 0.05f, "Damage Numbers: an axe with Strength II matches the server too (" + axe[0] + ", shown " + axe[1] + ")");
        sp.getServer().runCommand("effect clear @a");
        sp.getServer().runCommand("item replace entity @a weapon.mainhand with mace[enchantments={density:3}]");
        ctx.waitTicks(45); // a mace takes 33 ticks to recharge
        float[] mace = ctx.computeOnClient(c -> {
            double fall = c.player.fallDistance;
            c.player.fallDistance = 5; // on the ground, so no critical hit on top: 6 + 12 + 2 x 2, Density III adds 1.5 a block
            float d = DamageNumbers.swingDamage(c.player, golem(c));
            c.player.fallDistance = fall;
            return new float[]{d};
        });
        check(Math.abs(mace[0] - 29.5f) < 0.05f, "Damage Numbers: a mace counts its fall and Density (" + mace[0] + ", should be 29.5)");

        // A swing the server turns down (the golem is still flashing from the last hit) stays silent.
        sp.getServer().runCommand("item replace entity @a weapon.mainhand with diamond_sword");
        ctx.waitTicks(30);
        ctx.runOnClient(c -> c.gameMode.attack(c.player, golem(c)));
        ctx.waitTicks(3);
        ctx.runOnClient(c -> { mod(HitSound.class).takePlayedForTest(); c.gameMode.attack(c.player, golem(c)); });
        ctx.waitTicks(3);
        float silent = ctx.computeOnClient(c -> mod(HitSound.class).takePlayedForTest());
        check(silent == 0f, "Hit Sound: a hit the server turned down is silent (" + silent + ")");

        // Arrows and spears count as combat; arrows only make the sound when asked.
        String shot = ctx.computeOnClient(c -> {
            Combat.reset();
            HitConfirm.clear();
            var type = c.level.damageSources().playerAttack(c.player).typeHolder();
            HitConfirm.of(new ClientboundDamageEventPacket(golem(c).getId(), type, c.player.getId(), 424242, Optional.empty()));
            float quiet = mod(HitSound.class).takePlayedForTest();
            return Combat.active() + "/" + quiet;
        });
        check(shot.equals("true/0.0"), "Only In Combat: your arrow landing counts as a fight, and Hit Sound leaves arrows alone (" + shot + ")");
    }

    /** A server before 1.19.4, through a version bridge: hits come as nameless generic damage. */
    private static void oldServers(ClientGameTestContext ctx) {
        ctx.waitTicks(2);
        String r = ctx.computeOnClient(c -> {
            var combo = mod(ComboHud.class);
            combo.setEnabled(false);
            combo.setEnabled(true);
            HitConfirm.clear();
            var generic = c.level.damageSources().generic().typeHolder();
            int id = golem(c).getId();
            StringBuilder out = new StringBuilder();
            combo.onServerPacket(new ClientboundDamageEventPacket(id, generic, -1, -1, Optional.empty()));
            out.append(combo.combo()).append('/'); // someone else's hit: you didn't swing
            DamageNumbers.swing(golem(c));
            combo.onServerPacket(new ClientboundDamageEventPacket(id, generic, -1, -1, Optional.empty()));
            out.append(combo.combo()).append('/');
            HitConfirm.clear();
            var named = c.level.damageSources().playerAttack(c.player).typeHolder();
            HitConfirm.of(new ClientboundDamageEventPacket(id, named, 999_999, 999_999, Optional.empty())); // this server names causes
            DamageNumbers.swing(golem(c));
            out.append(HitConfirm.of(new ClientboundDamageEventPacket(id, generic, -1, -1, Optional.empty())) == null);
            return out.toString();
        });
        check(r.equals("0/1/true"), "Combo Counter: counts your hits on servers older than 1.19.4, and never guesses on newer ones (" + r + ")");
    }

    /** Real damage from a zombie on your left: the arc points left, and stays on that side of the world as you turn. */
    private static void taken(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> mod(HitDirection.class).setEnabled(true));
        sp.getServer().runCommand("summon zombie 11.5 -60 8.7 {NoAI:1b,Silent:1b,Tags:[\"hitter\"]}");
        ctx.waitTicks(5);
        sp.getServer().runCommand("damage @p 1 minecraft:mob_attack by @e[tag=hitter,limit=1]");
        ctx.waitTicks(3);
        float left = ctx.computeOnClient(c -> mod(HitDirection.class).newestForTest());
        ctx.takeScreenshot("pvp-hit-direction-left");
        float behind = ctx.computeOnClient(c -> {
            float yaw = c.player.getYRot();
            c.player.setYRot(90); // looking west: the zombie in the east is behind you
            float v = mod(HitDirection.class).newestForTest();
            c.player.setYRot(yaw);
            return v;
        });
        check(Math.abs(left - 270) < 12, "Hit Direction: a hit from your left points left (" + left + " degrees)");
        check(Math.abs(behind - 180) < 12, "Hit Direction: turning round moves the arc with the world (" + behind + " degrees)");
        // Its time is real time, and a game catching up after a lag runs 25 ticks in less than the second it lasts.
        float gone = left;
        for (int i = 0; i < 20 && !Float.isNaN(gone); i++) {
            ctx.waitTicks(10);
            gone = ctx.computeOnClient(c -> mod(HitDirection.class).newestForTest());
        }
        check(Float.isNaN(gone), "Hit Direction: the arc goes away after its time");
        sp.getServer().runCommand("tp @a 8.5 -60 8.5 0 8");
        ctx.waitTicks(10);
    }

    /** A cooldown of the server's own says READY when it ends, but not when the server takes it away. */
    private static void serverCooldowns(ClientGameTestContext ctx) {
        ctx.runOnClient(c -> {
            mod(CooldownHud.class).setEnabled(true);
            net.evadeclient.api.ServerApi.handle("{\"type\":\"cooldown.set\",\"id\":\"dash\",\"name\":\"Dash\",\"icon\":\"minecraft:feather\",\"seconds\":1.2}");
            net.evadeclient.api.ServerApi.handle("{\"type\":\"cooldown.set\",\"id\":\"leap\",\"name\":\"Leap\",\"icon\":\"minecraft:slime_ball\",\"seconds\":60}");
        });
        ctx.waitTicks(5);
        String running = ctx.computeOnClient(c -> mod(CooldownHud.class).rowsForTest().toString());
        ctx.runOnClient(c -> net.evadeclient.api.ServerApi.handle("{\"type\":\"cooldown.clear\",\"id\":\"leap\"}"));
        String after = "";
        for (int i = 0; i < 60 && !after.contains("Dash: READY"); i++) { ctx.waitTicks(1); after = ctx.computeOnClient(c -> mod(CooldownHud.class).rowsForTest().toString()); }
        ctx.takeScreenshot("pvp-cooldown-ready");
        check(running.contains("Dash: ") && running.contains("Leap: ") && after.contains("Dash: READY") && !after.contains("Leap"),
                "Cooldowns: a server's own cooldown says READY when it ends, one it takes away doesn't (" + running + ", then " + after + ")");
    }

    /** Servers with 1.8 combat: no attack charge row, and 1.8's damage; Combat Rules can say it by hand. */
    private static void rules(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        sp.getServer().runCommand("item replace entity @a weapon.mainhand with diamond_sword[enchantments={sharpness:5}]");
        ctx.waitTicks(30);
        String now = chargeAndDamage(ctx);
        sp.getServer().runCommand("attribute @p attack_speed base set 40");
        ctx.waitTicks(30);
        String old = chargeAndDamage(ctx);
        ctx.runOnClient(c -> ((ModeSetting) setting(mod(DamageNumbers.class), "Combat Rules")).set("1.9 And Newer"));
        String forced = chargeAndDamage(ctx);
        ctx.runOnClient(c -> ((ModeSetting) setting(mod(DamageNumbers.class), "Combat Rules")).set("Auto"));
        sp.getServer().runCommand("attribute @p attack_speed base set 4");
        ctx.waitTicks(30);
        check(now.equals("true 10.0") && old.equals("false 14.25") && forced.equals("false 10.0"),
                "1.8 combat: no attack charge row, and the damage follows Combat Rules (" + now + ", " + old + ", " + forced + ")");
    }

    /** Swings at the golem: whether Cooldowns shows a charge, and the damage Damage Numbers expects. */
    private static String chargeAndDamage(ClientGameTestContext ctx) {
        ctx.waitTicks(25);
        boolean charge = ctx.computeOnClient(c -> {
            HitConfirm.clear();
            c.gameMode.attack(c.player, golem(c));
            return mod(CooldownHud.class).rowsForTest().toString().contains("Charge");
        });
        ctx.waitTicks(5);
        return charge + " " + ctx.computeOnClient(c -> { var r = HitConfirm.recent(3000); return r.isEmpty() ? -1f : r.getLast().damage(); });
    }

    private static void hurt(Minecraft c, JumpTimingHud hud) {
        var type = c.level.damageSources().playerAttack(c.player).typeHolder();
        hud.onServerPacket(new ClientboundDamageEventPacket(c.player.getId(), type, 999_999, 999_999, Optional.empty()));
    }

    private static String timing(ClientGameTestContext ctx) {
        return ctx.computeOnClient(c -> String.join("|", mod(JumpTimingHud.class).textForTest()));
    }

    private static void jumps(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> {
            mod(JumpTimingHud.class).setEnabled(true);
            ((BooleanSetting) setting(mod(JumpTimingHud.class), "Show Score")).set(true);
        });
        ctx.waitTicks(15);
        // The real jump key and a hit in the same tick.
        ctx.runOnClient(c -> { hurt(c, mod(JumpTimingHud.class)); c.options.keyJump.setDown(true); });
        ctx.waitTicks(2);
        ctx.runOnClient(c -> c.options.keyJump.setDown(false));
        String good = timing(ctx);
        check(good.equals("Perfect jump|1 of 1 perfect"), "Jump Timing: a jump in the tick of the hit is perfect (" + good + ")");
        ctx.waitTicks(20);
        ctx.runOnClient(c -> c.options.keyJump.setDown(true));
        ctx.waitTicks(3);
        ctx.runOnClient(c -> { c.options.keyJump.setDown(false); hurt(c, mod(JumpTimingHud.class)); });
        ctx.waitTicks(2);
        String early = timing(ctx);
        check(early.startsWith("3 ticks early|1 of 2"), "Jump Timing: a jump before the hit is early (" + early + ")");
        ctx.waitTicks(20);
        ctx.runOnClient(c -> hurt(c, mod(JumpTimingHud.class)));
        ctx.waitTicks(4);
        ctx.runOnClient(c -> { c.options.keyJump.setDown(true); ((ModeSetting) setting(mod(JumpTimingHud.class), "Unit")).set("Milliseconds"); });
        ctx.waitTicks(2);
        ctx.runOnClient(c -> c.options.keyJump.setDown(false));
        String late = timing(ctx);
        check(late.startsWith("200 ms late|1 of 3"), "Jump Timing: a jump after the hit is late, in milliseconds when asked (" + late + ")");
        ctx.waitTicks(20);
        ctx.runOnClient(c -> hurt(c, mod(JumpTimingHud.class)));
        ctx.waitTicks(14);
        String none = timing(ctx);
        check(none.startsWith("No jump|1 of 4"), "Jump Timing: a hit you didn't jump for says so (" + none + ")");
        ctx.runOnClient(c -> {
            var type = c.level.damageSources().fall().typeHolder();
            mod(JumpTimingHud.class).onServerPacket(new ClientboundDamageEventPacket(c.player.getId(), type, -1, -1, Optional.empty()));
        });
        ctx.waitTicks(14);
        String fall = timing(ctx);
        check(fall.equals(none), "Jump Timing: fall damage isn't judged (" + fall + ")");
        ctx.runOnClient(c -> setting(mod(JumpTimingHud.class), "Unit").reset());
    }

    private static void shots(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        ctx.runOnClient(c -> {
            mod(Crosshair.class).setEnabled(true);
            mod(Crosshair.class).hitMarker.set(true);
            ((net.evadeclient.setting.NumberSetting) setting(mod(Crosshair.class), "Hit Marker Time")).set(1.0);
            mod(DamageNumbers.class).setEnabled(true);
            hurt(c, mod(JumpTimingHud.class));
            JumpTimingHud.onJump();
            HitConfirm.clear();
            HitConfirm.add(new HitConfirm.Hit(1, golem(c).position().add(0.4, 1.9, 0), System.currentTimeMillis() + 100, false, 15f, true));
        });
        ctx.waitTicks(2);
        double open = ReplayTest.edgeLight(ctx.takeScreenshot("pvp-crit-marker-and-hud"));
        for (var type : java.util.List.of(HitSound.class, HitDirection.class, JumpTimingHud.class, DamageNumbers.class)) {
            ctx.setScreen(() -> EvadeMenu.open(EvadeClient.modules.get(type)));
            ctx.waitTicks(12);
            double behind = ReplayTest.edgeLight(ctx.takeScreenshot("pvp-menu-" + type.getSimpleName()));
            if (type == HitSound.class) check(behind > open * 0.28 && behind < open * 0.5,
                    String.format(java.util.Locale.ROOT, "the world behind the Evade menu is dimmed as much as on every version (%.0f of %.0f)", behind, open));
        }
        ctx.setScreen(() -> new net.minecraft.client.gui.screens.PauseScreen(true));
        ctx.waitTicks(12);
        double paused = ReplayTest.edgeLight(ctx.takeScreenshot("pvp-pause-menu"));
        check(paused > open * 0.45 && paused < open * 0.9,
                String.format(java.util.Locale.ROOT, "the world behind the pause menu is dimmed as much as on every version (%.0f of %.0f)", paused, open));
        ctx.setScreen(() -> null);
        ctx.runOnClient(c -> {
            for (var type : java.util.List.of(HitSound.class, HitDirection.class, JumpTimingHud.class, DamageNumbers.class, Crosshair.class, ComboHud.class, ReachHud.class)) {
                Module m = EvadeClient.modules.get(type);
                m.setEnabled(EvadeClient.config.defaultEnabled(m));
            }
            mod(Crosshair.class).hitMarker.reset();
            setting(mod(Crosshair.class), "Hit Marker Time").reset();
            setting(mod(ReachHud.class), "Count").reset();
            setting(mod(JumpTimingHud.class), "Show Score").reset();
        });
    }
}

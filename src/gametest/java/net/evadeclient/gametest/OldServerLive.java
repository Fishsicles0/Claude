package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Module;
import net.evadeclient.module.hud.*;
import net.evadeclient.module.client.ArmorHud;
import net.evadeclient.module.client.CooldownHud;
import net.evadeclient.module.mods.*;
import net.evadeclient.module.visuals.DamageNumbers;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.util.HitConfirm;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.monster.zombie.Zombie;

/**
 * The PvP mods on a real old server that lets new clients in through ViaVersion:
 * {@code -Devade.oldserver=127.0.0.1:25618 -Devade.oldserverversion=1.8} (or 1.12). Player0 must be an operator there,
 * the world flat, natural spawning off. Not part of the normal suite (it needs that server).
 */
final class OldServerLive {
    private OldServerLive() {}

    private static ClientGameTestContext ctx;
    private static boolean v8;

    private static void check(boolean ok, String what) {
        what = "Old server " + (v8 ? "1.8" : "1.12") + ": " + what;
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    private static void cmd(String c) { ctx.runOnClient(mc -> mc.player.connection.sendCommand(c)); ctx.waitTicks(3); }
    private static <T extends Module> T mod(Class<T> c) { return EvadeClient.modules.get(c); }
    private static <T extends Entity> T find(Minecraft c, Class<T> type) {
        for (Entity e : c.level.entitiesForRendering()) if (type.isInstance(e) && e.isAlive()) return type.cast(e);
        return null;
    }
    private static void set(Module m, String name, String value) {
        ((ModeSetting) m.getSettings().stream().filter(x -> x.getName().equals(name)).findFirst().orElseThrow()).set(value);
    }
    private static void log(String s) { EvadeClient.LOG.info("[gametest] INFO {}", s); }
    private static void shot(String n) { ctx.runOnClient(c -> c.gui.getChat().clearMessages(false)); ctx.waitTicks(1); ctx.takeScreenshot("old" + (v8 ? "18" : "112") + "-" + n); }

    static void run(ClientGameTestContext context, String address) {
        ctx = context;
        v8 = System.getProperty("evade.oldserverversion", "1.8").startsWith("1.8");
        ctx.runOnClient(c -> ConnectScreen.startConnecting(new TitleScreen(), c, ServerAddress.parseString(address), new ServerData("Old", address, ServerData.Type.OTHER), false, null));
        ctx.waitFor(c -> c.level != null && c.player != null && c.screen == null, 1200);
        ctx.waitTicks(40);
        for (Class<? extends Module> m : java.util.List.of(ComboHud.class, ReachHud.class, CpsHud.class, JumpTimingHud.class, PotionHud.class, CooldownHud.class,
                ArmorHud.class, TotemCounterHud.class, ItemCounterHud.class, TargetHud.class, PingHud.class, HitSound.class, HitDirection.class, DamageNumbers.class, Crosshair.class))
            ctx.runOnClient(c -> mod(m).setEnabled(true));
        ctx.runOnClient(c -> {
            mod(Crosshair.class).hitMarker.set(true);
            ((ModeSetting) mod(ReachHud.class).getSettings().stream().filter(s -> s.getName().equals("Count")).findFirst().orElseThrow()).set("Registered Hits");
        });
        cmd("gamemode 1");
        cmd("tp Player0 8.5 4 8.5 0 8");
        cmd("kill @e[type=!Player]");
        cmd("gamerule doMobSpawning false");
        cmd("clear Player0");
        cmd("effect Player0 clear");
        cmd("give Player0 diamond_sword 1 0 {ench:[{id:16,lvl:5}]}");
        cmd("gamemode 0");
        ctx.runOnClient(c -> c.player.getInventory().setSelectedSlot(0));
        cmd("summon " + (v8 ? "VillagerGolem" : "villager_golem") + " 8.5 4 10.8 {NoAI:1b,Silent:1b,Rotation:[180f,0f]}");
        ctx.waitTicks(40);
        log("entities " + ctx.computeOnClient(c -> { StringBuilder b = new StringBuilder("me " + c.player.position()); for (Entity e : c.level.entitiesForRendering()) b.append(" | ").append(e.getType()).append(e.position()); return b.toString(); }) + " chat " + CHAT);
        shot("start");
        ctx.waitFor(c -> find(c, IronGolem.class) != null, 100);
        ctx.waitTicks(20);
        ctx.runOnClient(c -> {
            var s = c.player.getMainHandItem();
            log("sword " + s + " mods " + s.get(DataComponents.ATTRIBUTE_MODIFIERS) + " ench " + s.getEnchantments() + " attack speed "
                    + c.player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_SPEED));
        });
        float before = health();
        ctx.runOnClient(c -> { HitConfirm.clear(); mod(HitSound.class).takePlayedForTest(); c.gameMode.attack(c.player, find(c, IronGolem.class)); });
        ctx.waitTicks(6);
        shot("hit");
        float took = before - health();
        float shown = ctx.computeOnClient(c -> { var r = HitConfirm.recent(6000); return r.isEmpty() ? -1f : r.getLast().damage(); });
        int combo = ctx.computeOnClient(c -> mod(ComboHud.class).combo());
        float pitch = ctx.computeOnClient(c -> mod(HitSound.class).takePlayedForTest());
        log("took " + took + " shown " + shown + " combo " + combo + " pitch " + pitch);
        check(combo == 1, "Combo Counter counts a real hit (" + combo + ")");
        check(pitch > 0, "Hit Sound plays for a real hit (" + pitch + ")");
        check(Math.abs(took - shown) < 0.1f, "Damage Numbers match what the server took off (" + took + ", shown " + shown + ")");
        // Three quick hits, half a second apart, as people fight on 1.8.
        for (int i = 0; i < 3; i++) { ctx.waitTicks(11); ctx.runOnClient(c -> c.gameMode.attack(c.player, find(c, IronGolem.class))); }
        ctx.waitTicks(5);
        check(ctx.computeOnClient(c -> mod(ComboHud.class).combo()) == 4, "Combo Counter keeps up with a real combo (" + ctx.computeOnClient(c -> mod(ComboHud.class).combo()) + ")");
        if (v8) {
            String rows = ctx.computeOnClient(c -> { c.gameMode.attack(c.player, find(c, IronGolem.class)); return mod(CooldownHud.class).rowsForTest().toString(); });
            check(!rows.contains("Charge"), "Cooldowns has no attack charge where swings need none (" + rows + ")");
            log("off hand " + ctx.computeOnClient(c -> c.player.getOffhandItem() + " sword " + c.player.getMainHandItem().getComponents()));
            boolean anim = ctx.computeOnClient(c -> { var o = mod(net.evadeclient.module.visuals.OldAnimations.class); boolean b = o.isEnabled(); o.setEnabled(true); return b; });
            ctx.getInput().holdKey(o -> o.keyUse);
            ctx.waitTicks(10);
            log("blocking " + ctx.computeOnClient(c -> c.player.isUsingItem() + " " + c.player.getUseItem()));
            shot("block");
            ctx.getInput().releaseKey(o -> o.keyUse);
            ctx.runOnClient(c -> mod(net.evadeclient.module.visuals.OldAnimations.class).setEnabled(anim));
            ctx.waitTicks(5);
        }
        // A fall is not a hit from somebody; the zombie's below is.
        ctx.runOnClient(c -> {
            set(mod(ComboHud.class), "Reset When Hurt", "Entity Damage");
            ((net.evadeclient.setting.NumberSetting) mod(ComboHud.class).getSettings().stream().filter(x -> x.getName().equals("Reset After")).findFirst().orElseThrow()).set(10.0);
            c.gameMode.attack(c.player, find(c, IronGolem.class));
        });
        ctx.waitTicks(12);
        int fallCombo = ctx.computeOnClient(c -> mod(ComboHud.class).combo());
        cmd("tp Player0 8.5 10 8.5 0 8");
        ctx.waitFor(c -> c.player.hurtTime > 0, 100);
        ctx.waitTicks(4);
        check(fallCombo > 0 && ctx.computeOnClient(c -> mod(ComboHud.class).combo()) == fallCombo, "Combo Counter: Entity Damage keeps the combo after a fall (" + fallCombo + ")");
        // A fresh golem: the first one has taken all it can.
        cmd("kill @e[type=!Player]");
        cmd("summon " + (v8 ? "VillagerGolem" : "villager_golem") + " 8.5 4 10.8 {NoAI:1b,Silent:1b,Rotation:[180f,0f]}");
        ctx.waitFor(c -> find(c, IronGolem.class) != null, 100);
        ctx.waitTicks(20);
        // Potions, pearls, armour.
        cmd("effect Player0 1 60 1");
        cmd("effect Player0 5 60 1");
        cmd("give Player0 golden_apple 3 1");
        cmd("give Player0 ender_pearl 16");
        cmd("give Player0 potion 5 " + (v8 ? "16421" : "0"));
        cmd("replaceitem entity Player0 slot.armor.chest diamond_chestplate 1 100");
        cmd("replaceitem entity Player0 slot.armor.head diamond_helmet 1 20 {ench:[{id:0,lvl:4}]}");
        ctx.waitTicks(20);
        shot("hud");
        before = health();
        ctx.runOnClient(c -> { HitConfirm.clear(); c.gameMode.attack(c.player, find(c, IronGolem.class)); });
        ctx.waitTicks(6);
        float took2 = before - health();
        float shown2 = ctx.computeOnClient(c -> { var r = HitConfirm.recent(6000); return r.isEmpty() ? -1f : r.getLast().damage(); });
        log("strength II: took " + took2 + " shown " + shown2);
        check(Math.abs(took2 - shown2) < 0.1f, "Damage Numbers with Strength II match the server (" + took2 + ", shown " + shown2 + ")");
        cmd("effect Player0 clear");
        // A real mob on your left hits you.
        cmd("tp Player0 8.5 4 8.5 0 8");
        cmd("kill @e[type=!Player]"); // the golem would fight it
        cmd("summon " + (v8 ? "Zombie" : "zombie") + " 10.5 4 8.7 {Silent:1b,Tags:[\"z\"]}");
        ctx.waitFor(c -> find(c, Zombie.class) != null, 60);
        ctx.waitTicks(4);
        ctx.runOnClient(c -> c.gameMode.attack(c.player, find(c, Zombie.class)));
        ctx.waitTicks(4);
        int before2 = ctx.computeOnClient(c -> mod(ComboHud.class).combo());
        ctx.waitFor(c -> c.player.hurtTime > 0, 200);
        float real = ctx.computeOnClient(c -> {
            Zombie z = find(c, Zombie.class);
            return net.minecraft.util.Mth.positiveModulo((float) Math.toDegrees(Math.atan2(z.getZ() - 8.5, z.getX() - 8.5)) - c.player.getYRot() - 90, 360f);
        });
        float dir = Float.NaN;
        for (int i = 0; i < 6 && Float.isNaN(dir); i++) { dir = ctx.computeOnClient(c -> mod(HitDirection.class).newestForTest()); if (Float.isNaN(dir)) ctx.waitTicks(1); }
        shot("hurt");
        log("direction " + dir + " zombie " + ctx.computeOnClient(c -> { Zombie z = find(c, Zombie.class); return z == null ? "gone" : z.position() + " me " + c.player.position(); }));
        check(!Float.isNaN(dir) && Math.abs(net.minecraft.util.Mth.wrapDegrees(dir - real)) < 20, "Hit Direction points at the zombie (" + dir + ", really " + real + ")");
        check(before2 > 0 && ctx.computeOnClient(c -> mod(ComboHud.class).combo()) == 0, "Combo Counter: Entity Damage ends the combo when somebody hits you (" + before2 + ", then " + ctx.computeOnClient(c -> mod(ComboHud.class).combo()) + ")");
        ctx.waitTicks(12);
        check(ctx.computeOnClient(c -> mod(JumpTimingHud.class).textForTest().get(0)).equals("No jump"), "Jump Timing judges the hit (" + ctx.computeOnClient(c -> mod(JumpTimingHud.class).textForTest()) + ")");
        cmd("kill @e[type=!Player]");
        ctx.runOnClient(c -> c.disconnectFromWorld(net.minecraft.network.chat.Component.literal("done")));
        ctx.waitTicks(20);
    }

    /** The golem's health as the server has it: the server's log ({@code -Devade.oldserverlog=file}) shows its data. */
    private static float health() {
        java.nio.file.Path log = java.nio.file.Path.of(System.getProperty("evade.oldserverlog"));
        try {
            int from = java.nio.file.Files.readAllLines(log, java.nio.charset.StandardCharsets.ISO_8859_1).size();
            cmd("entitydata @e[type=" + (v8 ? "VillagerGolem" : "villager_golem") + ",c=1] {}");
            for (int i = 0; i < 40; i++) {
                ctx.waitTicks(2);
                var lines = java.nio.file.Files.readAllLines(log, java.nio.charset.StandardCharsets.ISO_8859_1);
                for (String l : lines.subList(from, lines.size())) {
                    var m = java.util.regex.Pattern.compile(v8 ? "HealF:([0-9.]+)" : "[,{]Health:([0-9.]+)").matcher(l);
                    if (m.find()) return Float.parseFloat(m.group(1));
                }
            }
        } catch (java.io.IOException e) { throw new IllegalStateException(e); }
        throw new AssertionError("FAILED: the server's log shows no golem health");
    }

    static final java.util.List<String> CHAT = new java.util.concurrent.CopyOnWriteArrayList<>();
    static {
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((m, overlay) -> CHAT.add(0, m.getString()));
    }
}

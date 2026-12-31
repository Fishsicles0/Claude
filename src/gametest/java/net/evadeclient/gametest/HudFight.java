package net.evadeclient.gametest;

import com.mojang.authlib.GameProfile;
import net.evadeclient.api.ServerApi;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * A five against six fight on real ground by day, for pictures of the Team HUD and the energy bar as they are used:
 * {@code -Devade.hudfight=before} (the word names the pictures). Your four team mates and the enemies are client-side
 * players, and the messages are the ones EvadeHCF sends.
 */
final class HudFight {
    private HudFight() {}

    private record Mate(String name, String note, double dx, double dz, Item[] armor, Item hand) {}

    private static final Item[] DIAMOND = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS},
            GOLD = {Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS},
            LEATHER = {Items.LEATHER_HELMET, Items.LEATHER_CHESTPLATE, Items.LEATHER_LEGGINGS, Items.LEATHER_BOOTS},
            CHAIN = {Items.CHAINMAIL_HELMET, Items.CHAINMAIL_CHESTPLATE, Items.CHAINMAIL_LEGGINGS, Items.CHAINMAIL_BOOTS};
    private static final List<Mate> MATES = List.of(
            new Mate("Kessler", "", -2.6, 7, DIAMOND, Items.DIAMOND_SWORD),
            new Mate("Bowen", "Archer", 5.5, 4.5, LEATHER, Items.BOW),
            new Mate("Rookwood", "Rogue", 2.4, 10, CHAIN, Items.GOLDEN_SWORD),
            new Mate("Digby", "Miner", 0, 0, null, null));
    private static final double[][] ENEMIES = {{-0.6, 8.6}, {1.2, 7.4}, {-4.4, 9.4}, {3.8, 12}, {-1.8, 13}, {6.4, 11}};
    private static final List<RemotePlayer> ALL = new ArrayList<>();
    private static int tick;
    private static Vec3 base = Vec3.ZERO;

    static UUID id(int i) { return new UUID(0x4855444649474854L, i); }

    static void run(ClientGameTestContext ctx, String name) {
        try (TestSingleplayerContext sp = ctx.worldBuilder().setUseConsistentSettings(false).adjustSettings(c -> {
            c.setSeed("evadenetwork");
            c.setAllowCommands(true);
            c.setGenerateStructures(false);
        }).create()) {
            var s = sp.getServer();
            ctx.getInput().resizeWindow(1920, 1080);
            ctx.runOnClient(c -> { c.options.renderDistance().set(10); c.options.guiScale().set(2); c.options.fov().set(80); c.resizeDisplay(); });
            BlockPos p = s.computeOnServer(server -> {
                var w = server.overworld();
                var f = w.findClosestBiome3d(b -> b.is(Biomes.PLAINS), new BlockPos(0, 80, 0), 3000, 32, 64);
                BlockPos c = f != null ? f.getFirst() : new BlockPos(0, 80, 0);
                w.getChunk(c.getX() >> 4, c.getZ() >> 4);
                return new BlockPos(c.getX(), w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, c.getX(), c.getZ()), c.getZ());
            });
            int x = p.getX(), y = p.getY(), z = p.getZ();
            for (String cmd : new String[]{"gamerule spawn_mobs false", "gamerule advance_time false", "time set 2500", "weather clear", "gamemode survival @a",
                    String.format(Locale.ROOT, "tp @a %d.5 %d %d.5 0 9", x, y + 1, z)}) s.runCommand(cmd);
            ctx.waitTicks(100);
            // A level patch of ground to fight on; the hills and trees round it stay as they are.
            s.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d air", x - 12, y, z - 3, x + 12, y + 8, z + 18));
            s.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d grass_block", x - 12, y - 1, z - 3, x + 12, y - 1, z + 18));
            s.runCommand("kill @e[type=!player]");
            s.runCommand("item replace entity @a armor.head with golden_helmet");
            s.runCommand("item replace entity @a armor.chest with golden_chestplate");
            s.runCommand("item replace entity @a armor.legs with golden_leggings");
            s.runCommand("item replace entity @a armor.feet with golden_boots");
            String[] bar = {"diamond_sword", "ender_pearl 12", "blaze_powder 24", "ghast_tear 16", "sugar 32", "iron_ingot 30", "golden_carrot 40", "splash_potion[potion_contents=strong_healing]", "splash_potion[potion_contents=strong_healing]"};
            for (int i = 0; i < bar.length; i++) s.runCommand("item replace entity @a hotbar." + i + " with " + bar[i]);
            try { sp.getClientWorld().waitForChunksRender(); } catch (Throwable ignored) {}
            base = new Vec3(x + 0.5, y, z + 0.5);
            ctx.runOnClient(HudFight::spawn);
            ctx.runOnClient(c -> net.evadeclient.EvadeClient.modules.get(net.evadeclient.module.hud.CompassHud.class).setEnabled(true));
            ClientTickEvents.START_CLIENT_TICK.register(HudFight::move);
            ctx.waitTicks(120); // the toasts of the armour go
            ctx.runOnClient(c -> { c.gui.getChat().clearMessages(false); c.getToastManager().clear(); net.evadeclient.util.Notifications.clear(); });
            // three moments: the fight starts, it gets rough, one is about to die and one is dead
            moment(ctx, new float[]{20, 18, 20, 20}, 24, false);
            ctx.waitTicks(10);
            ctx.takeScreenshot("hudfight-" + name + "-start");
            moment(ctx, new float[]{12.5f, 16, 8.5f, 20}, 52, false);
            ctx.waitTicks(3);
            ctx.takeScreenshot("hudfight-" + name + "-hit");
            ctx.waitTicks(20);
            ctx.takeScreenshot("hudfight-" + name + "-hurt");
            moment(ctx, new float[]{3.5f, 11, 0, 20}, 100, true);
            ctx.waitTicks(25);
            ctx.takeScreenshot("hudfight-" + name + "-danger");
            // What the two widgets cost to draw, in this fight (compare builds on one machine only).
            ctx.runOnClient(c -> { net.evadeclient.util.HudCache.forceOff = true; net.evadeclient.hud.Hud.PROFILE = new java.util.HashMap<>(); });
            ctx.waitTicks(150);
            ctx.runOnClient(c -> {
                var cost = net.evadeclient.hud.Hud.PROFILE;
                net.evadeclient.hud.Hud.PROFILE = null;
                net.evadeclient.util.HudCache.forceOff = false;
                double n = Math.max(1, cost.getOrDefault("__frames", 1L)) * 1000.0;
                net.evadeclient.EvadeClient.LOG.info("[gametest] HUDFIGHT {} Team HUD {} us, Energy Bar {} us a frame", name,
                        Math.round(cost.getOrDefault("Team HUD", 0L) / n), Math.round(cost.getOrDefault("Energy Bar", 0L) / n));
            });
            extra(ctx, name);
            ctx.runOnClient(c -> {
                for (RemotePlayer r : ALL) c.level.removeEntity(r.getId(), Entity.RemovalReason.DISCARDED);
                ALL.clear();
                ServerApi.clear();
            });
        }
    }

    /** More looks of the finished widgets. */
    private static void extra(ClientGameTestContext ctx, String name) {
        if (name.equals("before")) return;
        float[] rough = {3.5f, 11, 7, 20};
        var team = ctx.computeOnClient(c -> net.evadeclient.EvadeClient.modules.get(net.evadeclient.module.hud.TeamHud.class));
        var energy = ctx.computeOnClient(c -> net.evadeclient.EvadeClient.modules.get(net.evadeclient.module.hud.EnergyBarHud.class));
        look(ctx, name + "-word-ping", rough, () -> { team.showClass.set("Word"); team.showPing.set(true); });
        look(ctx, name + "-compact", rough, () -> { team.compact.set(true); energy.compact.set(true); });
        look(ctx, name + "-plain", rough, () -> { team.compact.set(false); energy.compact.set(false); team.showClass.set("Icon"); team.showPing.set(false); team.background.set(false); energy.background.set(false); });
        look(ctx, name + "-big", rough, () -> { team.background.set(true); energy.background.set(true); team.scale.set(1.5); energy.scale.set(1.5); });
        look(ctx, name + "-pixel", rough, () -> { team.scale.set(1.0); energy.scale.set(1.0); team.smoothFont.set(false); energy.smoothFont.set(false); });
        look(ctx, name + "-gui3", rough, () -> { team.smoothFont.set(true); energy.smoothFont.set(true); var c = Minecraft.getInstance(); c.options.guiScale().set(3); c.resizeDisplay(); });
        look(ctx, name + "-sky", rough, () -> { var c = Minecraft.getInstance(); c.options.guiScale().set(2); c.resizeDisplay(); c.player.setXRot(-50); });
        ctx.getInput().resizeWindow(854, 480);
        look(ctx, name + "-small-window", rough, () -> Minecraft.getInstance().player.setXRot(9));
        ctx.getInput().resizeWindow(1920, 1080);
        ctx.runOnClient(c -> { ServerApi.clear(); c.setScreen(new net.evadeclient.gui.HudEditorScreen(null)); });
        ctx.waitTicks(20);
        ctx.takeScreenshot("hudfight-" + name + "-editor");
        ctx.runOnClient(c -> c.setScreen(null));
    }

    private static void look(ClientGameTestContext ctx, String name, float[] health, Runnable set) {
        ctx.runOnClient(c -> set.run());
        ctx.waitTicks(15);
        moment(ctx, health, 43, false);
        ctx.waitTicks(25);
        ctx.takeScreenshot("hudfight-" + name);
    }

    private static void moment(ClientGameTestContext ctx, float[] health, double energy, boolean dead) {
        StringBuilder b = new StringBuilder("[{\"type\":\"team.status\",\"color\":\"#55FF55\",\"range\":20,\"members\":[");
        for (int i = 0; i < MATES.size(); i++) {
            Mate m = MATES.get(i);
            if (i > 0) b.append(',');
            Vec3 at = i == 3 ? new Vec3(100, 70, 40) : base.add(m.dx, 0, m.dz);
            b.append(String.format(Locale.ROOT, "{\"id\":\"%s\",\"name\":\"%s\",\"health\":%.1f,\"max\":20,\"absorption\":%d,\"ping\":%d,\"note\":\"%s\",\"x\":%.1f,\"y\":%.1f,\"z\":%.1f,\"dimension\":\"%s\"}",
                    id(i), m.name, health[i], i == 1 && health[i] > 15 ? 4 : 0, 24 + i * 17, health[i] == 0 ? "Dead" : m.note, at.x, at.y, at.z, i == 3 ? "the_nether" : "overworld"));
        }
        b.append("]},{\"type\":\"meter.set\",\"id\":\"evade_energy\",\"label\":\"Bard Energy\",\"value\":").append(energy)
                .append(",\"max\":100,\"perSecond\":1,\"color\":\"#FFC828\",\"marks\":[30,40,45]}]");
        String msg = b.toString();
        ctx.runOnClient(c -> { ServerApi.handle(msg); if (dead) for (RemotePlayer r : ALL) if (r.getUUID().equals(id(2))) r.setPos(0, -200, 0); });
    }

    private static void spawn(Minecraft c) {
        ALL.clear();
        int n = 0;
        for (int i = 0; i < 3; i++) ALL.add(player(c, id(i), MATES.get(i).name, MATES.get(i).armor, MATES.get(i).hand, n++));
        for (int i = 0; i < ENEMIES.length; i++)
            ALL.add(player(c, id(100 + i), new String[]{"xVortex", "Maddox", "Quill", "Tarn", "Sable", "Wren"}[i], i == 4 ? LEATHER : DIAMOND, i == 3 ? Items.SPLASH_POTION : i == 4 ? Items.BOW : Items.DIAMOND_SWORD, n++));
        for (int i = 0; i < ALL.size(); i++) place(ALL.get(i), i, 0);
    }

    private static RemotePlayer player(Minecraft c, UUID id, String name, Item[] armor, Item hand, int n) {
        RemotePlayer p = new RemotePlayer(c.level, new GameProfile(id, name));
        p.setId(1_930_000 + n);
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        for (int k = 0; k < 4; k++) {
            ItemStack st = new ItemStack(armor[k]);
            st.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            p.setItemSlot(slots[k], st);
        }
        p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(hand));
        NewModsTest.showAllSkinParts(p);
        c.level.addEntity(p);
        return p;
    }

    private static void place(RemotePlayer p, int i, int t) {
        double[] at = i < 3 ? new double[]{MATES.get(i).dx, MATES.get(i).dz} : ENEMIES[i - 3];
        double a = t * 0.12 + i * 1.7;
        p.setPos(base.x + at[0] + Math.cos(a) * 0.4, base.y, base.z + at[1] + Math.sin(a) * 0.4);
        // enemies face you, team mates face them
        float yaw = (i < 3 ? 0 : 180) + (float) Math.sin(a) * 35;
        p.setYRot(yaw);
        p.setYHeadRot(yaw + 10);
        p.setYBodyRot(yaw);
    }

    private static void move(Minecraft c) {
        if (ALL.isEmpty() || c.level == null || c.isPaused()) return;
        tick++;
        for (int i = 0; i < ALL.size(); i++) {
            RemotePlayer p = ALL.get(i);
            if (p.getY() < -100) continue;
            place(p, i, tick);
            if ((tick + i * 2) % 8 == 0) p.swing(InteractionHand.MAIN_HAND);
            if ((tick + i * 5) % 22 == 0) { p.hurtTime = 10; p.hurtDuration = 10; }
            if ((tick + i * 5) % 22 < 2) for (int k = 0; k < 6; k++)
                c.level.addParticle(ParticleTypes.CRIT, p.getX(), p.getY() + 1.2, p.getZ(), Math.sin(k + tick) * 0.4, 0.3, Math.cos(k * 2 + tick) * 0.4);
        }
        if (tick % 14 == 0) c.level.levelEvent(null, 2002, BlockPos.containing(base.add(ENEMIES[tick / 14 % 6][0], 0, ENEMIES[tick / 14 % 6][1])), 0xF82423);
    }
}

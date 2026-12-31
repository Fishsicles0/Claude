package net.evadeclient.module.visuals;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.LightField;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Glowing things that move light up the world around them: a torch in your hand, dropped glowstone, a burning mob.
 * Only on your screen: the world's real light (mob spawning, crops, Light Overlay) is untouched and nothing is sent.
 *
 * <p>Every few ticks each source gets a {@link LightField}, and only the chunk sections where a block's light really
 * changed are rebuilt. LevelLightColorMixin (blocks, block entities, particles), EntityLightMixin (entities and your
 * hand) and SodiumLightMixin (Sodium's chunk builder) then draw the brighter of the real light and {@link #at}.
 * What keeps it cheap: things standing in daylight are skipped, places a lamp already lights as brightly aren't
 * rebuilt, and only the nearest {@link #MAX_SOURCES} count.
 */
public class DynamicLights extends Module {
    private static final int MAX_SOURCES = 32;
    private static final double RANGE = 64;
    /** A source in at least this much skylight adds nothing you could see. */
    private static final int DAYLIGHT = 12;
    /** How often the way light travels is worked out again for something standing still (blocks change around it). */
    private static final int REACH_TICKS = 20;
    /** Other mods that do the same: with one of them installed this one stays out of the way. */
    private static final String[] OTHERS = {"lambdynlights", "ryoamiclights", "sodiumdynamiclights", "dynamiclights", "dynamic_lights"};

    private final BooleanSetting heldItems = add(new BooleanSetting("Held Items", true)
            .describe("Torches, lanterns, lava buckets and other glowing things light up what’s around whoever holds them."));
    private final BooleanSetting otherPlayers = add(new BooleanSetting("Other Players’ Items", true)
            .describe("Also for what other players and mobs hold, not only you."));
    private final BooleanSetting droppedItems = add(new BooleanSetting("Dropped Items", true)
            .describe("Glowing items on the ground and in item frames."));
    private final BooleanSetting mobs = add(new BooleanSetting("Fire & Glowing Mobs", true)
            .describe("Anything on fire, blazes, magma cubes, fireballs, lit TNT, end crystals and glow squid."));
    private final BooleanSetting waterPutsOut = add(new BooleanSetting("Water Puts Out Torches", true)
            .describe("A torch, campfire or lava bucket gives no light while you’re under water. Glowstone and lanterns still do."));
    private final NumberSetting brightness = add(new NumberSetting("Brightness %", 100, 40, 100, 5)
            .describe("How bright moving lights are, compared with the same block placed in the world."));
    private final ModeSetting updates = add(new ModeSetting("Updates", "Balanced", "Smooth", "Balanced", "Low")
            .describe("How often the light follows what moves: 20, 10 or 4 times a second. Lower is easier on slow PCs."));

    /** One glowing thing near you and the light it spreads. */
    private static final class Source {
        BlockPos cell;
        byte[] reach;
        int reachTick;
        LightField field;
        int seen;
    }

    private static final LightField[] NONE = {};
    /** What the renderer reads, from any thread; replaced as a whole, never changed. */
    private static volatile LightField[] fields = NONE;

    private final Int2ObjectMap<Source> sources = new Int2ObjectOpenHashMap<>();
    private final Map<Item, Integer> extra = new HashMap<>();
    private final boolean otherMod;
    private int ticks, pass, rebuilt;

    public DynamicLights() {
        super("Dynamic Lights", "Torches and other glowing things light up the world as they move.", Category.VISUALS);
        boolean other = false;
        for (String id : OTHERS) other |= FabricLoader.getInstance().isModLoaded(id);
        otherMod = other;
        // Items that glow but aren't a lit block when placed.
        extra.put(Items.LAVA_BUCKET, 15);
        extra.put(Items.BLAZE_ROD, 10);
        extra.put(Items.BLAZE_POWDER, 7);
        extra.put(Items.FIRE_CHARGE, 10);
        extra.put(Items.GLOWSTONE_DUST, 8);
        extra.put(Items.GLOW_BERRIES, 10);
        extra.put(Items.GLOW_INK_SAC, 7);
        extra.put(Items.GLOW_LICHEN, 7);
        extra.put(Items.NETHER_STAR, 10);
        extra.put(Items.END_CRYSTAL, 10);
        extra.put(Items.MAGMA_CREAM, 6);
        extra.put(Items.PRISMARINE_CRYSTALS, 7);
        extra.put(Items.EXPERIENCE_BOTTLE, 6);
    }

    @Override
    public String getSuffix() { return updates.get(); }

    // ---------------------------------------------------------------- what the renderer asks

    /** The extra block light at a block, 0 to 15. Any thread. */
    public static int at(int x, int y, int z) {
        LightField[] all = fields;
        int best = 0;
        for (LightField f : all) best = Math.max(best, f.at(x, y, z));
        return best;
    }

    public static int at(BlockPos pos) { return fields.length == 0 ? 0 : at(pos.getX(), pos.getY(), pos.getZ()); }

    /** A packed light value (block light in bits 4-7, skylight in 20-23) with the moving lights around {@code pos} in it. */
    public static int brighten(int packed, BlockPos pos) {
        int extra = at(pos);
        return extra << 4 > (packed & 0xFFFF) ? packed & 0xFFFF0000 | extra << 4 : packed;
    }

    // ---------------------------------------------------------------- what glows

    /** How brightly an item glows in someone's hand, 0 to 15. */
    public int itemLight(ItemStack stack, boolean underWater) {
        if (stack.isEmpty()) return 0;
        Item item = stack.getItem();
        if (underWater && waterPutsOut.get() && goesOut(item)) return 0;
        Integer known = extra.get(item);
        if (known != null) return known;
        return item instanceof BlockItem b ? b.getBlock().defaultBlockState().getLightEmission() : 0;
    }

    private static boolean goesOut(Item i) {
        return i == Items.TORCH || i == Items.SOUL_TORCH || i == Items.REDSTONE_TORCH || i == Items.CAMPFIRE || i == Items.SOUL_CAMPFIRE
                || i == Items.LAVA_BUCKET || i == Items.FIRE_CHARGE || i == Items.BLAZE_ROD || i == Items.BLAZE_POWDER || i == Items.JACK_O_LANTERN;
    }

    private int light(Entity e) {
        if (e.isSpectator()) return 0;
        boolean wet = e.isEyeInFluid(FluidTags.WATER);
        int best = 0;
        if (mobs.get()) {
            if (e.isOnFire()) best = 14;
            best = Math.max(best, mobLight(e.getType()));
        }
        if (e instanceof LivingEntity l) {
            if (heldItems.get() && (e == mc.player || otherPlayers.get())) {
                best = Math.max(best, Math.max(itemLight(l.getItemBySlot(EquipmentSlot.MAINHAND), wet), itemLight(l.getItemBySlot(EquipmentSlot.OFFHAND), wet)));
                if (!(e instanceof Player)) return best;
                best = Math.max(best, itemLight(l.getItemBySlot(EquipmentSlot.HEAD), wet)); // a jack o'lantern on your head
            }
        } else if (droppedItems.get()) {
            if (e instanceof ItemEntity i) best = Math.max(best, itemLight(i.getItem(), e.isInWater()));
            else if (e instanceof ItemFrame f) best = Math.max(best, itemLight(f.getItem(), wet));
        }
        return best;
    }

    private static int mobLight(EntityType<?> t) {
        if (t == EntityType.BLAZE || t == EntityType.END_CRYSTAL || t == EntityType.TNT || t == EntityType.TNT_MINECART) return 10;
        if (t == EntityType.FIREBALL || t == EntityType.SMALL_FIREBALL || t == EntityType.DRAGON_FIREBALL) return 14;
        if (t == EntityType.MAGMA_CUBE || t == EntityType.GLOW_SQUID) return 8;
        if (t == EntityType.FIREWORK_ROCKET) return 9;
        if (t == EntityType.SPECTRAL_ARROW || t == EntityType.WITHER_SKULL || t == EntityType.EXPERIENCE_ORB) return 6;
        return 0;
    }

    // ---------------------------------------------------------------- following what moves

    private int interval() { return updates.is("Smooth") ? 1 : updates.is("Low") ? 5 : 2; }

    @Override
    public void onTick() {
        if (otherMod) return;
        ticks++;
        if (ticks % interval() == 0) update(mc.level);
    }

    private void update(ClientLevel level) {
        Vec3 eye = mc.gameRenderer.getMainCamera().position();
        record Near(Entity e, int light, double d) {}
        List<Near> near = new ArrayList<>();
        for (Entity e : level.entitiesForRendering()) {
            double d = e.distanceToSqr(eye);
            if (d > RANGE * RANGE) continue;
            int l = light(e);
            if (l > 0) near.add(new Near(e, l, e == mc.player ? -1 : d));
        }
        if (near.isEmpty() && sources.isEmpty()) return;
        near.sort((a, b) -> Double.compare(a.d, b.d));
        pass++;
        LongOpenHashSet dirty = new LongOpenHashSet();
        boolean changed = false;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        double strength = brightness.get() / 100;
        for (int i = 0; i < near.size() && i < MAX_SOURCES; i++) {
            Entity e = near.get(i).e;
            double x = e.getX(), y = e instanceof LivingEntity ? e.getY() + e.getEyeHeight() * 0.8 : e.getY() + e.getBbHeight() / 2 + 0.1, z = e.getZ();
            BlockPos cell = BlockPos.containing(x, y, z);
            if (level.getBrightness(LightLayer.SKY, cell) - level.getSkyDarken() >= DAYLIGHT) continue;
            Source s = sources.get(e.getId());
            if (s == null) sources.put(e.getId(), s = new Source());
            s.seen = pass;
            if (s.reach == null || !cell.equals(s.cell) || ticks - s.reachTick >= REACH_TICKS) {
                s.cell = cell;
                s.reachTick = ticks;
                s.reach = LightField.reach(cell.getX(), cell.getY(), cell.getZ(), (bx, by, bz) -> level.getBlockState(at.set(bx, by, bz)).isSolidRender());
            }
            LightField next = LightField.of(x, y, z, near.get(i).light * strength, s.reach);
            if (next.same(s.field)) continue;
            mark(level, s.field, next, dirty);
            s.field = next;
            changed = true;
        }
        for (var it = sources.values().iterator(); it.hasNext(); ) {
            Source s = it.next();
            if (s.seen == pass) continue;
            mark(level, s.field, null, dirty);
            it.remove();
            changed = true;
        }
        if (!changed) return;
        // Publish first: a section rebuilt from here on already sees the new light.
        fields = sources.values().stream().map(s -> s.field).toArray(LightField[]::new);
        rebuild(dirty);
    }

    /** Notes the chunk sections that look different: a block's light also shades the faces of the blocks beside it. */
    private static void mark(ClientLevel level, LightField a, LightField b, LongOpenHashSet dirty) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int side = 0; side < 2; side++) {
            LightField f = side == 0 ? a : b, other = side == 0 ? b : a;
            if (f == null) continue;
            for (int y = f.minY; y < f.minY + LightField.SIZE; y++)
                for (int z = f.minZ; z < f.minZ + LightField.SIZE; z++)
                    for (int x = f.minX; x < f.minX + LightField.SIZE; x++) {
                        int l = f.at(x, y, z), o = other == null ? 0 : other.at(x, y, z);
                        if (l == o || side == 1 && o != 0) continue; // the first pass saw the blocks both reach
                        if (level.getBrightness(LightLayer.BLOCK, pos.set(x, y, z)) >= Math.max(l, o)) continue;
                        for (int sy = y - 1 >> 4; sy <= y + 1 >> 4; sy++)
                            for (int sz = z - 1 >> 4; sz <= z + 1 >> 4; sz++)
                                for (int sx = x - 1 >> 4; sx <= x + 1 >> 4; sx++) dirty.add(SectionPos.asLong(sx, sy, sz));
                    }
        }
    }

    private void rebuild(LongOpenHashSet dirty) {
        rebuilt += dirty.size();
        //#if MC26
        //$$ dirty.forEach(s -> mc.level.setSectionRangeDirty(SectionPos.x(s), SectionPos.y(s), SectionPos.z(s), SectionPos.x(s), SectionPos.y(s), SectionPos.z(s)));
        //#else
        dirty.forEach(s -> mc.levelRenderer.setSectionDirty(SectionPos.x(s), SectionPos.y(s), SectionPos.z(s)));
        //#endif
    }

    /** Takes every moving light away and draws the places they lit as they really are. */
    private void clear() {
        LongOpenHashSet dirty = new LongOpenHashSet();
        if (mc.level != null) for (Source s : sources.values()) mark(mc.level, s.field, null, dirty);
        sources.clear();
        fields = NONE;
        if (mc.level != null) rebuild(dirty);
    }

    @Override
    protected void onEnable() {
        if (otherMod) net.evadeclient.util.Notifications.push("Dynamic Lights", "Another dynamic lights mod is installed, so that one does the work.", false);
    }

    @Override
    protected void onDisable() { clear(); }

    @Override
    protected void onWorldLeft() {
        sources.clear();
        fields = NONE;
    }

    /** Tests: sources lit now, and chunk sections redrawn since the last call. */
    public int[] countsForTest() {
        int[] out = {sources.size(), rebuilt};
        rebuilt = 0;
        return out;
    }
}

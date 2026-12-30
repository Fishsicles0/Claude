package net.evadeclient.util;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Arrays;

/**
 * The game's ambient block effects (AmbientParticleCacheMixin): once a tick the client looks at 1,334 random blocks up
 * to 31 blocks away. Vanilla finds the chunk again for every one of them, up to three times (the block, its fluid, its
 * biome), and all of it lands in one frame out of several. Here each 16x16x16 section is found once per tick: a
 * section of only air answers at once, and one whose biomes all have the same ambient particles answers for the whole
 * section. Same blocks, same random numbers, same effects as vanilla. Render thread only.
 */
public final class AmbientScan {
    private AmbientScan() {}

    /** Off: the block and biome of every position are looked up the game's way (tests compare the two). */
    public static boolean enabled = true;

    // Sections within 31 blocks of one spot span at most 5 along each axis, so 8 a side never collides.
    private static final int SIZE = 512;
    private static final LevelChunkSection[] sections = new LevelChunkSection[SIZE];
    /** The ambient particle list a whole section shares; {@link #MIXED} when its biomes differ; null: not asked yet. */
    private static final Object[] ambient = new Object[SIZE];
    private static final Object MIXED = new Object();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    // This tick's answer per biome (the only thing it depends on within a tick).
    private static final Holder<?>[] biomes = new Holder<?>[32];
    private static final Object[] values = new Object[32];
    private static int biomeCount;
    private static EnvironmentAttribute<?> attribute;

    /** A new round of block effects: nothing carries over. */
    public static void begin() {
        Arrays.fill(sections, null);
        Arrays.fill(ambient, null);
        clearBiomes();
    }

    /** After the round: don't keep chunks alive. */
    public static void end() { begin(); }

    private static void clearBiomes() {
        Arrays.fill(biomes, 0, biomeCount, null);
        Arrays.fill(values, 0, biomeCount, null);
        biomeCount = 0;
        attribute = null;
    }

    private static int slot(int x, int y, int z) {
        return (x >> 4 & 7) | (y >> 4 & 7) << 3 | (z >> 4 & 7) << 6;
    }

    /** The section at a position inside the world's height. */
    private static LevelChunkSection section(ClientLevel level, int x, int y, int z) {
        int s = slot(x, y, z);
        LevelChunkSection found = sections[s];
        if (found == null) {
            LevelChunk chunk = level.getChunk(SectionPos.blockToSectionCoord(x), SectionPos.blockToSectionCoord(z));
            sections[s] = found = chunk.getSection(chunk.getSectionIndex(y));
        }
        return found;
    }

    public static BlockState block(ClientLevel level, BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (!enabled || level.isOutsideBuildHeight(y)) return level.getBlockState(pos);
        LevelChunkSection s = section(level, x, y, z);
        return s.hasOnlyAir() ? AIR : s.getBlockState(x & 15, y & 15, z & 15);
    }

    /** The ambient particles at {@code pos}: what {@code system.getValue(attr, pos)} says. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static Object ambient(ClientLevel level, EnvironmentAttributeSystem system, EnvironmentAttribute attr, BlockPos pos) {
        if (attr != attribute) {
            clearBiomes();
            Arrays.fill(ambient, null);
            attribute = attr;
        }
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (enabled && !level.isOutsideBuildHeight(y)) {
            int s = slot(x, y, z);
            Object whole = ambient[s];
            if (whole == null) ambient[s] = whole = wholeSection(section(level, x, y, z));
            if (whole != MIXED) return whole;
        }
        Holder<Biome> biome = level.getBiomeManager().getNoiseBiomeAtQuart(x >> 2, y >> 2, z >> 2);
        Object known = known(biome);
        if (known != null) return known;
        Object value = system.getValue(attr, pos);
        if (value != null && biomeCount < biomes.length) {
            biomes[biomeCount] = biome;
            values[biomeCount++] = value;
        }
        return value;
    }

    private static Object known(Holder<Biome> biome) {
        for (int i = 0; i < biomeCount; i++) if (biomes[i] == biome) return values[i];
        return null;
    }

    private static Object same;

    /** The answer every biome in this section gives, or {@link #MIXED} (also while one of them is still unknown). */
    private static Object wholeSection(LevelChunkSection section) {
        same = null;
        // The palette may list biomes no longer used (then this only says "mixed"), never miss one.
        boolean differs = section.getBiomes().maybeHas(AmbientScan::differs);
        Object v = same;
        same = null;
        return differs || v == null ? MIXED : v;
    }

    private static boolean differs(Holder<Biome> biome) {
        Object v = known(biome);
        if (v == null || same != null && !same.equals(v)) return true;
        same = v;
        return false;
    }
}

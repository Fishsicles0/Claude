package net.evadeclient.module.hud;

import net.evadeclient.util.Chunks;

import net.evadeclient.module.TextHudModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.util.SlimeChunks;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.MoonPhase;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A list of technical lines for builders and farm makers, each switchable: the light where you stand, whether your
 * chunk is a slime chunk, the moon phase, weather, difficulty (and the local difficulty in singleplayer), dimension,
 * and how many entities and chunks your game has loaded. Everything comes from what your own game already knows (most
 * of it is in F3); position, biome and facing live in Coordinates, TPS and memory in their own widgets. Slime chunks
 * need a seed you really have: your singleplayer world's, or one typed into Tech Overlays' Seed setting.
 */
public class TechInfoHud extends TextHudModule {
    private final BooleanSetting light = add(new BooleanSetting("Light", true)
            .describe("Block light and sky light where you stand. Monsters spawn at 0 block light."));
    private final BooleanSetting slime = add(new BooleanSetting("Slime Chunk", true)
            .describe("Whether you’re in a slime chunk. Needs your singleplayer world, or a seed typed into Tech Overlays."));
    private final BooleanSetting moon = add(new BooleanSetting("Moon Phase", true)
            .describe("Tonight’s moon. Swamp slimes spawn most at a full moon, none at a new moon."));
    private final BooleanSetting weather = add(new BooleanSetting("Weather", false)
            .describe("Clear, rain or thunder, as your game shows it."));
    private final BooleanSetting difficulty = add(new BooleanSetting("Difficulty", false)
            .describe("The world’s difficulty, plus the local difficulty where you stand in singleplayer."));
    private final BooleanSetting dimension = add(new BooleanSetting("Dimension", false)
            .describe("Which dimension you’re in."));
    private final BooleanSetting entities = add(new BooleanSetting("Loaded Entities", false)
            .describe("How many entities your game has loaded, the same count F3 shows."));
    private final BooleanSetting chunks = add(new BooleanSetting("Loaded Chunks", false)
            .describe("How many chunks your game has loaded around you."));

    public TechInfoHud() {
        super("Tech Info", "Technical lines for builders: light, slime chunk, moon phase, weather and more.", -1, 220);
    }

    @Override
    protected List<String> lines(boolean preview) {
        ClientLevel w = mc.level;
        var p = mc.player;
        if (w == null || p == null) return preview ? sample() : List.of();
        List<String> out = new ArrayList<>(8);
        BlockPos feet = p.blockPosition();
        if (light.get()) {
            out.add("Light: " + w.getBrightness(LightLayer.BLOCK, feet) + " block, " + w.getBrightness(LightLayer.SKY, feet) + " sky");
        }
        if (slime.get()) out.add("Slime Chunk: " + slimeText(w, p.chunkPosition()));
        if (moon.get() && !w.dimensionType().hasFixedTime()) out.add("Moon: " + moonName(w, feet));
        if (weather.get()) out.add("Weather: " + (w.isThundering() ? "Thunder" : w.isRaining() ? "Rain" : "Clear"));
        if (difficulty.get()) out.add("Difficulty: " + difficultyText(w, feet));
        if (dimension.get()) out.add("Dimension: " + dimensionName(w));
        if (entities.get()) out.add("Entities: " + w.getEntityCount());
        if (chunks.get()) out.add("Chunks: " + w.getChunkSource().getLoadedChunksCount());
        return out;
    }

    private static List<String> sample() {
        return List.of("Light: 0 block, 15 sky", "Slime Chunk: No", "Moon: Full Moon");
    }

    /** "Yes", "No", "Overworld only" or "needs a seed". */
    static String slimeText(ClientLevel w, ChunkPos chunk) {
        if (w.dimension() != Level.OVERWORLD) return "Overworld only";
        Long seed = SlimeChunks.seed();
        if (seed == null) return "needs a seed";
        return SlimeChunks.isSlimeChunk(seed, Chunks.x(chunk), Chunks.z(chunk)) ? "Yes" : "No";
    }

    static String moonName(ClientLevel w, BlockPos pos) {
        //#if MC12110
        //$$ return new String[]{"Full Moon", "Waning Gibbous", "Third Quarter", "Waning Crescent",
        //$$         "New Moon", "Waxing Crescent", "First Quarter", "Waxing Gibbous"}[w.getMoonPhase()];
        //#else
        MoonPhase phase;
        try {
            phase = w.environmentAttributes().getValue(EnvironmentAttributes.MOON_PHASE, pos);
        } catch (RuntimeException e) {
            phase = null;
        }
        return phase == null ? "Unknown" : title(phase.getSerializedName());
        //#endif
    }

    /** The last local difficulty the integrated server worked out for you (NaN for none), and when it was asked. */
    private volatile float localDifficulty = Float.NaN;
    private long localAskedAt = -100;

    private String difficultyText(ClientLevel w, BlockPos pos) {
        String base = title(w.getDifficulty().getSerializedName());
        // Local difficulty needs the chunk's inhabited time, which only the integrated server has (F3 reads it from
        // there too). It is asked for on the server's own thread once a second, never from this one.
        IntegratedServer server = mc.getSingleplayerServer();
        if (server == null || !mc.hasSingleplayerServer()) { localDifficulty = Float.NaN; return base; }
        long now = net.evadeclient.EvadeClient.ticks;
        if (now - localAskedAt >= 20) {
            localAskedAt = now;
            var key = w.dimension();
            BlockPos at = pos.immutable();
            server.execute(() -> {
                ServerLevel sw = server.getLevel(key);
                if (sw == null || !sw.hasChunk(at.getX() >> 4, at.getZ() >> 4)) return;
                DifficultyInstance ld = sw.getCurrentDifficultyAt(at);
                localDifficulty = ld.getEffectiveDifficulty();
            });
        }
        float ld = localDifficulty;
        return Float.isNaN(ld) ? base : String.format(Locale.ROOT, "%s (local %.2f)", base, ld);
    }

    private static String dimensionName(ClientLevel w) {
        var key = w.dimension();
        if (key == Level.OVERWORLD) return "Overworld";
        if (key == Level.NETHER) return "Nether";
        if (key == Level.END) return "The End";
        return key.identifier().toString();
    }

    /** "full_moon" or "normal" as "Full Moon", "Normal". */
    static String title(String id) {
        StringBuilder b = new StringBuilder(id.length());
        boolean up = true;
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (c == '_') { b.append(' '); up = true; continue; }
            b.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return b.toString();
    }
}

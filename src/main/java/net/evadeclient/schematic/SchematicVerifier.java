package net.evadeclient.schematic;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.Arrays;
import java.util.Set;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Compares a placement with the blocks the client already has, a slice at a time, and builds the ghost mesh.
 *
 * <p>One pass walks the whole placed box ({@link #BUDGET} positions per tick, so a big schematic never costs a frame)
 * and sorts each position into one of the statuses below, using only chunks the client has loaded (anything else is
 * {@link #UNLOADED}). Positions in the visible layers (and, with a range set, within it) become faces in a
 * {@link GhostMesh}, with faces between two neighbouring full blocks left out and the faces of whole cubes merged
 * into big rectangles where they line up with the same colour (a wall of 200 stone blocks is one quad, not 200), so
 * the whole of a 15 x 15 chunk base can show at once. With a range set, only the nearest {@code maxBlocks}. When a
 * pass finishes, its counts replace the previous ones; a big mesh is built on a worker thread and swapped in when
 * ready, so the picture never flickers and the game never hitches while it's built.
 *
 * <p>Read-only: nothing here changes the world or sends anything to the server.
 */
public final class SchematicVerifier {
    public static final int NONE = 0, CORRECT = 1, MISSING = 2, WRONG = 3, WRONG_STATE = 4, EXTRA = 5, UNLOADED = 6;
    public static final int STATUS_COUNT = 7;
    /** Positions looked at per tick. */
    public static final int BUDGET = 32768;
    /** Most positions a pass keeps as mesh candidates before it picks the nearest. */
    private static final int MAX_CANDIDATES = 2_500_000;
    /** Options.range for "the whole build": no distance limit and no nearest-N cap. */
    public static final int WHOLE = Integer.MAX_VALUE;
    /**
     * Whole Build: ghosts within this many blocks of you keep each block's own colour; further out they're one plain
     * ghost colour, so whole sides merge into a few big faces even on a build of many block kinds (a 15 x 15 chunk
     * base of 12 mixed blocks: ~290,000 faces down to a few tens of thousands).
     */
    public static final int DETAIL_RANGE = 48;
    private static final int FAR_COLOUR = 0xB4C8E6;
    /** Most ghosts drawn as real block models at once (the nearest ones). */
    public static final int MAX_TEXTURED = 3000;
    /** Meshes from more blocks than this are built off the main thread. */
    private static final int ASYNC_FROM = 20_000;
    /** Positions per tick while nothing has been shown yet for this placement (the first picture comes ~4x sooner). */
    public static final int FIRST_BUDGET = 131_072;
    /** States whose value changes on its own in the world (leaf distance, redstone power, crop age...): ignored. */
    private static final Set<String> IGNORED_PROPERTIES = Set.of("distance", "persistent", "power", "moisture", "age", "stage");

    /** What to draw, fixed for a pass. */
    public record Options(boolean ghost, boolean verify, boolean faintCorrect, boolean showExtra, int layerMode, int layer,
                          int range, int maxBlocks, int ghostAlpha, int missingColor, int wrongColor, int stateColor,
                          int extraColor, int correctColor, int texturedRange) {
        public Options(boolean ghost, boolean verify, boolean faintCorrect, boolean showExtra, int layerMode, int layer,
                       int range, int maxBlocks, int ghostAlpha, int missingColor, int wrongColor, int stateColor,
                       int extraColor, int correctColor) {
            this(ghost, verify, faintCorrect, showExtra, layerMode, layer, range, maxBlocks, ghostAlpha, missingColor, wrongColor,
                    stateColor, extraColor, correctColor, 0);
        }
        public static final int LAYERS_ALL = 0, LAYERS_SINGLE = 1, LAYERS_BELOW = 2, LAYERS_ABOVE = 3;

        /** Whether placed layer {@code dy} (0 = the bottom) is shown. */
        public boolean layerShown(int dy) {
            return switch (layerMode) {
                case LAYERS_SINGLE -> dy == layer;
                case LAYERS_BELOW -> dy <= layer;
                case LAYERS_ABOVE -> dy >= layer;
                default -> true;
            };
        }
    }

    /** The result of a finished pass. */
    public record Result(int[] counts, int[] placedByPalette, GhostMesh mesh, int revision) {
        public int count(int status) { return counts[status]; }
    }

    private Placement placement;
    private Options options;
    private int passRevision;
    private long cursor, volume;
    private int[] counts = new int[STATUS_COUNT];
    private int[] placedByPalette = new int[0];
    private long[] cand = new long[1024];
    private int[] candDist = new int[1024];
    private int candCount;
    private int cx, cy, cz;
    private boolean running;
    private Result last;
    private int passes;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    private final int[] xz = new int[2];
    /** Shape box (6 floats, or null for a full cube) and ghost colour per placed palette index. */
    private float[][] shapes;
    private boolean[] full;
    private int[] colors;
    private BlockState[] shapesFor;

    /** Mesh builds on the worker: the newest finished one wins, one for another placement is dropped. */
    private final java.util.concurrent.atomic.AtomicInteger meshSeq = new java.util.concurrent.atomic.AtomicInteger();
    private int shownSeq;
    private volatile GhostMesh asyncMesh;
    private volatile int asyncSeq;
    private int generation;
    private volatile int asyncGeneration;
    private static final java.util.concurrent.ExecutorService MESHER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Evade schematic mesher");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        return t;
    });

    /** The latest finished pass (null before the first). */
    public Result last() {
        GhostMesh m = asyncMesh;
        if (m != null && last != null && asyncGeneration == generation && asyncSeq > shownSeq) {
            shownSeq = asyncSeq;
            last = new Result(last.counts(), last.placedByPalette(), m, last.revision());
        }
        return last;
    }

    /** Whether a big mesh is still being built for the latest pass (tests). */
    public boolean meshPending() { return asyncGeneration == generation && meshSeq.get() > shownSeq && asyncSeq < meshSeq.get(); }
    public boolean running() { return running; }
    /** Finished passes since the verifier was made (for tests). */
    public int passes() { return passes; }
    /** The placement the last result belongs to. */
    public Placement placement() { return placement; }

    /** Forget everything (schematic unloaded). */
    public void clear() {
        placement = null;
        generation++;
        running = false;
        last = null;
    }

    /** Starts a new pass from the beginning (the previous result stays shown until it finishes). */
    public void start(Placement p, Options o, double px, double py, double pz) {
        if (p != placement) { last = null; generation++; }
        placement = p;
        options = o;
        passRevision = p.revision();
        cursor = 0;
        volume = p.schematic.volume();
        counts = new int[STATUS_COUNT];
        placedByPalette = new int[p.schematic.palette.length];
        candCount = 0;
        cx = (int) Math.floor(px);
        cy = (int) Math.floor(py);
        cz = (int) Math.floor(pz);
        running = true;
        if (shapesFor != p.placedPalette()) buildShapes(p);
    }

    /** Looks at up to {@code budget} more positions; returns true when the pass finished on this call. */
    public boolean step(ClientLevel world, int budget) {
        if (!running || placement == null || world == null) return false;
        Placement p = placement;
        Schematic s = p.schematic;
        BlockState[] pal = p.placedPalette();
        Options o = options;
        BlockPos origin = p.origin();
        int ox = origin.getX(), oy = origin.getY(), oz = origin.getZ();
        int sx = s.sizeX, sz = s.sizeZ;
        long end = Math.min(volume, cursor + budget);
        long range2 = o.range() == WHOLE ? Long.MAX_VALUE : (long) o.range() * o.range();
        int lastCx = Integer.MIN_VALUE, lastCz = Integer.MIN_VALUE;
        boolean loaded = false;
        int bottom = world.getMinY(), top = world.getMaxY();
        for (long i = cursor; i < end; i++) {
            int idx = (int) i;
            int pi = s.blocks[idx];
            if (pi == 0) continue;
            int lx = idx % sx, rest = idx / sx, lz = rest % sz, ly = rest / sz;
            p.placedXZ(lx, lz, xz);
            int dx = xz[0], dz = xz[1];
            int wx = ox + dx, wy = oy + ly, wz = oz + dz;
            BlockState want = pal[pi];
            boolean wantAir = want.isAir();
            int status;
            if (wy < bottom || wy > top) {
                status = UNLOADED;
            } else {
                int ccx = wx >> 4, ccz = wz >> 4;
                if (ccx != lastCx || ccz != lastCz) {
                    lastCx = ccx;
                    lastCz = ccz;
                    loaded = chunkLoaded(world, ccx, ccz);
                }
                if (!loaded) status = UNLOADED;
                else {
                    BlockState have = world.getBlockState(pos.set(wx, wy, wz));
                    status = compare(want, have);
                    // Soul sand / magma under a bubble column is the column's source: part of the water, not "extra".
                    if (status == EXTRA && ignoreWater && bubbleSource(have)
                            && world.getBlockState(pos.set(wx, wy + 1, wz)).is(net.minecraft.world.level.block.Blocks.BUBBLE_COLUMN)) status = NONE;
                }
            }
            if (wantAir && status != EXTRA) continue; // air that is air (or unloaded): nothing to count or draw
            counts[status]++;
            if (status == CORRECT || status == WRONG_STATE) placedByPalette[pi]++;
            // Chunks you don't have yet still show what goes there (as plain ghosts), so the whole build is visible.
            int draw = status == UNLOADED && !wantAir ? MISSING : status;
            if (!o.layerShown(ly) || !drawn(draw, o)) continue;
            long ddx = wx - cx, ddy = wy - cy, ddz = wz - cz;
            long d2 = ddx * ddx + ddy * ddy + ddz * ddz;
            if (d2 > range2 || candCount >= MAX_CANDIDATES) continue;
            if (candCount == cand.length) {
                cand = Arrays.copyOf(cand, cand.length * 2);
                candDist = Arrays.copyOf(candDist, candDist.length * 2);
            }
            cand[candCount] = (long) dx | ((long) ly << 12) | ((long) dz << 24) | ((long) draw << 36) | ((long) pi << 40);
            candDist[candCount++] = (int) Math.min(Integer.MAX_VALUE, d2);
        }
        cursor = end;
        if (cursor < volume) return false;
        running = false;
        passes++;
        if (sync || candCount <= ASYNC_FROM) {
            last = new Result(counts, placedByPalette, buildMesh(cand, candDist, candCount, options, shapes, full, colors), passRevision);
            shownSeq = meshSeq.incrementAndGet();
        } else {
            // Keep showing the previous mesh (same placement) until the new one is ready.
            GhostMesh keep = last != null ? last.mesh() : new GhostMesh(0);
            last = new Result(counts, placedByPalette, keep, passRevision);
            long[] c = cand; int[] d = candDist; int n = candCount; Options opt = options;
            float[][] sh = shapes; boolean[] fu = full; int[] co = colors;
            int seq = meshSeq.incrementAndGet(), gen = generation;
            cand = new long[1024];
            candDist = new int[1024];
            MESHER.execute(() -> {
                GhostMesh m = buildMesh(c, d, n, opt, sh, fu, co);
                synchronized (this) {
                    if (seq > asyncSeq) { asyncGeneration = gen; asyncSeq = seq; asyncMesh = m; }
                }
            });
        }
        return true;
    }

    /** Build meshes on this thread (runNow, tests). */
    private boolean sync;

    /**
     * Whether the client really has chunk {@code (cx, cz)}: the client hands out an empty placeholder chunk for
     * anything it doesn't have, which the world's own check counts as loaded.
     */
    public static boolean chunkLoaded(ClientLevel world, int cx, int cz) {
        var c = world.getChunkSource().getChunk(cx, cz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false);
        return c != null && !(c instanceof net.minecraft.world.level.chunk.EmptyLevelChunk);
    }

    /** Runs a whole pass at once (for small schematics and tests). */
    public Result runNow(Placement p, Options o, ClientLevel world, double px, double py, double pz) {
        start(p, o, px, py, pz);
        sync = true;
        try {
            while (running) step(world, Integer.MAX_VALUE);
        } finally {
            sync = false;
        }
        return last;
    }

    private static boolean drawn(int status, Options o) {
        return switch (status) {
            case MISSING -> o.ghost() || o.verify();
            case CORRECT -> o.verify() && o.faintCorrect();
            case WRONG, WRONG_STATE -> o.verify();
            case EXTRA -> o.verify() && o.showExtra();
            default -> false;
        };
    }

    /**
     * "Ignore Water" (on by default): where the schematic wants air, water, bubble columns and underwater plants
     * (kelp, seagrass) count as air, so a build that was flooded on purpose (bubble-column lifts) isn't all pink.
     */
    public static volatile boolean ignoreWater = true;

    /** Underwater things that only exist because the area is flooded. */
    public static boolean waterLife(BlockState have) {
        return have.is(net.minecraft.world.level.block.Blocks.WATER) || have.is(net.minecraft.world.level.block.Blocks.BUBBLE_COLUMN)
                || have.is(net.minecraft.world.level.block.Blocks.KELP) || have.is(net.minecraft.world.level.block.Blocks.KELP_PLANT)
                || have.is(net.minecraft.world.level.block.Blocks.SEAGRASS) || have.is(net.minecraft.world.level.block.Blocks.TALL_SEAGRASS);
    }

    private static boolean bubbleSource(BlockState have) {
        return have.is(net.minecraft.world.level.block.Blocks.SOUL_SAND) || have.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK);
    }

    /** How the world's block {@code have} compares with the wanted {@code want}. */
    public static int compare(BlockState want, BlockState have) {
        if (want == have) return want.isAir() ? NONE : CORRECT;
        if (want.isAir()) return have.isAir() || have.canBeReplaced() || ignoreWater && waterLife(have) ? NONE : EXTRA;
        if (have.isAir() || (have.canBeReplaced() && have.getBlock() != want.getBlock())) return MISSING;
        if (have.getBlock() != want.getBlock()) return WRONG;
        for (Property<?> prop : want.getProperties()) {
            if (IGNORED_PROPERTIES.contains(prop.getName())) continue;
            if (ignoreWater && prop == net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED) continue;
            if (!want.getValue(prop).equals(have.getValue(prop))) return WRONG_STATE;
        }
        return CORRECT;
    }

    // ------------------------------------------------------------------ mesh

    private void buildShapes(Placement p) {
        BlockState[] pal = p.placedPalette();
        shapes = new float[pal.length][];
        full = new boolean[pal.length];
        colors = new int[pal.length];
        for (int i = 1; i < pal.length; i++) {
            BlockState s = pal[i];
            if (s == null || s.isAir()) continue;
            float[] box = null;
            boolean isFull = true;
            try {
                VoxelShape shape = s.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                if (shape.isEmpty()) {
                    box = new float[]{0.3f, 0.3f, 0.3f, 0.7f, 0.7f, 0.7f};
                    isFull = false;
                } else {
                    AABB b = shape.bounds();
                    isFull = b.minX <= 0 && b.minY <= 0 && b.minZ <= 0 && b.maxX >= 1 && b.maxY >= 1 && b.maxZ >= 1;
                    if (!isFull) box = new float[]{(float) b.minX, (float) b.minY, (float) b.minZ, (float) b.maxX, (float) b.maxY, (float) b.maxZ};
                }
            } catch (RuntimeException e) {
                box = null;
                isFull = true;
            }
            shapes[i] = box;
            full[i] = isFull;
            int c;
            try {
                MapColor mc = s.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                c = mc == null || mc == MapColor.NONE || mc.col == 0 ? 0xC8D2DC : mc.col;
            } catch (RuntimeException e) {
                c = 0xB8B8C0;
            }
            colors[i] = c & 0xFFFFFF;
        }
        shapesFor = pal;
    }

    /**
     * The mesh for {@code n} candidates. Pure: reads only its arguments (it runs on the worker for big builds). Whole
     * cubes still to place get their outward faces merged into rectangles of one colour; everything else (part
     * blocks, wrong / extra marks drawn a hair bigger, faint correct ones) is drawn box by box.
     */
    static GhostMesh buildMesh(long[] cand, int[] candDist, int n, Options o, float[][] shapes, boolean[] full, int[] colors) {
        int[] order;
        if (o.range() != WHOLE && n > o.maxBlocks()) {
            long[] keyed = new long[n];
            for (int i = 0; i < n; i++) keyed[i] = ((long) candDist[i] << 32) | i;
            Arrays.sort(keyed);
            n = o.maxBlocks();
            order = new int[n];
            for (int i = 0; i < n; i++) order[i] = (int) keyed[i];
        } else {
            order = new int[n];
            for (int i = 0; i < n; i++) order[i] = i;
        }
        // Full blocks drawn this pass, by placed position, so faces between two of them are left out.
        LongOpenHashSet solid = new LongOpenHashSet(Math.max(16, n * 2));
        for (int k : order) {
            long c = cand[k];
            int status = (int) ((c >>> 36) & 0xF), pi = (int) ((c >>> 40) & 0x7FFF);
            if (fullBox(status, pi, full)) solid.add(c & 0xFFFFFFFFFL);
        }
        GhostMesh mesh = new GhostMesh(Math.min(n * 3, 1 << 20));
        // Missing blocks near you: drawn with their real model (GhostModels), the nearest MAX_TEXTURED of them.
        java.util.BitSet textured = new java.util.BitSet();
        if (o.texturedRange() > 0) {
            long r2 = (long) o.texturedRange() * o.texturedRange();
            int near = 0;
            long[] keyed = new long[Math.min(n, 1 << 16)];
            for (int k : order) {
                long c = cand[k];
                if ((int) ((c >>> 36) & 0xF) != MISSING || candDist[k] > r2) continue;
                if (near == keyed.length) keyed = Arrays.copyOf(keyed, keyed.length * 2);
                keyed[near++] = ((long) candDist[k] << 32) | k;
            }
            if (near > MAX_TEXTURED) { Arrays.sort(keyed, 0, near); near = MAX_TEXTURED; }
            for (int i = 0; i < near; i++) textured.set((int) keyed[i]);
        }
        // Faces of whole cubes to merge: dir(3) plane(13) v(12) u(12) colourIndex(15).
        long[] faces = new long[1024];
        int faceCount = 0;
        it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap colourIndex = new it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap();
        it.unimi.dsi.fastutil.ints.IntArrayList colourOf = new it.unimi.dsi.fastutil.ints.IntArrayList();
        for (int k : order) {
            long c = cand[k];
            int dx = (int) (c & 0xFFF), dy = (int) ((c >>> 12) & 0xFFF), dz = (int) ((c >>> 24) & 0xFFF);
            int status = (int) ((c >>> 36) & 0xF), pi = (int) ((c >>> 40) & 0x7FFF);
            if (textured.get(k)) {
                // Faces against another ghost that's a whole cube are hidden, like between real blocks.
                int hide = 0;
                if (full[pi] && shapes[pi] == null) {
                    if (solid.contains(key(dx, dy - 1, dz))) hide |= GhostMesh.DOWN;
                    if (solid.contains(key(dx, dy + 1, dz))) hide |= GhostMesh.UP;
                    if (solid.contains(key(dx, dy, dz - 1))) hide |= GhostMesh.NORTH;
                    if (solid.contains(key(dx, dy, dz + 1))) hide |= GhostMesh.SOUTH;
                    if (solid.contains(key(dx - 1, dy, dz))) hide |= GhostMesh.WEST;
                    if (solid.contains(key(dx + 1, dy, dz))) hide |= GhostMesh.EAST;
                }
                mesh.addTextured((c & 0xFFFFFFFFFL) | ((long) pi << 36) | ((long) hide << 51));
                continue;
            }
            int color = color(status, pi, o, colors);
            boolean cullable = fullBox(status, pi, full);
            int f = 0x3F;
            if (cullable) {
                if (solid.contains(key(dx, dy - 1, dz))) f &= ~GhostMesh.DOWN;
                if (solid.contains(key(dx, dy + 1, dz))) f &= ~GhostMesh.UP;
                if (solid.contains(key(dx, dy, dz - 1))) f &= ~GhostMesh.NORTH;
                if (solid.contains(key(dx, dy, dz + 1))) f &= ~GhostMesh.SOUTH;
                if (solid.contains(key(dx - 1, dy, dz))) f &= ~GhostMesh.WEST;
                if (solid.contains(key(dx + 1, dy, dz))) f &= ~GhostMesh.EAST;
            }
            if (f == 0) continue;
            if (status == MISSING && full[pi] && shapes[pi] == null && colourIndex.size() < 0x7FFF) {
                if (o.range() == WHOLE && !o.verify() && candDist[k] > DETAIL_RANGE * DETAIL_RANGE)
                    color = ((color >>> 24) << 24) | FAR_COLOUR; // far: one plain ghost colour
                // A whole cube: queue its faces for merging.
                int ci = colourIndex.getOrDefault(color, -1);
                if (ci < 0) { ci = colourOf.size(); colourIndex.put(color, ci); colourOf.add(color); }
                if (faceCount + 6 > faces.length) faces = Arrays.copyOf(faces, faces.length * 2);
                for (int dir = 0; dir < 6; dir++) {
                    if ((f & (1 << dir)) == 0) continue;
                    int plane, u, v;
                    switch (dir) {
                        case 0, 1 -> { plane = dy + dir; u = dx; v = dz; }           // down, up
                        case 2, 3 -> { plane = dz + (dir - 2); u = dx; v = dy; }     // north, south
                        default -> { plane = dx + (dir - 4); u = dz; v = dy; }       // west, east
                    }
                    faces[faceCount++] = ((long) dir << 52) | ((long) plane << 39) | ((long) v << 27) | ((long) u << 15) | ci;
                }
                continue;
            }
            float x1, y1, z1, x2, y2, z2;
            if (status == WRONG || status == WRONG_STATE || status == EXTRA) {
                // Over the block that's there: a hair bigger so it shows on top of it.
                x1 = dx - 0.01f; y1 = dy - 0.01f; z1 = dz - 0.01f; x2 = dx + 1.01f; y2 = dy + 1.01f; z2 = dz + 1.01f;
            } else {
                float[] b = shapes[pi];
                float g = status == CORRECT ? 0.005f : 0f;
                if (b == null) { x1 = dx - g; y1 = dy - g; z1 = dz - g; x2 = dx + 1 + g; y2 = dy + 1 + g; z2 = dz + 1 + g; }
                else { x1 = dx + b[0] - g; y1 = dy + b[1] - g; z1 = dz + b[2] - g; x2 = dx + b[3] + g; y2 = dy + b[4] + g; z2 = dz + b[5] + g; }
            }
            mesh.box(x1, y1, z1, x2, y2, z2, color, f);
        }
        mergeFaces(mesh, faces, faceCount, colourOf);
        mesh.blocks = n;
        return mesh;
    }

    /**
     * Greedy merge, plane by plane: runs of the same colour along a row become one strip, and a strip exactly under
     * the same strip of the row before grows that rectangle instead of starting a new one.
     */
    private static void mergeFaces(GhostMesh mesh, long[] faces, int count, it.unimi.dsi.fastutil.ints.IntArrayList colourOf) {
        if (count == 0) return;
        Arrays.sort(faces, 0, count);
        // Open rectangles of the current plane: key u0 | u1 << 12 | colour << 24 -> {v0, lastV}.
        it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<int[]> open = new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>();
        long planeKey = -1;
        int i = 0;
        while (i < count) {
            long f = faces[i];
            long pk = f >>> 39; // dir and plane
            if (pk != planeKey) {
                flush(mesh, planeKey, open, Integer.MAX_VALUE, colourOf);
                planeKey = pk;
            }
            int v = (int) ((f >>> 27) & 0xFFF);
            // Close rectangles that didn't continue into the row before this one.
            flush(mesh, planeKey, open, v - 1, colourOf);
            // This row's runs.
            int j = i;
            while (j < count && (faces[j] >>> 27) == (f >>> 27)) {
                int u0 = (int) ((faces[j] >>> 15) & 0xFFF), ci = (int) (faces[j] & 0x7FFF), u1 = u0;
                int k = j + 1;
                while (k < count && (faces[k] >>> 27) == (f >>> 27) && (int) ((faces[k] >>> 15) & 0xFFF) == u1 + 1 && (int) (faces[k] & 0x7FFF) == ci) { u1++; k++; }
                long rk = u0 | ((long) u1 << 12) | ((long) ci << 24);
                int[] r = open.get(rk);
                if (r != null && r[1] == v - 1) r[1] = v;
                else {
                    if (r != null) emitRect(mesh, planeKey, rk, r, colourOf);
                    open.put(rk, new int[]{v, v});
                }
                j = k;
            }
            i = j;
        }
        flush(mesh, planeKey, open, Integer.MAX_VALUE, colourOf);
    }

    /** Emits and drops the open rectangles whose last row is before {@code beforeRow} (all of them for MAX_VALUE). */
    private static void flush(GhostMesh mesh, long planeKey, it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<int[]> open, int lastRowKept,
                              it.unimi.dsi.fastutil.ints.IntArrayList colourOf) {
        if (open.isEmpty()) return;
        var it = open.long2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            var e = it.next();
            int[] r = e.getValue();
            if (lastRowKept == Integer.MAX_VALUE || r[1] < lastRowKept) {
                emitRect(mesh, planeKey, e.getLongKey(), r, colourOf);
                it.remove();
            }
        }
    }

    private static void emitRect(GhostMesh mesh, long planeKey, long rk, int[] r, it.unimi.dsi.fastutil.ints.IntArrayList colourOf) {
        int dir = (int) (planeKey >>> 13), plane = (int) (planeKey & 0x1FFF);
        int u0 = (int) (rk & 0xFFF), u1 = (int) ((rk >>> 12) & 0xFFF) + 1, color = colourOf.getInt((int) (rk >>> 24));
        int v0 = r[0], v1 = r[1] + 1;
        switch (dir) {
            case 0 -> mesh.box(u0, plane, v0, u1, plane + 1, v1, color, GhostMesh.DOWN);
            case 1 -> mesh.box(u0, plane - 1, v0, u1, plane, v1, color, GhostMesh.UP);
            case 2 -> mesh.box(u0, v0, plane, u1, v1, plane + 1, color, GhostMesh.NORTH);
            case 3 -> mesh.box(u0, v0, plane - 1, u1, v1, plane, color, GhostMesh.SOUTH);
            case 4 -> mesh.box(plane, v0, u0, plane + 1, v1, u1, color, GhostMesh.WEST);
            default -> mesh.box(plane - 1, v0, u0, plane, v1, u1, color, GhostMesh.EAST);
        }
    }

    private static boolean fullBox(int status, int pi, boolean[] full) {
        return status != CORRECT && (status != MISSING || full[pi]);
    }

    private static long key(int dx, int dy, int dz) {
        if (dx < 0 || dy < 0 || dz < 0 || dx > 0xFFF || dy > 0xFFF || dz > 0xFFF) return -1;
        return (long) dx | ((long) dy << 12) | ((long) dz << 24);
    }

    private static int color(int status, int pi, Options o, int[] colors) {
        int a = Math.max(0, Math.min(255, o.ghostAlpha()));
        return switch (status) {
            case MISSING -> o.verify() ? withAlpha(o.missingColor(), a) : (a << 24) | colors[pi];
            case WRONG -> withAlpha(o.wrongColor(), Math.max(a, 0x70));
            case WRONG_STATE -> withAlpha(o.stateColor(), Math.max(a, 0x70));
            case EXTRA -> withAlpha(o.extraColor(), Math.max(a, 0x70));
            case CORRECT -> withAlpha(o.correctColor(), 0x30);
            default -> 0;
        };
    }

    private static int withAlpha(int rgb, int a) { return (a << 24) | (rgb & 0xFFFFFF); }
}

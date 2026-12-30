package net.evadeclient.schematic;

import net.evadeclient.EvadeClient;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * "Paste in singleplayer": puts a placement's blocks into your own world. Only ever on the game's built-in server
 * (singleplayer, or a world you opened to LAN, where you are the host), and only when your player there has
 * operator rights (cheats on), the same rights {@code /setblock} needs. The blocks are set on that server's own
 * thread, a slice per server tick, exactly as {@code /setblock} sets them (no neighbour updates, nothing dropped).
 * The last paste can be undone. On a multiplayer server this refuses before anything happens: nothing is ever sent
 * to a remote server.
 */
public final class SingleplayerPaste {
    /** Time the server may spend pasting each tick (it stays under one 50 ms tick, so the world keeps running). */
    private static final long TICK_BUDGET_NANOS = 30_000_000L;
    /** Blocks set between clock checks, and the least set each tick however slow the world is. */
    private static final int STEP = 2048;
    /** Most blocks a paste may change (and undo remembers). */
    public static final int MAX_BLOCKS = 10_000_000;

    /**
     * A paste streams straight from the schematic (a private copy of the placement, so moving it while it pastes
     * changes nothing); an undo replays what the paste replaced. Undo remembers each changed block as two ints, its
     * index in the schematic and the old block's id: 80 MB at the 10 million limit, nothing up front.
     */
    private static final class Job {
        final ResourceKey<Level> dim;
        final Placement snap;
        final boolean includeAir, undo;
        final Consumer<String> done;
        final long total;
        int[] idx, ids;
        int count;
        int cursor;
        long changed;

        Job(ResourceKey<Level> dim, Placement snap, boolean includeAir, boolean undo, long total, Consumer<String> done) {
            this.dim = dim; this.snap = snap; this.includeAir = includeAir; this.undo = undo; this.total = total; this.done = done;
        }
    }

    private static boolean registered;
    /** Server thread only. */
    private static final ArrayDeque<Job> jobs = new ArrayDeque<>();
    private static Job running;
    /** The finished paste that .schem undo would put back (its idx/ids hold the old blocks). */
    private static Job lastPaste;
    /** 0..1 while a paste or undo runs, else -1 (any thread may read it). */
    private static volatile double progress = -1;

    private SingleplayerPaste() {}

    /** Why pasting isn't possible right now, or null when it is (the operator check happens on the server). */
    public static String unavailableReason() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return "Join a world first.";
        IntegratedServer server = mc.getSingleplayerServer();
        if (!mc.hasSingleplayerServer() || server == null) return "Paste works only in your own singleplayer or LAN world, never on a server.";
        return null;
    }

    /** How far the running paste or undo is, 0..1, or -1 when none is running. */
    public static double progress() { return progress; }

    private static boolean wanted(int b, BlockState[] pal, boolean includeAir) {
        return b != 0 && pal[b] != null && (includeAir || !pal[b].isAir());
    }

    /**
     * Pastes the placement. {@code done} gets a short result line on the client thread. Returns false (and says why
     * through {@code done}) when it can't start.
     */
    public static boolean paste(Placement p, boolean includeAir, Consumer<String> done) {
        String why = unavailableReason();
        if (why != null) { done.accept(why); return false; }
        Minecraft mc = Minecraft.getInstance();
        Placement snap = new Placement(p.schematic, p.file, p.origin());
        snap.setMirror(p.mirror());
        snap.setRotation(p.rotation());
        BlockState[] pal = snap.placedPalette();
        long n = 0;
        for (short b : p.schematic.blocks) if (wanted(b, pal, includeAir)) n++;
        if (n > MAX_BLOCKS) {
            done.accept(String.format(java.util.Locale.ROOT, "That's too many blocks to paste at once (%,d; the most is %,d).", n, MAX_BLOCKS));
            return false;
        }
        if (n == 0) { done.accept("There's nothing to paste."); return false; }
        if (n > 1_000_000) done.accept(String.format(java.util.Locale.ROOT, "Pasting %,d blocks...", n));
        submit(mc, new Job(mc.level.dimension(), snap, includeAir, false, n, done));
        return true;
    }

    /** Puts back what the last paste replaced. */
    public static void undo(Consumer<String> done) {
        String why = unavailableReason();
        if (why != null) { done.accept(why); return; }
        Minecraft mc = Minecraft.getInstance();
        submit(mc, new Job(mc.level.dimension(), null, false, true, 0, done));
    }

    private static void submit(Minecraft mc, Job job) {
        MinecraftServer server = mc.getSingleplayerServer();
        UUID me = mc.player.getUUID();
        Consumer<String> reply = msg -> mc.execute(() -> job.done.accept(msg));
        server.execute(() -> {
            ensureRegistered();
            ServerPlayer player = server.getPlayerList().getPlayer(me);
            if (player == null || !player.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS))) {
                reply.accept("Paste needs cheats on in this world (the same rights /setblock needs).");
                return;
            }
            if (job.undo && (lastPaste == null || lastPaste.count == 0)) {
                reply.accept("There's no paste to undo.");
                return;
            }
            jobs.add(new Job(job.dim, job.snap, job.includeAir, job.undo, job.total, reply));
        });
    }

    private static void ensureRegistered() {
        if (registered) return;
        registered = true;
        ServerTickEvents.END_SERVER_TICK.register(SingleplayerPaste::tick);
        // A new world starts with no queue and nothing to undo.
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPED.register(s -> {
            jobs.clear();
            running = null;
            lastPaste = null;
            progress = -1;
        });
    }

    private static void tick(MinecraftServer server) {
        if (running == null) {
            Job next = jobs.poll();
            if (next == null) return;
            if (next.undo) {
                Job from = lastPaste;
                if (from == null || from.count == 0) { next.done.accept("There's no paste to undo."); return; }
                lastPaste = null;
                // The undo replays the paste's record of old blocks, newest last is fine: each index appears once.
                Job u = new Job(from.dim, from.snap, false, true, from.count, next.done);
                u.idx = from.idx; u.ids = from.ids; u.count = from.count;
                next = u;
            } else {
                int first = (int) Math.min(next.total, 1 << 16);
                next.idx = new int[first];
                next.ids = new int[first];
            }
            running = next;
            progress = 0;
        }
        Job job = running;
        ServerLevel world = server.getLevel(job.dim);
        if (world == null) {
            running = null;
            progress = -1;
            job.done.accept("That world isn't loaded any more.");
            return;
        }
        boolean finished;
        try {
            finished = job.undo ? stepUndo(job, world) : stepPaste(job, world);
        } catch (RuntimeException | OutOfMemoryError e) {
            EvadeClient.LOG.warn("Schematic paste stopped", e);
            running = null;
            progress = -1;
            // What is still to be put back stays, so .schem undo can finish it (an undo works from the end of the record).
            if (job.undo) job.count -= job.cursor;
            if (job.count > 0) lastPaste = job;
            job.done.accept((job.undo ? "Undo" : "Paste") + " stopped after an error: " + e.getClass().getSimpleName()
                    + (job.count == 0 ? "" : job.undo ? ". Use .schem undo to put back the rest." : ". Use .schem undo to put back what it changed."));
            return;
        }
        if (!finished) return;
        running = null;
        progress = -1;
        if (job.undo) {
            job.done.accept(String.format(java.util.Locale.ROOT, "Undone: %,d blocks put back.", job.count));
        } else {
            if (job.count > 0) lastPaste = job;
            // Trim the record to what was used, so a big paste doesn't keep spare room.
            if (job.idx.length - job.count > 4096) { job.idx = Arrays.copyOf(job.idx, job.count); job.ids = Arrays.copyOf(job.ids, job.count); }
            job.done.accept(String.format(java.util.Locale.ROOT, "Pasted: %,d blocks changed. Use .schem undo to put them back.", job.changed));
        }
    }

    /** Sets blocks from the cursor on, until the tick's time is used. True when the whole schematic is done. */
    private static boolean stepPaste(Job job, ServerLevel world) {
        Placement snap = job.snap;
        Schematic s = snap.schematic;
        short[] blocks = s.blocks;
        BlockState[] pal = snap.placedPalette();
        BlockPos o = snap.origin();
        int sx = s.sizeX, sz = s.sizeZ, len = blocks.length;
        int[] xz = new int[2];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        long t0 = System.nanoTime();
        int i = job.cursor, done = 0;
        while (i < len) {
            int b = blocks[i];
            if (wanted(b, pal, job.includeAir)) {
                int lx = i % sx, rest = i / sx, lz = rest % sz, ly = rest / sz;
                snap.placedXZ(lx, lz, xz);
                m.set(o.getX() + xz[0], o.getY() + ly, o.getZ() + xz[1]);
                if (world.isInWorldBounds(m)) {
                    BlockState before = world.getBlockState(m);
                    BlockState after = pal[b];
                    if (before != after) {
                        if (job.count == job.idx.length) grow(job);
                        job.idx[job.count] = i;
                        job.ids[job.count++] = Block.getId(before);
                        world.setBlock(m, after, Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
                        job.changed++;
                    }
                }
                if (++done % STEP == 0 && System.nanoTime() - t0 > TICK_BUDGET_NANOS) { i++; break; }
            }
            i++;
        }
        job.cursor = i;
        progress = len == 0 ? 1 : (double) i / len;
        return i >= len;
    }

    private static boolean stepUndo(Job job, ServerLevel world) {
        Placement snap = job.snap;
        int sx = snap.schematic.sizeX, sz = snap.schematic.sizeZ;
        BlockPos o = snap.origin();
        int[] xz = new int[2];
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        long t0 = System.nanoTime();
        int k = job.cursor;
        // Backwards, so the last block changed is the first put back.
        int left = job.count - k;
        while (left > 0) {
            int at = left - 1;
            int i = job.idx[at];
            int lx = i % sx, rest = i / sx, lz = rest % sz, ly = rest / sz;
            snap.placedXZ(lx, lz, xz);
            m.set(o.getX() + xz[0], o.getY() + ly, o.getZ() + xz[1]);
            world.setBlock(m, Block.stateById(job.ids[at]), Block.UPDATE_CLIENTS | Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
            left--;
            k++;
            if (k % STEP == 0 && System.nanoTime() - t0 > TICK_BUDGET_NANOS) break;
        }
        job.cursor = k;
        progress = job.count == 0 ? 1 : (double) k / job.count;
        return left == 0;
    }

    private static void grow(Job job) {
        int n = (int) Math.min(Math.max(job.total, 1L), Math.max(job.idx.length + 1L, job.idx.length * 3L / 2));
        job.idx = Arrays.copyOf(job.idx, n);
        job.ids = Arrays.copyOf(job.ids, n);
    }

    /** Whether a paste or undo is still running (for tests). */
    public static boolean busy() { return running != null || !jobs.isEmpty(); }
}

package net.evadeclient.util;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Chunk coordinates, the same on every version (ChunkPos became a record in 26.x; that build has its own copy). */
public final class Chunks {
    private Chunks() {}

    public static int x(ChunkPos p) { return p.x; }
    public static int z(ChunkPos p) { return p.z; }
    public static ChunkPos of(BlockPos pos) { return new ChunkPos(pos); }
}

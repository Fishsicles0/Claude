package net.evadeclient.older;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The block being looked at and its outline (1.21.9 and newer collect this for the whole frame). */
public record BlockOutlineRenderState(BlockPos pos, VoxelShape shape) {}

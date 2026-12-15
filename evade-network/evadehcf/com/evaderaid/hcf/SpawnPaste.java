package com.evaderaid.hcf;

import com.sk89q.worldedit.EditSession;
import com.sk89q.worldedit.WorldEdit;
import com.sk89q.worldedit.bukkit.BukkitAdapter;
import com.sk89q.worldedit.extent.clipboard.Clipboard;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormat;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardFormats;
import com.sk89q.worldedit.extent.clipboard.io.ClipboardReader;
import com.sk89q.worldedit.function.mask.AbstractMask;
import com.sk89q.worldedit.function.mask.Mask;
import com.sk89q.worldedit.function.operation.Operations;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.math.Vector2;
import com.sk89q.worldedit.function.mask.BlockTypeMask;
import com.sk89q.worldedit.function.mask.Masks;
import com.sk89q.worldedit.regions.CuboidRegion;
import com.sk89q.worldedit.regions.CylinderRegion;
import com.sk89q.worldedit.world.block.BlockState;
import com.sk89q.worldedit.world.block.BlockTypes;
import java.util.HashMap;
import java.util.Map;
import com.sk89q.worldedit.session.ClipboardHolder;
import org.bukkit.World;

import java.io.File;
import java.io.FileInputStream;

/** Pastes the spawn schematic from the jar with FAWE. Kept apart so EvadeHCF still loads without FAWE. */
final class SpawnPaste {
    private SpawnPaste() {
    }

    /** Only columns that hold part of the build are pasted, so the empty corners of the box don't carve holes. */
    static final class Footprint extends AbstractMask {
        final boolean[][] cols;
        final int mx, mz;

        Footprint(boolean[][] cols, int mx, int mz) {
            this.cols = cols;
            this.mx = mx;
            this.mz = mz;
        }

        @Override
        public boolean test(BlockVector3 v) {
            int x = v.x() - mx, z = v.z() - mz;
            return x >= 0 && z >= 0 && x < cols.length && z < cols[0].length && cols[x][z];
        }

        public Mask copy() {
            return this;
        }
    }

    /**
     * Pastes with the schematic's origin on (x, y, z). Returns {minX, minY, minZ, maxX, maxY, maxZ} in the world and
     * puts the columns the build uses (indexed from minX/minZ) in foot[0], or returns null.
     */
    static int[] paste(EvadeHCF plugin, World w, String resource, int x, int y, int z, boolean[][][] foot) {
        try {
            File f = new File(plugin.getDataFolder(), resource);
            if (!f.exists() && plugin.getResource(resource) != null) plugin.saveResource(resource, false);
            if (!f.exists()) return null;
            ClipboardFormat fmt = ClipboardFormats.findByFile(f);
            if (fmt == null) return null;
            Clipboard clip;
            try (ClipboardReader r = fmt.getReader(new FileInputStream(f))) {
                clip = r.read();
            }
            BlockVector3 lo = clip.getRegion().getMinimumPoint(), hi = clip.getRegion().getMaximumPoint();
            int W = hi.x() - lo.x() + 1, L = hi.z() - lo.z() + 1;
            boolean[][] cols = new boolean[W][L];
            for (int i = 0; i < W; i++)
                for (int k = 0; k < L; k++)
                    for (int j = hi.y(); j >= lo.y(); j--)
                        if (!clip.getBlock(BlockVector3.at(lo.x() + i, j, lo.z() + k)).getBlockType().getMaterial().isAir()) {
                            cols[i][k] = true;
                            break;
                        }
            try (EditSession es = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(w))) {
                Operations.complete(new ClipboardHolder(clip).createPaste(es)
                        .to(BlockVector3.at(x, y, z)).ignoreAirBlocks(false).copyEntities(false)
                        .maskSource(new Footprint(cols, lo.x(), lo.z())).build());
            }
            BlockVector3 min = lo.subtract(clip.getOrigin()).add(x, y, z);
            BlockVector3 max = hi.subtract(clip.getOrigin()).add(x, y, z);
            if (foot != null) foot[0] = cols;
            plugin.getLogger().info("Pasted " + resource + " (" + fmt.getName() + ", " + clip.getDimensions() + ") at " + x + "," + y + "," + z + ".");
            return new int[]{min.x(), min.y(), min.z(), max.x(), max.y(), max.z()};
        } catch (Throwable t) {
            plugin.getLogger().warning("Couldn't paste " + resource + ": " + t);
            return null;
        }
    }

    /**
     * Pastes only the part of a schematic inside {x0,x1,z0,z1,yMax} (counted from its minimum corner), skips its air,
     * and never replaces a block that is already in the world. Returns the number of the clipboard's columns used.
     */
    /** Puts part of a schematic back exactly as it was, air included: crop is {x0, x1, z0, z1, y0, y1} in schematic indexes. */
    static boolean restore(EvadeHCF plugin, World w, String resource, int x, int y, int z, int[] crop) {
        try {
            File f = new File(plugin.getDataFolder(), resource);
            if (!f.exists() && plugin.getResource(resource) != null) plugin.saveResource(resource, false);
            if (!f.exists()) return false;
            ClipboardFormat fmt = ClipboardFormats.findByFile(f);
            if (fmt == null) return false;
            Clipboard clip;
            try (ClipboardReader r = fmt.getReader(new FileInputStream(f))) {
                clip = r.read();
            }
            BlockVector3 lo = clip.getRegion().getMinimumPoint();
            Mask src = new AbstractMask() {
                @Override
                public boolean test(BlockVector3 v) {
                    int i = v.x() - lo.x(), j = v.y() - lo.y(), k = v.z() - lo.z();
                    return i >= crop[0] && i <= crop[1] && k >= crop[2] && k <= crop[3] && j >= crop[4] && j <= crop[5];
                }

                public Mask copy() {
                    return this;
                }
            };
            try (EditSession es = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(w))) {
                Operations.complete(new ClipboardHolder(clip).createPaste(es)
                        .to(BlockVector3.at(x, y, z)).ignoreAirBlocks(false).copyEntities(false)
                        .maskSource(src).build());
            }
            plugin.getLogger().info("Restored part of " + resource + ".");
            return true;
        } catch (Throwable ex) {
            plugin.getLogger().warning("Restore of " + resource + " failed: " + ex);
            return false;
        }
    }

    /**
     * X17 map swap: empties the box (x1,y1,z1)-(x2,y2,z2), then pastes the whole schematic, air included, so its
     * minimum corner lands on (mx,my,mz). Returns a summary, or null if the file is missing or FAWE fails.
     */
    static String swapMap(EvadeHCF plugin, World w, String resource, int[] clear, int mx, int my, int mz) {
        try {
            File f = new File(plugin.getDataFolder(), resource);
            if (!f.exists()) return null;
            ClipboardFormat fmt = ClipboardFormats.findByFile(f);
            if (fmt == null) return null;
            Clipboard clip;
            try (ClipboardReader r = fmt.getReader(new FileInputStream(f))) {
                clip = r.read();
            }
            BlockVector3 lo = clip.getRegion().getMinimumPoint(), o = clip.getOrigin();
            BlockVector3 to = BlockVector3.at(mx - (lo.x() - o.x()), my - (lo.y() - o.y()), mz - (lo.z() - o.z()));
            try (EditSession es = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(w))) {
                es.setBlocks((com.sk89q.worldedit.regions.Region) new com.sk89q.worldedit.regions.CuboidRegion(BlockVector3.at(clear[0], clear[1], clear[2]),
                        BlockVector3.at(clear[3], clear[4], clear[5])), com.sk89q.worldedit.world.block.BlockTypes.AIR.getDefaultState());
                Operations.complete(new ClipboardHolder(clip).createPaste(es).to(to).ignoreAirBlocks(false).copyEntities(false).build());
            }
            return resource + " " + clip.getDimensions() + " min corner " + mx + "," + my + "," + mz;
        } catch (Throwable t) {
            plugin.getLogger().warning("Map swap to " + resource + " failed: " + t);
            return null;
        }
    }

    static boolean pasteInto(EvadeHCF plugin, World w, String resource, int x, int y, int z, int[] crop) {
        try {
            File f = new File(plugin.getDataFolder(), resource);
            if (!f.exists() && plugin.getResource(resource) != null) plugin.saveResource(resource, false);
            if (!f.exists()) return false;
            ClipboardFormat fmt = ClipboardFormats.findByFile(f);
            if (fmt == null) return false;
            Clipboard clip;
            try (ClipboardReader r = fmt.getReader(new FileInputStream(f))) {
                clip = r.read();
            }
            BlockVector3 lo = clip.getRegion().getMinimumPoint();
            Mask src = new AbstractMask() {
                @Override
                public boolean test(BlockVector3 v) {
                    int i = v.x() - lo.x(), j = v.y() - lo.y(), k = v.z() - lo.z();
                    return i >= crop[0] && i <= crop[1] && k >= crop[2] && k <= crop[3] && j <= crop[4];
                }

                public Mask copy() {
                    return this;
                }
            };
            try (EditSession es = WorldEdit.getInstance().newEditSession(BukkitAdapter.adapt(w))) {
                es.setMask(Masks.negate(new com.sk89q.worldedit.function.mask.ExistingBlockMask(es)));
                Operations.complete(new ClipboardHolder(clip).createPaste(es)
                        .to(BlockVector3.at(x, y, z)).ignoreAirBlocks(true).copyEntities(false)
                        .maskSource(src).build());
            }
            plugin.getLogger().info("Pasted " + resource + " (" + fmt.getName() + ", " + clip.getDimensions() + ") into " + x + "," + y + "," + z + ".");
            return true;
        } catch (Throwable t) {
            plugin.getLogger().warning("Couldn't paste " + resource + ": " + t);
            return false;
        }
    }

    private static int mode(Map<Integer, Integer> m, int def) {
        int best = def, n = -1;
        for (Map.Entry<Integer, Integer> e : m.entrySet()) if (e.getValue() > n) {
            n = e.getValue();
            best = e.getKey();
        }
        return best;
    }

    /**
     * Flattens the land around the pasted spawn to the height its edges sit at, out to radius, and runs flat roads
     * north, south, east and west to the border. The spawn's own columns are never touched. Returns a summary or null.
     */
    static String flatten(EvadeHCF plugin, World w, String resource, int x, int y, int z, int radius, int border) {
        try {
            File f = new File(plugin.getDataFolder(), resource);
            ClipboardFormat fmt = ClipboardFormats.findByFile(f);
            if (fmt == null) return null;
            Clipboard clip;
            try (ClipboardReader r = fmt.getReader(new FileInputStream(f))) {
                clip = r.read();
            }
            BlockVector3 lo = clip.getRegion().getMinimumPoint(), hi = clip.getRegion().getMaximumPoint(), o = clip.getOrigin();
            int W = hi.x() - lo.x() + 1, L = hi.z() - lo.z() + 1;
            boolean[][] cols = new boolean[W][L];
            int[][] top = new int[W][L];
            BlockState[][] topState = new BlockState[W][L];
            for (int i = 0; i < W; i++)
                for (int k = 0; k < L; k++)
                    for (int j = hi.y(); j >= lo.y(); j--) {
                        BlockState s = clip.getBlock(BlockVector3.at(lo.x() + i, j, lo.z() + k));
                        if (!s.getBlockType().getMaterial().isAir()) {
                            cols[i][k] = true;
                            top[i][k] = j - o.y() + y;
                            topState[i][k] = s;
                            break;
                        }
                    }
            int mx = lo.x() - o.x() + x, mz = lo.z() - o.z() + z; // world x/z of cols[0][0]
            // the ground height: the most common top height along the outside edge of the build
            Map<Integer, Integer> edge = new HashMap<>();
            for (int i = 0; i < W; i++)
                for (int k = 0; k < L; k++) {
                    if (!cols[i][k]) continue;
                    boolean out = i == 0 || k == 0 || i == W - 1 || k == L - 1 || !cols[i - 1][k] || !cols[i + 1][k] || !cols[i][k - 1] || !cols[i][k + 1];
                    if (out) edge.merge(top[i][k], 1, Integer::sum);
                }
            int floor = mode(edge, y);
            // where the build ends along each axis, and what its road there is made of
            int east = Integer.MIN_VALUE, west = Integer.MAX_VALUE, south = Integer.MIN_VALUE, north = Integer.MAX_VALUE;
            Map<BlockState, Integer> roadMat = new HashMap<>();
            for (int off = -3; off <= 3; off++) {
                int k = z + off - mz, i = x + off - mx;
                for (int a = 0; a < W; a++)
                    if (k >= 0 && k < L && cols[a][k]) {
                        east = Math.max(east, mx + a);
                        west = Math.min(west, mx + a);
                    }
                for (int b = 0; b < L; b++)
                    if (i >= 0 && i < W && cols[i][b]) {
                        south = Math.max(south, mz + b);
                        north = Math.min(north, mz + b);
                    }
            }
            for (int off = -3; off <= 3; off++) {
                int[][] ends = {{east, z + off}, {west, z + off}, {x + off, south}, {x + off, north}};
                for (int[] e : ends) {
                    int i = e[0] - mx, k = e[1] - mz;
                    if (i < 0 || k < 0 || i >= W || k >= L || !cols[i][k] || topState[i][k] == null) continue;
                    if (!topState[i][k].getBlockType().getMaterial().isFullCube()) continue;
                    roadMat.merge(topState[i][k], 1, Integer::sum);
                }
            }
            BlockState road = BlockTypes.STONE_BRICKS.getDefaultState();
            int rn = 0;
            for (Map.Entry<BlockState, Integer> e : roadMat.entrySet()) if (e.getValue() > rn) {
                rn = e.getValue();
                road = e.getKey();
            }
            com.sk89q.worldedit.world.World ww = BukkitAdapter.adapt(w);
            int maxY = Math.min(w.getMaxHeight() - 1, floor + 120), minY = Math.max(w.getMinHeight(), floor - 40);
            Mask fp = new Footprint(cols, mx, mz);
            long changed;
            try (EditSession es = WorldEdit.getInstance().newEditSessionBuilder().world(ww).maxBlocks(-1).build()) {
                es.setMask(Masks.negate(fp));
                BlockVector3 c = BlockVector3.at(x, floor, z);
                Vector2 rad = Vector2.at(radius, radius);
                es.setBlocks((com.sk89q.worldedit.regions.Region) new CylinderRegion(ww, c, rad, floor + 1, maxY), (com.sk89q.worldedit.function.pattern.Pattern) BlockTypes.AIR.getDefaultState());
                es.setBlocks((com.sk89q.worldedit.regions.Region) new CylinderRegion(ww, c, rad, floor, floor), (com.sk89q.worldedit.function.pattern.Pattern) BlockTypes.GRASS_BLOCK.getDefaultState());
                es.setBlocks((com.sk89q.worldedit.regions.Region) new CylinderRegion(ww, c, rad, floor - 3, floor - 1), (com.sk89q.worldedit.function.pattern.Pattern) BlockTypes.DIRT.getDefaultState());
                BlockTypeMask holes = new BlockTypeMask(es, BlockTypes.AIR, BlockTypes.CAVE_AIR, BlockTypes.WATER, BlockTypes.LAVA);
                es.replaceBlocks(new CylinderRegion(ww, c, rad, minY, floor - 4), holes, (com.sk89q.worldedit.function.pattern.Pattern) BlockTypes.STONE.getDefaultState());
                // roads: 7 wide, a clear corridor 11 wide above them, solid underneath
                int[][] dirs = {{east + 1, border, z, z}, {-border, west - 1, z, z}, {x, x, south + 1, border}, {x, x, -border, north - 1}};
                for (int[] dd : dirs) {
                    boolean alongX = dd[2] == dd[3];
                    int x1 = dd[0], x2 = dd[1], z1 = dd[2], z2 = dd[3];
                    BlockVector3 a = alongX ? BlockVector3.at(x1, 0, z - 5) : BlockVector3.at(x - 5, 0, z1);
                    BlockVector3 b = alongX ? BlockVector3.at(x2, 0, z + 5) : BlockVector3.at(x + 5, 0, z2);
                    BlockVector3 a3 = alongX ? BlockVector3.at(x1, 0, z - 3) : BlockVector3.at(x - 3, 0, z1);
                    BlockVector3 b3 = alongX ? BlockVector3.at(x2, 0, z + 3) : BlockVector3.at(x + 3, 0, z2);
                    es.setBlocks((com.sk89q.worldedit.regions.Region) new CuboidRegion(ww, a.withY(floor + 1), b.withY(Math.min(maxY, floor + 40))), (com.sk89q.worldedit.function.pattern.Pattern) BlockTypes.AIR.getDefaultState());
                    es.setBlocks((com.sk89q.worldedit.regions.Region) new CuboidRegion(ww, a.withY(floor), b.withY(floor)), (com.sk89q.worldedit.function.pattern.Pattern) BlockTypes.GRASS_BLOCK.getDefaultState());
                    es.setBlocks((com.sk89q.worldedit.regions.Region) new CuboidRegion(ww, a3.withY(floor), b3.withY(floor)), (com.sk89q.worldedit.function.pattern.Pattern) road);
                    es.replaceBlocks(new CuboidRegion(ww, a.withY(minY), b.withY(floor - 1)), holes, (com.sk89q.worldedit.function.pattern.Pattern) BlockTypes.STONE.getDefaultState());
                }
                changed = es.getBlockChangeCount();
            }
            return "Flattened r" + radius + " around spawn at y" + floor + " and laid " + road.getBlockType().id() + " roads to " + border
                    + " (" + changed + " blocks). Build edges: N" + north + " S" + south + " W" + west + " E" + east + ".";
        } catch (Throwable t) {
            plugin.getLogger().warning("Couldn't flatten: " + t);
            return null;
        }
    }

    /**
     * Clears everything outside the square |x|,|z| <= inner out to outer (the four arms of the spawn build) down to flat
     * grass at floor, and runs the flat road from the edge of the square straight out to the border.
     */
    static String clearArms(EvadeHCF plugin, World w, int inner, int outer, int floor, int border, BlockState road) {
        try {
            com.sk89q.worldedit.world.World ww = BukkitAdapter.adapt(w);
            int maxY = Math.min(w.getMaxHeight() - 1, floor + 120), minY = Math.max(w.getMinHeight(), floor - 40);
            com.sk89q.worldedit.function.pattern.Pattern air = BlockTypes.AIR.getDefaultState(), grass = BlockTypes.GRASS_BLOCK.getDefaultState(),
                    dirt = BlockTypes.DIRT.getDefaultState(), stone = BlockTypes.STONE.getDefaultState();
            int a = inner + 1, b = outer;
            int[][] boxes = {{-b, b, -b, -a}, {-b, b, a, b}, {-b, -a, -inner, inner}, {a, b, -inner, inner}}; // N, S, W, E
            long changed;
            try (EditSession es = WorldEdit.getInstance().newEditSessionBuilder().world(ww).maxBlocks(-1).build()) {
                BlockTypeMask holes = new BlockTypeMask(es, BlockTypes.AIR, BlockTypes.CAVE_AIR, BlockTypes.WATER, BlockTypes.LAVA);
                for (int[] bx : boxes) {
                    BlockVector3 lo = BlockVector3.at(bx[0], 0, bx[2]), hi = BlockVector3.at(bx[1], 0, bx[3]);
                    es.setBlocks((com.sk89q.worldedit.regions.Region) new CuboidRegion(ww, lo.withY(floor + 1), hi.withY(maxY)), air);
                    es.setBlocks((com.sk89q.worldedit.regions.Region) new CuboidRegion(ww, lo.withY(floor), hi.withY(floor)), grass);
                    es.setBlocks((com.sk89q.worldedit.regions.Region) new CuboidRegion(ww, lo.withY(floor - 3), hi.withY(floor - 1)), dirt);
                    es.replaceBlocks(new CuboidRegion(ww, lo.withY(minY), hi.withY(floor - 4)), holes, stone);
                }
                // the four roads, 7 wide, from the edge of the square to the border
                int[][] roads = {{-3, 3, -border, -a}, {-3, 3, a, border}, {-border, -a, -3, 3}, {a, border, -3, 3}};
                for (int[] r : roads)
                    es.setBlocks((com.sk89q.worldedit.regions.Region) new CuboidRegion(ww, BlockVector3.at(r[0], floor, r[2]), BlockVector3.at(r[1], floor, r[3])),
                            (com.sk89q.worldedit.function.pattern.Pattern) road);
                changed = es.getBlockChangeCount();
            }
            return "Cleared the four outer spawn sections (|x| or |z| " + a + " to " + b + ") to grass at y" + floor + " and ran the roads out to " + border + " (" + changed + " blocks).";
        } catch (Throwable t) {
            plugin.getLogger().warning("Couldn't clear the spawn arms: " + t);
            return null;
        }
    }
}
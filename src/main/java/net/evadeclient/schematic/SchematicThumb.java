package net.evadeclient.schematic;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;

/**
 * A small map of a placed schematic seen from above, like a vanilla map: each cell is the colour of the top block in
 * its column, lighter the higher it stands and darker where it drops away from its northern neighbour. Turned and
 * mirrored with the placement. Cells cover {@link #step} blocks each, so it is at most {@code max} cells a side.
 */
public final class SchematicThumb {
    public final int w, h, step;
    /** ARGB per cell, row by row (north to south); 0 where the column is empty. */
    public final int[] argb;
    private final Object key;

    private SchematicThumb(int w, int h, int step, int[] argb, Object key) {
        this.w = w;
        this.h = h;
        this.step = step;
        this.argb = argb;
        this.key = key;
    }

    /** Whether this thumbnail still shows {@code p} as placed now (same file, turn and mirror). */
    public boolean matches(Placement p) { return key.equals(keyOf(p)); }

    private static Object keyOf(Placement p) { return java.util.List.of(System.identityHashCode(p.schematic), p.rotation(), p.mirror()); }

    public static SchematicThumb of(Placement p, int max) {
        int sx = p.sizeX(), sz = p.sizeZ(), sy = p.sizeY();
        int step = Math.max(1, (int) Math.ceil(Math.max(sx, sz) / (double) max));
        int w = Math.max(1, (sx + step - 1) / step), h = Math.max(1, (sz + step - 1) / step);
        int[] out = new int[w * h];
        int[] top = new int[w * h];
        int[] l = new int[2];
        Schematic s = p.schematic;
        BlockState[] pal = p.placedPalette();
        int[] colourOf = new int[pal.length];
        for (int i = 1; i < pal.length; i++) {
            BlockState st = pal[i];
            if (st == null || st.isAir()) continue;
            int c;
            try {
                MapColor mc = st.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                c = mc == null || mc == MapColor.NONE || mc.col == 0 ? 0x9AA4B0 : mc.col;
            } catch (RuntimeException e) {
                c = 0x9AA4B0;
            }
            colourOf[i] = c | 0xFF000000;
        }
        for (int v = 0; v < h; v++) {
            for (int u = 0; u < w; u++) {
                int dx = Math.min(sx - 1, u * step + step / 2), dz = Math.min(sz - 1, v * step + step / 2);
                p.localXZ(dx, dz, l);
                int c = 0, y = -1;
                for (int yy = sy - 1; yy >= 0; yy--) {
                    int pi = s.paletteAt(l[0], yy, l[1]);
                    if (pi != 0 && colourOf[pi] != 0) { c = colourOf[pi]; y = yy; break; }
                }
                out[v * w + u] = c;
                top[v * w + u] = y;
            }
        }
        // Map-style relief: higher than the cell to the north is lighter, lower is darker; plus a gentle height lift.
        for (int v = 0; v < h; v++)
            for (int u = 0; u < w; u++) {
                int i = v * w + u, c = out[i];
                if (c == 0) continue;
                int north = v > 0 ? top[i - w] : top[i];
                float f = 0.78f + 0.22f * (top[i] + 1f) / Math.max(1, sy);
                if (north >= 0 && top[i] > north) f *= 1.12f;
                else if (north >= 0 && top[i] < north) f *= 0.82f;
                out[i] = shade(c, f);
            }
        return new SchematicThumb(w, h, step, out, keyOf(p));
    }

    private static int shade(int argb, float f) {
        int r = Math.min(255, (int) (((argb >> 16) & 0xFF) * f)), g = Math.min(255, (int) (((argb >> 8) & 0xFF) * f)),
                b = Math.min(255, (int) ((argb & 0xFF) * f));
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}

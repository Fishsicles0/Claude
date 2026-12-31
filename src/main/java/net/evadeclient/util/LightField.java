package net.evadeclient.util;

import java.util.Arrays;

/**
 * The light one glowing thing spreads around itself (Dynamic Lights): a cube of block light levels, 0 to 15, for the
 * blocks around it. Light only reaches blocks it can travel to through open space, so a torch never lights the room
 * behind a wall. Immutable once built: chunk builders on other threads read it while the next one is being made.
 */
public final class LightField {
    /** How far the light goes, in blocks, and the size of the cube that holds it. */
    public static final int R = 8, SIZE = 2 * R + 1, CELLS = SIZE * SIZE * SIZE;
    /** How the light falls off: slowly at first, so the ground at your feet is as bright as under a placed torch. */
    private static final double CURVE = 1.6;
    /** Light has to get there in this many steps: around a corner is fine, all the way round a wall isn't. */
    private static final int MAX_STEPS = 12;
    private static final int[] DX = {1, -1, 0, 0, 0, 0}, DY = {0, 0, 1, -1, 0, 0}, DZ = {0, 0, 0, 0, 1, -1};

    /** Whether light can't pass a block (a full, solid one). */
    @FunctionalInterface public interface Solid { boolean at(int x, int y, int z); }

    /** The lowest corner of the cube. */
    public final int minX, minY, minZ;
    private final byte[] light = new byte[CELLS];

    private LightField(int cx, int cy, int cz) {
        minX = cx - R;
        minY = cy - R;
        minZ = cz - R;
    }

    static int index(int x, int y, int z) { return (y * SIZE + z) * SIZE + x; }

    /** Which blocks light starting in block {@code cx, cy, cz} can get to: one byte per cell, 1 for reached. */
    public static byte[] reach(int cx, int cy, int cz, Solid solid) {
        byte[] seen = new byte[CELLS]; // 0 unknown, 1 reached, 2 solid
        int[] queue = new int[CELLS];
        int head = 0, tail = 0;
        int start = index(R, R, R);
        seen[start] = 1;
        queue[tail++] = start;
        for (int step = 0; step < MAX_STEPS && head < tail; step++) {
            for (int end = tail; head < end; head++) {
                int i = queue[head], x = i % SIZE, z = i / SIZE % SIZE, y = i / (SIZE * SIZE);
                for (int d = 0; d < 6; d++) {
                    int nx = x + DX[d], ny = y + DY[d], nz = z + DZ[d];
                    if (nx < 0 || ny < 0 || nz < 0 || nx >= SIZE || ny >= SIZE || nz >= SIZE) continue;
                    int n = index(nx, ny, nz);
                    if (seen[n] != 0) continue;
                    if (solid.at(cx - R + nx, cy - R + ny, cz - R + nz)) { seen[n] = 2; continue; }
                    seen[n] = 1;
                    queue[tail++] = n;
                }
            }
        }
        for (int i = 0; i < CELLS; i++) if (seen[i] == 2) seen[i] = 0;
        return seen;
    }

    /** The light of a source of {@code level} (0-15) at {@code x, y, z}, over the cells {@link #reach} found from its block. */
    public static LightField of(double x, double y, double z, double level, byte[] reach) {
        int cx = floor(x), cy = floor(y), cz = floor(z);
        LightField f = new LightField(cx, cy, cz);
        double radius = Math.min(R, 1 + level / 2);
        int i = 0;
        for (int iy = 0; iy < SIZE; iy++) {
            double dy = f.minY + iy + 0.5 - y;
            for (int iz = 0; iz < SIZE; iz++) {
                double dz = f.minZ + iz + 0.5 - z, dyz = dy * dy + dz * dz;
                for (int ix = 0; ix < SIZE; ix++, i++) {
                    if (reach[i] == 0) continue;
                    double dx = f.minX + ix + 0.5 - x;
                    double d = Math.sqrt(dyz + dx * dx) / radius;
                    if (d >= 1) continue;
                    f.light[i] = (byte) Math.min(15, Math.round(level * (1 - Math.pow(d, CURVE))));
                }
            }
        }
        return f;
    }

    private static int floor(double v) { return (int) Math.floor(v); }

    /** The light this gives block {@code x, y, z}, 0 outside its reach. */
    public int at(int x, int y, int z) {
        int ix = x - minX, iy = y - minY, iz = z - minZ;
        return (ix | iy | iz) < 0 || ix >= SIZE || iy >= SIZE || iz >= SIZE ? 0 : light[index(ix, iy, iz)];
    }

    /** Whether both light the same blocks equally (nothing to redraw). */
    public boolean same(LightField o) {
        return o != null && minX == o.minX && minY == o.minY && minZ == o.minZ && Arrays.equals(light, o.light);
    }
}

package net.evadeclient.server;

import java.io.ByteArrayOutputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * The block stream of a server paste (shared, byte for byte, with the Evade Server API plugin's copy): the placed
 * box's palette indices in x, then z, then y order (bottom layer first), as runs of {@code varint length, varint index}
 * (index 0 = leave that spot alone), deflated. No Minecraft classes, so the plugin can use the same code.
 */
public final class PasteCodec {
    private PasteCodec() {}

    /** Run-length encodes and deflates {@code idx}. */
    public static byte[] encode(short[] idx) {
        ByteArrayOutputStream raw = new ByteArrayOutputStream(Math.max(64, idx.length / 64));
        int i = 0;
        while (i < idx.length) {
            int v = idx[i] & 0xFFFF, j = i + 1;
            while (j < idx.length && (idx[j] & 0xFFFF) == v) j++;
            varint(raw, j - i);
            varint(raw, v);
            i = j;
        }
        Deflater d = new Deflater(Deflater.BEST_SPEED);
        d.setInput(raw.toByteArray());
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(64, raw.size() / 4));
        byte[] buf = new byte[65536];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return out.toByteArray();
    }

    /** Undoes {@link #encode}; {@code count} is the box volume. Throws IllegalArgumentException on a bad stream. */
    public static short[] decode(byte[] data, int count, int paletteSize) {
        Inflater inf = new Inflater();
        inf.setInput(data);
        ByteArrayOutputStream raw = new ByteArrayOutputStream(Math.max(64, data.length * 4));
        byte[] buf = new byte[65536];
        try {
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) throw new IllegalArgumentException("truncated stream");
                raw.write(buf, 0, n);
                // RLE pairs are at least 2 bytes each and runs can't exceed the box: a stream far bigger is bad.
                if (raw.size() > (long) count * 2 + 16) throw new IllegalArgumentException("stream too long");
            }
        } catch (DataFormatException e) {
            throw new IllegalArgumentException("bad stream", e);
        } finally {
            inf.end();
        }
        byte[] r = raw.toByteArray();
        short[] out = new short[count];
        int[] pos = {0};
        int k = 0;
        while (pos[0] < r.length) {
            int run = readVarint(r, pos), v = readVarint(r, pos);
            if (run <= 0 || v < 0 || v >= paletteSize || run > count - k) throw new IllegalArgumentException("bad run");
            java.util.Arrays.fill(out, k, k + run, (short) v);
            k += run;
        }
        if (k != count) throw new IllegalArgumentException("stream covers " + k + " of " + count + " blocks");
        return out;
    }

    private static void varint(ByteArrayOutputStream o, int v) {
        while ((v & ~0x7F) != 0) { o.write((v & 0x7F) | 0x80); v >>>= 7; }
        o.write(v);
    }

    private static int readVarint(byte[] b, int[] pos) {
        int v = 0, shift = 0;
        while (true) {
            if (pos[0] >= b.length || shift > 28) throw new IllegalArgumentException("bad varint");
            int x = b[pos[0]++];
            v |= (x & 0x7F) << shift;
            if ((x & 0x80) == 0) return v;
            shift += 7;
        }
    }
}

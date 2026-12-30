package net.evadeclient.serverui;

import java.io.ByteArrayOutputStream;
import java.util.zip.DataFormatException;
import java.util.zip.Deflater;
import java.util.zip.Inflater;

/**
 * One evade:core frame: magic, protocol version, packet id (VarInt), flags, payload length (VarInt), payload.
 * JDK only and Java 8 level, so the server plugin and every client version share this exact file.
 */
public final class UiWire {
    public static final int MAGIC = 0xE7, VERSION = 1, DEFLATED = 1;
    /** Client to server is a Minecraft limit (32767); server to client we cap far under the game's 1 MiB. */
    public static final int MAX_C2S = 32767, MAX_S2C = 512 * 1024;
    private static final int COMPRESS_FROM = 512;

    public final int id;
    public final byte[] payload;

    public UiWire(int id, byte[] payload) { this.id = id; this.payload = payload; }

    public static byte[] encode(int id, byte[] payload) {
        byte[] body = payload;
        int flags = 0;
        if (payload.length >= COMPRESS_FROM) {
            byte[] small = deflate(payload);
            if (small.length < payload.length) { body = small; flags = DEFLATED; }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(body.length + 12);
        out.write(MAGIC);
        out.write(VERSION);
        varInt(out, id);
        out.write(flags);
        varInt(out, body.length);
        out.write(body, 0, body.length);
        return out.toByteArray();
    }

    /** The frame, or null for anything malformed, oversized or from another protocol version. Never throws. */
    public static UiWire decode(byte[] in, int maxPayload) {
        if (in == null || in.length < 5 || (in[0] & 0xFF) != MAGIC || in[1] != VERSION) return null;
        int[] at = {2};
        int id = varInt(in, at);
        if (id < 0 || at[0] >= in.length) return null;
        int flags = in[at[0]++];
        int len = varInt(in, at);
        if ((flags & ~DEFLATED) != 0 || len < 0 || len > maxPayload || len != in.length - at[0]) return null;
        byte[] body = new byte[len];
        System.arraycopy(in, at[0], body, 0, len);
        if (flags == DEFLATED) body = inflate(body, maxPayload);
        return body == null ? null : new UiWire(id, body);
    }

    private static void varInt(ByteArrayOutputStream out, int v) {
        while ((v & ~0x7F) != 0) { out.write(v & 0x7F | 0x80); v >>>= 7; }
        out.write(v);
    }

    /** A non-negative VarInt, or -1 when it is cut short, too long or negative. */
    private static int varInt(byte[] in, int[] at) {
        int v = 0;
        for (int shift = 0; shift < 35; shift += 7) {
            if (at[0] >= in.length) return -1;
            int b = in[at[0]++];
            v |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return v < 0 ? -1 : v;
        }
        return -1;
    }

    private static byte[] deflate(byte[] in) {
        Deflater d = new Deflater(Deflater.BEST_SPEED, true);
        try {
            d.setInput(in);
            d.finish();
            ByteArrayOutputStream out = new ByteArrayOutputStream(in.length / 2 + 16);
            byte[] buf = new byte[4096];
            while (!d.finished()) out.write(buf, 0, d.deflate(buf));
            return out.toByteArray();
        } finally { d.end(); }
    }

    /** Stops at {@code max} bytes, so a tiny packet can't unpack into a huge one. */
    private static byte[] inflate(byte[] in, int max) {
        Inflater inf = new Inflater(true);
        try {
            inf.setInput(in);
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(max, in.length * 4 + 16));
            byte[] buf = new byte[4096];
            while (!inf.finished()) {
                int n = inf.inflate(buf);
                if (n == 0 && (inf.needsInput() || inf.needsDictionary())) return null;
                if (out.size() + n > max) return null;
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        } catch (DataFormatException e) {
            return null;
        } finally { inf.end(); }
    }
}

package net.evadeclient.replay;

import java.util.stream.IntStream;

/**
 * 360° renders: the camera draws six square views at a 90° field of view (a cube around it), and this stitches them
 * into one equirectangular picture, the format 360° players and YouTube use. For VR (3D) there are two cubes, one
 * per eye, stacked left eye on top.
 * <p>
 * The cube's faces, in render order, and where each one looks relative to the camera's heading (only its yaw: a 360°
 * video is always level, whatever the camera path's pitch and roll):
 * 0 front, 1 right, 2 back, 3 left, 4 up, 5 down. Frames come off the GPU bottom row first.
 */
public final class Sphere {
    /** Yaw and pitch added to the camera for each face (Minecraft: +yaw turns right, -pitch looks up). */
    static final float[] FACE_YAW = {0, 90, 180, -90, 0, 0};
    static final float[] FACE_PITCH = {0, 0, 0, 0, -90, 90};

    private final int face, outW, eyeH, eyes;
    /** Per output pixel of one eye: which face, the face pixel at the top-left of its 2x2 sample, and the blend. */
    private final byte[] faceOf, wx, wy;
    private final int[] base;

    /**
     * @param face  size of each square face, in pixels
     * @param outW  width of the stitched picture (its height is outW / 2 per eye)
     * @param eyes  1 (mono) or 2 (3D, top-bottom)
     */
    public Sphere(int face, int outW, int eyes) {
        this.face = face;
        this.outW = outW;
        this.eyeH = outW / 2;
        this.eyes = eyes;
        int n = outW * eyeH;
        faceOf = new byte[n];
        wx = new byte[n];
        wy = new byte[n];
        base = new int[n];
        IntStream.range(0, eyeH).parallel().forEach(y -> {
            double lat = Math.PI / 2 - (y + 0.5) / eyeH * Math.PI;
            double cl = Math.cos(lat), sl = Math.sin(lat);
            for (int x = 0; x < outW; x++) {
                double lon = (x + 0.5) / outW * 2 * Math.PI - Math.PI;
                // the direction, in the camera's (right, up, forward)
                double dr = cl * Math.sin(lon), du = sl, df = cl * Math.cos(lon);
                double ar = Math.abs(dr), au = Math.abs(du), af = Math.abs(df);
                int f;
                double z, a, b;
                if (af >= ar && af >= au) {
                    if (df > 0) { f = 0; z = df; a = dr; b = du; }
                    else { f = 2; z = -df; a = -dr; b = du; }
                } else if (ar >= au) {
                    if (dr > 0) { f = 1; z = dr; a = -df; b = du; }
                    else { f = 3; z = -dr; a = df; b = du; }
                } else {
                    if (du > 0) { f = 4; z = du; a = dr; b = -df; }
                    else { f = 5; z = -du; a = dr; b = df; }
                }
                double px = (a / z + 1) / 2 * face - 0.5, py = (1 - b / z) / 2 * face - 0.5;
                int x0 = (int) Math.floor(px), y0 = (int) Math.floor(py);
                double fx = px - x0, fy = py - y0;
                if (x0 < 0) { x0 = 0; fx = 0; } else if (x0 > face - 2) { x0 = face - 2; fx = 1; }
                if (y0 < 0) { y0 = 0; fy = 0; } else if (y0 > face - 2) { y0 = face - 2; fy = 1; }
                int i = y * outW + x;
                faceOf[i] = (byte) f;
                // rows come bottom first: top-down row y0 is row (face - 1 - y0) of the buffer
                base[i] = (face - 1 - y0) * face + x0;
                wx[i] = (byte) Math.round(fx * 255);
                wy[i] = (byte) Math.round(fy * 255);
            }
        });
    }

    public int width() { return outW; }
    public int height() { return eyeH * eyes; }
    public int faces() { return 6 * eyes; }
    public int faceSize() { return face; }

    /**
     * Stitches {@link #faces()} RGBA faces (bottom row first, as read off the GPU; faces 0-5 the left eye, 6-11 the
     * right) into one RGBA picture, top row first.
     */
    public byte[] stitch(byte[][] faces) {
        byte[] out = new byte[outW * height() * 4];
        int rowBytes = face * 4;
        IntStream.range(0, eyeH * eyes).parallel().forEach(oy -> {
            int eye = oy / eyeH, y = oy % eyeH;
            int o = oy * outW * 4;
            for (int x = 0; x < outW; x++, o += 4) {
                int i = y * outW + x;
                byte[] src = faces[eye * 6 + faceOf[i]];
                int p00 = base[i] * 4, p01 = p00 + 4, p10 = p00 - rowBytes, p11 = p10 + 4;
                int ax = wx[i] & 0xFF, ay = wy[i] & 0xFF;
                int w00 = (255 - ax) * (255 - ay), w01 = ax * (255 - ay), w10 = (255 - ax) * ay, w11 = ax * ay;
                for (int c = 0; c < 3; c++) {
                    int v = (src[p00 + c] & 0xFF) * w00 + (src[p01 + c] & 0xFF) * w01 + (src[p10 + c] & 0xFF) * w10 + (src[p11 + c] & 0xFF) * w11;
                    out[o + c] = (byte) ((v + 32512) / 65025);
                }
                out[o + 3] = (byte) 255;
            }
        });
        return out;
    }

    // ------------------------------------------------------------------ YouTube / VR player tag

    /**
     * Marks an MP4 as a 360° video (Google's spherical video metadata, which YouTube and VR players read), so it
     * plays as a sphere instead of a stretched picture. Needs the MP4's index at the end of the file (written without
     * +faststart): the tag goes into the video track, and nothing before it moves. Returns false if it couldn't.
     */
    public static boolean tagMp4(java.nio.file.Path file, boolean stereo) {
        String xml = "<?xml version=\"1.0\"?><rdf:SphericalVideo xmlns:rdf=\"http://www.w3.org/1999/02/22-rdf-syntax-ns#\""
                + " xmlns:GSpherical=\"http://ns.google.com/videos/1.0/spherical/\">"
                + "<GSpherical:Spherical>true</GSpherical:Spherical><GSpherical:Stitched>true</GSpherical:Stitched>"
                + "<GSpherical:StitchingSoftware>Evade Client</GSpherical:StitchingSoftware>"
                + "<GSpherical:ProjectionType>equirectangular</GSpherical:ProjectionType>"
                + (stereo ? "<GSpherical:StereoMode>top-bottom</GSpherical:StereoMode>" : "")
                + "</rdf:SphericalVideo>";
        byte[] uuid = {(byte) 0xff, (byte) 0xcc, (byte) 0x82, 0x63, (byte) 0xf8, 0x55, 0x4a, (byte) 0x93,
                (byte) 0x88, 0x14, 0x58, 0x7a, 0x02, 0x52, 0x1f, (byte) 0xdd};
        byte[] body = xml.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        try (var ch = java.nio.channels.FileChannel.open(file, java.nio.file.StandardOpenOption.READ, java.nio.file.StandardOpenOption.WRITE)) {
            long size = ch.size();
            // find moov: it must be the last box
            long pos = 0, moov = -1, moovSize = 0;
            while (pos + 8 <= size) {
                long[] h = header(ch, pos);
                if (h[0] < 8 || pos + h[0] > size) return false;
                if (h[1] == fourcc("moov")) { moov = pos; moovSize = h[0]; }
                pos += h[0];
            }
            if (moov < 0 || moov + moovSize != size || moovSize > Integer.MAX_VALUE / 2) return false;
            java.nio.ByteBuffer m = java.nio.ByteBuffer.allocate((int) moovSize);
            ch.read(m, moov);
            byte[] moovBytes = m.array();
            // the video track: a trak whose handler is 'vide'
            int p = 8, trak = -1, trakSize = 0;
            while (p + 8 <= moovBytes.length) {
                int bs = readInt(moovBytes, p), type = readInt(moovBytes, p + 4);
                if (bs < 8 || p + bs > moovBytes.length) return false;
                if (type == fourcc("trak") && contains(moovBytes, p, bs, "vide")) { trak = p; trakSize = bs; break; }
                p += bs;
            }
            if (trak < 0) return false;
            int boxSize = 8 + 16 + body.length;
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(moovBytes.length + boxSize);
            out.write(moovBytes, 0, trak + trakSize);
            java.io.DataOutputStream d = new java.io.DataOutputStream(out);
            d.writeInt(boxSize);
            d.writeInt(fourcc("uuid"));
            d.write(uuid);
            d.write(body);
            out.write(moovBytes, trak + trakSize, moovBytes.length - trak - trakSize);
            byte[] nm = out.toByteArray();
            writeInt(nm, 0, nm.length);
            writeInt(nm, trak, trakSize + boxSize);
            ch.write(java.nio.ByteBuffer.wrap(nm), moov);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static long[] header(java.nio.channels.FileChannel ch, long pos) throws java.io.IOException {
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(16);
        ch.read(b, pos);
        b.flip();
        long size = b.getInt() & 0xFFFFFFFFL;
        int type = b.getInt();
        if (size == 1 && b.remaining() >= 8) size = b.getLong();
        else if (size == 0) size = ch.size() - pos;
        return new long[]{size, type};
    }

    private static boolean contains(byte[] a, int from, int len, String s) {
        byte[] n = s.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        outer:
        for (int i = from; i + n.length <= from + len; i++) {
            for (int j = 0; j < n.length; j++) if (a[i + j] != n[j]) continue outer;
            return true;
        }
        return false;
    }

    private static int fourcc(String s) {
        return (s.charAt(0) << 24) | (s.charAt(1) << 16) | (s.charAt(2) << 8) | s.charAt(3);
    }

    private static int readInt(byte[] a, int p) {
        return ((a[p] & 0xFF) << 24) | ((a[p + 1] & 0xFF) << 16) | ((a[p + 2] & 0xFF) << 8) | (a[p + 3] & 0xFF);
    }

    private static void writeInt(byte[] a, int p, int v) {
        a[p] = (byte) (v >>> 24); a[p + 1] = (byte) (v >>> 16); a[p + 2] = (byte) (v >>> 8); a[p + 3] = (byte) v;
    }
}

package net.evadeclient.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;

/**
 * Where world drawing goes: a vertex buffer per render type. The 26.x copy: Minecraft 26 collects world drawing as
 * submits, so {@link #recording()} records the vertices per render type and {@link Recording#submit} hands each
 * type to the frame's submit collector as one piece of custom geometry.
 */
public interface Buffers {
    VertexConsumer getBuffer(RenderType type);

    /** Draws what is queued on {@code type} now, where these buffers can (recorded buffers draw when submitted). */
    default void endBatch(RenderType type) {}

    static Recording recording() { return new Recording(); }

    /** Buffers that record, then submit at the end of the pass. */
    final class Recording implements Buffers {
        private final Map<RenderType, Recorder> byType = new LinkedHashMap<>();

        @Override
        public VertexConsumer getBuffer(RenderType type) {
            return byType.computeIfAbsent(type, t -> new Recorder());
        }

        /** Submits everything recorded, in the order the types were first used, then forgets it. */
        public void submit(SubmitNodeCollector collector) {
            PoseStack identity = new PoseStack();
            for (var e : byType.entrySet()) {
                Recorder r = e.getValue();
                if (r.ops == 0) continue;
                collector.submitCustomGeometry(identity, e.getKey(), (pose, buffer) -> r.replay(buffer));
            }
            byType.clear();
        }
    }

    /** A vertex consumer that keeps every call, to replay into a real buffer later. Positions arrive transformed. */
    final class Recorder implements VertexConsumer {
        private static final byte VERTEX = 0, COLOR = 1, UV = 2, UV1 = 3, UV2 = 4, UV3 = 5, NORMAL = 6, LINE_WIDTH = 7;
        byte[] op = new byte[64];
        float[] f = new float[192];
        int ops, fs;

        private void put(byte o, float a, float b, float c) {
            if (ops == op.length) op = Arrays.copyOf(op, ops * 2);
            if (fs + 3 > f.length) f = Arrays.copyOf(f, f.length * 2);
            op[ops++] = o;
            f[fs++] = a; f[fs++] = b; f[fs++] = c;
        }

        @Override public VertexConsumer addVertex(float x, float y, float z) { put(VERTEX, x, y, z); return this; }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            return setColor((a & 255) << 24 | (r & 255) << 16 | (g & 255) << 8 | (b & 255));
        }
        @Override public VertexConsumer setColor(int argb) { put(COLOR, Float.intBitsToFloat(argb), 0, 0); return this; }
        @Override public VertexConsumer setUv(float u, float v) { put(UV, u, v, 0); return this; }
        @Override public VertexConsumer setUv1(int u, int v) { put(UV1, Float.intBitsToFloat(u), Float.intBitsToFloat(v), 0); return this; }
        @Override public VertexConsumer setUv2(int u, int v) { put(UV2, Float.intBitsToFloat(u), Float.intBitsToFloat(v), 0); return this; }
        @Override public VertexConsumer setUv3(float u, float v) { put(UV3, u, v, 0); return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { put(NORMAL, x, y, z); return this; }
        @Override public VertexConsumer setLineWidth(float width) { put(LINE_WIDTH, width, 0, 0); return this; }

        void replay(VertexConsumer out) {
            for (int i = 0, k = 0; i < ops; i++, k += 3) {
                float a = f[k], b = f[k + 1], c = f[k + 2];
                switch (op[i]) {
                    case VERTEX -> out.addVertex(a, b, c);
                    case COLOR -> out.setColor(Float.floatToRawIntBits(a));
                    case UV -> out.setUv(a, b);
                    case UV1 -> out.setUv1(Float.floatToRawIntBits(a), Float.floatToRawIntBits(b));
                    case UV2 -> out.setUv2(Float.floatToRawIntBits(a), Float.floatToRawIntBits(b));
                    case UV3 -> out.setUv3(a, b);
                    case NORMAL -> out.setNormal(a, b, c);
                    case LINE_WIDTH -> out.setLineWidth(a);
                    default -> {}
                }
            }
        }
    }
}

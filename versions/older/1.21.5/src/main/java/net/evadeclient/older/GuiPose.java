package net.evadeclient.older;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix3x2fStack;
import org.joml.Matrix3x2fc;
import org.joml.Matrix4f;

/**
 * The flat GUI matrix of 1.21.6 and newer, on top of the 3D one 1.21.5 and older draw their GUI with. It reads and
 * changes the real one, so vanilla drawing in between sees the same thing.
 */
public final class GuiPose extends Matrix3x2fStack {

    private transient PoseStack pose;

    private GuiPose(PoseStack pose) { super(1); this.pose = pose; }

    public static GuiPose of(GuiGraphics ctx) { return of(ctx.pose()); }

    public static GuiPose of(PoseStack pose) {
        GuiPose p = new GuiPose(pose);
        return p.read();
    }

    private GuiPose read() {
        Matrix4f m = pose.last().pose();
        m00 = m.m00(); m01 = m.m01();
        m10 = m.m10(); m11 = m.m11();
        m20 = m.m30(); m21 = m.m31();
        return this;
    }

    @Override public Matrix3x2fStack pushMatrix() { pose.pushPose(); return this; }
    @Override public Matrix3x2fStack popMatrix() { pose.popPose(); return read(); }

    @Override public GuiPose translate(float x, float y) { pose.translate(x, y, 0f); return read(); }
    @Override public GuiPose scale(float x, float y) { pose.scale(x, y, 1f); return read(); }
    @Override public GuiPose scale(float xy) { return scale(xy, xy); }
    @Override public GuiPose rotate(float radians) { pose.mulPose(Axis.ZP.rotation(radians)); return read(); }

    @Override public GuiPose identity() {
        if (pose != null) { pose.last().pose().identity(); pose.last().normal().identity(); }
        super.identity();
        return this;
    }

    @Override public GuiPose mul(Matrix3x2fc right) {
        pose.last().pose().mul(new Matrix4f(right.m00(), right.m01(), 0, 0, right.m10(), right.m11(), 0, 0, 0, 0, 1, 0, right.m20(), right.m21(), 0, 1));
        return read();
    }
}

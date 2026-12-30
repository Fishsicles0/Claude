package net.evadeclient.legacy.ui;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawableHelper;
import net.minecraft.client.render.BufferBuilder;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import org.apache.logging.log4j.LogManager;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GLContext;

/**
 * Evade's shapes for 1.8.9: rounded rectangles with borders, gradients and soft shadows, drawn per pixel by one small
 * GLSL 1.20 shader so they stay sharp at every GUI scale. Coordinates go through {@link #push}/{@link #pop} instead of
 * the GL matrix, so text can snap to real pixels. Without shader support shapes fall back to plain rectangles.
 */
public final class Gfx {
    private Gfx() {}

    /** Screen pixels per GUI px of the matrix the game set up for this frame. */
    private static float base = 2;
    private static float ox, oy, scale = 1;
    private static final float[] STACK = new float[64];
    private static int depth;
    /** Multiplies the alpha of everything drawn (screen fades). */
    public static float fade = 1;

    private static int program = -1;
    private static int uHalf, uRadius, uTop, uBottom, uBorder, uWidth, uPx, uSoft;

    private static final String VERT = "#version 120\nvarying vec2 p;\nvoid main() { p = gl_MultiTexCoord0.xy; gl_Position = gl_ModelViewProjectionMatrix * gl_Vertex; }";
    private static final String FRAG = "#version 120\n"
            + "varying vec2 p;\nuniform vec2 halfSize;\nuniform float radius, borderWidth, px, soft;\nuniform vec4 top, bottom, border;\n"
            + "float box(vec2 q, vec2 b, float r) { vec2 d = abs(q) - b + r; return min(max(d.x, d.y), 0.0) + length(max(d, 0.0)) - r; }\n"
            + "void main() {\n"
            + "  float d = box(p, halfSize, radius);\n"
            + "  vec4 c = mix(top, bottom, clamp(p.y / halfSize.y * 0.5 + 0.5, 0.0, 1.0));\n"
            + "  if (soft > 0.0) { float t = clamp(0.5 - d / (2.0 * soft), 0.0, 1.0); c.a *= t * t * (3.0 - 2.0 * t); }\n"
            + "  else {\n"
            + "    if (borderWidth > 0.0) { float i = clamp(0.5 - (d + borderWidth) / px, 0.0, 1.0);\n"
            + "      float a = border.a + c.a * (1.0 - border.a);\n"
            + "      vec4 b = vec4(a > 0.0 ? (border.rgb * border.a + c.rgb * c.a * (1.0 - border.a)) / a : border.rgb, a); c = mix(b, c, i); }\n"
            + "    c.a *= clamp(0.5 - d / px, 0.0, 1.0);\n"
            + "  }\n"
            + "  float n = fract(sin(dot(gl_FragCoord.xy, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;\n"
            + "  gl_FragColor = vec4(c.rgb + n / 255.0, c.a);\n}";

    private static void init() {
        program = 0;
        if (!GLContext.getCapabilities().OpenGL20) return;
        int v = compile(GL20.GL_VERTEX_SHADER, VERT), f = compile(GL20.GL_FRAGMENT_SHADER, FRAG);
        if (v == 0 || f == 0) return;
        int id = GL20.glCreateProgram();
        GL20.glAttachShader(id, v);
        GL20.glAttachShader(id, f);
        GL20.glLinkProgram(id);
        GL20.glDeleteShader(v);
        GL20.glDeleteShader(f);
        if (GL20.glGetProgrami(id, GL20.GL_LINK_STATUS) == 0) {
            LogManager.getLogger("Evade").warn("Shape shader did not link, using plain shapes: " + GL20.glGetProgramInfoLog(id, 512));
            GL20.glDeleteProgram(id);
            return;
        }
        uHalf = GL20.glGetUniformLocation(id, "halfSize");
        uRadius = GL20.glGetUniformLocation(id, "radius");
        uTop = GL20.glGetUniformLocation(id, "top");
        uBottom = GL20.glGetUniformLocation(id, "bottom");
        uBorder = GL20.glGetUniformLocation(id, "border");
        uWidth = GL20.glGetUniformLocation(id, "borderWidth");
        uPx = GL20.glGetUniformLocation(id, "px");
        uSoft = GL20.glGetUniformLocation(id, "soft");
        program = id;
    }

    private static int compile(int type, String src) {
        int s = GL20.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GL20.glCompileShader(s);
        if (GL20.glGetShaderi(s, GL20.GL_COMPILE_STATUS) != 0) return s;
        LogManager.getLogger("Evade").warn("Shape shader did not compile, using plain shapes: " + GL20.glGetShaderInfoLog(s, 512));
        GL20.glDeleteShader(s);
        return 0;
    }

    public static boolean shadersReady() {
        if (program < 0) init();
        return program > 0;
    }

    /** Start drawing: {@code pixelsPerUnit} is the game's GUI scale for the current matrix. */
    public static void begin(float pixelsPerUnit) {
        base = pixelsPerUnit;
        ox = oy = 0;
        scale = 1;
        depth = 0;
        fade = 1;
        resume();
    }

    /** Back to shapes after something of the game's (an item) drew in between. */
    public static void resume() {
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.disableAlphaTest();
        GlStateManager.disableLighting();
        GlStateManager.disableDepthTest();
        GlStateManager.depthMask(false);
    }

    /** Leave the game's 2D state the way it expects it. */
    public static void end() {
        GlStateManager.depthMask(true);
        GlStateManager.enableDepthTest();
        GlStateManager.enableAlphaTest();
        GlStateManager.enableTexture();
        GlStateManager.enableBlend();
        GlStateManager.blendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1, 1, 1, 1);
    }

    public static void push(float x, float y, float s) {
        STACK[depth++] = ox;
        STACK[depth++] = oy;
        STACK[depth++] = scale;
        ox += x * scale;
        oy += y * scale;
        scale *= s;
    }

    public static void pop() {
        scale = STACK[--depth];
        oy = STACK[--depth];
        ox = STACK[--depth];
    }

    /** Screen pixels per unit here. */
    public static float density() { return base * scale; }
    public static float gx(float x) { return ox + x * scale; }
    public static float gy(float y) { return oy + y * scale; }
    public static float basePixels() { return base; }
    public static float scale() { return scale; }

    public static int alpha(int argb, float a) { return Math.round((argb >>> 24) * Math.max(0, Math.min(1, a))) << 24 | argb & 0xFFFFFF; }

    public static int mix(int a, int b, float t) {
        t = Math.max(0, Math.min(1, t));
        int out = 0;
        for (int s = 0; s < 32; s += 8) out |= Math.round((a >>> s & 255) * (1 - t) + (b >>> s & 255) * t) << s;
        return out;
    }

    public static void rect(float x, float y, float w, float h, float r, int color) { shape(x, y, w, h, r, color, color, 0, 0, 0); }
    public static void rect(float x, float y, float w, float h, float r, int color, int border) { shape(x, y, w, h, r, color, color, border, 1f / density() * Math.max(1, Math.round(density() / 2)), 0); }
    public static void gradient(float x, float y, float w, float h, float r, int top, int bottom) { shape(x, y, w, h, r, top, bottom, 0, 0, 0); }

    /** A ring of radius {@code r} (to the middle of its line), {@code t} thick. */
    public static void ring(float cx, float cy, float r, float t, int color) {
        float o = r + t / 2;
        shape(cx - o, cy - o, o * 2, o * 2, o, color & 0xFFFFFF, color & 0xFFFFFF, color, t, 0);
    }

    /** A flat box that changes colour from left to right. */
    public static void sideGradient(float x, float y, float w, float h, int left, int right) {
        GlStateManager.disableTexture();
        GlStateManager.shadeModel(7425);
        Tessellator t = Tessellator.getInstance();
        BufferBuilder b = t.getBuffer();
        b.begin(7, VertexFormats.POSITION_COLOR);
        side(b, gx(x), gy(y), gy(y + h), left, false);
        side(b, gx(x + w), gy(y), gy(y + h), right, true);
        t.draw();
        GlStateManager.shadeModel(7424);
        GlStateManager.enableTexture();
    }

    private static void side(BufferBuilder b, float x, float y1, float y2, int c, boolean up) {
        for (int i = 0; i < 2; i++) b.vertex(x, (i == 0) == up ? y2 : y1, 0).color(c >> 16 & 255, c >> 8 & 255, c & 255, Math.round((c >>> 24) * fade)).next();
    }

    /** A soft shadow around a shape, {@code blur} units wide. */
    public static void shadow(float x, float y, float w, float h, float r, float blur, int color) { shape(x, y, w, h, r, color, color, 0, 0, blur); }

    private static float snap(float v) { return Math.round(v * base) / base; }

    private static void shape(float x, float y, float w, float h, float r, int top, int bottom, int border, float bw, float soft) {
        if (w <= 0 || h <= 0) return;
        float x1 = gx(x), y1 = gy(y), x2 = gx(x + w), y2 = gy(y + h);
        if (soft == 0) {
            x1 = snap(x1); y1 = snap(y1); x2 = Math.max(x1 + 1 / base, snap(x2)); y2 = Math.max(y1 + 1 / base, snap(y2));
        }
        if (!shadersReady()) {
            if (soft > 0) return;
            if (border >>> 24 != 0) DrawableHelper.fill(Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2), alpha(border, fade));
            float in = border >>> 24 != 0 ? 1 : 0;
            if (top >>> 24 != 0) DrawableHelper.fill(Math.round(x1 + in), Math.round(y1 + in), Math.round(x2 - in), Math.round(y2 - in), alpha(top, fade));
            GlStateManager.enableBlend();
            return;
        }
        float hw = (x2 - x1) / 2, hh = (y2 - y1) / 2, rad = Math.min(r * scale, Math.min(hw, hh)), pad = soft > 0 ? soft * scale : 1 / base;
        GL20.glUseProgram(program);
        GL20.glUniform2f(uHalf, hw, hh);
        GL20.glUniform1f(uRadius, rad);
        color(uTop, top);
        color(uBottom, bottom);
        color(uBorder, border);
        GL20.glUniform1f(uWidth, bw * scale);
        GL20.glUniform1f(uPx, 1 / base);
        GL20.glUniform1f(uSoft, soft * scale);
        quad(x1 - pad, y1 - pad, x2 + pad, y2 + pad, -hw - pad, -hh - pad, hw + pad, hh + pad);
        GL20.glUseProgram(0);
    }

    private static void color(int u, int argb) {
        GL20.glUniform4f(u, (argb >> 16 & 255) / 255f, (argb >> 8 & 255) / 255f, (argb & 255) / 255f, (argb >>> 24) / 255f * fade);
    }

    private static void quad(float x1, float y1, float x2, float y2, float u1, float v1, float u2, float v2) {
        Tessellator t = Tessellator.getInstance();
        BufferBuilder b = t.getBuffer();
        b.begin(7, VertexFormats.POSITION_TEXTURE);
        b.vertex(x1, y2, 0).texture(u1, v2).next();
        b.vertex(x2, y2, 0).texture(u2, v2).next();
        b.vertex(x2, y1, 0).texture(u2, v1).next();
        b.vertex(x1, y1, 0).texture(u1, v1).next();
        t.draw();
    }

    /** A plain line between two points (crosshairs, graph lines, icons), {@code width} units thick. */
    public static void line(float x1, float y1, float x2, float y2, float width, int color) {
        float dx = x2 - x1, dy = y2 - y1, len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len == 0) return;
        float nx = -dy / len * width / 2, ny = dx / len * width / 2;
        GlStateManager.disableTexture();
        GlStateManager.color((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f * fade);
        GlStateManager.disableCull();
        Tessellator t = Tessellator.getInstance();
        BufferBuilder b = t.getBuffer();
        b.begin(7, VertexFormats.POSITION);
        b.vertex(gx(x1 + nx), gy(y1 + ny), 0).next();
        b.vertex(gx(x2 + nx), gy(y2 + ny), 0).next();
        b.vertex(gx(x2 - nx), gy(y2 - ny), 0).next();
        b.vertex(gx(x1 - nx), gy(y1 - ny), 0).next();
        t.draw();
        GlStateManager.enableCull();
        GlStateManager.enableTexture();
        GlStateManager.color(1, 1, 1, 1);
    }

    /** A texture whose pixels map one to one to the screen (icons and logos are pre-scaled to their exact size). */
    public static void image(int texture, float x, float y, int wPx, int hPx, int tint) {
        float x1 = snap(gx(x)), y1 = snap(gy(y));
        GlStateManager.enableTexture();
        GlStateManager.bindTexture(texture);
        GlStateManager.color((tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f, (tint >>> 24) / 255f * fade);
        quad(x1, y1, x1 + wPx / base, y1 + hPx / base, 0, 0, 1, 1);
        GlStateManager.color(1, 1, 1, 1);
    }

    /** Only draw inside this box until {@link #unclip}. */
    public static void clip(float x, float y, float w, float h) {
        int sh = MinecraftClient.getInstance().height;
        int x1 = Math.round(gx(x) * base), y1 = Math.round(gy(y) * base), x2 = Math.round(gx(x + w) * base), y2 = Math.round(gy(y + h) * base);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(x1, sh - y2, Math.max(0, x2 - x1), Math.max(0, y2 - y1));
    }

    public static void unclip() { GL11.glDisable(GL11.GL_SCISSOR_TEST); }
}

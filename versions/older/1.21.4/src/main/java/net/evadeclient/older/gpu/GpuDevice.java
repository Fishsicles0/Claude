package net.evadeclient.older.gpu;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.preprocessor.GlslPreprocessor;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import net.evadeclient.EvadeClient;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/** Compiles Evade's pipelines and draws with them. Render thread only. */
public final class GpuDevice {
    private static final GpuDevice INSTANCE = new GpuDevice();

    private GpuDevice() {}

    public static GpuDevice get() { return INSTANCE; }

    public String getRenderer() { return GL11.glGetString(GL11.GL_RENDERER); }
    public String getVendor() { return GL11.glGetString(GL11.GL_VENDOR); }
    public CommandEncoder createCommandEncoder() { return CommandEncoder.INSTANCE; }
    public GpuTexture createTexture(String label, TextureFormat format, int width, int height, int levels) { return GpuTexture.create(width, height, format); }
    public GpuBuffer createBuffer(Supplier<String> label, BufferType type, BufferUsage usage, int size) { return new GpuBuffer(size); }

    /** Once a frame, after everything is drawn. */
    public static void endFrame() { CommandEncoder.poll(); }

    // ------------------------------------------------------------------ programs

    /** A compiled pipeline ({@code id} 0 when it failed) and where its uniforms are (-1 = not used). */
    public record Compiled(int id, int modelView, int projection, int textureMatrix, int color) {
        public boolean isValid() { return id != 0; }
    }

    private static final Map<RenderPipeline, Compiled> PROGRAMS = new HashMap<>();
    private static final Compiled FAILED = new Compiled(0, -1, -1, -1, -1);

    public Compiled precompilePipeline(RenderPipeline p) {
        Compiled c = PROGRAMS.get(p);
        if (c == null) PROGRAMS.put(p, c = compile(p));
        return c;
    }

    /** After a resource reload: every shader is read and compiled again when it is next used. */
    public static void reload() {
        for (Compiled c : PROGRAMS.values()) if (c.id != 0) GlStateManager.glDeleteProgram(c.id);
        PROGRAMS.clear();
    }

    /** Whether the resources with Evade's shaders are loaded (they aren't yet during the first loading screen). */
    public static boolean sourcesReady() {
        Minecraft mc = Minecraft.getInstance();
        return mc != null && mc.getResourceManager().getResource(file(ResourceLocation.fromNamespaceAndPath("evade", "core/screen"), ".vsh")).isPresent();
    }

    private static ResourceLocation file(ResourceLocation id, String end) { return id.withPath("shaders/" + id.getPath() + end); }

    private static Compiled compile(RenderPipeline p) {
        int vs = 0, fs = 0, program = 0;
        try {
            vs = shader(p, p.vertex, GL20.GL_VERTEX_SHADER, ".vsh");
            fs = shader(p, p.fragment, GL20.GL_FRAGMENT_SHADER, ".fsh");
            program = GlStateManager.glCreateProgram();
            GlStateManager.glAttachShader(program, vs);
            GlStateManager.glAttachShader(program, fs);
            int at = 0;
            for (String name : p.getVertexFormat().getElementAttributeNames()) GlStateManager._glBindAttribLocation(program, at++, name);
            GlStateManager.glLinkProgram(program);
            if (GlStateManager.glGetProgrami(program, GL20.GL_LINK_STATUS) == 0) throw new IOException(GlStateManager.glGetProgramInfoLog(program, 32768));
            GlStateManager._glUseProgram(program);
            for (int i = 0; i < p.samplers.size(); i++) {
                int u = GL20.glGetUniformLocation(program, p.samplers.get(i));
                if (u >= 0) GlStateManager._glUniform1i(u, i);
            }
            GlStateManager._glUseProgram(0);
            return new Compiled(program, GL20.glGetUniformLocation(program, "ModelViewMat"), GL20.glGetUniformLocation(program, "ProjMat"),
                    GL20.glGetUniformLocation(program, "TextureMat"), GL20.glGetUniformLocation(program, "ColorModulator"));
        } catch (IOException | RuntimeException e) {
            EvadeClient.LOG.warn("Evade shader {} didn't compile: {}", p, e.getMessage());
            if (program != 0) GlStateManager.glDeleteProgram(program);
            return FAILED;
        } finally {
            if (vs != 0) GlStateManager.glDeleteShader(vs);
            if (fs != 0) GlStateManager.glDeleteShader(fs);
        }
    }

    private static int shader(RenderPipeline p, ResourceLocation id, int type, String end) throws IOException {
        StringBuilder defines = new StringBuilder();
        p.defines.forEach((k, v) -> defines.append("#define ").append(k).append(' ').append(v).append('\n'));
        Set<ResourceLocation> seen = new HashSet<>();
        var imports = new GlslPreprocessor() {
            @Override public String applyImport(boolean quoted, String name) {
                ResourceLocation at = ResourceLocation.parse(name).withPrefix("shaders/include/");
                if (!seen.add(at)) return null;
                try {
                    return read(at);
                } catch (IOException e) {
                    return "#error " + e.getMessage();
                }
            }
        };
        String src = String.join("", imports.process(read(file(id, end))));
        int line = src.indexOf('\n', src.indexOf("#version")) + 1;
        src = src.substring(0, line) + defines + src.substring(line);
        int s = GlStateManager.glCreateShader(type);
        GL20.glShaderSource(s, src);
        GlStateManager.glCompileShader(s);
        if (GlStateManager.glGetShaderi(s, GL20.GL_COMPILE_STATUS) == 0) {
            String log = GlStateManager.glGetShaderInfoLog(s, 32768);
            GlStateManager.glDeleteShader(s);
            throw new IOException(id + end + ": " + log);
        }
        return s;
    }

    private static String read(ResourceLocation file) throws IOException {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // ------------------------------------------------------------------ drawing

    private static final FloatBuffer MATRIX = MemoryUtil.memAllocFloat(16), VEC = MemoryUtil.memAllocFloat(4);

    private static void matrix(int at, Matrix4f m) {
        if (at < 0) return;
        m.get(0, MATRIX);
        GlStateManager._glUniformMatrix4(at, false, MATRIX);
    }

    /**
     * Draws {@code mesh} through {@code p} into the framebuffer that is bound now, with the game's current matrices.
     * Afterwards the state is what the game's own layers leave behind (no blending, no depth test, culling on).
     */
    public void draw(RenderPipeline p, MeshData mesh, GpuTexture... textures) {
        Compiled c = precompilePipeline(p);
        if (!c.isValid()) { mesh.close(); return; }
        if (p.blend == null) RenderSystem.disableBlend();
        else {
            RenderSystem.enableBlend();
            GlStateManager._blendFuncSeparate(p.blend.color().gl, p.blend.destColor().gl, p.blend.alpha().gl, p.blend.destAlpha().gl);
        }
        if (p.depthTest == DepthTestFunction.NO_DEPTH_TEST) RenderSystem.disableDepthTest();
        else { RenderSystem.enableDepthTest(); RenderSystem.depthFunc(GL11.GL_LEQUAL); }
        RenderSystem.depthMask(p.depthWrite);
        if (p.cull) RenderSystem.enableCull();
        else RenderSystem.disableCull();
        for (int i = 0; i < textures.length; i++) if (textures[i] != null) {
            GlStateManager._activeTexture(GL13.GL_TEXTURE0 + i);
            GlStateManager._bindTexture(textures[i].glId());
        }
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        GlStateManager._glUseProgram(c.id);
        matrix(c.modelView, RenderSystem.getModelViewMatrix());
        matrix(c.projection, RenderSystem.getProjectionMatrix());
        matrix(c.textureMatrix, RenderSystem.getTextureMatrix());
        if (c.color >= 0) {
            VEC.clear();
            VEC.put(RenderSystem.getShaderColor()).flip();
            GlStateManager._glUniform4(c.color, VEC);
        }
        BufferUploader.draw(mesh);
        GlStateManager._glUseProgram(0);
        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableDepthTest();
        RenderSystem.depthFunc(GL11.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
    }

    /** Draws {@code src} through {@code p} over all of {@code dst}, keeping what it had, then goes back to the game's framebuffer. */
    public void screen(RenderPipeline p, GpuTexture src, GpuTexture dst) { pass(p, dst, src); }

    /** The same with several pictures, in the order of the pipeline's samplers. */
    public void pass(RenderPipeline p, GpuTexture dst, GpuTexture... src) {
        if (!precompilePipeline(p).isValid()) return;
        boolean clip = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (clip) GlStateManager._disableScissorTest();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, dst.framebuffer());
        GlStateManager._viewport(0, 0, dst.getWidth(0), dst.getHeight(0));
        var b = Tesselator.getInstance().begin(p.getVertexFormatMode(), p.getVertexFormat());
        b.addVertex(0f, 0f, 0f);
        b.addVertex(1f, 0f, 0f);
        b.addVertex(1f, 1f, 0f);
        b.addVertex(0f, 1f, 0f);
        draw(p, b.buildOrThrow(), src);
        if (clip) GlStateManager._enableScissorTest();
        Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
    }

    /** Clears a framebuffer (colour to nothing and depth to far; only the depth without {@code color}), then goes back to the game's. */
    public void clear(RenderTarget t, boolean color) {
        boolean clip = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        if (clip) GlStateManager._disableScissorTest();
        t.bindWrite(false);
        GlStateManager._colorMask(true, true, true, true);
        GlStateManager._depthMask(true);
        GlStateManager._clearColor(0f, 0f, 0f, 0f);
        GlStateManager._clearDepth(1.0);
        GlStateManager._clear((color ? GL11.GL_COLOR_BUFFER_BIT : 0) | (t.useDepth ? GL11.GL_DEPTH_BUFFER_BIT : 0));
        if (clip) GlStateManager._enableScissorTest();
        Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
    }
}

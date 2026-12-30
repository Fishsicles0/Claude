package net.evadeclient.older;

import net.evadeclient.older.gpu.BlendFunction;
import net.evadeclient.older.gpu.RenderPipeline;
import com.mojang.blaze3d.pipeline.RenderTarget;
import net.evadeclient.older.gpu.DestFactor;
import com.mojang.blaze3d.platform.Lighting;
import net.evadeclient.older.gpu.SourceFactor;
import com.mojang.blaze3d.systems.RenderSystem;
import net.evadeclient.older.gpu.GpuTexture;
import net.evadeclient.older.gpu.GpuDevice;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import net.evadeclient.mixin.GuiBuffersAccessor;
import net.evadeclient.render.ui.Glass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.model.geom.ModelPart;
import net.evadeclient.older.gpu.RenderPipelines;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BannerRenderer;
import net.evadeclient.older.state.EntityRenderState;
import net.evadeclient.older.state.LivingEntityRenderState;
import net.evadeclient.older.state.MapRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import org.joml.Matrix3x2fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;

/**
 * The GUI drawing calls of 1.21.6 and newer for versions that draw their GUI straight away. There, what is drawn later
 * lies on top; here a depth buffer decides, so items (drawn far in front) are followed by a clear of that buffer.
 */
public final class GuiDraw {
    private GuiDraw() {}

    public static final BlendFunction PREMULTIPLIED_ALPHA = new BlendFunction(SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);

    /** A texture whose colours are already multiplied by their alpha (a picture drawn off screen). */
    public static final RenderPipeline PREMULTIPLIED = RenderPipelines.texturedSnippet()
            .withLocation(ResourceLocation.fromNamespaceAndPath("evade", "pipeline/gui_textured_premultiplied"))
            .withBlend(PREMULTIPLIED_ALPHA).build();
    /** White flips what is behind it, like the game's crosshair. */
    public static final RenderPipeline INVERT = RenderPipelines.flatSnippet()
            .withLocation(ResourceLocation.fromNamespaceAndPath("evade", "pipeline/gui_invert"))
            .withBlend(new BlendFunction(SourceFactor.ONE_MINUS_DST_COLOR, DestFactor.ONE_MINUS_SRC_COLOR, SourceFactor.ONE, DestFactor.ZERO)).build();

    private record Key(RenderPipeline pipeline, TextureSetup textures) {}

    /** Render types by pipeline and textures; bounded, since backdrops and map tiles come and go. */
    private static final Map<Key, RenderType> TYPES = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Key, RenderType> eldest) { return size() > 256; }
    };
    private static final Map<RenderPipeline, Function<ResourceLocation, RenderType>> TEXTURED = new HashMap<>();

    /** Draws {@code e} on top of everything drawn before it. */
    public static void submit(GuiGraphics ctx, GuiElementRenderState e) {
        RenderType type = TYPES.computeIfAbsent(new Key(e.pipeline(), e.textureSetup()), k -> new Direct(k.pipeline(), k.textures()));
        e.buildVertices(((GuiBuffersAccessor) ctx).evade$buffers().getBuffer(type), ctx.pose().last().pose().m32());
    }

    public static VertexConsumer vertex(VertexConsumer v, Matrix3x2fc pose, float x, float y, float depth) {
        return v.addVertex(pose.m00() * x + pose.m10() * y + pose.m20(), pose.m01() * x + pose.m11() * y + pose.m21(), depth);
    }

    /** What the game's own textured GUI calls take in place of a pipeline. */
    public static Function<ResourceLocation, RenderType> textured(RenderPipeline p) {
        return TEXTURED.computeIfAbsent(p, q -> id -> {
            GpuTexture t = GpuTexture.of(Minecraft.getInstance().getTextureManager().getTexture(id));
            return TYPES.computeIfAbsent(new Key(q, TextureSetup.singleTexture(t)), k -> new Direct(k.pipeline(), k.textures()));
        });
    }

    public static RenderType flat(RenderPipeline p) {
        if (p == RenderPipelines.GUI) return RenderType.gui();
        return TYPES.computeIfAbsent(new Key(p, TextureSetup.noTexture()), k -> new Direct(k.pipeline(), k.textures()));
    }

    /** From here on, everything lies on top of what is there. */
    public static void nextStratum(GuiGraphics ctx) {
        ctx.flush();
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        GpuDevice.get().clear(main, false);
    }

    /** A clip area in the coordinates drawing uses right now, like newer versions take it: moved and scaled with the menu. */
    public static void enableScissor(GuiGraphics ctx, int x0, int y0, int x1, int y1) {
        var m = ctx.pose().last().pose();
        int left = Math.round(m.m00() * x0 + m.m30()), top = Math.round(m.m11() * y0 + m.m31());
        int right = Math.round(m.m00() * x1 + m.m30()), bottom = Math.round(m.m11() * y1 + m.m31());
        ctx.enableScissor(Math.min(left, right), Math.min(top, bottom), Math.max(left, right), Math.max(top, bottom));
    }

    public static ScreenRectangle scissor(GuiGraphics ctx) { return null; } // the graphics card's own scissor is on

    public static void item(GuiGraphics ctx, ItemStack stack, int x, int y) {
        ctx.renderItem(stack, x, y);
        nextStratum(ctx);
    }

    public static void item(GuiGraphics ctx, ItemStack stack, int x, int y, int seed) {
        ctx.renderItem(stack, x, y, seed);
        nextStratum(ctx);
    }

    /** The game takes an alpha of 0 to 3 as "no alpha given" and draws solid text. */
    private static boolean seen(int color) { return (color & 0xFC000000) != 0; }

    /**
     * Text inside a scaled menu can start exactly between two device pixels, where it is chance which pixel of a letter
     * is shown and thin strokes get lost. A fiftieth of a pixel to the side settles it.
     */
    private static void nudged(GuiGraphics ctx, Runnable draw) {
        var m = ctx.pose().last().pose();
        float x = m.m30(), y = m.m31(), by = 0.02f / (float) Minecraft.getInstance().getWindow().getGuiScale();
        m.m30(x - by).m31(y - by);
        draw.run();
        m.m30(x).m31(y);
    }

    public static void text(GuiGraphics ctx, Font font, String text, int x, int y, int color) { if (seen(color)) nudged(ctx, () -> ctx.drawString(font, text, x, y, color)); }
    public static void text(GuiGraphics ctx, Font font, String text, int x, int y, int color, boolean shadow) { if (seen(color)) nudged(ctx, () -> ctx.drawString(font, text, x, y, color, shadow)); }
    public static void textCentered(GuiGraphics ctx, Font font, String text, int x, int y, int color) { if (seen(color)) nudged(ctx, () -> ctx.drawCenteredString(font, text, x, y, color)); }
    public static void text(GuiGraphics ctx, Font font, net.minecraft.network.chat.Component text, int x, int y, int color) { if (seen(color)) nudged(ctx, () -> ctx.drawString(font, text, x, y, color)); }
    public static void text(GuiGraphics ctx, Font font, net.minecraft.network.chat.Component text, int x, int y, int color, boolean shadow) { if (seen(color)) nudged(ctx, () -> ctx.drawString(font, text, x, y, color, shadow)); }
    public static void textCentered(GuiGraphics ctx, Font font, net.minecraft.network.chat.Component text, int x, int y, int color) { if (seen(color)) nudged(ctx, () -> ctx.drawCenteredString(font, text, x, y, color)); }
    public static void text(GuiGraphics ctx, Font font, net.minecraft.util.FormattedCharSequence text, int x, int y, int color) { if (seen(color)) nudged(ctx, () -> ctx.drawString(font, text, x, y, color)); }
    public static void text(GuiGraphics ctx, Font font, net.minecraft.util.FormattedCharSequence text, int x, int y, int color, boolean shadow) { if (seen(color)) nudged(ctx, () -> ctx.drawString(font, text, x, y, color, shadow)); }
    public static void textCentered(GuiGraphics ctx, Font font, net.minecraft.util.FormattedCharSequence text, int x, int y, int color) { if (seen(color)) nudged(ctx, () -> ctx.drawCenteredString(font, text, x, y, color)); }

    /** One textured quad at screen coordinates, whatever the context's matrix is. */
    public static void quad(GuiGraphics ctx, RenderPipeline p, GpuTexture t, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1) {
        RenderType type = TYPES.computeIfAbsent(new Key(p, TextureSetup.singleTexture(t)), k -> new Direct(k.pipeline(), k.textures()));
        VertexConsumer v = ((GuiBuffersAccessor) ctx).evade$buffers().getBuffer(type);
        float z = ctx.pose().last().pose().m32();
        v.addVertex(x0, y0, z).setUv(u0, v0).setColor(-1);
        v.addVertex(x0, y1, z).setUv(u0, v1).setColor(-1);
        v.addVertex(x1, y1, z).setUv(u1, v1).setColor(-1);
        v.addVertex(x1, y0, z).setUv(u1, v0).setColor(-1);
    }

    /** The game's menu blur over everything drawn so far. */
    public static void blur(GuiGraphics ctx) {
        ctx.flush();
        Minecraft.getInstance().gameRenderer.processBlurEffect(0f);
    }

    // ------------------------------------------------------------------ pictures: this version has no colour for them

    public static void blit(GuiGraphics ctx, Function<ResourceLocation, RenderType> type, ResourceLocation id, int x, int y, float u, float v, int w, int h, int tw, int th) {
        blit(ctx, type, id, x, y, u, v, w, h, w, h, tw, th, -1);
    }

    public static void blit(GuiGraphics ctx, Function<ResourceLocation, RenderType> type, ResourceLocation id, int x, int y, float u, float v, int w, int h, int tw, int th, int color) {
        blit(ctx, type, id, x, y, u, v, w, h, w, h, tw, th, color);
    }

    public static void blit(GuiGraphics ctx, Function<ResourceLocation, RenderType> type, ResourceLocation id, int x, int y, float u, float v, int w, int h, int rw, int rh, int tw, int th) {
        blit(ctx, type, id, x, y, u, v, w, h, rw, rh, tw, th, -1);
    }

    public static void blit(GuiGraphics ctx, Function<ResourceLocation, RenderType> type, ResourceLocation id, int x, int y, float u, float v, int w, int h, int rw, int rh, int tw, int th, int color) {
        part(ctx, type.apply(id), x, y, w, h, u / tw, v / th, (u + rw) / tw, (v + rh) / th, color);
    }

    private static void part(GuiGraphics ctx, RenderType type, float x, float y, float w, float h, float u0, float v0, float u1, float v1, int color) {
        VertexConsumer q = ((GuiBuffersAccessor) ctx).evade$buffers().getBuffer(type);
        var m = ctx.pose().last().pose();
        q.addVertex(m, x, y, 0f).setUv(u0, v0).setColor(color);
        q.addVertex(m, x, y + h, 0f).setUv(u0, v1).setColor(color);
        q.addVertex(m, x + w, y + h, 0f).setUv(u1, v1).setColor(color);
        q.addVertex(m, x + w, y, 0f).setUv(u1, v0).setColor(color);
    }

    public static void sprite(GuiGraphics ctx, Function<ResourceLocation, RenderType> type, TextureAtlasSprite s, int x, int y, int w, int h) {
        part(ctx, type.apply(s.atlasLocation()), x, y, w, h, s.getU0(), s.getV0(), s.getU1(), s.getV1(), -1);
    }

    public static void sprite(GuiGraphics ctx, Function<ResourceLocation, RenderType> type, ResourceLocation id, int x, int y, int w, int h) {
        sprite(ctx, type, id, x, y, w, h, -1);
    }

    /** The whole sprite (stretched, tiled or in nine parts, as its file says) in a colour. */
    public static void sprite(GuiGraphics ctx, Function<ResourceLocation, RenderType> type, ResourceLocation id, int x, int y, int w, int h, int color) {
        ctx.flush();
        begin(type);
        ctx.setColor((color >> 16 & 255) / 255f, (color >> 8 & 255) / 255f, (color & 255) / 255f, (color >>> 24) / 255f);
        ctx.blitSprite(id, x, y, w, h);
        end(ctx);
    }

    /** A part of the sprite, which is {@code sw} by {@code sh} in full. */
    public static void sprite(GuiGraphics ctx, Function<ResourceLocation, RenderType> type, ResourceLocation id, int sw, int sh, int u, int v, int x, int y, int w, int h) {
        ctx.flush();
        begin(type);
        ctx.blitSprite(id, sw, sh, u, v, x, y, w, h);
        end(ctx);
    }

    private static void begin(Function<ResourceLocation, RenderType> type) {
        RenderSystem.enableBlend();
        if (type == TEXTURED.get(RenderPipelines.CROSSHAIR)) RenderSystem.blendFuncSeparate(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR, com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE,
                com.mojang.blaze3d.platform.GlStateManager.DestFactor.ZERO);
        else RenderSystem.defaultBlendFunc();
    }

    private static void end(GuiGraphics ctx) {
        ctx.setColor(1f, 1f, 1f, 1f);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    public static void face(GuiGraphics ctx, PlayerSkin skin, int x, int y, int size) { face(ctx, skin.texture(), x, y, size, -1); }

    /** A player's face with its hat, see-through as {@code color} says. */
    public static void face(GuiGraphics ctx, PlayerSkin skin, int x, int y, int size, int color) { face(ctx, skin.texture(), x, y, size, color); }

    public static void face(GuiGraphics ctx, ResourceLocation skin, int x, int y, int size, int color) {
        RenderType type = textured(RenderPipelines.GUI_TEXTURED).apply(skin);
        part(ctx, type, x, y, size, size, 8 / 64f, 8 / 64f, 16 / 64f, 16 / 64f, color);
        part(ctx, type, x, y, size, size, 40 / 64f, 8 / 64f, 48 / 64f, 16 / 64f, color);
    }

    // ------------------------------------------------------------------ 3D things in the GUI

    /** The player ({@code state}) in a box of the screen, the way the inventory shows them. */
    public static void entity(GuiGraphics ctx, EntityRenderState state, float scale, Vector3f move, Quaternionf turn, Object camera, int x0, int y0, int x1, int y1) {
        if (!(state.entity instanceof net.minecraft.client.player.AbstractClientPlayer who) || !(state instanceof LivingEntityRenderState posed)) return;
        var pose = ctx.pose();
        ctx.flush();
        pose.pushPose();
        pose.setIdentity();
        ctx.enableScissor(x0, y0, x1, y1);
        pose.translate((x0 + x1) / 2f, (y0 + y1) / 2f, 50f);
        pose.scale(scale, scale, -scale);
        pose.translate(move.x, move.y, move.z);
        pose.mulPose(turn);
        float own = 1f / who.getScale(); // the state says 1
        pose.scale(own, own, own);
        Lighting.setupForEntityInInventory();
        var entities = Minecraft.getInstance().getEntityRenderDispatcher();
        DrawnMob.posed = posed;
        try {
            @SuppressWarnings("unchecked")
            var renderer = (net.minecraft.client.renderer.entity.EntityRenderer<net.minecraft.client.player.AbstractClientPlayer>) entities.getRenderer(who);
            var buffers = ((GuiBuffersAccessor) ctx).evade$buffers();
            RenderSystem.runAsFancy(() -> renderer.render(who, 0f, state.ageInTicks - who.tickCount, pose, buffers, 0xF000F0));
            ctx.flush();
        } finally {
            DrawnMob.posed = null;
            Lighting.setupFor3DItems();
            ctx.disableScissor();
            pose.popPose();
        }
        nextStratum(ctx);
    }

    /** A banner's cloth with its patterns, filling the box. */
    public static void banner(GuiGraphics ctx, ModelPart flag, DyeColor base, BannerPatternLayers patterns, int x0, int y0, int x1, int y1) {
        var pose = ctx.pose();
        ctx.flush();
        pose.pushPose();
        pose.translate((x0 + x1) / 2f, y1, 0f);
        pose.scale(16f, 16f, -16f);
        pose.translate(0f, 0.25f, 0f);
        flag.resetPose(); // a banner in the world leaves it waving
        flag.y = -44f; // the picture starts at the top of its space
        Lighting.setupForFlatItems();
        BannerRenderer.renderPatterns(pose, ((GuiBuffersAccessor) ctx).evade$buffers(), 0xF000F0, OverlayTexture.NO_OVERLAY, flag,
                ModelBakery.BANNER_BASE, true, base, patterns);
        ctx.flush();
        Lighting.setupFor3DItems();
        pose.popPose();
    }

    public static void map(GuiGraphics ctx, MapRenderState state) {
        ctx.pose().pushPose();
        ctx.pose().translate(0f, 0f, 1f);
        Minecraft.getInstance().gameRenderer.getMapRenderer().render(ctx.pose(), ((GuiBuffersAccessor) ctx).evade$buffers(), state.id, state.map, true, 0xF000F0);
        ctx.flush();
        ctx.pose().popPose();
    }

    interface Restore extends AutoCloseable { @Override void close(); }

    /** The GUI's clip rectangle is off until this is closed (while something is drawn into another texture). */
    static Restore noScissor() {
        if (!GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)) return () -> {};
        int[] box = new int[4];
        GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, box);
        RenderSystem.disableScissor();
        return () -> RenderSystem.enableScissor(box[0], box[1], box[2], box[3]);
    }

    /** A render type that draws through one of Evade's pipelines. */
    private static final class Direct extends RenderType {
        private final RenderPipeline pipeline;
        private final TextureSetup textures;

        Direct(RenderPipeline pipeline, TextureSetup textures) {
            super("evade_gui", pipeline.getVertexFormat(), pipeline.getVertexFormatMode(), 4096, false, false, () -> {}, () -> {});
            this.pipeline = pipeline;
            this.textures = textures;
        }

        @Override public void draw(MeshData mesh) {
            int slot = Glass.slotNeedingCapture(pipeline); // everything behind the glass is drawn by now
            if (slot >= 0) Glass.capture(slot, Minecraft.getInstance().getMainRenderTarget());
            Minecraft.getInstance().getMainRenderTarget().bindWrite(false);
            GpuDevice.get().draw(pipeline, mesh, textures.first(), textures.second());
        }
    }
}

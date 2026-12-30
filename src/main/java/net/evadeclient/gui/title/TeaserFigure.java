package net.evadeclient.gui.title;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.evadeclient.cosmetics.CosmeticDraw;
import net.evadeclient.cosmetics.CosmeticsEngine;
import net.evadeclient.cosmetics.Loadout;
import net.evadeclient.cosmetics.RenderData;
import net.evadeclient.mixin.DrawContextStateAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.LightTexture;
//#if MC26
//#else
import net.minecraft.client.renderer.MultiBufferSource;
//#endif
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4fStack;

/**
 * The main menu's 3D figure: you, in your own skin and the cosmetics you wear, drawn the way the Wardrobe's preview
 * draws you (the same model and {@link CosmeticDraw}, used read-only) but with the picture kept between frames. It is
 * re-rendered only when what it shows changes: at most {@link #FPS} times a second while it turns, and once when it
 * stands still (Light effects or Reduce Motion), so on weak graphics it costs one textured quad a frame.
 */
public final class TeaserFigure {
    private TeaserFigure() {}

    /** Re-renders a second while turning: smooth at this size, a fraction of the frame rate. */
    static final int FPS = 30;
    private static PlayerModel wide, slim;
    private static boolean registered;
    /** Pictures rendered so far (for the gametest: a still figure stops rendering). */
    static int renders;

    public record State(PlayerModel model, Identifier skin, AvatarRenderState player, RenderData data,
                        float yaw, float pitch, long key, int x0, int y0, int x1, int y1, float scale,
                        @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements PictureInPictureRenderState {}

    /** Registers the renderer (once, at start-up, before the game builds its GUI renderer). */
    public static synchronized void register() {
        if (registered) return;
        registered = true;
        //#if MC26
        //$$ net.fabricmc.fabric.api.client.rendering.v1.PictureInPictureRendererRegistry.register(ctx -> new Renderer());
        //#else
        net.fabricmc.fabric.api.client.rendering.v1.SpecialGuiElementRegistry.register(ctx -> new Renderer(ctx.vertexConsumers()));
        //#endif
    }

    /** Rendered pictures so far (gametest). */
    public static int renders() { return renders; }

    /**
     * Adds the figure to the frame. {@code time} drives the cosmetics' own animation (seconds); it and the yaw are
     * stepped to {@link #FPS}, so frames in between reuse the last picture.
     */
    public static void draw(GuiGraphics ctx, PlayerSkin skin, Loadout loadout, float yaw, float pitch, float time,
                            int x1, int y1, int x2, int y2) {
        Minecraft mc = Minecraft.getInstance();
        if (wide == null) {
            wide = new PlayerModel(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
            slim = new PlayerModel(mc.getEntityModels().bakeLayer(new ModelLayerLocation(Identifier.withDefaultNamespace("player_slim"), "main")), true);
        }
        yaw = Math.round(yaw); // whole degrees: a turning figure re-renders at most once per degree
        long step = (long) Math.floor(time * FPS);
        float t = step / (float) FPS;
        AvatarRenderState ps = new AvatarRenderState();
        ps.ageInTicks = t * 20f;
        RenderData d = new RenderData();
        d.loadout = loadout;
        d.time = t;
        d.self = true;
        ((FabricRenderState) ps).setData(CosmeticsEngine.KEY, d);
        Identifier tex = skin.body().texturePath();
        int ready = 0; // a downloaded cosmetic arrives a moment later: the kept picture must be drawn again with it
        for (var worn : loadout.all().values()) {
            var item = net.evadeclient.cosmetics.CosmeticsCatalog.get(worn.id());
            if (item != null && net.evadeclient.cosmetics.CosmeticAssets.state(item) == net.evadeclient.cosmetics.CosmeticAssets.State.READY) ready++;
        }
        long key = 31L * (31L * (31L * step + Float.floatToIntBits(yaw)) + loadout.hashCode()) + tex.hashCode() + (skin.model() == PlayerModelType.SLIM ? 7 : 0) + 1_000_003L * ready;
        float scale = 0.97f * (y2 - y1) / 2.125f;
        ScreenRectangle bounds = PictureInPictureRenderState.getBounds(x1, y1, x2, y2, null);
        ((DrawContextStateAccessor) ctx).evade$state().submitPicturesInPictureState(new State(skin.model() == PlayerModelType.SLIM ? slim : wide,
                tex, ps, d, yaw, pitch, key, x1, y1, x2, y2, scale, null, bounds));
    }

    public static final class Renderer extends PictureInPictureRenderer<State> {
        private long lastKey = Long.MIN_VALUE;

        //#if MC26
        //$$ public Renderer() {}
        //#else
        public Renderer(MultiBufferSource.BufferSource buffers) { super(buffers); }
        //#endif

        @Override public Class<State> getRenderStateClass() { return State.class; }

        @Override protected String getTextureLabel() { return "evade title figure"; }

        /** The same picture as last frame: reuse it (vanilla still re-renders when the size changed). */
        @Override
        protected boolean textureIsReadyToBlit(State st) {
            return st.key() == lastKey;
        }

        @Override
        //#if MC26
        //$$ protected void renderToTexture(State st, PoseStack m, net.minecraft.client.renderer.SubmitNodeCollector out) {
        //#else
        protected void renderToTexture(State st, PoseStack m) {
        //#endif
            lastKey = st.key();
            renders++;
            Minecraft mc = Minecraft.getInstance();
            mc.gameRenderer.getLighting().setupFor(Lighting.Entry.PLAYER_SKIN);
            int k = mc.getWindow().getGuiScale();
            //#if MC26
            //$$ // The figure is queued here and drawn later, after any model-view change is undone: tilt its own pose instead.
            //$$ org.joml.Matrix4f view = new org.joml.Matrix4f();
            //#else
            Matrix4fStack view = RenderSystem.getModelViewStack();
            view.pushMatrix();
            //#endif
            float f = st.scale() * k;
            view.rotateAround(Axis.XP.rotationDegrees(st.pitch()), 0f, f * 1.0625f, 0f);
            //#if MC26
            //$$ m.last().pose().mulLocal(view);
            //#endif
            m.mulPose(Axis.YP.rotationDegrees(-st.yaw()));
            m.translate(0f, -1.601f, 0f);
            try {
                PlayerModel model = st.model();
                model.setupAnim(st.player());
                int light = LightTexture.FULL_BRIGHT;
                //#if MC26
                //$$ out.submitModel(model, st.player(), m, model.renderType(st.skin()), light, OverlayTexture.NO_OVERLAY, 0);
                //$$ CosmeticDraw.player(st.data(), model, st.player(), m, new CosmeticDraw.QueueSink(out), light);
                //#else
                model.renderToBuffer(m, bufferSource.getBuffer(model.renderType(st.skin())), light, OverlayTexture.NO_OVERLAY);
                CosmeticDraw.player(st.data(), model, st.player(), m, new CosmeticDraw.BufferSink(bufferSource), light);
                bufferSource.endBatch();
                //#endif
            } finally {
                //#if MC26
                //#else
                view.popMatrix();
                //#endif
            }
        }
    }
}

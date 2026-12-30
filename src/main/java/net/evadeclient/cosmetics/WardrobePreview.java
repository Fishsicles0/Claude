package net.evadeclient.cosmetics;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.evadeclient.mixin.DrawContextStateAccessor;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.gui.render.state.pip.PictureInPictureRenderState;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.LightTexture;
//#if MC26
//#else
import net.minecraft.client.renderer.MultiBufferSource;
//#endif
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.jspecify.annotations.Nullable;
import org.joml.Matrix4fStack;

/**
 * The Wardrobe's 3D preview: your own skin (the default skin outside a world) wearing a loadout, turned to any angle,
 * with the selected emote playing. Drawn like the game's own skin preview, so it works on the title screen too.
 */
public final class WardrobePreview {
    private static PlayerModel wide, slim;

    private WardrobePreview() {}

    public record State(PlayerModel model, Identifier skin, AvatarRenderState player, RenderData data,
                        float yaw, float pitch, int x0, int y0, int x1, int y1, float scale, float lift, int above, int below,
                        @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds) implements PictureInPictureRenderState {}

    /** Adds the preview to the frame. {@code time} drives animations (seconds). */
    public static void draw(GuiGraphics ctx, Loadout loadout, Emotes.Playing emote, float yaw, float pitch, float time,
                            int x1, int y1, int x2, int y2) {
        draw(ctx, loadout, emote, yaw, pitch, time, x1, y1, x2, y2, 1f, 0f, null);
    }

    /**
     * Adds the preview as {@code view} sees it: its angle, zoom, light and pose. The figure is sized to stand in
     * (x1, y1)-(x2, y2); the picture itself reaches {@code above} and {@code below} further (and {@code beside} each
     * way), so a figure seen up close runs to the edges of its stage instead of being cut at its own box.
     */
    public static void draw(GuiGraphics ctx, Loadout loadout, Emotes.Playing emote, StudioView view, float pitch, float time,
                            int x1, int y1, int x2, int y2, int beside, int above, int below) {
        draw(ctx, loadout, emote, view.yawNow(), pitch, time, x1, y1, x2, y2, view.zoom(), view.liftNow(), null, view, beside, above, below);
    }

    /** Adds the preview as {@code view} sees it: its angle, zoom, light and pose. */
    public static void draw(GuiGraphics ctx, Loadout loadout, Emotes.Playing emote, StudioView view, float pitch, float time,
                            int x1, int y1, int x2, int y2, @Nullable ScreenRectangle scissor) {
        draw(ctx, loadout, emote, view.yawNow(), pitch, time, x1, y1, x2, y2, view.zoom(), view.liftNow(), scissor, view, 0, 0, 0);
    }

    /**
     * Adds the preview framed like a camera: {@code zoom} (1 = the whole figure with its headroom) and {@code lift}
     * (blocks the figure moves down, bringing a point above the middle, such as the head, to the centre), clipped to
     * {@code scissor} (screen GUI px) when it sits in a scrolling grid.
     */
    public static void draw(GuiGraphics ctx, Loadout loadout, Emotes.Playing emote, float yaw, float pitch, float time,
                            int x1, int y1, int x2, int y2, float zoom, float lift, @Nullable ScreenRectangle scissor) {
        draw(ctx, loadout, emote, yaw, pitch, time, x1, y1, x2, y2, zoom, lift, scissor, null, 0, 0, 0);
    }

    private static void draw(GuiGraphics ctx, Loadout loadout, Emotes.Playing emote, float yaw, float pitch, float time,
                             int x1, int y1, int x2, int y2, float zoom, float lift, @Nullable ScreenRectangle scissor, @Nullable StudioView view,
                             int beside, int above, int below) {
        Minecraft mc = Minecraft.getInstance();
        PlayerSkin skin = ownSkin(mc);
        if (wide == null) {
            wide = new PlayerModel(mc.getEntityModels().bakeLayer(ModelLayers.PLAYER), false);
            slim = new PlayerModel(mc.getEntityModels().bakeLayer(new net.minecraft.client.model.geom.ModelLayerLocation(Identifier.withDefaultNamespace("player_slim"), "main")), true);
        }
        AvatarRenderState ps = new AvatarRenderState();
        ps.ageInTicks = time * 20f;
        RenderData d = new RenderData();
        d.loadout = loadout;
        d.time = time;
        d.self = true;
        d.emote = emote;
        if (view != null) view.apply(ps, d);
        ((FabricRenderState) ps).setData(CosmeticsEngine.KEY, d);
        // Fit the player plus what sticks out above the head: tall hats, pets beside/above it, arched wings.
        float scale = 0.97f * (y2 - y1) / (2.125f + headroom(loadout)) * zoom;
        x1 -= beside; x2 += beside; y1 -= above; y2 += below;
        ScreenRectangle bounds = PictureInPictureRenderState.getBounds(x1, y1, x2, y2, scissor);
        if (bounds == null) return; // scrolled out of its grid
        ((DrawContextStateAccessor) ctx).evade$state().submitPicturesInPictureState(new State(skin.model() == PlayerModelType.SLIM ? slim : wide,
                skin.body().texturePath(), ps, d, yaw, pitch, x1, y1, x2, y2, scale, lift, above, below, scissor, bounds));
    }

    /** Your skin looked up from your signed-in profile (the title screen has no player to ask). */
    private static java.util.function.Supplier<PlayerSkin> ownLookup;
    private static Object ownLookupFor;

    /**
     * Your own skin: the player's in a world, else your account's (as the title screen's figure shows it). Before,
     * the Wardrobe opened from the title screen drew the default skin for your UUID (Steve or Alex), not yours.
     */
    static PlayerSkin ownSkin(Minecraft mc) {
        if (mc.player != null) return mc.player.getSkin();
        try {
            var profile = mc.getGameProfile();
            if (ownLookup == null || ownLookupFor != profile) {
                ownLookup = mc.getSkinManager().createLookup(profile, false);
                ownLookupFor = profile;
            }
            PlayerSkin s = ownLookup.get();
            if (s != null) return s;
        } catch (RuntimeException e) {
            // no profile yet: the default skin below
        }
        return DefaultPlayerSkin.get(mc.getUser().getProfileId() != null ? mc.getUser().getProfileId() : new java.util.UUID(0, 0));
    }

    /** Extra height (blocks) to leave above the head for what's worn, so nothing is cut off at the top. */
    static float headroom(Loadout loadout) {
        if (loadout == null) return 0f;
        float h = 0f;
        if (loadout.get(Slot.PET) != null) h = Math.max(h, 1.0f);
        if (loadout.get(Slot.HAT) != null) h = Math.max(h, 0.8f);
        if (loadout.get(Slot.WINGS) != null) h = Math.max(h, 0.55f);
        if (loadout.get(Slot.BACK) != null) h = Math.max(h, 0.35f);
        if (loadout.get(Slot.MASK) != null) h = Math.max(h, 0.15f);
        return h;
    }

    public static final class Renderer extends PictureInPictureRenderer<State> {
        //#if MC26
        //$$ public Renderer() {}
        //#else
        public Renderer(MultiBufferSource.BufferSource buffers) { super(buffers); }
        //#endif

        @Override public Class<State> getRenderStateClass() { return State.class; }

        @Override protected String getTextureLabel() { return "evade wardrobe"; }

        @Override
        //#if MC26
        //$$ protected void renderToTexture(State st, PoseStack m, net.minecraft.client.renderer.SubmitNodeCollector out) {
        //#else
        protected void renderToTexture(State st, PoseStack m) {
        //#endif
            Minecraft mc = Minecraft.getInstance();
            mc.gameRenderer.getLighting().setupFor(Lighting.Entry.PLAYER_SKIN);
            int k = mc.getWindow().getGuiScale();
            //#if MC26
            //$$ // The figure is queued here and drawn later, after any model-view change is undone: move its own pose instead.
            //$$ org.joml.Matrix4f view = new org.joml.Matrix4f();
            //#else
            Matrix4fStack view = RenderSystem.getModelViewStack();
            view.pushMatrix();
            //#endif
            float f = st.scale() * k;
            // The figure stands on the picture's bottom edge: lift it by what the picture reaches below its feet, and
            // tilt it about the same point of its body however far the picture reaches.
            view.translate(0f, -st.below() * k, 0f);
            view.rotateAround(Axis.XP.rotationDegrees(st.pitch()), 0f, f * 1.0625f + (st.above() + st.below()) * k, 0f);
            //#if MC26
            //$$ m.last().pose().mulLocal(view);
            //#endif
            m.mulPose(Axis.YP.rotationDegrees(-st.yaw()));
            // Centred: the smaller scale (see headroom) leaves room above the hat or pet and keeps the feet in view.
            m.translate(0f, -1.601f + st.lift(), 0f);
            long t0 = System.nanoTime();
            try {
                PlayerModel model = st.model();
                model.setupAnim(st.player());
                int light = LightTexture.FULL_BRIGHT;
                //#if MC26
                //$$ out.submitModel(model, st.player(), m, model.renderType(st.skin()), light, OverlayTexture.NO_OVERLAY, 0xFF000000 | st.data().light, null, 0);
                //$$ CosmeticDraw.player(st.data(), model, st.player(), m, new CosmeticDraw.QueueSink(out), light);
                //#else
                model.renderToBuffer(m, bufferSource.getBuffer(model.renderType(st.skin())), light, OverlayTexture.NO_OVERLAY, 0xFF000000 | st.data().light);
                CosmeticDraw.player(st.data(), model, st.player(), m, new CosmeticDraw.BufferSink(bufferSource), light);
                bufferSource.endBatch();
                //#endif
            } finally {
                //#if MC26
                //#else
                view.popMatrix();
                //#endif
                CosmeticsPerf.add(System.nanoTime() - t0);
            }
        }
    }
}

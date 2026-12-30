package net.evadeclient.cosmetics;

import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Evade's own cosmetic particle ({@code "particle": "soft"}): a soft round glow sprite blended additively (it brightens
 * what is behind it, never a hard-edged square), full-bright, fading in and out, shrinking over its life and running
 * through the effect's colours (colour over life). No collision, no registry entry: it is added straight to the
 * particle manager, so it works on any server.
 */
public final class SoftParticle extends SingleQuadParticle {
    static final Identifier SPRITE = Identifier.fromNamespaceAndPath("evade", "soft_glow");
    /** Null stage: the normal pass. Otherwise one of the passes of the game's improved transparency setting. */
    private static RenderPipeline additive(OitStage stage) {
        return RenderPipelines.dynamicPipeline(stage, "evade_soft_particle", at -> RenderPipelines.finishDynamicPipeline(
                RenderPipeline.builder(RenderPipelines.MATRICES_FOG_SNIPPET)
                        .withVertexShader("core/particle")
                        .withFragmentShader("core/particle")
                        .withBindGroupLayout(BindGroupLayouts.SAMPLER0)
                        .withVertexBinding(0, DefaultVertexFormat.PARTICLE)
                        .withPrimitiveTopology(PrimitiveTopology.QUADS),
                "evade_soft_particle", true, at,
                b -> b.withColorTargetState(new ColorTargetState(BlendFunction.LIGHTNING))
                        .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, false)),
                b -> b.withShaderDefine("OIT_ADDITIVE"),
                null,
                b -> b.withBindGroupLayout(BindGroupLayouts.SAMPLER2),
                null));
    }

    private static final Layer TYPE = new Layer(true, TextureAtlas.LOCATION_PARTICLES, SoftParticle::additive);

    /** Soft particles spawned since launch (tests). */
    public static int spawnedTotal;

    private final int[] colors;
    private final float size0, size1, fade;

    private SoftParticle(ClientLevel world, double x, double y, double z, double vx, double vy, double vz, TextureAtlasSprite sprite,
                         int[] colors, float size, float sizeEnd, float life, float fade, float gravity) {
        super(world, x, y, z, vx, vy, vz, sprite);
        this.xd = vx;
        this.yd = vy;
        this.zd = vz;
        this.colors = colors;
        this.size0 = 0.12f * size;
        this.size1 = size0 * sizeEnd;
        this.fade = net.evadeclient.util.Clamp.clamp(fade, 0.02f, 0.5f);
        this.lifetime = Math.max(4, Math.round(life * 20 * (0.85f + random.nextFloat() * 0.3f)));
        this.gravity = gravity / 16f;
        this.friction = 0.94f;
        this.hasPhysics = false;
        this.quadSize = size0;
        setColorAt(0);
    }

    /** Adds one soft particle; false if the sprite isn't there (a resource pack removed it). */
    static boolean spawn(double x, double y, double z, double vx, double vy, double vz, int[] colors, float size, float sizeEnd,
                         float life, float fade, float gravity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return false;
        TextureAtlasSprite sprite = sprite();
        if (sprite == null) return false;
        spawnedTotal++;
        mc.particleEngine.add(new SoftParticle(mc.level, x, y, z, vx, vy, vz, sprite, colors, size, sizeEnd, life, fade, gravity));
        return true;
    }

    /** The soft glow sprite from the particle atlas (keyed by its definition id, minecraft:particles), or null. */
    static TextureAtlasSprite sprite() {
        try {
            TextureAtlas atlas = Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES);
            TextureAtlasSprite s = atlas.getSprite(SPRITE);
            return s != null && SPRITE.equals(s.contents().name()) ? s : null;   // missing: the caller falls back to dust
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public void tick() {
        super.tick();
        setColorAt(age / (float) lifetime);
    }

    private void setColorAt(float k) {
        // colour over life (a gradient through the colours), and brightness for the fade in / out: additive blending
        // makes a darker colour a fainter glow, so the alpha stays 1 and never cuts the sprite's soft edge
        float pos = k * (colors.length - 1);
        int i = Math.min(colors.length - 1, (int) pos), j = Math.min(colors.length - 1, i + 1);
        float f = pos - i;
        int a = colors[i], b = colors[j];
        float fadeIn = Math.min(1, k / fade), fadeOut = Math.min(1, (1 - k) / fade);
        float v = Math.max(0, Math.min(fadeIn, fadeOut));
        v = v * v * (3 - 2 * v);
        setColor(lerp(a >> 16, b >> 16, f) * v, lerp(a >> 8, b >> 8, f) * v, lerp(a, b, f) * v);
        this.quadSize = size0 + (size1 - size0) * k;
    }

    private static float lerp(int a, int b, float f) { return ((a & 255) + ((b & 255) - (a & 255)) * f) / 255f; }

    @Override
    protected Layer getLayer() { return TYPE; }

    @Override
    protected int getLightCoords(float tint) { return 0xF000F0; }
}

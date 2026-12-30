package net.evadeclient.cosmetics;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.LightTexture;
//#if MC26
//#else
import net.minecraft.client.renderer.MultiBufferSource;
//#endif
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemDisplayContext;
import org.joml.Quaternionf;

/**
 * Draws cosmetic models: on a player (the feature layer and the Wardrobe preview share this) and the item skin in your
 * hand. Each bone is one prebuilt ModelPart drawn at its pivot; animation only moves the matrix stack.
 */
public final class CosmeticDraw {
    private static final float DEG = (float) (Math.PI / 180.0);
    private static final float TAU = (float) (Math.PI * 2);
    /** Slots drawn on the body, in order (aura first, under everything else). */
    private static final Slot[] BODY_SLOTS = {Slot.AURA, Slot.OUTFIT, Slot.CAPE, Slot.BACK, Slot.WINGS, Slot.HAT, Slot.MASK, Slot.PET};

    /** Where parts go: the world's command queue, or straight into buffers (GUI preview). */
    public interface Sink {
        void part(ModelPart part, PoseStack m, RenderType layer, int light, int color, boolean glint);
    }

    public record QueueSink(SubmitNodeCollector queue) implements Sink {
        @Override
        public void part(ModelPart part, PoseStack m, RenderType layer, int light, int color, boolean glint) {
            //#if MC26
            //$$ queue.submitModelPart(part, m, layer, light, OverlayTexture.NO_OVERLAY, null, color, 0);
            //#else
            queue.submitModelPart(part, m, layer, light, OverlayTexture.NO_OVERLAY, null, false, glint, color, null, 0);
            //#endif
        }
    }

    //#if MC26
    //#else
    public record BufferSink(MultiBufferSource buffers) implements Sink {
        @Override
        public void part(ModelPart part, PoseStack m, RenderType layer, int light, int color, boolean glint) {
            part.render(m, buffers.getBuffer(layer), light, OverlayTexture.NO_OVERLAY, color);
        }
    }
    //#endif

    /** How solid glass is when the game's own see-through material draws it. */
    private static final int PLAIN_GLASS = 0x99;

    /** Head wear scale about the head's centre: 4.5 px planes land at 4.68, clear of the skin's hat layer. */
    private static final float HEAD_WEAR = 1.04f;

    /** Scratch rotation (render thread only): nothing here allocates per bone or per frame. */
    private static final Quaternionf Q = new Quaternionf();
    private static QueueSink sink;

    private CosmeticDraw() {}

    /** The sink for this frame's command queue (one object for as long as the queue stays the same). */
    static Sink queue(SubmitNodeCollector q) {
        return sink != null && sink.queue() == q ? sink : (sink = new QueueSink(q));
    }

    /** {@link ModelPart#translateAndRotate} without its new quaternion per call. */
    private static void place(ModelPart p, PoseStack m) {
        m.translate(p.x / 16f, p.y / 16f, p.z / 16f);
        if (p.xRot != 0 || p.yRot != 0 || p.zRot != 0) m.mulPose(Q.rotationZYX(p.zRot, p.yRot, p.xRot));
        if (p.xScale != 1 || p.yScale != 1 || p.zScale != 1) m.scale(p.xScale, p.yScale, p.zScale);
    }

    /** Everything {@code d} shows on {@code model} (posed for this frame). */
    public static void player(RenderData d, PlayerModel model, AvatarRenderState s, PoseStack m, Sink sink, int light) {
        if (d.capeElytra && !d.bodyOnly) CapeElytra.draw(d, s, m, sink, light);
        for (Slot slot : BODY_SLOTS) {
            if (!d.shows(slot) || d.bodyOnly && slot != Slot.OUTFIT) continue;
            Loadout.Worn worn = d.loadout.get(slot);
            CosmeticItem item = CosmeticsCatalog.get(worn.id());
            if (item == null || item.slot != slot) continue;
            model(d, model, s, m, sink, light, item, slot, item.colorFor(worn), worn.finish());
        }
        // an emote's prop (a kitten to pat): the emote's own model, shown only while it plays
        if (d.emote != null && !d.bodyOnly && d.emote.item().hasModel()) model(d, model, s, m, sink, light, d.emote.item(), Slot.EMOTE, -1, CosmeticFinish.STANDARD);
    }

    private static void model(RenderData d, PlayerModel model, AvatarRenderState s, PoseStack m, Sink sink, int light,
                              CosmeticItem item, Slot slot, int rgb, CosmeticFinish finish) {
        CosmeticModel cm = CosmeticAssets.model(item);
        if (cm == null || cm.itemSpace) return;
        if (d.lod != CosmeticLod.FROZEN) cm.updateTextures(d.lod.textureRest(d.self));
        // body armour: back pieces sit out over the chestplate the way vanilla moves its cape (no z-fighting)
        boolean outward = d.chestArmour && (slot == Slot.CAPE || slot == Slot.BACK || slot == Slot.WINGS);
        boolean glow = cm.glow != null && d.lod != CosmeticLod.FROZEN;
        boolean headWear = slot == Slot.HAT || slot == Slot.MASK;
        if (slot == Slot.PET) {
            // the pet rides beside your head: it turns with your head and drops with your shoulders when you sneak
            d.petHeadYaw = model.head.yRot;
            d.petDrop = model.body.y;
        }
        for (int i = 0, n = cm.drawOrder.size(); i < n; i++) {
            CosmeticModel.Bone b = cm.drawOrder.get(i);
            if (b.part() == null) continue;
            int a = Math.round(255 * Math.max(0, Math.min(1, d.alpha * b.alpha)));
            if (a <= 3) continue;
            CosmeticModel.Bone root = b;
            while (root.parent != null) root = root.parent;
            if (d.bodyOnly && (root.attach == CosmeticModel.Attach.HEAD || root.attach == CosmeticModel.Attach.RIGHT_ARM || root.attach == CosmeticModel.Attach.LEFT_ARM)) continue;
            m.pushPose();
            attach(model, root.attach, m);
            if (outward && root.attach == CosmeticModel.Attach.BODY) m.translate(0f, -0.053125f, 0.06875f);
            if (cm.scale != 1f) {
                float[] o = cm.scaleOrigin;
                m.translate(o[0] / 16f, o[1] / 16f, o[2] / 16f);
                m.scale(cm.scale, cm.scale, cm.scale);
                m.translate(-o[0] / 16f, -o[1] / 16f, -o[2] / 16f);
            }
            if (headWear && root.attach == CosmeticModel.Attach.HEAD) {
                // the skin's hat layer sits half a pixel out from the head, the same plane many hats and masks are
                // built on, so the skin flickered through them: head wear sits a hair further out
                m.translate(0f, -0.25f, 0f);
                m.scale(HEAD_WEAR, HEAD_WEAR, HEAD_WEAR);
                m.translate(0f, 0.25f, 0f);
            }
            chain(b, s, d, m);
            int color = a << 24 | (b.tint && rgb >= 0 ? rgb : 0xFFFFFF);
            if (d.light != 0xFFFFFF && !b.emissive) color = shade(color, d.light);
            boolean translucent = b.translucent() || a < 255 || cm.tex.partialAlpha;
            // a finish replaces the material of solid parts; glass, glowing and fading parts keep their own
            RenderType made = translucent ? null : CosmeticLayers.of(finish, cm.texture);
            if (made != null && CosmeticLayers.plainGlass(finish)) color = color & 0xFFFFFF | PLAIN_GLASS << 24;
            sink.part(b.part(), m, made != null ? made : layer(cm, b, translucent), b.emissive ? LightTexture.FULL_BRIGHT : light, color, false);
            if (glow) {
                // emissive.png: added on top at full brightness (additive, so black = no glow); fades with the bone
                int g = a;
                int c = 0xFF << 24 | (g << 16) | (g << 8) | g;
                sink.part(b.part(), m, cm.glowLayer(), LightTexture.FULL_BRIGHT, c, false);
                CosmeticsPerf.glowParts++;
            }
            m.popPose();
        }
    }

    /** {@code argb} multiplied by an RGB light, alpha kept. */
    static int shade(int argb, int light) {
        int r = (argb >> 16 & 255) * (light >> 16 & 255) / 255, g = (argb >> 8 & 255) * (light >> 8 & 255) / 255, b = (argb & 255) * (light & 255) / 255;
        return argb & 0xFF000000 | r << 16 | g << 8 | b;
    }

    /** Parents first, then the bone itself. */
    private static void chain(CosmeticModel.Bone b, AvatarRenderState s, RenderData d, PoseStack m) {
        if (b.parent != null) chain(b.parent, s, d, m);
        bone(b, s, d, d == null ? 0 : d.time, m);
    }

    private static RenderType layer(CosmeticModel cm, CosmeticModel.Bone b, boolean translucent) {
        if (b.emissive) return cm.emissiveLayer();
        // cut-out for solid parts (never sorts wrong, no blending cost); translucent, sorted back to front, for glass,
        // see-through parts and fading
        return translucent ? cm.blendedLayer() : cm.solidLayer();
    }

    private static void attach(PlayerModel model, CosmeticModel.Attach at, PoseStack m) {
        if (at == CosmeticModel.Attach.ROOT || at == CosmeticModel.Attach.ITEM) {
            place(model.root(), m);
            return;
        }
        place(model.root(), m);
        switch (at) {
            case HEAD -> place(model.head, m);
            case RIGHT_ARM -> place(model.rightArm, m);
            case LEFT_ARM -> place(model.leftArm, m);
            case RIGHT_LEG -> place(model.rightLeg, m);
            case LEFT_LEG -> place(model.leftLeg, m);
            default -> place(model.body, m);
        }
    }

    /** Smooth 0..1 easing (slow in, slow out). */
    private static float smooth(float x) { x = Math.max(0, Math.min(1, x)); return x * x * (3 - 2 * x); }

    /** A beat wave in -1..1: a sine, or with {@code flap} a quick downstroke and a slower, eased upstroke. */
    static float wave(float cycles, boolean flap) {
        float f = cycles - (float) Math.floor(cycles);
        if (!flap) return (float) Math.sin(f * TAU);
        // down (from +1 to -1) in the first 38% of the cycle, back up over the rest, both eased
        return f < 0.38f ? 1 - 2 * smooth(f / 0.38f) : -1 + 2 * smooth((f - 0.38f) / 0.62f);
    }

    /**
     * The bone's pivot, rest rotation and animation, on the stack. {@code s} and {@code d} may be null (item skins);
     * without motion data (the Wardrobe preview) animations run on time alone.
     */
    static void bone(CosmeticModel.Bone b, AvatarRenderState s, RenderData d, float t, PoseStack m) {
        float px = b.px / 16f, py = b.py / 16f, pz = b.pz / 16f;
        float pitch = b.pitch, yaw = b.yaw, roll = b.roll, dy = 0;
        CosmeticModel.Anim an = b.anim;
        boolean motion = d != null && d.motion;
        if (an != null && "pet".equals(an.type()) && b.parent == null && d != null) {
            // the pet turns about your own vertical axis with your head (so it stays beside it, never in it), trailing a
            // few degrees behind when you turn; it sits lower with your shoulders when you sneak
            if (d.petDrop != 0) m.translate(0, d.petDrop / 16f, 0);
            if (motion && d.petFloat > 0) m.translate(0, -d.petFloat / 16f, 0);
            float orbit = d.petHeadYaw - (motion ? Math.max(-CosmeticMotion.PET_LAG, Math.min(CosmeticMotion.PET_LAG, d.petLag)) * DEG : 0);
            if (orbit != 0) m.mulPose(Q.rotationY(orbit));
        }
        float sy = 1;
        m.translate(px, py, pz);
        if (an != null) {
            float phase = an.phase();
            switch (an.type()) {
                case "cape" -> {
                    float f36, f37, f38;
                    if (motion) { f36 = d.capeLift; f37 = d.capeSwing; f38 = d.capeSide; }
                    else { f36 = s == null ? 0 : s.capeFlap; f37 = s == null ? 0 : s.capeLean; f38 = s == null ? 0 : s.capeLean2; }
                    // the same swing a vanilla cape has (it hangs from the shoulders and follows movement), sprung
                    m.mulPose(Q.rotationX((6f + f37 / 2f + f36) * DEG).rotateZ(f38 / 2f * DEG).rotateY((180f - f38 / 2f) * DEG));
                }
                case "wing" -> {
                    float base = an.base(), amp = an.amp(), clock, fold;
                    if (motion) { clock = d.wingClock; amp *= d.wingAmp; fold = smooth(d.fold); }
                    else { clock = t; fold = s != null && s.isDiscrete ? 1 : 0; }
                    if (s != null && s.isFallFlying) { base *= 0.35f; amp *= 0.4f; }
                    // folded: swept back by `fold` degrees, beating only a little
                    base += an.fold() * fold;
                    amp *= 1 - 0.75f * fold;
                    if (motion) {
                        // running sweeps them back a little and lifts the beat; turning banks them like a glider
                        base += d.speed * 7f * (1 - fold);
                        roll += an.side() * Math.max(-10f, Math.min(10f, d.capeSide * 0.35f)) * (1 - fold);
                        pitch -= Math.min(1f, d.speed) * 4f * (1 - fold);
                    } else {
                        // the Wardrobe: a slow breath under the beat, so the feathers never look frozen
                        roll += an.side() * (float) Math.sin(t * 0.7f * TAU) * 1.5f;
                    }
                    float w = wave(clock * an.speed() + phase, an.flap());
                    yaw += an.side() * (base + amp * w);
                    pitch += an.lift() * Math.max(0, w) - fold * 12f;
                    roll += an.side() * fold * an.fold() * 0.35f;
                }
                case "wing_tip" -> {
                    // an outer wing panel (child of a "wing" bone): follows through, trailing the beat a fraction of a
                    // cycle behind so the wing bends like a real one instead of flapping as a board
                    float clock = motion ? d.wingClock : t, amp = an.amp() * (motion ? d.wingAmp : 1f);
                    float fold = motion ? smooth(d.fold) : (s != null && s.isDiscrete ? 1 : 0);
                    float w = wave(clock * an.speed() - 0.12f + phase, an.flap());
                    yaw += an.side() * (an.base() + amp * w) * (1 - 0.7f * fold);
                }
                case "cape_bend" -> {
                    // a lower panel of the cape (child of the panel above it): the cloth curls further back the harder
                    // it is swinging, lags when the swing changes, and carries a wave that runs down from the shoulders,
                    // slow and soft standing still, a quick flutter when sprinting. amp is how far down the cape it is.
                    if (motion && d.cloth != null) {
                        pitch -= d.cloth.bend[Math.min(b.depth, CapeCloth.HINGES) - 1];
                        break;
                    }
                    float k = an.amp(), sw, sv, sp, clk;
                    if (motion) { sw = d.capeSwing; sv = d.capeSwingV; sp = d.speed; clk = d.rippleClock; }
                    else { sw = s == null ? 0 : s.capeLean; sv = 0; sp = 0.25f; clk = t * 0.55f; }
                    float bend = sw * 0.16f - Math.max(-120f, Math.min(120f, sv)) * 0.02f;
                    bend += (float) Math.sin((clk - phase) * TAU) * (1.1f + 5.5f * Math.min(1.2f, sp));
                    pitch -= Math.max(-9f, Math.min(24f, bend * k));
                }
                case "dangle" -> {
                    // hangs from its pivot and swings: back when you run, up and down when you jump and land, sideways
                    // when you turn your head; a soft idle sway otherwise. amp scales it (a heavy tassel: less)
                    float a = an.amp() == 0 ? 1f : an.amp();   // negative: an upright part (a pom-pom) leans the other way
                    if (motion) {
                        pitch += d.danglePitch * a;
                        roll += d.dangleRoll * a;
                    }
                    pitch += (float) Math.sin((t * 0.5f + phase) * TAU) * 2.5f * a;
                    roll += (float) Math.sin((t * 0.37f + phase) * TAU) * 3f * a;
                }
                case "spin" -> yaw += (t * an.speed() + phase * 360f) % 360f;
                case "bob" -> dy = (float) Math.sin((t * an.speed() + phase) * TAU) * an.amp();
                case "sway" -> roll += (float) Math.sin((t * an.speed() + phase) * TAU) * an.amp();
                case "pet" -> {
                    // bobs up from where it sits (never down into your shoulder); every few seconds a little hop, then
                    // later a sway; leans a touch into your turns
                    dy = -(0.5f + 0.5f * (float) Math.sin((t * an.speed() * 0.5f + phase) * TAU)) * an.amp() * 1.4f;
                    float cyc = (t + phase * 7f) % 7f;
                    if (cyc < 0.5f) dy -= (float) Math.sin(cyc / 0.5f * Math.PI) * 2.5f;
                    else if (cyc > 3.5f && cyc < 4.6f) roll += (float) Math.sin((cyc - 3.5f) / 1.1f * Math.PI) * 3f;
                    if (motion) {
                        pitch += -d.petLookPitch * 0.15f;
                        roll += Math.max(-2f, Math.min(2f, d.petYawV * 0.02f));
                    } else {
                        yaw += (float) Math.sin(t * 0.37f * TAU) * 5f;
                        roll += (float) Math.sin(t * 0.61f * TAU) * 1.5f;
                    }
                }
                case "pet_head" -> {
                    // glances about (quick turns, little holds), now and then a curious tilt; nods with your look
                    yaw += glance(t * 0.19f + phase) * (an.amp() > 0 ? an.amp() : 14f);
                    float cyc = (t + 2.3f + phase * 9f) % 9f;
                    if (cyc < 1.2f) roll += (float) Math.sin(cyc / 1.2f * Math.PI) * 7f;
                    if (motion) pitch += -d.petLookPitch * 0.35f;
                    else pitch += (float) Math.sin(t * 0.43f * TAU) * 5f;
                }
                case "blink" -> {
                    // eyelids: squashed flat (open) except for a quick close every 1 / speed seconds, sometimes twice
                    float f = t * an.speed() + phase;
                    float c = blink(f - (float) Math.floor(f));
                    if (((int) Math.floor(f)) % 3 == 1) c = Math.max(c, blink(f - (float) Math.floor(f) - 0.1f));
                    sy = Math.max(0.02f, c);
                }
                default -> { }
            }
        }
        if (dy != 0) m.translate(0, dy / 16f, 0);
        if (pitch != 0 || yaw != 0 || roll != 0) m.mulPose(Q.rotationZYX(roll * DEG, yaw * DEG, pitch * DEG));
        if (sy != 1) m.scale(1f, sy, 1f);
        m.translate(-px, -py, -pz);
    }

    /** A glance in -1..1: turns quickly and holds at each side (a shaped sine). */
    static float glance(float cycles) {
        float s = (float) Math.sin(cycles * TAU);
        return Math.signum(s) * (float) Math.pow(Math.abs(s), 0.35);
    }

    /** How closed an eyelid is (0..1) at {@code f} of the blink cycle: shut and open again in the first 7%. */
    static float blink(float f) {
        return f < 0 || f > 0.07f ? 0 : (float) Math.sin(f / 0.07f * Math.PI);
    }

    /**
     * Your item skin in place of the item, held in {@code ctx} (first or third person). The matrix stack is at the
     * hand, before the item's own display transform, exactly where vanilla would draw the item model.
     */
    public static boolean itemSkin(CosmeticItem item, String kind, ItemDisplayContext ctx, PoseStack m, SubmitNodeCollector q, int light, boolean glint) {
        CosmeticModel cm = CosmeticAssets.model(item);
        if (cm == null || !cm.itemSpace) return false;
        // the sword is the model's own bones; a tool uses its form from "tools" (a skin without one: the vanilla tool)
        CosmeticModel.Tool tool = kind == null || "sword".equals(kind) ? null : cm.tools.get(kind);
        if (kind != null && !"sword".equals(kind) && tool == null) return false;
        boolean left = ctx.leftHand();
        boolean first = ctx == ItemDisplayContext.FIRST_PERSON_LEFT_HAND || ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
        CosmeticModel.Display d = tool != null ? (first ? tool.firstPerson() : tool.thirdPerson()) : first ? cm.firstPerson : cm.thirdPerson;
        m.pushPose();
        // like vanilla's item Transformation.apply: mirrored for the left hand, pixels to blocks
        float ry = left ? -d.ry() : d.ry(), rz = left ? -d.rz() : d.rz();
        m.translate((left ? -1 : 1) * d.tx() / 16f, d.ty() / 16f, d.tz() / 16f);
        m.mulPose(Q.rotationXYZ(d.rx() * DEG, ry * DEG, rz * DEG));
        m.scale(d.sx(), d.sy(), d.sz());
        m.translate(-0.5f, -0.5f, -0.5f);
        float t = (float) Emotes.clock();
        Sink sink = queue(q);
        cm.updateTextures();
        for (CosmeticModel.Bone b : tool != null ? tool.drawOrder() : cm.drawOrder) {
            if (b.part() == null) continue;
            m.pushPose();
            itemChain(b, t, m);
            sink.part(b.part(), m, layer(cm, b, b.translucent() || cm.tex.partialAlpha), b.emissive ? LightTexture.FULL_BRIGHT : light, 0xFFFFFFFF, glint && !b.emissive);
            if (cm.glow != null) sink.part(b.part(), m, cm.glowLayer(), LightTexture.FULL_BRIGHT, 0xFFFFFFFF, false);
            m.popPose();
        }
        m.popPose();
        CosmeticsPerf.drew();
        return true;
    }

    private static void itemChain(CosmeticModel.Bone b, float t, PoseStack m) {
        if (b.parent != null) itemChain(b.parent, t, m);
        bone(b, null, null, t, m);
    }
}

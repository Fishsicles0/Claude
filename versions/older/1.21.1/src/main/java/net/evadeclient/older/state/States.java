package net.evadeclient.older.state;

import net.evadeclient.cosmetics.CosmeticsEngine;
import net.evadeclient.module.visuals.HitColor;
import net.evadeclient.module.visuals.PackTweaks;
import net.evadeclient.module.visuals.PlayerAnimations;
import net.evadeclient.module.visuals.SkinLayers3D;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.PlayerModelPart;

/** Fills the render states from their entity, with the same numbers 1.21.2 and newer work out. */
public final class States {
    private States() {}

    // One of each is enough: the game draws one mob after the other.
    private static LivingEntityRenderState LIVING = new LivingEntityRenderState();
    private static PlayerRenderState PLAYER = new PlayerRenderState();

    /** You left the world: the last mob drawn would keep all of it in memory. */
    public static void forget() {
        LIVING = new LivingEntityRenderState();
        PLAYER = new PlayerRenderState();
    }

    /** The state of the mob that is about to be drawn; the next one drawn reuses it. */
    public static LivingEntityRenderState of(LivingEntity e, float tick) {
        if (e instanceof AbstractClientPlayer p) { fill(p, PLAYER, tick); return PLAYER; }
        living(e, LIVING, tick);
        return LIVING;
    }

    /** A state of its own, to be changed and drawn by Evade (Paper Doll). */
    public static EntityRenderState create(Entity e, float tick) {
        if (e instanceof AbstractClientPlayer p) { PlayerRenderState s = new PlayerRenderState(); fill(p, s, tick); return s; }
        if (e instanceof LivingEntity l) { LivingEntityRenderState s = new LivingEntityRenderState(); living(l, s, tick); return s; }
        EntityRenderState s = new EntityRenderState();
        entity(e, s, tick);
        return s;
    }

    public static void entity(Entity e, EntityRenderState s, float tick) {
        Minecraft mc = Minecraft.getInstance();
        s.entity = e;
        s.evade$setHurtFade(1f);
        s.evade$setPose(null);
        s.evade$setBodyOnly(false);
        s.ageInTicks = e.tickCount + tick;
        s.boundingBoxWidth = e.getBbWidth();
        s.boundingBoxHeight = e.getBbHeight();
        s.distanceToCameraSq = mc.getEntityRenderDispatcher().camera == null ? 0 : mc.getEntityRenderDispatcher().distanceToSqr(e);
        s.isInvisible = e.isInvisible();
        s.isDiscrete = e.isDiscrete();
        s.nameTag = e.hasCustomName() && (e.isCustomNameVisible() || e == mc.crosshairPickEntity) ? e.getDisplayName() : null;
    }

    private static void living(LivingEntity e, LivingEntityRenderState s, float tick) {
        entity(e, s, tick);
        s.bodyRot = Mth.rotLerp(tick, e.yBodyRotO, e.yBodyRot);
        s.yRot = Mth.wrapDegrees(Mth.rotLerp(tick, e.yHeadRotO, e.yHeadRot) - s.bodyRot);
        s.xRot = e.getViewXRot(tick);
        s.deathTime = e.deathTime > 0 ? e.deathTime + tick : 0f;
        s.hasRedOverlay = e.hurtTime > 0 || e.deathTime > 0;
        s.appearsGlowing = Minecraft.getInstance().shouldEntityAppearGlowing(e);
        s.walkAnimationPos = e.walkAnimation.position(tick);
        s.walkAnimationSpeed = e.walkAnimation.speed(tick);
        s.scale = e.getScale();
        s.pose = e.getPose();
        s.headEquipment = e.getItemBySlot(EquipmentSlot.HEAD);
        s.chestEquipment = e.getItemBySlot(EquipmentSlot.CHEST);
        s.legsEquipment = e.getItemBySlot(EquipmentSlot.LEGS);
        s.feetEquipment = e.getItemBySlot(EquipmentSlot.FEET);
        Guard.run(HitColor.class, "hurt fade", () -> {
            if (e.hurtTime > 0 && HitColor.active()) s.evade$setHurtFade(HitColor.hurtFade(e.hurtTime, e.hurtDuration, tick));
        });
    }

    private static void fill(AbstractClientPlayer p, PlayerRenderState s, float tick) {
        living(p, s, tick);
        s.id = p.getId();
        s.skin = p.getSkin();
        s.arrowCount = p.getArrowCount();
        s.stingerCount = p.getStingerCount();
        s.isSpectator = p.isSpectator();
        s.isCrouching = p.isCrouching();
        s.isUsingItem = p.isUsingItem();
        s.isVisuallySwimming = p.isVisuallySwimming();
        s.isFallFlying = p.isFallFlying();
        s.attackTime = p.getAttackAnim(tick);
        s.swimAmount = p.getSwimAmount(tick);
        s.showCape = p.isModelPartShown(PlayerModelPart.CAPE);
        s.showHat = p.isModelPartShown(PlayerModelPart.HAT);
        s.showJacket = p.isModelPartShown(PlayerModelPart.JACKET);
        s.showLeftSleeve = p.isModelPartShown(PlayerModelPart.LEFT_SLEEVE);
        s.showRightSleeve = p.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE);
        s.showLeftPants = p.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG);
        s.showRightPants = p.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG);
        Guard.run(PlayerAnimations.class, "extract", () -> PlayerAnimations.extract(p, s, tick));
        cape(p, s, tick);
        CosmeticsEngine.extract(p, s);
        elytra(p, s);
        SkinLayers3D.extract(p, s); // after Cosmetics: layers a worn outfit turned off stay off
        if (PackTweaks.hidesStuckIn(p)) s.arrowCount = s.stingerCount = 0;
    }

    /**
     * The angles of the wings. The game's own elytra moves them along each time it is drawn; while a cape's art is drawn
     * in its place, that is done here with the same numbers (ElytraModel).
     */
    private static void elytra(AbstractClientPlayer p, PlayerRenderState s) {
        if (CosmeticsEngine.drawsElytra(s)) {
            float x = 0.2617994f, y = 0f, z = -0.2617994f;
            if (s.isFallFlying) {
                var v = p.getDeltaMovement();
                float k = v.y < 0 ? 1f - (float) Math.pow(-v.normalize().y, 1.5) : 1f;
                x = k * 0.34906584f + (1f - k) * x;
                z = k * -Mth.HALF_PI + (1f - k) * z;
            } else if (s.isCrouching) {
                x = 0.6981317f;
                y = 0.08726646f;
                z = -0.7853982f;
            }
            p.elytraRotX += (x - p.elytraRotX) * 0.1f;
            p.elytraRotY += (y - p.elytraRotY) * 0.1f;
            p.elytraRotZ += (z - p.elytraRotZ) * 0.1f;
        }
        s.elytraRotX = p.elytraRotX;
        s.elytraRotY = p.elytraRotY;
        s.elytraRotZ = p.elytraRotZ;
    }

    /** How far the cape lifts and leans, as the game's own cape does. */
    private static void cape(AbstractClientPlayer p, PlayerRenderState s, float tick) {
        double x = Mth.lerp(tick, p.xCloakO, p.xCloak) - Mth.lerp(tick, p.xo, p.getX());
        double y = Mth.lerp(tick, p.yCloakO, p.yCloak) - Mth.lerp(tick, p.yo, p.getY());
        double z = Mth.lerp(tick, p.zCloakO, p.zCloak) - Mth.lerp(tick, p.zo, p.getZ());
        double sin = Mth.sin(s.bodyRot * Mth.DEG_TO_RAD), cos = -Mth.cos(s.bodyRot * Mth.DEG_TO_RAD);
        float flap = Mth.clamp((float) y * 10f, -6f, 32f);
        s.capeLean = Mth.clamp((float) (x * sin + z * cos) * 100f, 0f, 150f);
        s.capeLean2 = Mth.clamp((float) (x * cos - z * sin) * 100f, -20f, 20f);
        s.capeFlap = flap + Mth.sin(Mth.lerp(tick, p.walkDistO, p.walkDist) * 6f) * 32f * Mth.lerp(tick, p.oBob, p.bob);
    }
}

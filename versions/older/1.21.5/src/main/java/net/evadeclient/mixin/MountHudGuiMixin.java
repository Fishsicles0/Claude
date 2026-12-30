package net.evadeclient.mixin;

import net.evadeclient.module.hud.MountHud;
import net.evadeclient.util.Guard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Mount HUD's riding fixes. Keep Hunger Bar: vanilla skips your hunger bar while a mount's hearts are shown and draws
 * the hearts in its place; here the hunger bar is drawn as usual and the hearts move up a row (two while your air
 * bubbles show). Keep XP Bar: with no waypoints vanilla shows the jump bar for as long as you ride a jumping mount; here
 * it shows only while vanilla would prioritise it (charging, or just jumped) and the XP bar shows otherwise.
 */
@Mixin(Gui.class)
public abstract class MountHudGuiMixin {
    @Redirect(method = "renderPlayerHealth", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Gui;getVehicleMaxHearts(Lnet/minecraft/world/entity/LivingEntity;)I"))
    private int evade$keepHunger(Gui gui, LivingEntity vehicle) {
        int hearts = ((GuiVehicleInvoker) gui).evade$vehicleMaxHearts(vehicle);
        return Guard.getInt(MountHud.class, "keep hunger", () -> MountHud.keepHungerNow() ? 0 : hearts, hearts);
    }

    @Inject(method = "renderVehicleHealth", at = @At("HEAD"))
    private void evade$liftVehicleHearts(GuiGraphics g, CallbackInfo ci) {
        float lift = Guard.getFloat(MountHud.class, "lift hearts", () -> {
            if (!MountHud.keepHungerNow()) return 0f;
            var p = Minecraft.getInstance().player;
            boolean air = p != null && (p.getAirSupply() < p.getMaxAirSupply() || p.isEyeInFluid(net.minecraft.tags.FluidTags.WATER));
            return air ? 20f : 10f;
        }, 0f);
        net.evadeclient.older.GuiPose.of(g).pushMatrix();
        net.evadeclient.older.GuiPose.of(g).translate(0, -lift);
    }

    @Inject(method = "renderVehicleHealth", at = @At("RETURN"))
    private void evade$liftVehicleHeartsEnd(GuiGraphics g, CallbackInfo ci) {
        net.evadeclient.older.GuiPose.of(g).popMatrix();
    }

    /** Keep XP Bar: a jumping mount counts as none for the bars, unless you are charging a jump or just did. */
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = {"renderHotbarAndDecorations", "isExperienceBarVisible"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;jumpableVehicle()Lnet/minecraft/world/entity/PlayerRideableJumping;"))
    private net.minecraft.world.entity.PlayerRideableJumping evade$keepXp(net.minecraft.world.entity.PlayerRideableJumping mount) {
        if (mount == null) return null;
        return Guard.test(MountHud.class, "keep xp", () -> {
            var mc = Minecraft.getInstance();
            return MountHud.keepXpNow() && mc.player.getJumpRidingScale() <= 0f && mount.getJumpCooldown() <= 0
                    && mc.gameMode != null && mc.gameMode.hasExperience();
        }, false) ? null : mount;
    }
}

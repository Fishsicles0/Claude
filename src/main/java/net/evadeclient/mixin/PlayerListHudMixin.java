package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.evadeclient.social.FriendColors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
import net.evadeclient.module.misc.EvadeIcons;
import net.evadeclient.module.visuals.TabTweaks;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerListHudMixin {
    /**
     * Evade Icons: prefix the tab-list name with the player's icon glyph. Because the icon is part of the name,
     * the tab list measures it itself, so wider entries never overlap the name or the ping bars.
     */
    @Inject(method = "getNameForDisplay", at = @At("RETURN"), cancellable = true)
    private void evade$icon(PlayerInfo entry, CallbackInfoReturnable<Component> cir) {
        // Friend Colours first (only the player's own name inside the entry), then the icon in front.
        Component decorated = EvadeIcons.decorate(entry.getProfile().id(), FriendColors.tab(entry, cir.getReturnValue()));
        if (decorated != cir.getReturnValue()) cir.setReturnValue(decorated);
    }

    /**
     * Tab Tweaks "Numeric Ping": the ping as a coloured number, right-aligned where the bars would be. An unknown
     * ping (negative, e.g. just after joining) keeps vanilla's icon.
     */
    @Inject(method = "renderPingIcon", at = @At("HEAD"), cancellable = true)
    private void evade$numericPing(GuiGraphics ctx, int width, int x, int y, PlayerInfo entry, CallbackInfo ci) {
        int ms = entry.getLatency();
        if (ms < 0 || !TabTweaks.numeric()) return;
        Font tr = Minecraft.getInstance().font;
        String text = TabTweaks.pingText(ms);
        ctx.drawString(tr, text, x + width - 1 - tr.width(text), y, TabTweaks.shownPingColor(ms));
        ci.cancel();
    }

    /**
     * Tab Tweaks "Numeric Ping": widen each column from the 13 pixels the bars take to what the widest number
     * needs. {@code 13} occurs exactly once in render (checked against 1.21.11; {@code allow = 1} fails loudly if
     * a later version adds another).
     */
    @ModifyConstant(method = "render", constant = @Constant(intValue = 13), allow = 1)
    private int evade$pingColumn(int vanilla) {
        return TabTweaks.numeric() ? Math.max(vanilla, TabTweaks.pingSpace()) : vanilla;
    }

    /**
     * Tab Tweaks "Hide Header" and "Player Count": render reads the field as null, or with "12 players" above it; the
     * server's header itself is kept.
     */
    @ModifyExpressionValue(method = "render", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;header:Lnet/minecraft/network/chat/Component;", opcode = Opcodes.GETFIELD))
    private Component evade$hideHeader(Component header) {
        return TabTweaks.header(header);
    }

    /** Tab Tweaks "Yourself First", "Friends First" and "Hide NPC Entries": the order (and entries) the list shows. */
    @ModifyReturnValue(method = "getPlayerInfos", at = @At("RETURN"))
    private List<PlayerInfo> evade$arrange(List<PlayerInfo> entries) {
        return TabTweaks.arrange(entries);
    }

    /** Tab Tweaks "Scale": the list is drawn scaled about the top centre of the screen. */
    @Inject(method = "render", at = @At("HEAD"))
    private void evade$scaleStart(GuiGraphics ctx, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
        ctx.pose().pushMatrix();
        float k = TabTweaks.listScale();
        if (k != 1f) ctx.pose().scale(k, k);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void evade$scaleEnd(GuiGraphics ctx, int width, Scoreboard scoreboard, Objective objective, CallbackInfo ci) {
        ctx.pose().popMatrix();
    }

    /** Scale: the list lays itself out in a screen {@code 1 / scale} as wide, so it stays centred once scaled. */
    @ModifyVariable(method = "render", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private int evade$scaledWidth(int width) {
        float k = TabTweaks.listScale();
        return k == 1f ? width : Math.round(width / k);
    }

    /** Tab Tweaks "Hide Footer": render reads the field as null; the server's footer itself is kept. */
    @ModifyExpressionValue(method = "render", at = @At(value = "FIELD",
            target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;footer:Lnet/minecraft/network/chat/Component;", opcode = Opcodes.GETFIELD))
    private Component evade$hideFooter(Component footer) {
        return footer != null && TabTweaks.footerHidden() ? null : footer;
    }
}

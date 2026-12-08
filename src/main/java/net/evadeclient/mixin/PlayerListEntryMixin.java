package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.evadeclient.module.visuals.NickHider;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Nick Hider skins: Own Skin, Hide Cape and Hide Others' Skins. The tab list's heads, the player model
 * ({@code AbstractClientPlayerEntity.getSkin} delegates to the entry) and the spectator and social menus all take a
 * player's skin from their list entry, so swapping it here covers every place a skin is drawn. Your screen only:
 * nothing about skins is ever sent to the server.
 */
@Mixin(PlayerInfo.class)
public abstract class PlayerListEntryMixin {
    @ModifyReturnValue(method = "getSkin", at = @At("RETURN"))
    private PlayerSkin evade$nickSkin(PlayerSkin original) {
        java.util.UUID id = ((PlayerInfo) (Object) this).getProfile().id();
        // A skin you just put on in the Skin Library shows on your own player at once (no rejoin needed here).
        PlayerSkin skin = net.evadeclient.skins.SkinLibrary.ownSkin(id, original);
        // Capes from other cape services, on players without a Minecraft cape (opt-in: Cosmetics, Other Capes).
        skin = net.evadeclient.cosmetics.OtherCapes.apply(id, ((PlayerInfo) (Object) this).getProfile().name(), skin);
        if (NickHider.active() == null) return skin;
        return NickHider.skin(id, skin);
    }
}

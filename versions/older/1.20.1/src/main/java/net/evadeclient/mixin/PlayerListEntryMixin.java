package net.evadeclient.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.authlib.minecraft.MinecraftProfileTexture.Type;
import java.util.Map;
import net.evadeclient.module.visuals.NickHider;
import net.evadeclient.older.PlayerSkin;
import net.evadeclient.older.Skins;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Nick Hider, the Skin Library and Other Capes: the look a player is drawn with, only on your screen; nothing about
 * skins is ever sent to the server. This version asks for the skin, the arms' width, the cape and the elytra one by one.
 */
@Mixin(PlayerInfo.class)
public abstract class PlayerListEntryMixin implements Skins.Worn {
    @Shadow @Final private GameProfile profile;
    @Shadow @Final private Map<Type, ResourceLocation> textureLocations;
    @Shadow protected abstract void registerTextures();
    /** The player's own look, a new object only when a texture came in (Nick Hider and others compare by it). */
    @Unique private PlayerSkin evade$own;

    @Inject(method = "method_2956", at = @At("RETURN"), remap = false, require = 1)
    private void evade$loaded(Type kind, ResourceLocation id, MinecraftProfileTexture texture, CallbackInfo ci) {
        evade$own = Skins.with(evade$own(), kind, id, texture);
    }

    @Unique private PlayerSkin evade$own() {
        PlayerSkin s = evade$own;
        return s != null ? s : (evade$own = Skins.standIn(profile.getId()));
    }

    @Override public PlayerSkin evade$worn() {
        registerTextures();
        java.util.UUID id = profile.getId();
        // A skin you just put on in the Skin Library shows on your own player at once (no rejoin needed here).
        PlayerSkin skin = net.evadeclient.skins.SkinLibrary.ownSkin(id, evade$own());
        // Capes from other cape services, on players without a Minecraft cape (opt-in: Cosmetics, Other Capes).
        skin = net.evadeclient.cosmetics.OtherCapes.apply(id, profile.getName(), skin);
        return NickHider.active() == null ? skin : NickHider.skin(id, skin);
    }

    @ModifyReturnValue(method = "getSkinLocation", at = @At("RETURN"))
    private ResourceLocation evade$skin(ResourceLocation original) { return evade$worn().texture(); }

    @ModifyReturnValue(method = "getModelName", at = @At("RETURN"))
    private String evade$model(String original) { return evade$worn().model().id(); }

    @ModifyReturnValue(method = "getCapeLocation", at = @At("RETURN"))
    private ResourceLocation evade$cape(ResourceLocation original) { return evade$worn().capeTexture(); }

    @ModifyReturnValue(method = "getElytraLocation", at = @At("RETURN"))
    private ResourceLocation evade$elytra(ResourceLocation original) { return evade$worn().elytraTexture(); }
}

package net.evadeclient.older;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.SkinManager;

public final class Skins {
    private Skins() {}

    /** A player's skin: the default one for their id until their own has loaded. */
    public static Supplier<PlayerSkin> lookup(SkinManager skins, GameProfile who) {
        PlayerSkin[] now = {standIn(who.getId())};
        // comes back once for each texture the player has, on the game's own thread
        skins.registerSkins(who, (kind, id, texture) -> now[0] = with(now[0], kind, id, texture), true);
        return () -> now[0];
    }

    /** {@code skin} with one of its textures now loaded. */
    public static PlayerSkin with(PlayerSkin s, MinecraftProfileTexture.Type kind, net.minecraft.resources.ResourceLocation id, MinecraftProfileTexture texture) {
        return switch (kind) {
            case SKIN -> new PlayerSkin(id, texture.getUrl(), s.capeTexture(), s.elytraTexture(), PlayerSkin.Model.byName(texture.getMetadata("model")), s.secure());
            case CAPE -> new PlayerSkin(s.texture(), s.textureUrl(), id, s.elytraTexture(), s.model(), s.secure());
            case ELYTRA -> new PlayerSkin(s.texture(), s.textureUrl(), s.capeTexture(), id, s.model(), s.secure());
        };
    }

    /** The default skin of a player without one of their own. */
    public static PlayerSkin standIn(UUID id) {
        return new PlayerSkin(DefaultPlayerSkin.getDefaultSkin(id), null, null, null, PlayerSkin.Model.byName(DefaultPlayerSkin.getSkinModelName(id)), true);
    }

    public static PlayerSkin of(PlayerInfo info) { return ((Worn) info).evade$worn(); }

    public static PlayerSkin of(AbstractClientPlayer p) {
        var here = net.minecraft.client.Minecraft.getInstance().getConnection();
        PlayerInfo info = here == null ? null : here.getPlayerInfo(p.getUUID());
        return info == null ? standIn(p.getUUID()) : of(info);
    }

    /** Implemented by the game's player list entries (PlayerListEntryMixin). */
    public interface Worn { PlayerSkin evade$worn(); }
}

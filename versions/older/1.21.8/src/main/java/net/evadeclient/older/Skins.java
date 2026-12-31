package net.evadeclient.older;

import com.mojang.authlib.GameProfile;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.client.resources.SkinManager;

public final class Skins {
    private Skins() {}

    /** A player's skin: the default one for their id until their own has loaded. */
    public static Supplier<PlayerSkin> lookup(SkinManager skins, GameProfile who) {
        CompletableFuture<Optional<PlayerSkin>> loading = skins.getOrLoad(who);
        PlayerSkin standIn = DefaultPlayerSkin.get(who);
        return () -> loading.isCompletedExceptionally() ? standIn : loading.getNow(Optional.empty()).orElse(standIn);
    }
}

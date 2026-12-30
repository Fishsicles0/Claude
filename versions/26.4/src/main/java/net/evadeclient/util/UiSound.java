package net.evadeclient.util;

import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;

/** Interface sounds. 26.4 only kept the holder form with every argument; this has the forms Evade uses. */
public final class UiSound {
    private UiSound() {}

    /** Vanilla's volume for interface sounds. */
    private static final float VOLUME = 0.25f;

    public static SimpleSoundInstance forUI(Holder<SoundEvent> sound, float pitch) { return forUI(sound, pitch, VOLUME); }
    public static SimpleSoundInstance forUI(SoundEvent sound, float pitch) { return forUI(sound, pitch, VOLUME); }
    public static SimpleSoundInstance forUI(SoundEvent sound, float pitch, float volume) { return forUI(Holder.direct(sound), pitch, volume); }
    public static SimpleSoundInstance forUI(Holder<SoundEvent> sound, float pitch, float volume) { return SimpleSoundInstance.forUI(sound, pitch, volume); }
}

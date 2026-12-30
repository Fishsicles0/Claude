package net.evadeclient.module.mods;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ModeSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.util.HitConfirm;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;

/**
 * A sound of your choice when the server confirms a hit you landed, so you hear a hit register without looking for it.
 * Only you hear it, and only for hits that really counted: a swing the server turned down stays silent.
 */
public class HitSound extends Module {
    /** Rising Pitch starts over after this long without a hit. */
    private static final long STREAK_MS = 2500;
    /** Rising Pitch: two semitones a hit, up to this many hits. */
    private static final int STREAK_STEPS = 6;

    private final ModeSetting sound = add(new ModeSetting("Sound", "Pling", "Pling", "Bell", "Orb", "Click", "Arrow Ding", "Hi-Hat", "Snare")
            .describe("What plays when a hit lands. Changing it plays the new sound once."));
    private final NumberSetting volume = add(new NumberSetting("Volume", 60, 5, 100, 5)
            .describe("How loud the sound is, on top of your game’s master volume."));
    private final NumberSetting pitch = add(new NumberSetting("Pitch", 1.0, 0.5, 2.0, 0.05)
            .describe("How high the sound is. 1 is its normal pitch."));
    private final BooleanSetting crits = add(new BooleanSetting("Higher On Crits", true)
            .describe("Critical hits play a little higher."));
    private final BooleanSetting rising = add(new BooleanSetting("Rising Pitch", false)
            .describe("Each hit in a row plays higher than the last. It starts over after 2.5 seconds without a hit."));
    private final BooleanSetting playersOnly = add(new BooleanSetting("Players Only", false)
            .describe("Only hits on other players make the sound, not mobs."));
    private final BooleanSetting projectiles = add(new BooleanSetting("Projectile Hits", false)
            .describe("Arrows, tridents and other shots you land play it too. The game has its own ding for arrows that hit players."));

    private static HitSound instance;

    private int streak;
    private long lastAt, lastTick = -1;
    private String heard;
    /** The pitch played last, 0 before the first (tests). */
    private float played;

    public HitSound() {
        super("Hit Sound", "Plays a sound when the server confirms your hit.", Category.MODS);
        instance = this;
    }

    @Override
    protected void onEnable() {
        streak = 0;
        lastTick = -1;
        heard = sound.get();
    }

    /** Lets you hear a sound as you pick it in the menu. */
    @Override
    public void onTick() {
        String now = sound.get();
        if (!now.equals(heard)) {
            heard = now;
            if (mc.screen != null) play(pitch.getFloat());
        }
    }

    /** One of your hits was confirmed (called for every one, whether this mod is on or not). */
    public static void onHit(HitConfirm.Hit hit) {
        HitSound s = instance;
        if (s != null && s.isEnabled()) s.hit(hit);
    }

    private void hit(HitConfirm.Hit hit) {
        if (hit.projectile() && !projectiles.get()) return;
        if (playersOnly.get() && !(mc.level != null && mc.level.getEntity(hit.entityId()) instanceof Player)) return;
        if (EvadeClient.ticks == lastTick) return; // a sweep hurts several at once: one sound
        lastTick = EvadeClient.ticks;
        streak = hit.at() - lastAt > STREAK_MS ? 0 : streak + 1;
        lastAt = hit.at();
        double p = pitch.get();
        if (crits.get() && hit.crit()) p *= 1.25;
        if (rising.get()) p *= Math.pow(2, Math.min(streak, STREAK_STEPS) / 6.0);
        play((float) p);
    }

    private void play(float p) {
        played = Math.max(0.5f, Math.min(2f, p)); // what the sound engine can play
        mc.getSoundManager().play(SimpleSoundInstance.forUI(event(), played, volume.getFloat() / 100f));
    }

    private SoundEvent event() {
        return switch (sound.get()) {
            case "Bell" -> SoundEvents.NOTE_BLOCK_BELL.value();
            case "Orb" -> SoundEvents.EXPERIENCE_ORB_PICKUP;
            case "Click" -> SoundEvents.UI_BUTTON_CLICK.value();
            case "Arrow Ding" -> SoundEvents.ARROW_HIT_PLAYER;
            case "Hi-Hat" -> SoundEvents.NOTE_BLOCK_HAT.value();
            case "Snare" -> SoundEvents.NOTE_BLOCK_SNARE.value();
            default -> SoundEvents.NOTE_BLOCK_PLING.value();
        };
    }

    /** Test hook: the pitch played last (0: nothing yet), then forgotten. */
    public float takePlayedForTest() {
        float p = played;
        played = 0;
        return p;
    }
}

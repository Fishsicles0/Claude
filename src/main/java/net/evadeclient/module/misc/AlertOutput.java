package net.evadeclient.module.misc;

import net.evadeclient.util.Notifications;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import java.util.Locale;

/**
 * Where Notifier, Protection and Better Chat send what they have to say about you: a chat line with Evade's prefix,
 * a toast at the side of the screen, a title in the middle, and an optional UI sound. Only ever shown to you.
 * Safe to call from any thread (it hops onto the client thread).
 */
final class AlertOutput {
    /** The same prefix as {@code CommandManager.print}, so Evade's lines look alike (and Better Chat knows them). */
    static final String PREFIX = "§c§lEVADE §8» §r";
    /** The Output / Alert modes, in menu order. */
    static final String[] MODES = {"Chat", "Toast", "Chat + Toast", "Title"};

    private AlertOutput() {}

    static boolean toChat(String mode) { return "Chat".equalsIgnoreCase(mode) || "Chat + Toast".equalsIgnoreCase(mode); }

    static boolean toToast(String mode) { return "Toast".equalsIgnoreCase(mode) || "Chat + Toast".equalsIgnoreCase(mode); }

    static boolean toTitle(String mode) { return "Title".equalsIgnoreCase(mode); }

    /**
     * One alert through {@code mode}: a chat line "title · body", a toast, or a title with the body as subtitle.
     * {@code title} carries the colour; {@code plainTitle} is the same words for the toast.
     */
    static void send(String mode, Component title, String plainTitle, String body) {
        if (toChat(mode)) chat(Component.empty().append(title).append(Component.literal(" · " + body).withStyle(ChatFormatting.GRAY)));
        if (toToast(mode)) Notifications.push(plainTitle, body, false);
        if (toTitle(mode)) title(title, Component.literal(body).withStyle(ChatFormatting.GRAY));
    }

    /** A chat line with Evade's prefix (styled text, unlike {@code CommandManager.print}). */
    static void chat(Component line) {
        onClient(mc -> {
            if (mc.gui != null) mc.gui.getChat().addMessage(Component.literal(PREFIX).append(line));
        });
    }

    /** A title in the middle of the screen, with the current title timings. */
    static void title(Component title, Component subtitle) {
        onClient(mc -> {
            if (mc.gui == null) return;
            mc.gui.setSubtitle(subtitle == null ? Component.empty() : subtitle);
            mc.gui.setTitle(title);
        });
    }

    /** The sound a Sound / Mention Sound mode names, or null for "Off" (or anything unknown). */
    static SoundEvent sound(String name) {
        if (name == null) return null;
        return switch (name.toLowerCase(Locale.ROOT)) {
            case "pling" -> SoundEvents.NOTE_BLOCK_PLING.value();
            case "bell" -> SoundEvents.NOTE_BLOCK_BELL.value();
            case "anvil" -> SoundEvents.ANVIL_LAND;
            case "xp" -> SoundEvents.EXPERIENCE_ORB_PICKUP;
            default -> null;
        };
    }

    /** Plays the named sound to you alone (UI category, no position); nothing for "Off". */
    static void play(String name, float pitch, float volume) {
        SoundEvent s = sound(name);
        if (s == null) return;
        float v = Math.max(0f, Math.min(1f, volume));
        onClient(mc -> mc.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, v)));
    }

    private static void onClient(java.util.function.Consumer<Minecraft> action) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isSameThread()) action.accept(mc);
        else mc.execute(() -> action.accept(mc));
    }
}

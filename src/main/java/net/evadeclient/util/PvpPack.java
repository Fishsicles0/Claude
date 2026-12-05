package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.repository.PackRepository;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Evade PvP Essentials: an optional resource pack inside the client jar (src/main/resources/resourcepacks/pvp_essentials,
 * built by scripts/build-pvp-pack.py). Off by default, like the shaders: switch it on in Performance > PvP Essentials
 * Pack or in the game's Resource Packs screen. It shrinks held items in first person, clears combat particle clutter
 * and drops the cloud and vignette textures; while it's on, the fire overlay on your own screen is hidden too.
 * All visual.
 */
public final class PvpPack {
    private PvpPack() {}

    public static final Identifier ID = Identifier.fromNamespaceAndPath("evade", "pvp_essentials");
    /** The pack's id in the pack list and options.txt. */
    public static final String PROFILE = ID.toString();

    /** Whether the pack was on at the last check: read every frame the player burns, so cached per tick. */
    private static boolean on;

    /** Registers the pack (off by default) and keeps {@link #isOn()} current. Once, at client init. */
    public static void register() {
        var mod = FabricLoader.getInstance().getModContainer("evade").orElse(null);
        if (mod == null) return;
        boolean ok = ResourceLoader.registerBuiltinPack(ID, mod, Component.literal("Evade PvP Essentials"), PackActivationType.NORMAL);
        if (!ok) EvadeClient.LOG.warn("PvP Essentials: couldn't register the built-in pack");
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(c -> on = enabledNow(c));
    }

    private static boolean enabledNow(Minecraft c) {
        PackRepository m = c.getResourcePackRepository();
        return m != null && m.getSelectedIds().contains(PROFILE);
    }

    /** Whether PvP Essentials is on (as of this tick). */
    public static boolean isOn() { return on; }

    /** Whether the pack is available (registered and found in the jar). */
    public static boolean available() {
        PackRepository m = Minecraft.getInstance().getResourcePackRepository();
        return m != null && m.getAvailableIds().contains(PROFILE);
    }

    /** Whether the client hides the first-person fire overlay because of the pack. */
    public static boolean hidesFire() { return on; }

    /**
     * Turns the pack on (on top of the player's other packs) or off, saves the pack list to options.txt and reloads
     * resources. Returns a short message for a notification. Render thread.
     */
    public static String set(boolean wanted) {
        Minecraft c = Minecraft.getInstance();
        PackRepository m = c.getResourcePackRepository();
        if (m == null || !m.getAvailableIds().contains(PROFILE)) return "PvP Essentials isn't in this build of Evade.";
        if (enabledNow(c) == wanted) return wanted ? "PvP Essentials is already on." : "PvP Essentials is already off.";
        boolean changed = wanted ? m.addPack(PROFILE) : m.removePack(PROFILE);
        if (!changed) return "Couldn't switch PvP Essentials.";
        c.options.updateResourcePacks(m);
        on = wanted;
        return wanted ? "PvP Essentials on: smaller items, no fire or hit clutter." : "PvP Essentials off.";
    }

    /** "On" / "Off" for the setting row. */
    public static String status() {
        if (!available()) return "Not in this build";
        return on ? "On" : "Off";
    }
}

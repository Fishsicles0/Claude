package com.evaderaid.guard;

import org.bukkit.Bukkit;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * 1.6.0: optional hooks into ViaVersion, Floodgate and other anticheats, all through reflection so EvadeAC builds and
 * runs without any of them installed. Every method fails soft (returns "unknown") if the plugin or method is missing.
 */
final class Compat {
    private Compat() {
    }

    /** Protocol numbers: 1.9 is 107. Anything lower is a 1.7/1.8 client (1.8.x = 47, 1.7.x = 4/5). */
    static final int PROTOCOL_1_9 = 107;

    private static volatile Object viaApi;
    private static volatile Method viaPlayerVersion;
    private static volatile boolean viaTried;

    private static volatile Object floodgateApi;
    private static volatile Method floodgateIsPlayer;
    private static volatile boolean floodgateTried;

    static void reset() {
        viaTried = false;
        viaApi = null;
        floodgateTried = false;
        floodgateApi = null;
    }

    /** The client's protocol version from the ViaVersion API, or -1 if ViaVersion is missing or doesn't know yet. */
    static int viaProtocol(UUID id) {
        try {
            if (!viaTried) {
                viaTried = true;
                if (Bukkit.getPluginManager().getPlugin("ViaVersion") != null) {
                    Class<?> via = Class.forName("com.viaversion.viaversion.api.Via");
                    Object api = via.getMethod("getAPI").invoke(null);
                    Class<?> apiType = Class.forName("com.viaversion.viaversion.api.ViaAPI");
                    viaPlayerVersion = apiType.getMethod("getPlayerVersion", UUID.class);
                    viaApi = api;
                }
            }
            if (viaApi == null || viaPlayerVersion == null) return -1;
            Object v = viaPlayerVersion.invoke(viaApi, id);
            return v instanceof Number n ? n.intValue() : -1;
        } catch (Throwable t) {
            viaApi = null;
            return -1;
        }
    }

    /** 3.0.0: Floodgate is installed and answering, so "not Bedrock" is certain. */
    static boolean floodgateOn() {
        return floodgateApi != null;
    }

    /** True/false from the Floodgate API, or null if Floodgate isn't installed. */
    static Boolean floodgate(UUID id) {
        try {
            if (!floodgateTried) {
                floodgateTried = true;
                if (Bukkit.getPluginManager().getPlugin("floodgate") != null) {
                    Class<?> api = Class.forName("org.geysermc.floodgate.api.FloodgateApi");
                    floodgateApi = api.getMethod("getInstance").invoke(null);
                    floodgateIsPlayer = api.getMethod("isFloodgatePlayer", UUID.class);
                }
            }
            if (floodgateApi == null || floodgateIsPlayer == null) return null;
            return (Boolean) floodgateIsPlayer.invoke(floodgateApi, id);
        } catch (Throwable t) {
            floodgateApi = null;
            return null;
        }
    }

    /** Bedrock: Floodgate's answer when it is installed, else the Floodgate UUID shape (00000000-0000-0000-...). */
    static boolean bedrock(UUID id, String name, String prefix) {
        Boolean f = floodgate(id);
        if (f != null) return f;
        if (id.getMostSignificantBits() == 0) return true;
        // Geyser without Floodgate: no reliable marker. A configured username prefix (Floodgate default ".") is a hint.
        return prefix != null && !prefix.isEmpty() && name != null && name.startsWith(prefix);
    }

    /** Another anticheat that does its own setbacks (two plugins teleporting the same player fight each other). */
    static boolean otherSetbackAntiCheat() {
        var pm = Bukkit.getPluginManager();
        return pm.isPluginEnabled("Matrix") || pm.isPluginEnabled("GrimAC") || pm.isPluginEnabled("Grim")
                || pm.isPluginEnabled("Vulcan") || pm.isPluginEnabled("Spartan") || pm.isPluginEnabled("NoCheatPlus");
    }
}

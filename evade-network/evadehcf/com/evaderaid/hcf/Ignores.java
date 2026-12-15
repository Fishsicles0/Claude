package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;

/**
 * P59: asks EssentialsX whether a player has /ignore'd another, so duel, party and friend requests respect it.
 * Reflection only: without Essentials this always says no.
 */
final class Ignores {
    private static Object ess;
    private static Method getUser, isIgnored;
    private static boolean tried;

    private Ignores() {}

    /** True when {@code target} has ignored {@code sender}. */
    static boolean blocks(Player target, Player sender) {
        try {
            if (!tried) {
                tried = true;
                var pl = Bukkit.getPluginManager().getPlugin("Essentials");
                if (pl != null) {
                    ess = pl;
                    getUser = pl.getClass().getMethod("getUser", Player.class);
                    Class<?> iu = Class.forName("com.earth2me.essentials.IUser", false, pl.getClass().getClassLoader());
                    isIgnored = iu.getMethod("isIgnoredPlayer", iu);
                }
            }
            if (ess == null || getUser == null) return false;
            Object t = getUser.invoke(ess, target), s = getUser.invoke(ess, sender);
            return t != null && s != null && (boolean) isIgnored.invoke(t, s);
        } catch (Throwable e) {
            getUser = null;
            Bukkit.getLogger().warning("[EvadeHCF] Essentials ignore check failed, turning it off: " + e);
            return false;
        }
    }
}
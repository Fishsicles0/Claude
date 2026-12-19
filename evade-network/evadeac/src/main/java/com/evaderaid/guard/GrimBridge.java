package com.evaderaid.guard;

import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;

/**
 * 1.8.0: if GrimAC (a separate, free plugin) is installed, its flags show up in EvadeAC like Matrix's do: in the
 * player's history, the staff alert line with buttons, Staff HQ and the confidence score. Grim's movement engine
 * simulates every move a fair player can make, which is something we don't rebuild. We only listen to its public
 * Bukkit event (ac.grim.grimac.api.events.FlagEvent), by reflection, so EvadeAC needs no Grim jar to build or run
 * and no Grim code is in EvadeAC.
 */
final class GrimBridge implements Listener {
    private final EvadeGuard g;
    private Method mUser, mCheck, mUuid, mName, mVl, mVerbose;

    private GrimBridge(EvadeGuard g) {
        this.g = g;
    }

    @SuppressWarnings("unchecked")
    static GrimBridge attach(EvadeGuard g) {
        if (!g.getConfig().getBoolean("grim.bridge", true)) return null;
        if (!Bukkit.getPluginManager().isPluginEnabled("GrimAC")) return null;
        try {
            ClassLoader cl = Bukkit.getPluginManager().getPlugin("GrimAC").getClass().getClassLoader();
            Class<? extends Event> type = (Class<? extends Event>) Class.forName("ac.grim.grimac.api.events.FlagEvent", true, cl);
            GrimBridge b = new GrimBridge(g);
            Bukkit.getPluginManager().registerEvent(type, b, EventPriority.MONITOR, (l, ev) -> {
                if (type.isInstance(ev)) b.flag(ev);
            }, g, true);
            g.getLogger().info("Grim bridge on: GrimAC flags show in EvadeAC alerts, history and Staff HQ.");
            return b;
        } catch (Throwable t) {
            g.getLogger().warning("Grim bridge off (GrimAC API not found): " + t);
            return null;
        }
    }

    void detach() {
        HandlerList.unregisterAll(this);
    }

    private static Method find(Class<?> c, String... names) {
        for (String n : names)
            try {
                Method m = c.getMethod(n);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        return null;
    }

    private void flag(Event ev) {
        try {
            if (mUser == null) mUser = find(ev.getClass(), "getUser", "getPlayer");
            if (mCheck == null) mCheck = find(ev.getClass(), "getCheck");
            if (mVerbose == null) mVerbose = find(ev.getClass(), "getVerbose");
            Object user = mUser.invoke(ev), check = mCheck.invoke(ev);
            if (user == null || check == null) return;
            if (mUuid == null) mUuid = find(user.getClass(), "getUniqueId", "getUUID");
            UUID id = (UUID) mUuid.invoke(user);
            if (mName == null) mName = find(check.getClass(), "getCheckName", "getName");
            if (mVl == null) mVl = find(check.getClass(), "getViolations");
            String name = String.valueOf(mName.invoke(check));
            double vl = mVl == null ? 1 : ((Number) mVl.invoke(check)).doubleValue();
            if (vl < g.cd("grim.min-violations", 5)) return;
            if (g.cset("grim.ignore").contains(name.toLowerCase(Locale.ROOT))) return;
            String verbose = "";
            if (mVerbose != null) {
                Object v = mVerbose.invoke(ev);
                if (v != null) verbose = String.valueOf(v);
            }
            if (verbose.length() > 80) verbose = verbose.substring(0, 80);
            PData d = g.dataAsync(id);
            if (d == null) return;
            // Grim's movement checks can trip while chunks load after a join or world change; skip that window
            long grace = g.ci("grim.join-grace-seconds", 10) * 1000L, now = System.currentTimeMillis();
            if (now - d.joinAt < grace || now - d.worldAt < grace || now - d.respawnAt < grace) return;
            String detail = "vl " + (int) vl + (verbose.isBlank() ? "" : ", " + verbose);
            g.alerts.external(d, "Grim " + name, detail);
        } catch (Throwable t) {
            // a Grim API change must never break EvadeAC; the bridge just goes quiet
        }
    }
}

package net.evadeclient.module.client;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.StringSetting;
import net.evadeclient.util.Notifications;

import java.util.ArrayList;
import java.util.List;

/**
 * Minimal Mode: one switch for a bare client. It turns off everything that draws extras or talks to the internet in the
 * background (cosmetics, Evade Icons, friends and party pings, Discord status, menu and motion blur), and optionally
 * sets FPS Mode to Max FPS. Switch it off and exactly what it turned off comes back.
 */
public class MinimalMode extends Module {
    /** What it turns off, by module class name. */
    static final List<String> TARGETS = List.of(
            "net.evadeclient.module.misc.Cosmetics", "net.evadeclient.module.misc.EvadeIcons", "net.evadeclient.module.misc.Friends",
            "net.evadeclient.module.misc.PartyPing", "net.evadeclient.module.misc.DiscordStatus", "net.evadeclient.module.visuals.MenuBlur",
            "net.evadeclient.module.visuals.InventoryBlur", "net.evadeclient.module.visuals.MotionBlur", "net.evadeclient.module.visuals.ItemPhysics");

    public final BooleanSetting maxFps = add(new BooleanSetting("Max FPS Mode", true)
            .describe("Also sets Performance's FPS Mode to Max FPS while Minimal Mode is on (your mode comes back after)."));
    /** What it turned off (and the FPS Mode it replaced), to give back. */
    private final StringSetting restore = add(new StringSetting("Restore", "", "").maxLength(2000).hidden());

    public MinimalMode() {
        super("Minimal Mode", "One switch for a bare, fast client: no cosmetics, no friends or Discord status, no blur, no Evade online services running in the background. Off brings it all back.", Category.CLIENT);
    }

    private static Module byClass(String name) {
        if (EvadeClient.modules == null) return null;
        for (Module m : EvadeClient.modules.all()) if (m.getClass().getName().equals(name)) return m;
        return null;
    }

    @Override
    protected void onEnable() {
        if (!restore.get().isEmpty()) return; // already applied (e.g. loaded on with a profile)
        List<String> off = new ArrayList<>();
        for (String t : TARGETS) {
            Module m = byClass(t);
            if (m != null && m.isEnabled()) {
                m.setEnabled(false);
                off.add(t);
            }
        }
        var perf = EvadeClient.modules == null ? null : EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
        if (maxFps.get() && perf != null && !"Max FPS".equals(perf.fpsMode.get())) {
            off.add("fps=" + perf.fpsMode.get());
            perf.fpsMode.fromJson(new com.google.gson.JsonPrimitive("Max FPS"));
        }
        off.add("_"); // never empty once applied
        restore.set(String.join(";", off));
        if (mc.player != null) Notifications.push("Minimal Mode", "On: " + (off.size() - 1) + " extras off. Switch it off to bring them back", true);
    }

    @Override
    protected void onDisable() {
        String r = restore.get();
        if (r.isEmpty()) return;
        for (String t : r.split(";")) {
            if (t.startsWith("fps=")) {
                var perf = EvadeClient.modules.get(net.evadeclient.module.mods.Performance.class);
                if (perf != null) perf.fpsMode.fromJson(new com.google.gson.JsonPrimitive(t.substring(4)));
                continue;
            }
            Module m = byClass(t);
            if (m != null && !m.isEnabled()) m.setEnabled(true);
        }
        restore.set("");
    }
}

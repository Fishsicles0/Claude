package com.evaderaid.hcf;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * C6: native Bedrock forms (Floodgate + Cumulus, already on the server with Geyser), reached by reflection so the
 * plugin still loads without Floodgate. Bedrock players get a button list instead of a chest menu, which is clumsy on touch.
 */
final class BedrockForms {
    private static Object api;
    private static Method isFloodgate, sendForm, builder, title, content, button, handler, build, clicked;
    private static boolean tried, ok;

    private BedrockForms() {}

    private static boolean init() {
        if (tried) return ok;
        tried = true;
        try {
            Plugin fg = Bukkit.getPluginManager().getPlugin("floodgate");
            if (fg == null || !fg.isEnabled()) return false;
            ClassLoader cl = fg.getClass().getClassLoader();
            Class<?> apiC = Class.forName("org.geysermc.floodgate.api.FloodgateApi", true, cl);
            api = apiC.getMethod("getInstance").invoke(null);
            isFloodgate = apiC.getMethod("isFloodgatePlayer", UUID.class);
            Class<?> form = Class.forName("org.geysermc.cumulus.form.Form", true, cl);
            sendForm = apiC.getMethod("sendForm", UUID.class, form);
            Class<?> sf = Class.forName("org.geysermc.cumulus.form.SimpleForm", true, cl);
            builder = sf.getMethod("builder");
            Class<?> b = Class.forName("org.geysermc.cumulus.form.SimpleForm$Builder", true, cl);
            title = b.getMethod("title", String.class);
            content = b.getMethod("content", String.class);
            button = b.getMethod("button", String.class);
            handler = b.getMethod("validResultHandler", Consumer.class);
            build = b.getMethod("build");
            clicked = Class.forName("org.geysermc.cumulus.response.SimpleFormResponse", true, cl).getMethod("clickedButtonId");
            ok = true;
        } catch (Throwable t) {
            Bukkit.getLogger().warning("[EvadeHCF] Bedrock forms unavailable: " + t);
        }
        return ok;
    }

    static boolean bedrock(Player p) {
        if (!init()) return false;
        try {
            return (boolean) isFloodgate.invoke(api, p.getUniqueId());
        } catch (Throwable t) {
            return false;
        }
    }

    /** Sends a button list; onClick gets the button index on the main thread. False if it couldn't be sent (use the chest menu). */
    static boolean simple(Plugin plugin, Player p, String t, String body, List<String> buttons, IntConsumer onClick) {
        if (!bedrock(p)) return false;
        try {
            Object b = builder.invoke(null);
            title.invoke(b, strip(t));
            content.invoke(b, strip(body));
            for (String s : buttons) button.invoke(b, strip(s));
            Consumer<Object> h = resp -> {
                try {
                    int id = (int) clicked.invoke(resp);
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (p.isOnline()) onClick.accept(id);
                    });
                } catch (Throwable ignored) {
                }
            };
            handler.invoke(b, h);
            sendForm.invoke(api, p.getUniqueId(), build.invoke(b));
            return true;
        } catch (Throwable ex) {
            plugin.getLogger().warning("Bedrock form failed for " + p.getName() + ": " + ex);
            return false;
        }
    }

    /** Bedrock forms understand § colour codes, so & codes are turned into those. */
    private static String strip(String s) {
        return s == null ? "" : s.replaceAll("&([0-9a-fk-or])", "§$1");
    }
}

package net.evadeclient.legacy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.legacy.module.HudModule;
import net.evadeclient.legacy.module.Module;
import net.evadeclient.legacy.module.Setting;
import org.apache.logging.log4j.LogManager;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Saves what the player changed to {@code config/evade/legacy.json}; anything untouched follows the defaults of the version they run. */
public final class Config {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final File file;
    private String last = "";

    public Config(File gameDir) { file = new File(gameDir, "config/evade/legacy.json"); }

    public void load() {
        if (!file.isFile()) return;
        JsonObject root;
        try {
            root = new JsonParser().parse(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            LogManager.getLogger("Evade").warn("Settings could not be read, starting from the defaults. The old file is kept as legacy.json.broken", e);
            file.renameTo(new File(file.getPath() + ".broken"));
            return;
        }
        for (Module m : Evade.MODULES) {
            JsonElement el = root.get(m.name);
            if (el == null || !el.isJsonObject()) continue;
            JsonObject o = el.getAsJsonObject();
            for (Setting<?> s : m.settings) read(s, o.get(s.name));
            read(m.toggleKey, o.get("toggleKey"));
            try {
                if (m instanceof HudModule && o.has("offX")) {
                    HudModule h = (HudModule) m;
                    h.anchorX = Math.max(0, Math.min(2, o.get("anchorX").getAsInt()));
                    h.anchorY = Math.max(0, Math.min(2, o.get("anchorY").getAsInt()));
                    h.offX = o.get("offX").getAsFloat();
                    h.offY = o.get("offY").getAsFloat();
                }
                if (o.has("on")) m.setOn(o.get("on").getAsBoolean());
            } catch (RuntimeException e) {
                LogManager.getLogger("Evade").warn("Skipped a damaged entry for " + m.name);
            }
        }
        last = write();
    }

    private static void read(Setting<?> s, JsonElement v) {
        if (v == null) return;
        try { s.load(v); } catch (RuntimeException e) { s.reset(); }
    }

    private String write() {
        JsonObject root = new JsonObject();
        for (Module m : Evade.MODULES) {
            JsonObject o = new JsonObject();
            if (m.on() != m.onByDefault) o.addProperty("on", m.on());
            for (Setting<?> s : m.settings) if (s.changed()) o.add(s.name, s.save());
            if (m.toggleKey.get() != 0) o.add("toggleKey", m.toggleKey.save());
            if (m instanceof HudModule && ((HudModule) m).moved()) {
                HudModule h = (HudModule) m;
                o.addProperty("anchorX", h.anchorX);
                o.addProperty("anchorY", h.anchorY);
                o.addProperty("offX", h.offX);
                o.addProperty("offY", h.offY);
            }
            if (!o.entrySet().isEmpty()) root.add(m.name, o);
        }
        return GSON.toJson(root);
    }

    /** Writes only when something changed; through a temporary file, so a crash can't leave half a file. */
    public void save() {
        String now = write();
        if (now.equals(last)) return;
        try {
            file.getParentFile().mkdirs();
            File tmp = new File(file.getPath() + ".tmp");
            Files.write(tmp.toPath(), now.getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            last = now;
        } catch (Exception e) {
            LogManager.getLogger("Evade").warn("Could not save settings", e);
        }
    }
}

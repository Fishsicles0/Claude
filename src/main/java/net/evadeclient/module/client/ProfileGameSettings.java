package net.evadeclient.module.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.StatusSetting;
import net.evadeclient.setting.StringSetting;
import net.evadeclient.util.Notifications;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Profile Game Settings: a profile also carries Minecraft's own mouse sensitivity, field of view and resource packs, so
 * switching profile (or joining a server linked to one) swaps them too. Like every module, whether it's on and its
 * values live in each profile.
 *
 * <p>Your own values (from before a profile changed them) are kept in {@code config/evade/game-settings-own.json},
 * outside every profile, and come back when you switch to a profile that doesn't use this.
 */
public class ProfileGameSettings extends Module {
    public final BooleanSetting setSensitivity = add(new BooleanSetting("Sensitivity", true)
            .describe("This profile sets your mouse sensitivity."));
    public final NumberSetting sensitivity = add(new NumberSetting("Sensitivity %", 100, 0, 200, 1)
            .describe("Mouse sensitivity for this profile, as in Controls (100% is the game's default)."));
    public final BooleanSetting setFov = add(new BooleanSetting("Field Of View", false)
            .describe("This profile sets your field of view."));
    public final NumberSetting fov = add(new NumberSetting("FOV", 70, 30, 110, 1)
            .describe("Field of view for this profile, in degrees."));
    public final BooleanSetting setPacks = add(new BooleanSetting("Resource Packs", false)
            .describe("This profile sets which resource packs are on (the game reloads its textures when they change)."));
    public final StringSetting packs = add(new StringSetting("Pack List", "", "captured from Resource Packs")
            .maxLength(2000)
            .describe("The packs this profile turns on, top first. Use Capture Current to fill it in."));
    public final StatusSetting capture = add((StatusSetting) new StatusSetting("Capture Current",
            () -> "your sensitivity, FOV and packs now", "click: capture")
            .onClick(this::captureCurrent)
            .describe("Saves your current sensitivity, FOV and resource packs into this profile."));

    /** What was applied last ("" before the first time), so nothing is touched while it doesn't change. */
    private String applied = "";
    private int wait;

    public ProfileGameSettings() {
        super("Profile Game Settings", "Each profile carries its own mouse sensitivity, FOV and resource packs, swapped with the profile (also on server-linked profiles).", Category.CLIENT);
    }

    private static Path ownFile() { return FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("game-settings-own.json"); }

    /** Fills the settings from the game's current values. */
    public void captureCurrent() {
        if (mc.options == null) return;
        sensitivity.set(Math.round(mc.options.sensitivity().get() * 200.0) * 1.0);
        fov.set(mc.options.fov().get() * 1.0);
        packs.set(String.join(", ", selectedPacks()));
        setSensitivity.set(true);
        setFov.set(true);
        setPacks.set(true);
        applied = "";
        Notifications.push("Profile Game Settings", "Saved your sensitivity, FOV and packs in this profile", true);
    }

    private List<String> selectedPacks() {
        List<String> out = new ArrayList<>(mc.getResourcePackRepository().getSelectedIds());
        java.util.Collections.reverse(out); // the game lists bottom first; show top first
        out.removeIf(id -> id.equals("vanilla") || id.startsWith("fabric") || id.equals("evade"));
        return out;
    }

    private List<String> wantedPacks() {
        List<String> out = new ArrayList<>();
        for (String s : packs.get().split(",")) if (!s.isBlank()) out.add(s.strip());
        return out;
    }

    private String key() {
        return (setSensitivity.get() ? "s" + sensitivity.get() : "-") + "|" + (setFov.get() ? "f" + fov.get() : "-") + "|"
                + (setPacks.get() ? "p" + packs.get() : "-");
    }

    @Override
    public void onTick() {
        if (mc.options == null || ++wait < 10) return;
        wait = 0;
        String k = key();
        if (k.equals(applied)) return;
        boolean changed = keepOwn();
        applied = k;
        if (setSensitivity.get()) {
            double v = Math.max(0, Math.min(1, sensitivity.get() / 200.0));
            if (Math.abs(mc.options.sensitivity().get() - v) > 1e-4) { mc.options.sensitivity().set(v); changed = true; }
        }
        if (setFov.get()) {
            int v = (int) Math.round(fov.get());
            if (mc.options.fov().get() != v) { mc.options.fov().set(v); changed = true; }
        }
        if (setPacks.get()) changed |= applyPacks(wantedPacks());
        if (changed) mc.options.save();
    }

    /** Turns on exactly {@code topFirst} (packs that aren't installed are skipped); reloads only when that changes. */
    private boolean applyPacks(List<String> topFirst) {
        var repo = mc.getResourcePackRepository();
        repo.reload();
        LinkedHashSet<String> want = new LinkedHashSet<>();
        // Keep the built-in base packs (vanilla, Fabric's, Evade's) where they are, then the profile's, bottom first.
        for (String id : repo.getSelectedIds()) if (id.equals("vanilla") || id.startsWith("fabric") || id.equals("evade")) want.add(id);
        List<String> bottomFirst = new ArrayList<>(topFirst);
        java.util.Collections.reverse(bottomFirst);
        List<String> missing = new ArrayList<>();
        for (String id : bottomFirst) {
            if (repo.getAvailableIds().contains(id)) want.add(id); else missing.add(id);
        }
        if (new ArrayList<>(repo.getSelectedIds()).equals(new ArrayList<>(want))) return false;
        repo.setSelected(want);
        mc.options.updateResourcePacks(repo);
        if (!missing.isEmpty()) Notifications.push("Profile Game Settings", "Not installed: " + String.join(", ", missing), false);
        return true;
    }

    /**
     * Your own values, kept only for what a profile actually sets, from before it did. One a profile no longer sets
     * goes back to yours (a profile that only sets sensitivity doesn't leave you with the last one's FOV, and one you
     * changed yourself is never touched). Returns whether the game's settings changed.
     */
    private boolean keepOwn() {
        try {
            JsonObject own = readOwn();
            boolean old = own.size() > 0 && !own.has("each"); // written by an older Evade: holds all three, set or not
            JsonObject before = own.deepCopy();
            boolean changed = false;
            if (!setSensitivity.get()) {
                if (own.has("sensitivity") && !old) changed |= ownSensitivity(own);
                own.remove("sensitivity");
            } else if (!own.has("sensitivity")) own.addProperty("sensitivity", mc.options.sensitivity().get());
            if (!setFov.get()) {
                if (own.has("fov") && !old) changed |= ownFov(own);
                own.remove("fov");
            } else if (!own.has("fov")) own.addProperty("fov", mc.options.fov().get());
            if (!setPacks.get()) {
                if (own.has("packs") && !old) changed |= ownPacks(own);
                own.remove("packs");
            } else if (!own.has("packs")) {
                JsonArray p = new JsonArray();
                for (String id : selectedPacks()) p.add(id);
                own.add("packs", p);
            }
            own.addProperty("each", true);
            if (!own.equals(before)) {
                Files.createDirectories(ownFile().getParent());
                Files.writeString(ownFile(), own.toString());
            }
            return changed;
        } catch (Exception e) {
            EvadeClient.LOG.warn("Profile Game Settings: couldn't keep your own values: {}", e.toString());
            return false;
        }
    }

    private static JsonObject readOwn() throws java.io.IOException {
        if (!Files.exists(ownFile())) return new JsonObject();
        try {
            return JsonParser.parseString(Files.readString(ownFile())).getAsJsonObject();
        } catch (RuntimeException e) {
            return new JsonObject(); // damaged: start over from what's set now
        }
    }

    private boolean ownSensitivity(JsonObject own) {
        mc.options.sensitivity().set(own.get("sensitivity").getAsDouble());
        return true;
    }

    private boolean ownFov(JsonObject own) {
        mc.options.fov().set(own.get("fov").getAsInt());
        return true;
    }

    private boolean ownPacks(JsonObject own) {
        List<String> p = new ArrayList<>();
        for (var e : own.getAsJsonArray("packs")) p.add(e.getAsString());
        return applyPacks(p);
    }

    @Override
    protected void onDisable() {
        applied = "";
        try {
            if (mc.options == null || !Files.exists(ownFile())) return;
            JsonObject own = readOwn();
            if (own.has("sensitivity")) ownSensitivity(own);
            if (own.has("fov")) ownFov(own);
            if (own.has("packs")) ownPacks(own);
            mc.options.save();
            Files.deleteIfExists(ownFile());
        } catch (Exception e) {
            EvadeClient.LOG.warn("Profile Game Settings: couldn't put your own values back: {}", e.toString());
        }
    }

    /** Test hook: apply now. */
    public void applyForTests() { wait = 10; applied = ""; onTick(); }

    static List<String> split(String s) { return Arrays.asList(s.split(",")); }
}

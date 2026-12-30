package net.evadeclient.legacy.module;

import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.List;

/** One Evade mod: a switch, its options and what it does each tick. */
public abstract class Module {
    protected static final MinecraftClient mc = MinecraftClient.getInstance();

    public enum Category {
        CONTROLS("Controls", "nav/controls"), HUD("HUD", "nav/hud"), VISUALS("Visuals", "nav/visuals"), MISC("Misc", "nav/misc");
        public final String title, icon;
        Category(String title, String icon) { this.title = title; this.icon = icon; }
    }

    public final String name, description, icon;
    public final Category category;
    public final boolean onByDefault;
    private boolean enabled;
    public final List<Setting<?>> settings = new ArrayList<Setting<?>>();
    /** Turns the mod on and off from the keyboard. */
    public final Setting.Key toggleKey = new Setting.Key("Toggle Key", 0);

    protected Module(String name, String description, String icon, Category category, boolean onByDefault) {
        this.name = name; this.description = description; this.icon = icon; this.category = category; this.onByDefault = onByDefault;
        this.enabled = onByDefault;
    }

    protected <S extends Setting<?>> S add(S s) { settings.add(s); return s; }
    protected Setting.Bool bool(String n, boolean v) { return add(new Setting.Bool(n, v)); }
    protected Setting.Num num(String n, double v, double min, double max, double step, String unit) { return add(new Setting.Num(n, v, min, max, step, unit)); }
    protected Setting.Mode mode(String n, String... o) { return add(new Setting.Mode(n, o)); }
    protected Setting.Colour colour(String n, int argb) { return add(new Setting.Colour(n, argb)); }
    protected Setting.Key key(String n, int code) { return add(new Setting.Key(n, code)); }
    protected Setting.Str text(String n, String v, int max) { return add(new Setting.Str(n, v, max)); }

    public boolean on() { return enabled; }

    public void setOn(boolean on) {
        if (on == enabled) return;
        enabled = on;
        if (on) onEnable(); else onDisable();
    }

    protected void onEnable() {}
    protected void onDisable() {}
    /** Every game tick while on and in a world. */
    public void tick() {}
}

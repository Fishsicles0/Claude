package net.evadeclient.setting;

import com.google.gson.JsonElement;

public abstract class Setting<T> {
    private final String name;
    protected T value;
    private final T defaultValue;
    private boolean hidden;
    private String description = "";

    protected Setting(String name, T value) {
        this.name = name;
        this.value = value;
        this.defaultValue = value;
    }

    /**
     * Saved and loaded with the config like any other setting, but never shown: not in the menu, search, chat
     * {@code .set} or the website. For state a module remembers by itself (e.g. the last server joined).
     * Use as {@code add(new BooleanSetting("Last Sprint", false).hidden())}.
     */
    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S hidden() {
        this.hidden = true;
        return (S) this;
    }

    /** Whether this setting is persisted state that the menu and commands leave out (see {@link #hidden()}). */
    public boolean isHidden() { return hidden; }

    /**
     * A one-line explanation of what the setting does, shown as a tooltip in the menu and matched by search.
     * Use as {@code add(new BooleanSetting("Hide In Menus", false).describe("Hidden while a menu is open."))}.
     */
    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S describe(String description) {
        this.description = description == null ? "" : description.strip();
        return (S) this;
    }

    /** What the setting does, or "" when it has no description (see {@link #describe}). */
    public String getDescription() { return description; }

    private String group;
    private Setting<Boolean> parent;

    /**
     * Optional: the section the menu lists this setting under ("Zoom", "Feel"). Settings without one are grouped by
     * the menu itself. Use as {@code add(new NumberSetting("Max Zoom", ...).group("Zoom"))}.
     */
    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S group(String name) {
        this.group = name == null || name.isBlank() ? null : name.strip();
        return (S) this;
    }

    /** The section set with {@link #group}, or null. */
    public String getGroup() { return group; }

    /**
     * Optional: this setting only matters while {@code toggle} is on. The menu indents it under that switch and dims
     * it while the switch is off. Use as {@code add(new NumberSetting("Scroll Step %", ...).dependsOn(scroll))}.
     */
    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S dependsOn(Setting<Boolean> toggle) {
        this.parent = toggle == this ? null : toggle;
        return (S) this;
    }

    /** The switch set with {@link #dependsOn}, or null. */
    public Setting<Boolean> getDependsOn() { return parent; }

    private java.util.function.BooleanSupplier activeWhen;

    /**
     * Optional: this setting only matters while {@code when} holds, e.g. while another setting has a certain mode
     * ("Fixed Sensitivity %" only with Sensitivity Mode: Fixed). The menu indents and dims it like {@link #dependsOn}.
     */
    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S activeWhen(java.util.function.BooleanSupplier when) {
        this.activeWhen = when;
        return (S) this;
    }

    /** Whether the setting does anything right now: its switch is on and its condition holds (true when it has neither). */
    public boolean isLive() {
        if (parent != null && !Boolean.TRUE.equals(parent.get())) return false;
        try {
            return activeWhen == null || activeWhen.getAsBoolean();
        } catch (RuntimeException e) {
            return true;
        }
    }

    /** Whether the menu shows this setting under another one (it has a switch or a condition). */
    public boolean isDependent() { return parent != null || activeWhen != null; }

    /** Put the setting back to the value it was created with. */
    public void reset() { set(defaultValue); }

    public boolean isDefault() { return java.util.Objects.equals(value, defaultValue); }

    /** The value the setting was created with (what {@link #reset()} goes back to). */
    public T getDefault() { return defaultValue; }

    public String getName() { return name; }
    public T get() { return value; }
    public void set(T value) { this.value = value; }

    public abstract JsonElement toJson();
    public abstract void fromJson(JsonElement json);
    public abstract String display();

    // ------------------------------------------------------------------ config helpers

    /**
     * Apply a saved value. Anything this setting can't read leaves it at its default (not at whatever it was
     * before), so switching to a profile with a broken entry never keeps the previous profile's value.
     */
    public void loadJson(JsonElement json) {
        value = defaultValue;
        if (json == null || json.isJsonNull()) return;
        try {
            fromJson(json);
        } catch (RuntimeException e) {
            value = defaultValue;
        }
    }

    /** The default value as it would be saved. Does not change the setting. */
    public JsonElement defaultJson() {
        T current = value;
        value = defaultValue;
        try {
            return toJson();
        } finally {
            value = current;
        }
    }

    /**
     * {@code json} as this setting would save it after loading it: clamped, snapped, trimmed, or the default when
     * it can't be read. Does not change the setting.
     */
    public JsonElement normalizeJson(JsonElement json) {
        T current = value;
        try {
            loadJson(json);
            return toJson();
        } catch (RuntimeException e) {
            return defaultJson();
        } finally {
            value = current;
        }
    }

    /** Whether loading {@code json} would leave this setting at its default. Does not change the setting. */
    public boolean isDefaultJson(JsonElement json) {
        T current = value;
        try {
            loadJson(json);
            return isDefault();
        } catch (RuntimeException e) {
            return false;
        } finally {
            value = current;
        }
    }
}

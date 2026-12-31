package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.module.ModuleManager;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.setting.Setting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.platform.InputConstants;
import java.util.ArrayList;
import java.util.List;

/**
 * Every key binding in one list: Evade's mod toggle keys (with their Toggle / Hold mode and Ctrl, Shift, Alt
 * modifiers), Evade's key settings (Zoom Key, Menu Key, ...) and the game's own controls, plus who shares a key with
 * whom. Used by the Keybinds page, {@code .binds} and the menu's conflict warnings. Key codes are GLFW key codes, or
 * {@link KeySetting#mouseCode} for mouse buttons.
 */
public final class Keybinds {
    /** Modifier flags a mod bind can need held with its key. */
    public static final int CTRL = 1, SHIFT = 2, ALT = 4, ALL_MODS = CTRL | SHIFT | ALT;
    /** On a game control: it only works while the debug key (F3) is held, so it never fires with a plain press. */
    public static final int F3 = 8;

    private Keybinds() {}

    /** What kind of thing a {@link Binding} changes. */
    public enum Kind { MOD, SETTING, GAME }

    /**
     * One binding: {@code owner} is the Module (its toggle key), the KeySetting or the game's KeyBinding. {@code mods}
     * is only ever set for mod toggle keys and text hotkeys, and to {@link #F3} for the game's debug shortcuts.
     */
    public record Binding(Kind kind, Object owner, String name, String group, int code, int mods, boolean hold) {
        public boolean bound() { return code != Keys.NONE; }
        public boolean game() { return kind == Kind.GAME; }
        /** "Ctrl + Shift + K", or "None". */
        public String keyText() { return comboName(code, mods); }
    }

    // ------------------------------------------------------------------ modifiers

    /** The modifier flags held right now. */
    public static int heldMods() {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.getWindow() == null) return 0;
        var w = mc.getWindow();
        int m = 0;
        if (Keys.keyDown(InputConstants.KEY_LCONTROL) || Keys.keyDown(InputConstants.KEY_RCONTROL)) m |= CTRL;
        if (Keys.keyDown(InputConstants.KEY_LSHIFT) || Keys.keyDown(InputConstants.KEY_RSHIFT)) m |= SHIFT;
        if (Keys.keyDown(InputConstants.KEY_LALT) || Keys.keyDown(InputConstants.KEY_RALT)) m |= ALT;
        return m;
    }

    /** The modifier flag a key is (both sides count), or 0 for any other key. */
    public static int modifierOf(int code) {
        return switch (code) {
            case InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL -> CTRL;
            case InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT -> SHIFT;
            case InputConstants.KEY_LALT, InputConstants.KEY_RALT -> ALT;
            default -> 0;
        };
    }

    /** "Ctrl + Shift + " style prefix for {@code mods} ("" for none). */
    public static String modsPrefix(int mods) {
        StringBuilder b = new StringBuilder();
        if ((mods & F3) != 0) b.append(debugKeyName()).append(" + ");
        if ((mods & CTRL) != 0) b.append("Ctrl + ");
        if ((mods & SHIFT) != 0) b.append("Shift + ");
        if ((mods & ALT) != 0) b.append("Alt + ");
        return b.toString();
    }

    /** The key held for the game's debug shortcuts: F3, unless the player moved it. */
    private static String debugKeyName() {
        Minecraft mc = Minecraft.getInstance();
        int code = mc == null || mc.options == null ? Keys.NONE : gameCode(mc.options.keyDebugModifier);
        return code == Keys.NONE ? "F3" : KeySetting.keyName(code);
    }

    public static String comboName(int code, int mods) {
        if (code == Keys.NONE) return "None";
        return modsPrefix(mods) + KeySetting.keyName(code);
    }

    // ------------------------------------------------------------------ listing

    /** Every binding: mods (unbound ones too), then Evade key settings, then the game's controls. */
    public static List<Binding> all() {
        List<Binding> out = new ArrayList<>();
        if (EvadeClient.modules == null) return out;
        for (Module m : EvadeClient.modules.all()) {
            if (m.getCategory() == Category.CLIENT) continue;
            out.add(new Binding(Kind.MOD, m, m.getName(), "Evade mods", m.getKey(), m.getBindMods(), m.isHoldBind()));
        }
        for (Module m : EvadeClient.modules.all()) {
            for (Setting<?> s : m.getSettings()) {
                if (s.isHidden() || !(s instanceof KeySetting k)) continue;
                out.add(new Binding(Kind.SETTING, k, settingLabel(m, k), "Evade keys", k.get(), 0, false));
            }
        }
        out.addAll(net.evadeclient.module.misc.TextHotkeys.bindings());
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.options != null) {
            for (KeyMapping kb : mc.options.keyMappings) {
                String group;
                try { group = kb.getCategory().label().getString(); } catch (RuntimeException e) { group = "Game"; }
                out.add(new Binding(Kind.GAME, kb, gameName(kb), group, gameCode(kb), needsF3(kb) ? F3 : 0, false));
            }
        }
        return out;
    }

    /** A vanilla key's name in sentence case; the two hotbar "Activator" keys get the plain names players know them by. */
    public static String gameName(KeyMapping kb) {
        return switch (kb.getName()) {
            case "key.saveToolbarActivator" -> "Save hotbar";
            case "key.loadToolbarActivator" -> "Load hotbar";
            // Sentence case like every other label ("Pick block", "Save hotbar").
            default -> net.evadeclient.gui.menu.SettingsPage.sentence(withoutF3(Component.translatable(kb.getName()).getString()));
        };
    }

    /** How a mod's name says its key is an F3 shortcut: Iris's "Reload Shaders (F3 + )". The key chip shows the F3 instead. */
    private static final String F3_NAME = "(F3 + )";

    private static String withoutF3(String name) {
        return name.endsWith(F3_NAME) ? name.substring(0, name.length() - F3_NAME.length()).strip() : name;
    }

    /** Whether a game control only works while F3 is held: the game's debug shortcuts, not F3 itself. */
    public static boolean needsF3(KeyMapping kb) {
        var o = Minecraft.getInstance().options;
        if (kb == o.keyDebugOverlay || kb == o.keyDebugModifier) return false;
        for (KeyMapping d : o.debugKeys) if (d == kb) return true;
        return Component.translatable(kb.getName()).getString().endsWith(F3_NAME);
    }

    /** Hand-written names for module keys whose built name reads as machine text ("World map open key"). */
    private static final java.util.Map<String, String> KEY_LABELS = java.util.Map.ofEntries(
            java.util.Map.entry("World Map|Open Key", "Open world map"),
            java.util.Map.entry("Quick Play|Open Key", "Open Quick Play"),
            java.util.Map.entry("Clips|Save Clip Key", "Save clip"),
            java.util.Map.entry("Clips|Open Clips App", "Open the Clips app"),
            java.util.Map.entry("Cosmetics|Emote Wheel Key", "Emote wheel"),
            java.util.Map.entry("Party Ping|Ping Key", "Party ping"),
            java.util.Map.entry("HUD Toggle|Toggle Key", "Show or hide the HUD"),
            java.util.Map.entry("Toggle Sprint|Toggle Key", "Toggle sprint"),
            java.util.Map.entry("Replay|Marker Key", "Add a replay marker"),
            java.util.Map.entry("Replay|Start / Save Key", "Start or save a replay"),
            java.util.Map.entry("Stopwatch|Lap Key", "Stopwatch lap"),
            java.util.Map.entry("Stopwatch|Reset Key", "Reset the stopwatch"),
            java.util.Map.entry("Stopwatch|Start/Pause Key", "Start or pause the stopwatch"),
            java.util.Map.entry("Coordinates|Copy Key", "Copy coordinates"),
            java.util.Map.entry("Coordinates|Share Key", "Share coordinates"),
            java.util.Map.entry("Waypoints|Quick Add Key", "Add a waypoint here"),
            java.util.Map.entry("Minimap|Zoom Key", "Minimap zoom"),
            java.util.Map.entry("FOV Changer|Alt FOV Key", "Alternate FOV"),
            java.util.Map.entry("Frame Time Graph|Freeze Key", "Freeze the frame time graph"),
            java.util.Map.entry("Camera Distance|Scroll Key", "Camera distance scroll"),
            java.util.Map.entry("Camera Distance|Swap Shoulder Key", "Swap camera shoulder"),
            java.util.Map.entry("Item Counter|Pin Held Item", "Pin the held item"),
            java.util.Map.entry("Schematics|Nudge Back", "Nudge schematic back"),
            java.util.Map.entry("Schematics|Nudge Forward", "Nudge schematic forward"),
            java.util.Map.entry("Schematics|Nudge Left", "Nudge schematic left"),
            java.util.Map.entry("Schematics|Nudge Right", "Nudge schematic right"),
            java.util.Map.entry("Schematics|Nudge Up", "Nudge schematic up"),
            java.util.Map.entry("Schematics|Nudge Down", "Nudge schematic down"),
            java.util.Map.entry("Schematics|Layer Up Key", "Schematic layer up"),
            java.util.Map.entry("Schematics|Layer Down Key", "Schematic layer down"),
            java.util.Map.entry("Schematics|Mirror Key", "Mirror schematic"),
            java.util.Map.entry("Schematics|Rotate Key", "Rotate schematic"),
            java.util.Map.entry("Schematics|Selection Corner Key", "Set a selection corner"));

    /** "Zoom Key", or "Waypoints Quick Add Key" when the setting's name doesn't already say which mod it is. */
    public static String settingLabel(Module m, KeySetting k) {
        String hand = KEY_LABELS.get(m.getName() + "|" + k.getName());
        if (hand != null) return hand;
        boolean named = m instanceof ClientSettings || ModuleManager.normalize(k.getName()).startsWith(ModuleManager.normalize(m.getName()));
        // Sentence case, as the settings page shows labels ("Zoom key").
        // "Zoom key" on a page of keys is just "Zoom" (CRITIQUE6).
        if (named) return dropKey(net.evadeclient.gui.menu.SettingsPage.sentence(k.getName()));
        // "Party Ping" + "Ping Key" is "Party ping key", not "Party Ping Ping Key".
        String mn = m.getName(), kn = k.getName();
        String last = mn.substring(mn.lastIndexOf(' ') + 1);
        String full = kn.startsWith(last + " ") ? mn + kn.substring(last.length()) : mn + " " + kn;
        return dropKey(net.evadeclient.gui.menu.SettingsPage.sentence(full));
    }

    private static String dropKey(String label) {
        return label.endsWith(" key") && label.length() > 4 ? label.substring(0, label.length() - 4) : label;
    }

    /** A game binding's key as Evade stores codes (mouse buttons as {@link KeySetting#mouseCode}). */
    public static int gameCode(KeyMapping kb) {
        if (kb.isUnbound()) return Keys.NONE;
        InputConstants.Key bound = net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper.getBoundKeyOf(kb);
        return switch (bound.getType()) {
            case KEYSYM -> bound.getValue();
            case MOUSE -> KeySetting.mouseCode(bound.getValue());
            default -> Keys.NONE;
        };
    }

    // ------------------------------------------------------------------ conflicts

    /**
     * Whether two bindings fire on the same press. Evade binds clash when key and modifiers are the same; a game
     * control has no modifiers and fires whatever else is held, so it clashes with any Evade bind on its key.
     * Two game controls on one key are the game's own business and are flagged too. An F3 shortcut only meets other F3
     * shortcuts, and the ones the game itself puts on one key (F3 + C copies your location, held it crashes) are meant to.
     */
    public static boolean clash(Binding a, Binding b) {
        if (menuOnly(a) != menuOnly(b)) return false;
        if (a.owner() == b.owner() || !a.bound() || !b.bound() || a.code() != b.code()) return false;
        if ((a.mods() & F3) != (b.mods() & F3)) return false;
        if (a.owner() instanceof KeyMapping x && b.owner() instanceof KeyMapping y
                && x.getCategory() == KeyMapping.Category.DEBUG && y.getCategory() == KeyMapping.Category.DEBUG && x.isDefault() && y.isDefault()) return false;
        if (a.game() || b.game()) return true;
        return a.mods() == b.mods();
    }

    /** Minecraft 26.4's "repeat recipe or trade" key only works inside a crafting or trading screen, where Evade's keys don't. */
    public static boolean menuOnly(KeyMapping kb) { return "key.repeatRecipeOrTrade".equals(kb.getName()); }
    private static boolean menuOnly(Binding b) { return b.owner() instanceof KeyMapping kb && menuOnly(kb); }

    /** The bindings in {@code all} that clash with {@code b}. */
    public static List<Binding> conflicts(Binding b, List<Binding> all) {
        List<Binding> out = new ArrayList<>();
        for (Binding o : all) if (clash(b, o)) out.add(o);
        return out;
    }

    /** Names of everything that clashes with a mod bind of {@code code} + {@code mods} ({@code self} left out). */
    public static List<String> conflictNames(int code, int mods, Object self) {
        Binding probe = new Binding(Kind.MOD, self, "", "", code, mods, false);
        List<String> out = new ArrayList<>();
        for (Binding o : all()) if (clash(probe, o)) out.add(o.name());
        return out;
    }

    /** How many bindings clash with at least one other one. */
    public static int conflictCount() {
        List<Binding> all = all();
        int n = 0;
        for (Binding b : all) if (!conflicts(b, all).isEmpty()) n++;
        return n;
    }

    /** Keys worth suggesting for a new bind, easiest to reach from WASD first. */
    public static final int[] NEAR_HAND = { KeySetting.mouseCode(3), KeySetting.mouseCode(4), // thumb buttons
            70 /*F*/, 67 /*C*/, 86 /*V*/, 71 /*G*/, 90 /*Z*/, 88 /*X*/, 66 /*B*/, 69 /*E*/, 82 /*R*/,
            81 /*Q*/, 84 /*T*/, 52 /*4*/, 53 /*5*/, 54 /*6*/, 72 /*H*/, 89 /*Y*/, 290, 291, 292, 293,
            // then the rest, nearest first, so there is always something to suggest
            85 /*U*/, 74 /*J*/, 78 /*N*/, 77 /*M*/, 55 /*7*/, 56 /*8*/, 73 /*I*/, 75 /*K*/, 79 /*O*/, 294, 295, 296, 297,
            // 3.6 added more Evade keys: with many mods installed the list above can all be taken
            80 /*P*/, 76 /*L*/, 57 /*9*/, 48 /*0*/, 59 /*;*/, 39 /*'*/, 91 /*[*/, 93 /*]*/, 299 /*F10*/, 301 /*F12*/,
            320, 321, 322, 323, 324, 325, 326, 327, 328, 329 /*keypad 0-9*/ };

    /**
     * The easiest-to-reach keyboard key that nothing in {@code all} is bound to (mouse thumb buttons left out: not
     * every mouse has them), or {@link Keys#NONE} when every one is taken.
     */
    public static int freeKey(List<Binding> all) {
        java.util.Set<Integer> used = new java.util.HashSet<>();
        for (Binding b : all) if (b.bound()) used.add(b.code());
        for (int code : NEAR_HAND) if (!KeySetting.isMouse(code) && !used.contains(code)) return code;
        return Keys.NONE;
    }

    // ------------------------------------------------------------------ changing

    /** Bind {@code b} to {@code code} (keeping a mod's modifiers). False when that binding can't take it. */
    public static boolean rebind(Binding b, int code) {
        Object owner = b.owner();
        if (owner instanceof Module m) {
            if (code != Keys.NONE && !KeySetting.isValidKey(code) && !KeySetting.isValidMouse(code)) return false;
            m.setKey(code);
        } else if (owner instanceof KeySetting k) {
            if (!k.accepts(code)) return false;
            if (code == Keys.NONE && EvadeClient.modules.get(ClientSettings.class).menuKey == k) return false;
            k.set(code);
        } else if (owner instanceof net.evadeclient.module.misc.TextHotkeys.Hotkey h) {
            if (code != Keys.NONE && !net.evadeclient.module.misc.TextHotkeys.validKey(code)) return false;
            h.key = code;
            if (code == Keys.NONE) h.mods = 0;
        } else if (owner instanceof KeyMapping kb) {
            InputConstants.Key key = code == Keys.NONE ? InputConstants.UNKNOWN
                    : KeySetting.isMouse(code) ? InputConstants.Type.MOUSE.getOrCreate(KeySetting.mouseButton(code))
                    : Keys.KEYBOARD.getOrCreate(code);
            setGameKey(kb, key);
        } else {
            return false;
        }
        saveAfter(b);
        return true;
    }

    /** Put {@code b} back to its default key (and, for a mod, a plain toggle bind). */
    public static void reset(Binding b) {
        Object owner = b.owner();
        if (owner instanceof Module m) {
            m.setKey(EvadeClient.config.defaultKey(m));
            m.setBindMods(0);
            m.setHoldBind(false);
        } else if (owner instanceof KeySetting k) {
            k.reset();
        } else if (owner instanceof KeyMapping kb) {
            setGameKey(kb, kb.getDefaultKey());
        }
        saveAfter(b);
    }

    /** Whether {@code b} is at its default. */
    public static boolean isDefault(Binding b) {
        Object owner = b.owner();
        if (owner instanceof Module m) return m.getKey() == EvadeClient.config.defaultKey(m) && m.getBindMods() == 0 && !m.isHoldBind();
        if (owner instanceof KeySetting k) return k.isDefault();
        if (owner instanceof KeyMapping kb) return kb.isDefault();
        return true;
    }

    private static void setGameKey(KeyMapping kb, InputConstants.Key key) {
        kb.setKey(key);
        KeyMapping.resetMapping();
    }

    private static void saveAfter(Binding b) {
        if (b.game()) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.options != null) mc.options.save();
        } else if (EvadeClient.config != null) {
            EvadeClient.config.save();
        }
    }
}

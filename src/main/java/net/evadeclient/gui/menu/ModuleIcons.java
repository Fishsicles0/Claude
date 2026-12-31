package net.evadeclient.gui.menu;

import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The glyph each module shows in its icon tile (menu rows, cards, the settings header). Every module has its own
 * glyph where one fits (a sun for Fullbright, a droplet for Clear Water, a zoom lens for Zoom), so a list never repeats
 * one glyph more than twice in a category. "hub:" glyphs are drawn by {@code scripts/draw-hub-icons.py} into
 * {@code textures/gui/hub} (24 / 48 / 96 / 192 px chain, LINEAR); the others are the nav icons. Modules not listed
 * get a keyword match, then their category's glyph.
 */
public final class ModuleIcons {
    private ModuleIcons() {}

    private static final Map<String, String> BY_NAME = new HashMap<>();

    private static void put(String icon, String... names) { for (String n : names) BY_NAME.put(n.toLowerCase(Locale.ROOT), icon); }

    static {
        // Visuals
        put("hub:rewind", "1.7 Animations");
        put("hub:sword", "Item View");
        put("hub:tooltip", "Better Tooltips", "Titles");
        put("hub:bar", "Boss Bar", "Action Bar");
        put("hub:orbit", "Camera Distance");
        put("hub:grid", "Chunk Borders", "Inventory Viewer");
        put("hub:droplet", "Clear Water");
        put("hub:cube", "3D Skin Layers");
        put("wardrobe", "Cosmetics");
        put("hub:hash", "Damage Numbers", "Combo Counter", "Item Counter");
        put("hub:heart", "Damage Tint", "No Hurt Cam");
        put("hub:palette", "Hit Colour");
        put("hub:sparkles", "Enchant Glint");
        put("hub:dots", "Particles");
        put("hub:sun", "Fullbright");
        put("hub:calendar", "Day Counter");
        put("hub:brackets", "Hitboxes");
        put("hub:highlight", "Item Highlight");
        put("hub:drop", "Item Physics");
        put("hub:blur", "Menu Blur");
        put("hub:chest", "Inventory Blur");
        put("hub:motion", "Motion Blur");
        put("hub:fog_off", "No Fog");
        put("hub:eye_off", "No Render", "HUD Toggle");
        put("hub:layers", "Pack Tweaks", "Pack Organiser", "Pack Display");
        put("hub:list_ordered", "Scoreboard");
        put("hub:table", "Tab Tweaks");
        put("hub:lines", "Module List");
        put("hub:potion", "Shiny Pots", "Potion Effects");
        put("hub:tnt", "TNT Timer");
        put("waypoint", "Waypoints", "Coordinates");
        put("map", "World Map", "Minimap");
        // Controls
        put("hub:cube", "Block Outline");
        put("hub:shield", "Break Guard", "Protection");
        put("controls", "Crosshair");
        put("hub:speaker", "Hit Sound");
        put("hub:compass", "Hit Direction");
        put("hub:stopwatch", "Jump Timing");
        put("hub:fov", "FOV Changer");
        put("visuals", "Freelook", "Look Info");
        put("hub:gauge", "Performance", "Server TPS", "Speed");
        put("hub:lock", "Placement Lock");
        put("hub:highlight", "Inventory Search");
        put("hub:grid", "Faster Craft");
        put("reset", "Snaplook", "Auto Reconnect");
        put("hub:speaker", "Sound Tweaks");
        put("hub:clock", "Time Changer", "Clock");
        put("hub:sprint", "Toggle Sprint");
        put("hub:cloud", "Weather Changer");
        put("hub:zoom_in", "Zoom");
        // Misc
        put("hub:chat", "Better Chat", "Smooth Chat");
        put("hub:face", "Chat Heads");
        put("hub:tabs", "Chat Tabs");
        put("hub:film", "Replay");
        put("hub:clapper", "Clips");
        put("hub:chat_dots", "Discord Status");
        put("hub:smile", "Emoji");
        put("hub:badge", "Evade Icons");
        put("friends", "Friends");
        put("hub:ping", "Party Ping");
        put("schematic", "Schematics", "Schematic Materials", "WorldEdit Selection", "Schematic Block Info");
        put("hub:layers", "Printer HUD");
        put("camera", "Screenshot Tools");
        put("hub:broadcast", "Streamer Mode");
        put("hub:home", "Title Screen");
        put("hub:mic", "Voice Chat");
        // Server-facing
        put("hub:trophy", "Auto GG");
        put("hub:coin", "Auto Tip");
        put("hub:play", "Quick Play");
        put("keyboard", "Text Hotkeys", "Keystrokes");
        put("star", "Quick Toggles");
        // HUD
        put("hub:armor", "Armor HUD", "Armor Status");
        put("hub:bed", "BedWars Helper");
        put("hub:mouse", "CPS", "Auto Clicker");
        put("hub:wifi", "Connection Watch", "Network");
        put("hub:hourglass", "Cooldowns", "Playtime");
        put("hub:text", "Custom Text");
        put("hub:tooltip", "Subtitles");
        put("hub:compass", "Direction HUD");
        put("hud", "FPS");
        put("hub:graph", "Frame Profiler", "Frame Time Graph");
        put("hub:chip", "Memory");
        put("hub:person", "Paper Doll", "Totem Counter");
        put("hub:sword", "Target HUD");
        put("hub:bars", "Ping", "Ping Graph");
        put("hub:ruler", "Reach Display");
        put("hub:apple", "Saturation");
        put("hub:heart", "Team HUD", "Mount HUD");
        put("hub:chart", "Energy Bar");
        put("hub:chest", "Pickup Feed");
        put("keyboard", "Hotbar Keys");
        put("hub:ruler", "Height Limit");
        put("hub:play", "Now Playing");
        put("server", "Server Address");
        put("hub:stopwatch", "Stopwatch");
        put("info", "Tech Info");
        put("hub:watermark", "Watermark");
        put("settings", "Client Settings");
        put("profiles", "Profile Game Settings");
        put("hub:wedge", "Minimal Mode");
        put("hub:trophy", "Hypixel Stats");
        put("hub:bulb", "Light Overlay", "Dynamic Lights");
        put("hub:face", "AFK Timer");
        put("hub:person", "Player Animations", "First-Person Body");
        put("hub:motion", "Smooth Hotbar");
        put("profiles", "Nick Hider");
        put("hub:bell", "Notifier");
        put("hub:badge", "Request Popups");
        put("hub:chip", "Tech Overlays");
        put("keyboard", "Hotkeys");
    }

    /** Keyword (lower case, matched in the module name) to icon, for modules not named above. First hit wins. */
    private static final String[][] KEYWORDS = {
            {"custom text", "hub:text"}, {"waypoint", "waypoint"}, {"map", "map"}, {"zoom", "hub:zoom_in"}, {"camera", "hub:orbit"},
            {"chat", "hub:chat"}, {"key", "keyboard"}, {"time", "hub:clock"}, {"fps", "hud"}, {"ping", "hub:bars"},
            {"armor", "hub:armor"}, {"potion", "hub:potion"}, {"blur", "hub:blur"}, {"server", "server"},
    };

    private static final Map<Module, String> CACHE = new HashMap<>();

    /** The icon for {@code mod} ("hub:name" for a hub glyph, else a nav icon name). */
    public static String of(Module mod) {
        String c = CACHE.get(mod);
        if (c != null) return c;
        String name = mod.getName().toLowerCase(Locale.ROOT).strip();
        String icon = BY_NAME.get(name);
        if (icon == null) for (String[] kw : KEYWORDS) if (name.contains(kw[0])) { icon = kw[1]; break; }
        if (icon == null) icon = category(mod.getCategory());
        CACHE.put(mod, icon);
        return icon;
    }

    /** The glyph of a category (the sidebar uses the same ones). */
    public static String category(Category c) {
        return switch (c) {
            case MODS -> "controls";
            case SERVER -> "server";
            case HUD -> "hud";
            case VISUALS -> "visuals";
            case CLIENT -> "settings";
            default -> "misc";
        };
    }

    private static final Map<String, Identifier> IDS = new HashMap<>();
    private static final Map<String, Boolean> PRESENT = new HashMap<>();

    /** Draw icon {@code name} (a hub glyph or a nav icon) at {@code size} GUI px, tinted. */
    public static void draw(GuiGraphics ctx, String name, int x, int y, int size, int color) {
        if (!name.startsWith("hub:")) { Icons.draw(ctx, name, x, y, size, color); return; }
        int c = Theme.fa(color);
        if (size <= 0 || c >>> 24 == 0) return;
        String n = name.substring(4);
        float px = size * Theme.deviceScale(ctx);
        int src = px <= 24 ? 24 : px <= 48 ? 48 : px <= 96 ? 96 : 192;
        Identifier id = id(n, src);
        if (src != 24 && !present(n + "_" + src, id)) { src = 24; id = id(n, 24); }
        ctx.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0, 0, size, size, src, src, src, src, c);
    }

    /** Draw the icon of {@code mod}. */
    public static void draw(GuiGraphics ctx, Module mod, int x, int y, int size, int color) { draw(ctx, of(mod), x, y, size, color); }

    private static Identifier id(String n, int src) {
        String key = src == 24 ? n : n + "_" + src;
        return IDS.computeIfAbsent(key, k -> Identifier.fromNamespaceAndPath("evade", "textures/gui/hub/" + k + ".png"));
    }

    private static boolean present(String key, Identifier id) {
        return PRESENT.computeIfAbsent(key, k -> {
            Minecraft mc = Minecraft.getInstance();
            return mc == null || mc.getResourceManager() == null || mc.getResourceManager().getResource(id).isPresent();
        });
    }
}

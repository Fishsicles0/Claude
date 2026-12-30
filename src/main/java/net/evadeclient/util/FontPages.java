package net.evadeclient.util;

import net.fabricmc.loader.api.FabricLoader;

import java.lang.reflect.Field;
import java.util.function.Supplier;

/**
 * ImmediatelyFast makes every font page 2048 x 2048 (up to 1.21.8) or 1024 x 1024 instead of 256 x 256, which suits the
 * game's handful of fonts. Evade has one font per text style and size, about 300, and the game opens a page for each of
 * them at start, drawn or not: 1.3 GB or 330 MB of graphics memory. So the first page of an Evade font keeps the game's own size, and a font
 * that is really used and fills it goes on with ImmediatelyFast's big ones. The game's and resource packs' fonts are left alone.
 */
public final class FontPages {
    private static final boolean PRESENT = FabricLoader.getInstance().isModLoaded("immediatelyfast");
    private static Field config, resizing;
    private static boolean unknown = !PRESENT;

    private FontPages() {}

    /** Makes a font's page; {@code small}: at the game's own size, whatever ImmediatelyFast is set to. */
    public static <T> T open(boolean small, Supplier<T> page) {
        if (!small || unknown) return page.get();
        Object c = null;
        boolean was = false;
        try {
            if (config == null) {
                Field f = Class.forName("net.raphimc.immediatelyfast.ImmediatelyFast").getField("runtimeConfig");
                resizing = f.getType().getField("font_atlas_resizing");
                config = f;
            }
            c = config.get(null);
            if (c != null && (was = resizing.getBoolean(c))) resizing.setBoolean(c, false);
        } catch (ReflectiveOperationException | LinkageError e) {
            unknown = true; // another version of it: big pages then
        }
        try {
            return page.get();
        } finally {
            if (was) try { resizing.setBoolean(c, true); } catch (IllegalAccessException e) { unknown = true; }
        }
    }
}

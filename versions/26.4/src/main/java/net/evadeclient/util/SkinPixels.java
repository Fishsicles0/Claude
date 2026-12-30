package net.evadeclient.util;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;

/** Copies of the last downloaded skins' pixels (16 KB each), least recently used dropped first. Any thread. */
public final class SkinPixels {
    private SkinPixels() {}

    private static final int MAX = 256;
    private static final Map<Identifier, NativeImage> KEPT = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Identifier, NativeImage> e) {
            if (size() <= MAX) return false;
            e.getValue().close();
            return true;
        }
    };

    public static void keep(Identifier id, NativeImage img) {
        // capes come through here too; only skins are ever asked for
        if (img.getWidth() != 64 || img.getHeight() != 64) return;
        NativeImage copy = duplicate(img);
        synchronized (KEPT) {
            NativeImage old = KEPT.put(id, copy);
            if (old != null) old.close();
        }
    }

    /** A copy for the caller to close, or null if this skin wasn't downloaded (or was dropped). */
    public static NativeImage copy(Identifier id) {
        synchronized (KEPT) {
            NativeImage img = KEPT.get(id);
            return img == null ? null : duplicate(img);
        }
    }

    private static NativeImage duplicate(NativeImage img) {
        NativeImage c = new NativeImage(img.getWidth(), img.getHeight(), false);
        c.copyFrom(img);
        return c;
    }
}

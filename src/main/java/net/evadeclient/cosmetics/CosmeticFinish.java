package net.evadeclient.cosmetics;

import java.util.Locale;

/** The material a worn item is drawn in. {@link #STANDARD} is the item exactly as it was made. */
public enum CosmeticFinish {
    STANDARD("Standard"), MATTE("Matte"), METAL("Metallic"), GLOW("Emissive glow"), GLASS("Translucent glass"), HOLO("Holographic");

    public final String label;

    CosmeticFinish(String label) { this.label = label; }

    /** Drawn see-through, sorted back to front. */
    boolean translucent() { return this == GLASS; }

    /** The wire name ("metal"), or null for STANDARD, which is never sent. */
    public String wire() { return this == STANDARD ? null : name().toLowerCase(Locale.ROOT); }

    /** Unknown names (a newer client's finish) read as STANDARD. */
    public static CosmeticFinish parse(String s) {
        if (s != null) for (CosmeticFinish f : values()) if (f.name().equalsIgnoreCase(s)) return f;
        return STANDARD;
    }

    /** Whether finishes draw right now: not with a shader pack on (it draws the world its own way), nor on Minecraft 26. */
    public static boolean available() {
        //#if MC26
        //$$ return false;
        //#else
        return !net.evadeclient.render.ui.Glass.irisPack();
        //#endif
    }
}

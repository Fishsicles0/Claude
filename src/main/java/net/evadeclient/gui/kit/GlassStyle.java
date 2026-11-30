package net.evadeclient.gui.kit;

import net.evadeclient.util.Tokens;

/**
 * Evade Glass presets (see {@link Paint#glass} and {@link Surface#glass}). Sizes are GUI px.
 *
 * <ul>
 *   <li>{@link #WINDOW}: big windows. Edge-only: a narrow lip refracts the scene, the content area is effectively solid.</li>
 *   <li>{@link #CARD}: hero cards on the scene (title side cards, the wardrobe stage). The full material.</li>
 *   <li>{@link #DOCK}: floating tool docks and secondary call-to-action buttons: a deeper lip and more bend.</li>
 *   <li>{@link #SHEET}: dialog shells and menu toasts. Drawn over other Evade UI, so it reads the second backdrop
 *       (captured after the window under it).</li>
 *   <li>{@link #CHIP}: small glass on top of other surfaces (selection droplets, toggle knobs). Always Lite: it never
 *       reads the backdrop, so it can't punch a hole through the surface under it.</li>
 * </ul>
 */
public enum GlassStyle {
    //     slot lip  refr spec  inner  glow  tint  ambientY sigma alpha contact
    WINDOW(0,  10f,  6f,  0.70f, 0.30f, 0.09f,  0.88f, 10f, 18f, 0.26f, 0.26f), // tint 0.88: windows hold text (CRITIQUE7: lettering smudged through)
    CARD  (0,  10f, 12f,  0.85f, 0.40f, 0.07f,  0.42f,  6f, 12f, 0.18f, 0.22f),
    DOCK  (0,  10f, 12f,  0.95f, 0.40f, 0.08f,  0.36f,  6f, 12f, 0.18f, 0.22f),
    SHEET (1,  10f, 10f,  0.80f, 0.40f, 0.06f,  0.72f, 10f, 16f, 0.22f, 0.22f), // tint 0.72: sheets hold text, so they get a firm frost floor
    CHIP  (-1,  5f,  0f,  0.60f, 0.30f, 0.07f,  0.50f,  0f,  0f, 0f,    0.35f);

    /** Backdrop slot (-1: Lite always). */
    public final int slot;
    /** Lip (refraction band) width and the most the lip bends the backdrop, GUI px. */
    public final float lip, refraction;
    /** Specular strength, inner shadow strength, edge glow alpha, Full tint alpha. */
    public final float specular, innerShadow, glow, tint;
    /** The drop shadow: ambient offset, sigma and alpha; the contact shadow alpha. */
    public final float ambientY, ambientSigma, ambientAlpha, contactAlpha;

    GlassStyle(int slot, float lip, float refraction, float specular, float innerShadow, float glow, float tint,
               float ambientY, float ambientSigma, float ambientAlpha, float contactAlpha) {
        this.slot = slot; this.lip = lip; this.refraction = refraction; this.specular = specular;
        this.innerShadow = innerShadow; this.glow = glow; this.tint = tint;
        this.ambientY = ambientY; this.ambientSigma = ambientSigma; this.ambientAlpha = ambientAlpha; this.contactAlpha = contactAlpha;
    }

    /** The lip for a {@code w} x {@code h} shape: at most 30% of its half size, so small shapes keep a flat top. */
    public float lipFor(float w, float h) { return Math.max(1.5f, Math.min(lip, 0.30f * Math.min(w, h) / 2f)); }

    /** The content inset text must keep from the edge: past the lip, plus 4 (text never sits on the bend). */
    public float inset(float w, float h) { return lipFor(w, h) + 4f; }

    /** The tint colour (theme neutral): n100 for windows and sheets, n200 for cards and docks, n300 for chips. */
    public int tintColor() {
        return switch (this) {
            case WINDOW, SHEET -> Tokens.N100;
            case CARD, DOCK -> Tokens.N150;
            case CHIP -> Tokens.N350;
        };
    }

    /** The Off surface this style stands in for. */
    public Tokens.Elevation solid() {
        return switch (this) {
            case WINDOW -> Tokens.E1;
            case CARD -> Tokens.E2;
            case DOCK -> Tokens.E4;
            case SHEET -> Tokens.E5;
            case CHIP -> Tokens.E3;
        };
    }
}

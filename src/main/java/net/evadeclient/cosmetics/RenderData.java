package net.evadeclient.cosmetics;

/**
 * What one player's render state carries for the cosmetics layer this frame (Fabric render-state data): their loadout,
 * how faded they are near the distance limit, which slots are held back (a helmet hides hats and masks, an elytra hides
 * capes, wings and back items), and your emote.
 */
public final class RenderData {
    public Loadout loadout = Loadout.EMPTY;
    public float alpha = 1f;
    public boolean self;
    /** You through your own eyes (First-Person Body): only what sits on your chest and legs. */
    public boolean bodyOnly;
    /** Multiplies everything but emissive parts (RGB): the Wardrobe's light presets. White in the world. */
    public int light = 0xFFFFFF;
    /** Bit per {@link Slot#ordinal()} that is not drawn this frame. */
    public int hidden;
    public Emotes.Playing emote;
    /** How much detail this player gets (distance and crowd); yours is always full. */
    public CosmeticLod lod = CosmeticLod.FULL;
    /** Seconds for animations (bob, spin, wing beat). */
    public float time;

    // ---- motion state, kept per player between frames by CosmeticMotion (false in the Wardrobe: time-based there)
    public boolean motion;
    long lastNanos;
    /** Cape spring: current lift, forward swing and side swing (degrees, vanilla's three cape values) and their speeds. */
    public float capeLift, capeSwing, capeSide;
    float capeLiftV, capeSwingV, capeSideV;
    /** Wing beat clock (beats at speed 1), current beat-rate and amplitude multipliers, fold 0..1 (sneaking). */
    public float wingClock, wingRate = 1f, wingAmp = 1f, fold;
    /**
     * Pet: how far it trails your head's turn (degrees, clamped small so it never swings into your head), its eased
     * look (degrees, relative to your body), and how fast it is being turned (degrees per second, for a little lean).
     */
    public float petLag, petLookYaw, petLookPitch, petYawV;
    float petYaw;
    /** Pet, set per frame from the posed model: your head's turn (radians) and how far your shoulders dropped (sneaking). */
    public float petHeadYaw, petDrop;
    boolean petInit;
    /**
     * Movement, eased: horizontal speed (1 = sprinting) and the cape's ripple clock (cycles, faster the faster you go),
     * which the cape's lower panels follow as a wave running down the cloth.
     */
    public float speed, rippleClock;
    /** The cape's panels, while Cape Motion is on Cloth (null: rigid, the default). */
    CapeCloth cloth;
    /**
     * Dangling parts (a pom-pom, a floppy hat tip, tassels): a springy pendulum (degrees of pitch and roll and their
     * speeds) pushed by running, jumping, landing and turning your head, so they swing and settle with a little bounce.
     */
    public float danglePitch, dangleRoll;
    float danglePitchV, dangleRollV, lastHeadYaw;
    boolean dangleInit;
    /** Pet: a lagging copy of your height (blocks), so the pet floats up a little when you drop and settles back. */
    float petY, petYV;
    /** How far above its seat the pet floats this frame (model pixels, 0..4). */
    public float petFloat;
    /** A chestplate (or other body armour model) is worn: back items sit a little further out. */
    public boolean chestArmour;
    /** An elytra is worn over a cape: the wings carry the cape's art, and the game's plain ones are left out. */
    public boolean capeElytra;

    public boolean shows(Slot s) { return (hidden & (1 << s.ordinal())) == 0 && loadout.get(s) != null && lod.draws(s); }

    public RenderData hide(Slot s) { hidden |= 1 << s.ordinal(); return this; }
}

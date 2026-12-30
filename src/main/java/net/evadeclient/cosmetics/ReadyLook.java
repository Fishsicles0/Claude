package net.evadeclient.cosmetics;

import java.util.List;

/**
 * A ready-made outfit in the Wardrobe: a name, what it is for, and the items it wears. Wearing one changes the slots a
 * look is made of and leaves the rest (emote, effects, item skins) alone unless it names them; your saved outfits are
 * never touched.
 */
public record ReadyLook(String id, String name, String purpose, List<String> items) {
    public static final List<ReadyLook> ALL = List.of(
            new ReadyLook("ranked", "Ranked Sweat", "One flat cape, nothing that moves near your model", List.of("chevron_standard")),
            new ReadyLook("tournament", "Tournament Clean", "Black cape and a headband, easy to read on stream", List.of("smls_cape", "spirit_headband")),
            new ReadyLook("showcase", "Full Showcase", "Everything on, one colour family",
                    List.of("event_horizon_cape", "nebula_wings", "star_halo", "galaxy_swirl", "pocket_comet")),
            new ReadyLook("redline", "Redline", "Every Evade Redline piece",
                    List.of("evade_redline_cloak", "evade_redline_wings", "evade_redline_cap", "evade_redline_mask", "evade_redline_armour",
                            "evade_redline_aura", "evade_redline_trail", "evade_redline_blade", "evade_redline_strike", "evade_redline_rise")),
            new ReadyLook("quiet", "Quiet", "A calm cape and an owl on your shoulder", List.of("moonlit_sea_cape", "moonphase_headband", "snowy_owl")));

    /** Slots that aren't part of how your model looks: a look keeps what you have there unless it has its own. */
    static final Slot[] KEPT = {Slot.EMOTE, Slot.KILL_EFFECT, Slot.WIN_EFFECT, Slot.ITEM_SKIN};

    public static ReadyLook get(String id) {
        for (ReadyLook l : ALL) if (l.id.equals(id)) return l;
        return null;
    }

    /** The look as a loadout: the items the catalogue has and you can wear, each as it was made (or in this look's finish). */
    public Loadout loadout() {
        Loadout l = Loadout.EMPTY;
        for (String i : items) {
            CosmeticItem it = CosmeticsCatalog.get(i);
            if (it != null && Wardrobe.owns(i)) l = l.with(it.slot, new Loadout.Worn(i, it.defaultColor, finish()));
        }
        return l;
    }

    /** The finish its items get: Ranked Sweat is matte, so nothing on it shines. */
    CosmeticFinish finish() { return id.equals("ranked") ? CosmeticFinish.MATTE : CosmeticFinish.STANDARD; }

    /** What you would wear after picking this look over {@code now}. */
    public Loadout over(Loadout now) {
        Loadout l = loadout();
        for (Slot s : KEPT) if (l.get(s) == null) l = l.with(s, now.get(s));
        return l;
    }
}

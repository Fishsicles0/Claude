#!/usr/bin/env python3
"""Writes site-src/cosmetics/store.json: how the Cosmetics store groups the catalogue.

The launcher's Cosmetics page and the website's Cosmetics page both read it (served at /cosmetics/store.json):
  featured     collection ids for the rotating banner, in order
  collections  themed sets: id, name, tagline, accent colour, two backdrop colours, a few hero items for art, and
               every item in the theme
  bundles      ready-made looks, one item per slot, equipped together in one click (all free, like every item)
  categories   one per slot: the store's name for it, a one-line description and an icon item
  newest       the most recently added items (newest first), for the "New" row

Every id is checked against catalog.json and every bundle may hold only one item per slot, so a bundle is always
wearable as a whole. Run after scripts/build-cosmetics.py; the build fails on a missing id.
"""
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
COS = ROOT / "site-src" / "cosmetics"

CATEGORIES = [
    ("WINGS", "Wings", "Animated wings that flap as you move", "seraph_wings"),
    ("CAPE", "Capes", "Cloth capes that ripple in the wind", "phoenix_cape"),
    ("HAT", "Headwear", "Crowns, halos, hats and headsets", "flame_crown"),
    ("MASK", "Masks", "Visors, shades and masks", "neon_shades"),
    ("BACK", "Back", "Packs, blades and gear on your back", "neon_keytar"),
    ("PET", "Pets", "A companion that follows you around", "ember_fox"),
    ("AURA", "Auras", "Effects that circle your character", "galaxy_swirl"),
    ("TRAIL", "Trails", "What you leave behind as you run", "starfall_trail"),
    ("EMOTE", "Emotes", "Dances and moves for your character", "backflip"),
    ("KILL_EFFECT", "Kill effects", "A burst when you take someone out", "star_strike"),
    ("WIN_EFFECT", "Win effects", "A show when you win the game", "champion_crown"),
    ("ITEM_SKIN", "Item skins", "New looks for your sword", "galaxy_blade"),
]

# accent, backdrop top, backdrop bottom
COLLECTIONS = [
    ("inferno", "Inferno", "Wings, crowns and blades that burn and leave embers behind you.", "#ff5a1f", "#3b0d06", "#14090a",
     ["blaze_wings", "flame_crown", "ember_fox", "inferno_ring"],
     ["blaze_wings", "infernal_wings", "ashen_feathers", "phoenix_cape", "hearthfire_cape", "lava_flow_cape", "ember_mantle",
      "flame_crown", "ember_horns", "ember_fox", "ember_sprite", "inferno_ring", "ember_orbit", "solar_flare_aura",
      "inferno_trail", "ember_trail", "ember_nova", "supernova", "solar_pillar", "molten_blade", "emberfang_saber",
      "shadowflame_blade"]),
    ("frost", "Frost", "Ice wings that shed snow, frozen footsteps and a crown of frost.", "#5cc8ff", "#0b2a44", "#08121c",
     ["glacier_wings", "frost_crown", "frost_star", "frost_steps"],
     ["glacier_wings", "borealis_wings", "frostfall_cloak", "snow_peak_cape", "winter_night_cape", "crystal_cave_cape",
      "polar_lights_cape", "frost_crown", "floating_crystal", "crystal_tiara", "frost_star", "frost_sigil", "frost_steps",
      "ice_comet", "frost_pillar", "frost_aurora", "northern_lights", "frostbite_edge", "glacier_fang", "crystal_cluster"]),
    ("neon", "Neon", "Circuits, holograms and synthwave light for the night.", "#ff3df2", "#2b0b3d", "#0d0814",
     ["mecha_wings", "rgb_cat_headset", "circuit_pulse_cape", "neon_keytar"],
     ["mecha_wings", "circuit_wings", "hologram_wings", "pulse_wings", "circuit_pulse_cape", "neon_plasma_cape",
      "synthwave_cape", "code_rain_cape", "neon_horizon", "rgb_cat_headset", "neon_top_hat", "circuit_crown",
      "neon_shades", "cyber_goggles", "glitch_visor", "led_face_mask", "neon_keytar", "twin_plasma_blades", "reactor_pack",
      "scout_drone", "plasma_ring", "hex_field", "neon_zigzag", "pixel_pop", "neon_fireworks", "cyber_katana",
      "plasma_edge", "matrix_blade"]),
    ("cosmic", "Cosmic", "Galaxies, comets and black holes, straight out of deep space.", "#9b7bff", "#1a1446", "#0a0918",
     ["void_wings", "orbit_halo", "galaxy_swirl", "pocket_comet"],
     ["void_wings", "nebula_wings", "galaxy_flow_cape", "event_horizon_cape", "void_eye_cape", "meteor_shower_cape",
      "total_eclipse_cape", "starlit_veil", "orbit_halo", "solar_system_hat", "starry_wizard_hat", "star_halo",
      "comet_cap", "pocket_comet", "moon_jelly", "saucer_buddy", "galaxy_swirl", "void_portal", "void_rift",
      "star_compass", "starfall_trail", "comet_tail", "void_rings", "stardust_trail", "black_hole", "cosmic_vortex",
      "star_strike", "galaxy_orbit", "meteor_shower_win", "comet_orbit", "galaxy_blade", "void_reaver"]),
    ("sakura", "Sakura", "Cherry blossom petals, spirit masks and a quiet blade.", "#ff8fc2", "#4a1630", "#170a12",
     ["origami_sakura_wings", "kitsune_mask", "blossom_circle", "sakura_blade"],
     ["origami_sakura_wings", "fae_wings", "sakura_storm_cape", "blossom_drift", "torii_sunset_cape", "samurai_cloak",
      "kitsune_mask", "oni_mask", "spirit_headband", "shadow_samurai_helm", "spirit_lantern", "blossom_circle",
      "sakura_ribbon", "petal_trail", "rose_burst", "sakura_aurora", "sakura_blade"]),
    ("ocean", "Deep Sea", "Tides, waterfalls and glowing jellyfish from the deep.", "#2fd3c9", "#073a44", "#04141a",
     ["tidal_wings", "moon_jelly", "ripple_pool", "tidecaller"],
     ["tidal_wings", "deep_sea_cape", "waterfall_cape", "riptide_cape", "tidal_weave", "moonlit_sea_cape",
      "aquarium_pack", "turtle_shell", "sea_turtle", "axolotl_pal", "moon_jelly", "ripple_pool", "bubble_trail",
      "ripple_rings", "tidecaller"]),
    ("storm", "Storm", "Thunderbird wings, a raincloud hat and lightning on every hit.", "#ffd84a", "#1d2338", "#0a0c14",
     ["thunderbird_wings", "personal_raincloud", "storm_ring_aura", "storm_blade"],
     ["thunderbird_wings", "stormcaller_wings", "thunderstorm_cape", "rainy_city_cape", "personal_raincloud",
      "storm_ring_aura", "lightning_trail", "storm_cloud", "thunderstrike", "shockwave", "storm_blade"]),
    ("royal", "Royal Gold", "Crowns, halos and golden victory rings for champions.", "#ffc23d", "#3a2a08", "#120d04",
     ["radiant_wings", "sovereign_crown", "golden_helix", "holy_avenger"],
     ["radiant_wings", "seraph_wings", "rose_gold_wings", "royal_ermine_cape", "winged_crest_cape", "sovereign_crown",
      "regal_crown", "angel_halo", "sun_disc", "lucky_cat", "golden_helix", "golden_ring", "ascension",
      "champion_crown", "gold_rush", "golden_vortex", "royal_rings", "heavens_pillar", "holy_avenger"]),
    ("toxic", "Toxic", "Acid green spills, venom wings and a poison blade.", "#7dff3a", "#1b3308", "#0a1205",
     ["venom_wings", "toxic_puddle", "toxic_trail", "venom_blade"],
     ["venom_wings", "toxic_spill_cape", "glowshroom_cap", "toxic_puddle", "toxic_trail", "acid_rain", "venom_blade",
      "bubble_slime", "swamp_frog"]),
    ("sweetheart", "Sweetheart", "Hearts, candy and a whole lot of pink.", "#ff5c8a", "#4a0f22", "#16070c",
     ["candy_wings", "heart_glasses", "heartbeat_ring", "heartbeat_blade"],
     ["candy_wings", "sweetheart_cape", "heartbeat_cape", "heart_glasses", "heartbeat_ring", "heart_steps",
      "heartbreaker", "broken_heart", "candy_meteors", "heartbeat_blade", "candy_cane_blade", "heart_toss"]),
]

# One item per slot: a bundle equips as a whole look.
BUNDLES = [
    ("inferno_set", "Inferno Bundle", "inferno", "Burning wings, a crown of fire, an ember fox and a flame ring.",
     ["blaze_wings", "flame_crown", "ember_fox", "inferno_ring", "inferno_trail", "ember_nova", "solar_pillar", "molten_blade"]),
    ("frost_set", "Frost Bundle", "frost", "Ice wings, a crown of frost, a star aura and frozen footsteps.",
     ["glacier_wings", "frost_crown", "frost_star", "frost_steps", "frost_pillar", "frost_aurora", "frostbite_edge"]),
    ("neon_set", "Neon Bundle", "neon", "Mecha wings, an RGB headset, a keytar and plasma everything.",
     ["mecha_wings", "rgb_cat_headset", "cyber_goggles", "neon_keytar", "scout_drone", "plasma_ring", "neon_zigzag",
      "pixel_pop", "neon_fireworks", "cyber_katana"]),
    ("cosmic_set", "Cosmic Bundle", "cosmic", "Void wings, an orbiting halo, a galaxy aura and a comet that follows you.",
     ["void_wings", "orbit_halo", "pocket_comet", "galaxy_swirl", "starfall_trail", "black_hole", "galaxy_orbit",
      "galaxy_blade"]),
    ("sakura_set", "Sakura Bundle", "sakura", "Paper sakura wings, a kitsune mask and petals wherever you go.",
     ["origami_sakura_wings", "kitsune_mask", "spirit_lantern", "blossom_circle", "sakura_ribbon", "rose_burst",
      "sakura_aurora", "sakura_blade"]),
    ("ocean_set", "Deep Sea Bundle", "ocean", "Tidal wings, an aquarium on your back and a glowing jellyfish.",
     ["tidal_wings", "aquarium_pack", "moon_jelly", "ripple_pool", "ripple_rings", "tidecaller"]),
    ("storm_set", "Storm Bundle", "storm", "Thunderbird wings, your own raincloud and a lightning strike on every kill.",
     ["thunderbird_wings", "personal_raincloud", "storm_ring_aura", "lightning_trail", "thunderstrike", "storm_blade"]),
    ("royal_set", "Royal Gold Bundle", "royal", "Radiant wings, a sovereign crown and golden rings for every win.",
     ["radiant_wings", "sovereign_crown", "sun_disc", "lucky_cat", "golden_helix", "golden_ring", "royal_rings",
      "holy_avenger"]),
    ("toxic_set", "Toxic Bundle", "toxic", "Venom wings, a glowing mushroom cap and acid on every kill.",
     ["venom_wings", "glowshroom_cap", "swamp_frog", "toxic_puddle", "toxic_trail", "acid_rain", "venom_blade"]),
    ("sweetheart_set", "Sweetheart Bundle", "sweetheart", "Candy wings, heart glasses and hearts in every step.",
     ["candy_wings", "heart_glasses", "heartbeat_ring", "heart_steps", "heartbreaker", "candy_meteors",
      "heartbeat_blade"]),
]

FEATURED = ["inferno", "cosmic", "neon", "frost", "sakura", "storm"]


def main():
    cat = json.loads((COS / "catalog.json").read_text())
    by = {i["id"]: i for i in cat["items"]}
    bad = []

    def need(i, where):
        if i not in by:
            bad.append(f"{where}: unknown id {i}")

    out_c = []
    for cid, name, tag, acc, top, bot, hero, ids in COLLECTIONS:
        for i in hero + ids:
            need(i, f"collection {cid}")
        if len(set(ids)) != len(ids):
            bad.append(f"collection {cid}: duplicate ids")
        out_c.append({"id": cid, "name": name, "tagline": tag, "accent": acc, "backdrop": [top, bot], "hero": hero,
                      "items": ids})
    cids = {c["id"] for c in out_c}
    out_b = []
    for bid, name, coll, desc, ids in BUNDLES:
        if coll not in cids:
            bad.append(f"bundle {bid}: unknown collection {coll}")
        slots = []
        for i in ids:
            need(i, f"bundle {bid}")
            if i in by:
                slots.append(by[i]["slot"])
        if len(set(slots)) != len(slots):
            bad.append(f"bundle {bid}: two items in one slot ({slots})")
        out_b.append({"id": bid, "name": name, "collection": coll, "description": desc, "items": ids})
    for f in FEATURED:
        if f not in cids:
            bad.append(f"featured: unknown collection {f}")
    out_cat = []
    for slot, name, desc, icon in CATEGORIES:
        need(icon, f"category {slot}")
        out_cat.append({"slot": slot, "name": name, "description": desc, "icon": icon,
                        "count": sum(1 for i in cat["items"] if i["slot"] == slot)})
    missing = {i["slot"] for i in cat["items"]} - {c["slot"] for c in out_cat}
    if missing:
        bad.append(f"categories: no entry for {sorted(missing)}")
    if bad:
        raise SystemExit("store.json not written:\n  " + "\n  ".join(bad))
    # catalog.json lists items oldest first: the last ones are the newest
    newest = [i["id"] for i in reversed(cat["items"]) if not i.get("partner")][:24]
    store = {"version": 1, "catalog": cat.get("version"), "featured": FEATURED, "collections": out_c,
             "bundles": out_b, "categories": out_cat, "newest": newest}
    (COS / "store.json").write_text(json.dumps(store, indent=1) + "\n")
    print(f"store.json: {len(out_c)} collections, {len(out_b)} bundles, {len(out_cat)} categories")


if __name__ == "__main__":
    sys.exit(main())

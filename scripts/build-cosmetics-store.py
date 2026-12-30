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
import hashlib
import json
import pathlib
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
COS = ROOT / "site-src" / "cosmetics"

CATEGORIES = [
    ("OUTFIT", "Outfits", "Full armour sets from helm to boots", "magma_titan"),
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
    ("ITEM_SKIN", "Item skins", "New looks for your sword and tools", "galaxy_blade"),
]

# accent, backdrop top, backdrop bottom
COLLECTIONS = [
    ("evade", "Evade Redline", "The house set: gloss black, red light and the Evade mark on every piece.", "#e11d2e", "#2a0a0e", "#0b0b0d",
     ["evade_redline_armour", "evade_redline_wings", "evade_redline_cloak", "evade_redline_aura", "evade_redline_cap"],
     ["evade_redline_armour", "evade_redline_wings", "evade_redline_cloak", "evade_redline_cap", "evade_redline_mask",
      "evade_redline_aura", "evade_redline_blade", "evade_redline_trail", "evade_redline_strike", "evade_redline_rise"]),
    ("inferno", "Inferno", "Wings, crowns and blades that burn and leave embers behind you.", "#ff5a1f", "#3b0d06", "#14090a",
     ["magma_titan", "blaze_wings", "flame_crown", "ember_fox", "inferno_ring"],
     ["magma_titan", "dragon_knight", "blaze_wings", "infernal_wings", "ashen_feathers", "phoenix_cape", "hearthfire_cape", "lava_flow_cape", "ember_mantle",
      "flame_crown", "cinder_bandana", "ember_horns", "ember_fox", "ember_sprite", "inferno_ring", "ember_orbit", "solar_flare_aura",
      "inferno_trail", "ember_trail", "ember_nova", "supernova", "solar_pillar", "molten_blade", "emberfang_saber",
      "shadowflame_blade"]),
    ("frost", "Frost", "Ice wings that shed snow, frozen footsteps and a crown of frost.", "#5cc8ff", "#0b2a44", "#08121c",
     ["frost_warden", "glacier_wings", "frost_crown", "frost_star", "frost_steps"],
     ["frost_warden", "glacier_wings", "borealis_wings", "frostfall_cloak", "snow_peak_cape", "winter_night_cape", "crystal_cave_cape",
      "polar_lights_cape", "frost_crown", "floating_crystal", "crystal_tiara", "snow_globe_hat", "snowy_owl", "scarf_penguin", "frost_star", "frost_sigil", "frost_steps",
      "ice_comet", "frost_pillar", "frost_aurora", "northern_lights", "frostbite_edge", "glacier_fang", "crystal_cluster"]),
    ("neon", "Neon", "Circuits, holograms and synthwave light for the night.", "#ff3df2", "#2b0b3d", "#0d0814",
     ["neon_runner", "mecha_wings", "rgb_cat_headset", "circuit_pulse_cape", "neon_keytar"],
     ["neon_runner", "mecha_wings", "circuit_wings", "hologram_wings", "pulse_wings", "circuit_pulse_cape", "neon_plasma_cape",
      "synthwave_cape", "code_rain_cape", "neon_horizon", "rgb_cat_headset", "neon_top_hat", "circuit_crown",
      "neon_shades", "cyber_goggles", "glitch_visor", "grinner_bandana", "led_face_mask", "neon_keytar", "twin_plasma_blades", "reactor_pack",
      "scout_drone", "plasma_ring", "hex_field", "neon_zigzag", "pixel_pop", "neon_fireworks", "cyber_katana",
      "plasma_edge", "matrix_blade"]),
    ("cosmic", "Cosmic", "Galaxies, comets and black holes, straight out of deep space.", "#9b7bff", "#1a1446", "#0a0918",
     ["star_knight", "void_wings", "orbit_halo", "galaxy_swirl", "pocket_comet"],
     ["star_knight", "void_wings", "nebula_wings", "galaxy_flow_cape", "event_horizon_cape", "void_eye_cape", "meteor_shower_cape",
      "total_eclipse_cape", "starlit_veil", "orbit_halo", "solar_system_hat", "starry_wizard_hat", "star_halo",
      "comet_cap", "pocket_comet", "moon_jelly", "saucer_buddy", "galaxy_swirl", "void_portal", "void_rift",
      "star_compass", "starfall_trail", "comet_tail", "void_rings", "stardust_trail", "black_hole", "cosmic_vortex",
      "star_strike", "galaxy_orbit", "meteor_shower_win", "comet_orbit", "galaxy_blade", "void_reaver"]),
    ("sakura", "Sakura", "Cherry blossom petals, spirit masks and a quiet blade.", "#ff8fc2", "#4a1630", "#170a12",
     ["blossom_samurai", "origami_sakura_wings", "kitsune_mask", "blossom_circle", "sakura_blade"],
     ["blossom_samurai", "origami_sakura_wings", "sword_saint_wings", "fae_wings", "sakura_storm_cape", "blossom_drift", "torii_sunset_cape", "samurai_cloak",
      "kitsune_mask", "oni_mask", "spirit_headband", "shadow_samurai_helm", "moonphase_headband", "spirit_lantern", "blossom_circle",
      "bonsai_hat", "sakura_ribbon", "petal_trail", "rose_burst", "sakura_aurora", "sakura_blade"]),
    ("ocean", "Deep Sea", "Tides, waterfalls and glowing jellyfish from the deep.", "#2fd3c9", "#073a44", "#04141a",
     ["abyss_diver", "tidal_wings", "moon_jelly", "ripple_pool", "tidecaller"],
     ["abyss_diver", "tidal_wings", "deep_sea_cape", "waterfall_cape", "riptide_cape", "tidal_weave", "moonlit_sea_cape",
      "koi_fin_wings", "koi_pond", "corsair_bandana", "aquarium_pack", "turtle_shell", "sea_turtle", "axolotl_pal", "moon_jelly", "ripple_pool", "bubble_trail",
      "ripple_rings", "tidecaller"]),
    ("storm", "Storm", "Thunderbird wings, a raincloud hat and lightning on every hit.", "#ffd84a", "#1d2338", "#0a0c14",
     ["tempest_lord", "thunderbird_wings", "personal_raincloud", "storm_ring_aura", "storm_blade"],
     ["tempest_lord", "thunderbird_wings", "stormcaller_wings", "thunderstorm_cape", "rainy_city_cape", "personal_raincloud",
      "storm_ring_aura", "lightning_trail", "storm_cloud", "thunderstrike", "shockwave", "storm_blade"]),
    ("royal", "Royal Gold", "Crowns, halos and golden victory rings for champions.", "#ffc23d", "#3a2a08", "#120d04",
     ["sun_paladin", "radiant_wings", "sovereign_crown", "golden_helix", "holy_avenger"],
     ["sun_paladin", "radiant_wings", "seraph_wings", "rose_gold_wings", "stained_glass_wings", "royal_ermine_cape", "winged_crest_cape", "sovereign_crown",
      "regal_crown", "angel_halo", "sun_disc", "lucky_cat", "golden_helix", "golden_ring", "ascension",
      "champion_crown", "gold_rush", "golden_vortex", "royal_rings", "heavens_pillar", "holy_avenger", "rose_rapier"]),
    ("toxic", "Toxic", "Acid green spills, venom wings and a poison blade.", "#7dff3a", "#1b3308", "#0a1205",
     ["biohazard", "venom_wings", "toxic_puddle", "toxic_trail", "venom_blade"],
     ["biohazard", "venom_wings", "toxic_spill_cape", "glowshroom_cap", "toxic_puddle", "toxic_trail", "acid_rain", "venom_blade",
      "bubble_slime", "swamp_frog"]),
    ("sweetheart", "Sweetheart", "Hearts, candy and a whole lot of pink.", "#ff5c8a", "#4a0f22", "#16070c",
     ["candy_wings", "heart_glasses", "heartbeat_ring", "heartbeat_blade"],
     ["candy_wings", "sweetheart_cape", "heartbeat_cape", "heart_glasses", "heartbeat_ring", "heart_steps",
      "heartbreaker", "broken_heart", "candy_meteors", "heartbeat_blade", "candy_cane_blade", "heart_toss", "carousel_hat"]),
    ("alchemist", "Alchemist", "Bubbling brews, plague masks and soulfire from the back room of the apothecary.", "#8dff5a", "#1c2a14", "#0b0f0a",
     ["plague_doctor", "potion_rack", "soulfire_skull", "witch_hat", "arcane_tome"],
     ["plague_doctor", "soulfire_skull", "potion_rack", "arcane_tome", "witch_hat", "starry_wizard_hat", "stained_glass_wings",
      "ram_horns", "soul_wisp", "toxic_puddle", "acid_rain", "soul_fountain", "soul_release", "void_reaver", "venom_blade", "spellcast"]),
    ("critters", "Critters", "Everything small, round and feathered, and a cat that refuses to walk.", "#ffb35c", "#3a230f", "#140d08",
     ["capybara", "cat_carrier", "rubber_duck_hat", "scarf_penguin", "snowy_owl"],
     ["capybara", "hedgehog", "scarf_penguin", "snowy_owl", "ginger_cat", "ember_fox", "wolf_pup", "panda_cub", "honey_bee", "axolotl_pal",
      "cat_carrier", "rubber_duck_hat", "cat_ears", "luna_moth_wings", "azure_butterfly_wings", "koi_fin_wings", "koi_pond", "pet_the_cat"]),
    ("campout", "Campout", "A fire going, leaves coming down and something on the grill.", "#ff8a3a", "#3d1a0a", "#150b07",
     ["campfire_hat", "maple_whirl", "chefs_cleaver", "acoustic_guitar", "take_a_seat"],
     ["campfire_hat", "maple_whirl", "chefs_cleaver", "acoustic_guitar", "lantern_pack", "toadstool_cap", "ember_sprite", "honey_bee",
      "firefly_forest_cape", "dreamcatcher", "hedgehog", "ember_trail", "firework_pop", "take_a_seat", "push_ups"]),
]

# One item per slot: a bundle equips as a whole look.
BUNDLES = [
    ("evade_set", "Evade Redline Bundle", "evade", "The whole house set: armour, wings, the Redline Cloak, a cap, a mask, an aura, a blade for every tool and red effects.",
     ["evade_redline_armour", "evade_redline_wings", "evade_redline_cloak", "evade_redline_cap", "evade_redline_mask",
      "evade_redline_aura", "evade_redline_blade", "evade_redline_trail", "evade_redline_strike", "evade_redline_rise"]),
    ("inferno_set", "Inferno Bundle", "inferno", "Magma Titan armour, burning wings, an ember fox and a flame ring.",
     ["magma_titan", "blaze_wings", "ember_fox", "inferno_ring", "inferno_trail", "ember_nova", "solar_pillar", "molten_blade"]),
    ("dragon_set", "Dragon Knight Bundle", "inferno", "Dragon Knight armour, infernal wings and a blade with a dragon's bite.",
     ["dragon_knight", "infernal_wings", "ember_sprite", "ember_trail", "supernova", "emberfang_saber"]),
    ("frost_set", "Frost Bundle", "frost", "Frost Warden armour, ice wings, a star aura and frozen footsteps.",
     ["frost_warden", "glacier_wings", "frost_star", "frost_steps", "frost_pillar", "frost_aurora", "frostbite_edge"]),
    ("neon_set", "Neon Bundle", "neon", "Neon Runner armour, mecha wings, a keytar and plasma everything.",
     ["neon_runner", "mecha_wings", "neon_keytar", "scout_drone", "plasma_ring", "neon_zigzag",
      "pixel_pop", "neon_fireworks", "cyber_katana"]),
    ("cosmic_set", "Cosmic Bundle", "cosmic", "Star Knight armour, void wings, a galaxy aura and a comet that follows you.",
     ["star_knight", "void_wings", "pocket_comet", "galaxy_swirl", "starfall_trail", "black_hole", "galaxy_orbit",
      "galaxy_blade"]),
    ("sakura_set", "Sakura Bundle", "sakura", "Blossom Samurai armour, paper sakura wings and petals wherever you go.",
     ["blossom_samurai", "origami_sakura_wings", "spirit_lantern", "blossom_circle", "sakura_ribbon", "rose_burst",
      "sakura_aurora", "sakura_blade"]),
    ("ocean_set", "Deep Sea Bundle", "ocean", "Abyss Diver armour, tidal wings, an aquarium on your back and a glowing jellyfish.",
     ["abyss_diver", "tidal_wings", "aquarium_pack", "moon_jelly", "ripple_pool", "ripple_rings", "tidecaller"]),
    ("storm_set", "Storm Bundle", "storm", "Tempest Lord armour, thunderbird wings and a lightning strike on every kill.",
     ["tempest_lord", "thunderbird_wings", "storm_ring_aura", "lightning_trail", "thunderstrike", "storm_blade"]),
    ("royal_set", "Royal Gold Bundle", "royal", "Sun Paladin armour, radiant wings and golden rings for every win.",
     ["sun_paladin", "radiant_wings", "sun_disc", "lucky_cat", "golden_helix", "golden_ring", "royal_rings",
      "holy_avenger"]),
    ("toxic_set", "Toxic Bundle", "toxic", "Biohazard armour, venom wings and acid on every kill.",
     ["biohazard", "venom_wings", "swamp_frog", "toxic_puddle", "toxic_trail", "acid_rain", "venom_blade"]),
    ("sweetheart_set", "Sweetheart Bundle", "sweetheart", "Candy wings, heart glasses and hearts in every step.",
     ["candy_wings", "heart_glasses", "heartbeat_ring", "heart_steps", "heartbreaker", "candy_meteors",
      "heartbeat_blade"]),
    ("alchemist_set", "Alchemist Bundle", "alchemist", "A plague doctor's mask, a rack of bubbling potions, stained glass wings and acid underfoot.",
     ["plague_doctor", "witch_hat", "potion_rack", "stained_glass_wings", "soul_wisp", "toxic_puddle", "acid_rain", "venom_blade"]),
    ("critters_set", "Critters Bundle", "critters", "A duck on your head, a cat on your back, a capybara on your shoulder and koi round your feet.",
     ["rubber_duck_hat", "cat_carrier", "capybara", "koi_pond", "pet_the_cat"]),
    ("campout_set", "Campout Bundle", "campout", "A campfire on your head, autumn leaves at your feet, a guitar and a cleaver that winks.",
     ["campfire_hat", "acoustic_guitar", "ember_sprite", "maple_whirl", "ember_trail", "firework_pop", "chefs_cleaver", "take_a_seat"]),
    ("sword_saint_set", "Sword Saint Bundle", "sakura", "Blossom Samurai armour under a fan of floating blades, with a neon katana in hand.",
     ["blossom_samurai", "sword_saint_wings", "oni_mask", "blossom_circle", "sakura_ribbon", "rose_burst", "cyber_katana"]),
]

FEATURED = ["evade", "inferno", "cosmic", "neon", "frost", "sakura", "storm"]


def main():
    cat = json.loads((COS / "catalog.json").read_text())
    # exclusive items (granted by hand to single accounts) are in no collection, bundle, count or "New" row
    cat["items"] = [i for i in cat["items"] if not i.get("exclusive")]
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
        b = {"id": bid, "name": name, "collection": coll, "description": desc, "items": ids}
        # key art from scripts/build-bundle-art.py: kept while its files are there (run that script after this one
        # to redraw it when a bundle's items change)
        art = {}
        # hero/card JPEGs for the launcher; WebP copies (full and 800 px) for the website
        for f in ("hero.jpg", "card.jpg", "hero.webp", "hero-800.webp", "card.webp"):
            p = COS / "_store" / bid / f
            if p.exists():
                art[f] = hashlib.sha256(p.read_bytes()).hexdigest()[:12]
        if "hero.jpg" in art and "card.jpg" in art:
            b["art"] = art
        out_b.append(b)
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

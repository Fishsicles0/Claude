package net.evadeclient.module.mods;

import net.evadeclient.module.Category;
import net.evadeclient.module.Module;
import net.evadeclient.setting.NumberSetting;
import net.evadeclient.setting.StringSetting;
import net.minecraft.resources.Identifier;

/**
 * Per-sound volume: turn down (or off) rain, thunder, explosions, fireworks, villagers, anvils, armour equipping,
 * hit and hurt sounds, XP, eating, totems, glass, pistons, minecarts, cave ambience, portals, bosses, idle mob noise,
 * doors and chests, bells and beacons, on top of Minecraft's own sound sliders, plus a free-form mute list. Only ever makes sounds quieter, never louder than vanilla.
 */
public class SoundTweaks extends Module {
    private final NumberSetting rain = add(percent("Rain", "Rain and rain dripping off roofs."));
    private final NumberSetting thunder = add(percent("Thunder", "Thunder and lightning strikes."));
    private final NumberSetting explosions = add(percent("Explosions", "TNT, creepers, crystals, beds and anchors."));
    private final NumberSetting fireworks = add(percent("Fireworks", "Firework launches, bangs and crackles."));
    private final NumberSetting villagers = add(percent("Villagers", "Villagers and wandering traders."));
    private final NumberSetting anvils = add(percent("Anvils", "Using, placing and landing anvils."));
    private final NumberSetting armourEquip = add(percent("Armour Equip", "Putting armour and elytra on."));
    private final NumberSetting hits = add(percent("Hit Sounds", "Player attack sounds: strong, weak, crit, sweep, knockback."));
    private final NumberSetting hurt = add(percent("Hurt Sounds", "Players and mobs getting hurt, and the arrow-hit ding."));
    private final NumberSetting xp = add(percent("XP & Level Up", "Experience orbs and the level-up chime."));
    private final NumberSetting eating = add(percent("Eating & Drinking", "Eating, drinking potions and milk, and burps."));
    private final NumberSetting totems = add(percent("Totem Pops", "The Totem of Undying going off."));
    private final NumberSetting glass = add(percent("Glass Breaking", "Glass, glass panes and bottles breaking."));
    private final NumberSetting pistons = add(percent("Pistons", "Pistons pushing and pulling."));
    private final NumberSetting minecarts = add(percent("Minecarts", "Minecarts rolling and riding."));
    private final NumberSetting caves = add(percent("Cave Ambience", "The random spooky cave and underwater ambient sounds."));
    private final NumberSetting portals = add(percent("Portals", "Nether portal hum, travel and trigger sounds."));
    private final NumberSetting bosses = add(percent("Boss Sounds", "The Wither and Ender Dragon spawning, dying and growling."));
    private final NumberSetting mobAmbient = add(percent("Mob Idle Sounds", "Animals and monsters making noise on their own (not hurt or attack sounds)."));
    private final NumberSetting doorsChests = add(percent("Doors & Chests", "Doors, trapdoors, gates, chests, barrels and shulker boxes."));
    private final NumberSetting bells = add(percent("Bells & Note Blocks", "Bells and note blocks."));
    private final NumberSetting beacons = add(percent("Beacons & Conduits", "Beacon and conduit hums and activation."));
    private final StringSetting muted = add(new StringSetting("Muted Sounds", "", "sound ids, comma-separated")
            .describe("Any other sounds to silence, by id or part of one, e.g. entity.bat, block.lava.pop, ambient. "
                    + "Open subtitles to see what a sound is called."));

    /** {@link #muted}, split into lower-case parts (rebuilt only when the text changes). */
    private String mutedSeen;
    private String[] mutedParts = new String[0];

    /** The registered instance (looked up once: the sound system asks for every sound it plays or updates). */
    private static SoundTweaks instance;

    public SoundTweaks() {
        super("Sound Tweaks", "Volume sliders for rain, explosions, hurt sounds, mobs, caves and more, and a mute list. Each is a % of Minecraft’s own volume.", Category.MODS);
        instance = this;
    }

    private static NumberSetting percent(String name, String what) {
        return new NumberSetting(name, 100, 0, 100, 5).describe(what); // the shared "% of Minecraft's own volume" is said once, in the mod's description
    }

    /** How loud a sound with this id plays, 0 to 1 (1 for anything not covered, or while the module is off). */
    public static float volume(Identifier sound) {
        SoundTweaks st = instance;
        if (sound == null || st == null || !st.isEnabled()) return 1f;
        if (st.mutedByList(sound)) return 0f;
        NumberSetting group = st.groupOf(sound);
        return group == null ? 1f : (float) Math.max(0, Math.min(1, group.get() / 100.0));
    }

    /** Whether Muted Sounds names this sound (any namespace; "minecraft:" may be left out). */
    private boolean mutedByList(Identifier sound) {
        String text = muted.get();
        if (text == null || text.isBlank()) return false;
        if (!text.equals(mutedSeen)) {
            mutedSeen = text;
            mutedParts = java.util.Arrays.stream(text.toLowerCase(java.util.Locale.ROOT).split("[,;\\s]+"))
                    .map(t -> t.startsWith("minecraft:") ? t.substring(10) : t)
                    .filter(t -> t.length() >= 3).toArray(String[]::new);
        }
        if (mutedParts.length == 0) return false;
        String full = sound.toString(), path = sound.getPath();
        for (String part : mutedParts) if (path.contains(part) || full.contains(part)) return true;
        return false;
    }

    /** The slider for a vanilla sound event, or null when no slider covers it. */
    private NumberSetting groupOf(Identifier sound) {
        if (!Identifier.DEFAULT_NAMESPACE.equals(sound.getNamespace())) return null;
        String p = sound.getPath();
        if (p.startsWith("weather.rain")) return rain;
        if (p.startsWith("entity.lightning_bolt.")) return thunder;
        if (p.equals("entity.generic.explode") || p.equals("entity.dragon_fireball.explode")) return explosions;
        if (p.startsWith("entity.firework_rocket.")) return fireworks;
        if (p.startsWith("entity.villager.") || p.startsWith("entity.wandering_trader.")) return villagers;
        if (p.startsWith("block.anvil.")) return anvils;
        if (p.startsWith("item.armor.equip_")) return armourEquip;
        if (p.startsWith("entity.player.attack.")) return hits;
        if (p.equals("item.totem.use")) return totems;
        if (p.startsWith("entity.experience_orb.") || p.equals("entity.player.levelup")) return xp;
        if (p.endsWith(".hurt") || p.contains(".hurt_") || p.equals("entity.arrow.hit_player")) return hurt;
        if (p.equals("entity.generic.eat") || p.equals("entity.generic.drink") || p.equals("entity.player.burp")
                || p.equals("item.honey_bottle.drink") || p.startsWith("entity.player.eat")) return eating;
        if (p.equals("block.glass.break")) return glass;
        if (p.startsWith("block.piston.")) return pistons;
        if (p.startsWith("entity.minecart.")) return minecarts;
        if (p.startsWith("ambient.cave") || p.startsWith("ambient.underwater.") || p.endsWith(".mood")) return caves;
        if (p.startsWith("block.portal.")) return portals;
        if (p.startsWith("entity.wither.") || p.startsWith("entity.ender_dragon.")) return bosses;
        if (p.startsWith("entity.") && p.endsWith(".ambient")) return mobAmbient;
        if (p.contains("door.") || p.contains("trapdoor.") || p.contains("fence_gate.") || p.startsWith("block.chest.")
                || p.startsWith("block.ender_chest.") || p.startsWith("block.barrel.") || p.startsWith("block.shulker_box.")
                || p.contains("_chest.")) return doorsChests;
        if (p.startsWith("block.bell.") || p.startsWith("block.note_block.")) return bells;
        if (p.startsWith("block.beacon.") || p.startsWith("block.conduit.")) return beacons;
        return null;
    }
}

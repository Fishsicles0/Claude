package net.evadeclient.module.visuals.tooltip;

import net.evadeclient.util.Lang;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Holder;
import net.minecraft.world.item.enchantment.Enchantment;

import java.util.Map;

/**
 * One sentence on what an enchantment does (Better Tooltips, Enchantment Info). A resource pack or mod that brings its
 * own text under {@code enchantment.<namespace>.<name>.desc}, the name most packs use, is shown instead.
 */
public final class EnchantmentInfo {
    private EnchantmentInfo() {}

    private static final Map<String, String> TEXT = Map.ofEntries(
            Map.entry("aqua_affinity", "Mine at full speed under water."),
            Map.entry("bane_of_arthropods", "More damage to spiders, bees, silverfish and endermites, and slows them."),
            Map.entry("binding_curse", "Can’t be taken off until it breaks or you die."),
            Map.entry("blast_protection", "Less damage and knockback from explosions."),
            Map.entry("breach", "Hits count more of their damage through armour."),
            Map.entry("channeling", "A thrown trident calls lightning on what it hits during a thunderstorm."),
            Map.entry("density", "More damage for every block you fall before a mace hit."),
            Map.entry("depth_strider", "Walk faster under water."),
            Map.entry("efficiency", "Break blocks faster with the right tool."),
            Map.entry("feather_falling", "Less damage from falling and from ender pearls."),
            Map.entry("fire_aspect", "Sets what you hit on fire."),
            Map.entry("fire_protection", "Less damage from fire and lava, and you burn for less time."),
            Map.entry("flame", "Your arrows set what they hit on fire."),
            Map.entry("fortune", "More drops from ores and some other blocks."),
            Map.entry("frost_walker", "Turns water under your feet to ice. Magma blocks don’t hurt you."),
            Map.entry("impaling", "More trident damage to creatures of the sea."),
            Map.entry("infinity", "Shoot plain arrows without using them up, as long as you carry one."),
            Map.entry("knockback", "Pushes what you hit further back."),
            Map.entry("looting", "Mobs you kill drop more, and rare drops come more often."),
            Map.entry("loyalty", "A thrown trident comes back to you."),
            Map.entry("luck_of_the_sea", "More treasure and less junk when fishing."),
            Map.entry("lunge", "A jab with a spear carries you forward, for some hunger."),
            Map.entry("lure", "Fish bite sooner."),
            Map.entry("mending", "Experience you pick up repairs the item instead of adding to your level."),
            Map.entry("multishot", "Shoots three arrows for the price of one."),
            Map.entry("piercing", "Arrows go through several targets, and through shields."),
            Map.entry("power", "Your arrows do more damage."),
            Map.entry("projectile_protection", "Less damage from arrows, tridents and other projectiles."),
            Map.entry("protection", "Less damage from almost everything."),
            Map.entry("punch", "Your arrows push what they hit further back."),
            Map.entry("quick_charge", "Loads a crossbow faster."),
            Map.entry("respiration", "Breathe longer under water."),
            Map.entry("riptide", "Throwing the trident in water or rain launches you with it."),
            Map.entry("sharpness", "More damage with every hit."),
            Map.entry("silk_touch", "Blocks drop themselves instead of their usual drops."),
            Map.entry("smite", "More damage to undead mobs."),
            Map.entry("soul_speed", "Walk faster on soul sand and soul soil, but the boots wear."),
            Map.entry("sweeping_edge", "Sweeping hits do more damage to everything around your target."),
            Map.entry("swift_sneak", "Move faster while sneaking."),
            Map.entry("thorns", "Sometimes hurts whoever hits you, and wears the armour a little more."),
            Map.entry("unbreaking", "Lasts longer: many uses cost no durability."),
            Map.entry("vanishing_curse", "The item is gone when you die."),
            Map.entry("wind_burst", "A mace hit from a fall throws you back up into the air."));

    /** What {@code enchantment} does, or null when nobody says. */
    public static String of(Holder<Enchantment> enchantment) {
        var key = enchantment.unwrapKey().orElse(null);
        if (key == null) return null;
        var id = key.identifier();
        String packText = "enchantment." + id.getNamespace() + "." + id.getPath().replace('/', '.') + ".desc";
        if (net.minecraft.locale.Language.getInstance().has(packText)) return I18n.get(packText);
        String text = id.getNamespace().equals("minecraft") ? TEXT.get(id.getPath()) : null;
        return text == null ? null : Lang.tr(text);
    }

    /** Every text, for the translation check. */
    public static java.util.Collection<String> texts() { return TEXT.values(); }
}

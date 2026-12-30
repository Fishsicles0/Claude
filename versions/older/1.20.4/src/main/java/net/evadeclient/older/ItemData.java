package net.evadeclient.older;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.item.DyeableLeatherItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.armortrim.ArmorTrim;

/** Item looks and fighting values that later versions keep as components and tags of their own. */
public final class ItemData {
    private ItemData() {}

    /** Makes an item shine without giving it an enchantment. */
    public static void glint(ItemStack s) {
        ListTag one = new ListTag();
        one.add(new CompoundTag());
        s.getOrCreateTag().put(ItemStack.TAG_ENCH, one);
    }

    /** Colours a potion's liquid or a dyeable piece of leather; anything else stays as it is. */
    public static void color(ItemStack s, int rgb) {
        if (s.getItem() instanceof PotionItem || s.getItem() instanceof TippedArrowItem) s.getOrCreateTag().putInt(PotionUtils.TAG_CUSTOM_POTION_COLOR, rgb);
        else if (s.getItem() instanceof DyeableLeatherItem d) d.setColor(s, rgb);
    }

    public static void trim(ItemStack s, ArmorTrim trim) {
        ArmorTrim.setTrim(Minecraft.getInstance().level.registryAccess(), s, trim);
    }

    /** The lines a server wrote under an item's name, or null. */
    public static List<Component> lore(ItemStack s) {
        CompoundTag display = s.getTagElement(ItemStack.TAG_DISPLAY);
        if (display == null || !display.contains(ItemStack.TAG_LORE, Tag.TAG_LIST)) return null;
        List<Component> out = new ArrayList<>();
        for (Tag line : display.getList(ItemStack.TAG_LORE, Tag.TAG_STRING)) {
            try {
                Component c = Component.Serializer.fromJson(line.getAsString());
                if (c != null) out.add(c);
            } catch (RuntimeException e) {
                // a line that is not valid text is left out, as the game's own tooltip does
            }
        }
        return out;
    }

    public static MobType mobType(Entity e) { return e instanceof LivingEntity l ? l.getMobType() : MobType.UNDEFINED; }

    /** What an effect changes at its strength. */
    public static Map<Attribute, AttributeModifier> modifiers(MobEffectInstance e) {
        Map<Attribute, AttributeModifier> out = new LinkedHashMap<>();
        e.getEffect().getAttributeModifiers().forEach((attribute, template) -> out.put(attribute, template.create(e.getAmplifier())));
        return out;
    }

    /** Whether a damage event's type number is plain "generic" damage in this world. */
    public static boolean generic(int typeId) {
        var level = Minecraft.getInstance().level;
        return level != null && level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolder(typeId).map(h -> h.is(DamageTypes.GENERIC)).orElse(false);
    }
}

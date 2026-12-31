package net.evadeclient.older.data;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.nbt.Tag;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionUtils;

/** The effects a potion or tipped arrow carries, and its colour when one was set by hand. */
public record PotionContents(List<MobEffectInstance> getAllEffects, Optional<Integer> customColor) {
    PotionContents(ItemStack stack) {
        this(PotionUtils.getMobEffects(stack), stack.hasTag() && stack.getTag().contains(PotionUtils.TAG_CUSTOM_POTION_COLOR, Tag.TAG_ANY_NUMERIC)
                ? Optional.of(stack.getTag().getInt(PotionUtils.TAG_CUSTOM_POTION_COLOR)) : Optional.empty());
    }

    public boolean hasEffects() { return !getAllEffects.isEmpty(); }

    public static OptionalInt getColorOptional(Collection<MobEffectInstance> effects) {
        return effects.stream().anyMatch(MobEffectInstance::isVisible) ? OptionalInt.of(PotionUtils.getColor(effects)) : OptionalInt.empty();
    }
}

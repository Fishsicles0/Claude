package net.evadeclient.older.data;

import com.google.common.collect.MapMaker;
import java.util.List;
import java.util.Map;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;

/** What eating an item gives, with the saturation as points (this version keeps it as a share of the hunger given). */
public record FoodProperties(int nutrition, float saturation, boolean canAlwaysEat, List<PossibleEffect> effects) {
    public record PossibleEffect(MobEffectInstance effect, float probability) {}

    private static final Map<net.minecraft.world.food.FoodProperties, FoodProperties> KNOWN = new MapMaker().weakKeys().makeMap();

    static FoodProperties of(ItemStack stack) {
        var food = stack.getItem().getFoodProperties();
        return food == null ? null : KNOWN.computeIfAbsent(food, f -> new FoodProperties(f.getNutrition(),
                f.getNutrition() * f.getSaturationModifier() * 2f, f.canAlwaysEat(),
                f.getEffects().stream().map(p -> new PossibleEffect(p.getFirst(), p.getSecond())).toList()));
    }
}

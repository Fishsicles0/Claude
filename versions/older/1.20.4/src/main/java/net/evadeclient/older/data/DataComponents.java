package net.evadeclient.older.data;

import com.google.common.collect.MapMaker;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.TippedArrowItem;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.ShulkerBoxBlock;

/** The item data Evade reads, under the names later versions use. Missing data reads as null, as it does there. */
public final class DataComponents {
    private DataComponents() {}

    /** What was read from a tag, kept as long as the tag: the same item gives the same object every frame. */
    private static final Map<Tag, Object> READ = new MapMaker().weakKeys().makeMap();

    public static final DataComponentType<ItemContainerContents> CONTAINER = new DataComponentType<>(s -> {
        CompoundTag block = BlockItem.getBlockEntityData(s);
        if (block != null && block.contains("Items", Tag.TAG_LIST)) return once(block.getList("Items", Tag.TAG_COMPOUND), ItemContainerContents::read);
        return s.getItem() instanceof BlockItem b && b.getBlock() instanceof ShulkerBoxBlock ? ItemContainerContents.EMPTY : null;
    });
    public static final DataComponentType<BundleContents> BUNDLE_CONTENTS = new DataComponentType<>(s -> {
        if (!s.is(Items.BUNDLE)) return null;
        ListTag items = list(s, "Items", Tag.TAG_COMPOUND);
        return items == null ? BundleContents.EMPTY : once(items, BundleContents::read);
    });
    public static final DataComponentType<FoodProperties> FOOD = new DataComponentType<>(FoodProperties::of);
    public static final DataComponentType<MapId> MAP_ID = new DataComponentType<>(s -> {
        Integer id = s.is(Items.FILLED_MAP) ? MapItem.getMapId(s) : null;
        return id == null ? null : new MapId(id);
    });
    public static final DataComponentType<SuspiciousStewEffects> SUSPICIOUS_STEW_EFFECTS = new DataComponentType<>(s -> {
        ListTag effects = s.is(Items.SUSPICIOUS_STEW) ? list(s, "effects", Tag.TAG_COMPOUND) : null;
        return effects == null ? null : new SuspiciousStewEffects(List.copyOf(effects));
    });
    public static final DataComponentType<PotionContents> POTION_CONTENTS = new DataComponentType<>(s ->
            s.getItem() instanceof PotionItem || s.getItem() instanceof TippedArrowItem ? new PotionContents(s) : null);
    public static final DataComponentType<WrittenBookContent> WRITTEN_BOOK_CONTENT = new DataComponentType<>(s -> {
        ListTag pages = s.is(Items.WRITTEN_BOOK) ? list(s, "pages", Tag.TAG_STRING) : null;
        return pages == null ? null : once(pages, WrittenBookContent::read);
    });
    public static final DataComponentType<WritableBookContent> WRITABLE_BOOK_CONTENT = new DataComponentType<>(s -> {
        ListTag pages = s.is(Items.WRITABLE_BOOK) ? list(s, "pages", Tag.TAG_STRING) : null;
        return pages == null ? null : once(pages, WritableBookContent::read);
    });
    public static final DataComponentType<BannerPatternLayers> BANNER_PATTERNS = new DataComponentType<>(s -> {
        CompoundTag block = s.getItem() instanceof BannerItem ? BlockItem.getBlockEntityData(s) : null;
        return block != null && block.contains("Patterns", Tag.TAG_LIST) ? once(block.getList("Patterns", Tag.TAG_COMPOUND), BannerPatternLayers::read) : null;
    });
    public static final DataComponentType<Integer> DAMAGE = new DataComponentType<>(s -> s.isDamageableItem() ? s.getDamageValue() : null);
    public static final DataComponentType<Integer> REPAIR_COST = new DataComponentType<>(ItemStack::getBaseRepairCost);
    public static final DataComponentType<ItemEnchantments> ENCHANTMENTS = new DataComponentType<>(ItemEnchantments::of);
    public static final DataComponentType<ItemEnchantments> STORED_ENCHANTMENTS = new DataComponentType<>(ItemEnchantments::stored);
    /** Hiding the whole tooltip came later; servers here can only hide parts of it. */
    public static final DataComponentType<Boolean> HIDE_TOOLTIP = new DataComponentType<>(s -> null);
    public static final DataComponentType<Boolean> HIDE_ADDITIONAL_TOOLTIP = new DataComponentType<>(s ->
            s.hasTag() && (s.getTag().getInt("HideFlags") & ItemStack.TooltipPart.ADDITIONAL.getMask()) != 0 ? Boolean.TRUE : null);

    public static <T> T get(ItemStack stack, DataComponentType<T> type) { return stack.isEmpty() ? null : type.read().apply(stack); }

    public static boolean has(ItemStack stack, DataComponentType<?> type) { return get(stack, type) != null; }

    public static <T> T getOrDefault(ItemStack stack, DataComponentType<T> type, T otherwise) {
        T t = get(stack, type);
        return t == null ? otherwise : t;
    }

    private static ListTag list(ItemStack s, String key, int kind) {
        CompoundTag tag = s.getTag();
        return tag != null && tag.contains(key, Tag.TAG_LIST) ? tag.getList(key, kind) : null;
    }

    @SuppressWarnings("unchecked")
    private static <T> T once(ListTag tag, Function<ListTag, T> read) {
        // an empty or wrong-typed list comes back as a new object every time: nothing to keep
        if (tag.isEmpty()) return read.apply(tag);
        Object had = READ.get(tag);
        if (had == null) READ.put(tag, had = read.apply(tag));
        return (T) had;
    }
}

package net.evadeclient.older.data;

import com.mojang.datafixers.util.Pair;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.entity.BannerBlockEntity;
import net.minecraft.world.level.block.entity.BannerPattern;

/** A banner's patterns, without the plain cloth under them. */
public record BannerPatternLayers(List<Pair<Holder<BannerPattern>, DyeColor>> layers) {
    public static final BannerPatternLayers EMPTY = new BannerPatternLayers(List.of());

    static BannerPatternLayers read(ListTag patterns) {
        var all = BannerBlockEntity.createPatterns(DyeColor.WHITE, patterns);
        return new BannerPatternLayers(List.copyOf(all.subList(1, all.size())));
    }

    /** The list the game's banner drawing takes here: the cloth first. */
    public List<Pair<Holder<BannerPattern>, DyeColor>> on(DyeColor cloth) {
        var all = new ArrayList<Pair<Holder<BannerPattern>, DyeColor>>();
        all.add(Pair.of(BuiltInRegistries.BANNER_PATTERN.getHolderOrThrow(net.minecraft.world.level.block.entity.BannerPatterns.BASE), cloth));
        all.addAll(layers);
        return all;
    }

    public static final class Builder {
        private final List<Pair<Holder<BannerPattern>, DyeColor>> layers = new ArrayList<>();
        public Builder addPattern(Holder<BannerPattern> pattern, DyeColor color) { layers.add(Pair.of(pattern, color)); return this; }
        public BannerPatternLayers build() { return new BannerPatternLayers(List.copyOf(layers)); }
    }
}

package net.evadeclient.util;

import net.minecraft.world.item.DyeColor;

/** The colour a dye gives textures (shulker boxes). The game's DyeColor no longer carries it since 26.4. */
public final class DyeColors {
    private DyeColors() {}

    private static final int[] DIFFUSE = {16383998, 16351261, 13061821, 3847130, 16701501, 8439583, 15961002, 4673362,
            10329495, 1481884, 8991416, 3949738, 8606770, 6192150, 11546150, 1908001};

    public static int diffuse(DyeColor dye) { return 0xFF000000 | DIFFUSE[dye.getId()]; }
}

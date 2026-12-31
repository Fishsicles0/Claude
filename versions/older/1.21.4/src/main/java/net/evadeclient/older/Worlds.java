package net.evadeclient.older;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.network.chat.Component;

public final class Worlds {
    private Worlds() {}

    /** Leaves the world or server the way the pause screen's button does. */
    public static void leave(Minecraft mc, Component why) {
        boolean local = mc.isLocalServer();
        if (mc.level != null) mc.level.disconnect();
        close(mc, local);
        mc.setScreen(local ? new TitleScreen() : new JoinMultiplayerScreen(new TitleScreen()));
    }

    /** Closes the world behind a "Saving world" screen, or the connection behind a progress screen. */
    public static void close(Minecraft mc, boolean local) {
        if (local) mc.disconnect(new GenericMessageScreen(Component.translatable("menu.savingLevel")));
        else mc.disconnect();
    }

    /** Puts one block down quietly: no neighbour updates, no drops, and what a container held doesn't spill out. */
    public static void place(net.minecraft.world.level.Level world, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        net.minecraft.world.Clearable.tryClear(world.getBlockEntity(pos));
        world.setBlock(pos, state, net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE
                | net.minecraft.world.level.block.Block.UPDATE_SUPPRESS_DROPS);
    }

    /** The picture of {@code from}, read back at once. */
    public static void screenshot(com.mojang.blaze3d.pipeline.RenderTarget from, java.util.function.Consumer<com.mojang.blaze3d.platform.NativeImage> to) {
        to.accept(net.minecraft.client.Screenshot.takeScreenshot(from));
    }

    public enum Throttle { NONE, WINDOW_ICONIFIED, LONG_AFK, SHORT_AFK, OUT_OF_LEVEL_MENU }

    /** Why the game holds its frame rate back. */
    public static Throttle throttle(Minecraft mc) {
        if (mc.getWindow().isMinimized()) return Throttle.WINDOW_ICONIFIED;
        return mc.level == null && (mc.screen != null || mc.getOverlay() != null) ? Throttle.OUT_OF_LEVEL_MENU : Throttle.NONE;
    }
}

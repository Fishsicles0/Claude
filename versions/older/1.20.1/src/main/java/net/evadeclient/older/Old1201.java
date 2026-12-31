package net.evadeclient.older;

import java.util.function.UnaryOperator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Style;

/** Small things later versions have a method for. */
public final class Old1201 {
    private Old1201() {}

    public static UnaryOperator<Style> color(int rgb) { return s -> s.withColor(rgb); }

    public static boolean isRealm(ServerData server) {
        Minecraft mc = Minecraft.getInstance();
        return mc.getCurrentServer() == server && mc.isConnectedToRealms();
    }
}

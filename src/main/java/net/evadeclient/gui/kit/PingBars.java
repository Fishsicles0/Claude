package net.evadeclient.gui.kit;

import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ServerData;

/**
 * Five signal bars for a server's ping, the same on the main menu, the pause menu and the server list. While a
 * ping is out, a light runs along them. The colour says how good the
 * connection is and the number of lit bars says it again, so it reads without colour too.
 */
public final class PingBars {
    private PingBars() {}

    public static final int BARS = 5, BAR = 2, GAP = 2, WIDTH = BARS * BAR + (BARS - 1) * GAP, HEIGHT = 11;

    /** Lit bars for a server in {@code state} answering in {@code ping} ms (0 when it hasn't answered). */
    public static int lit(ServerData.State state, long ping) {
        if (state != ServerData.State.SUCCESSFUL || ping < 0) return 0;
        return ping < 60 ? 5 : ping < 120 ? 4 : ping < 200 ? 3 : ping < 350 ? 2 : 1;
    }

    public static int colour(ServerData.State state, long ping) {
        return switch (state) {
            case SUCCESSFUL -> ping < 120 ? Tokens.OK : ping < 350 ? Tokens.WARN : Tokens.DANGER;
            case INCOMPATIBLE -> Tokens.WARN;
            case UNREACHABLE -> Tokens.DANGER;
            default -> Tokens.N700;
        };
    }

    /** Draws the bars with their left edge at {@code x}, centred on {@code mid}. */
    public static void draw(GuiGraphics ctx, float x, float mid, ServerData.State state, long ping) {
        int lit = lit(state, ping), colour = colour(state, ping);
        boolean waiting = state == ServerData.State.PINGING;
        double at = waiting ? System.currentTimeMillis() % 1100 / 1100.0 * (BARS + 2) - 1 : 0;
        float bottom = mid + HEIGHT / 2f;
        for (int i = 0; i < BARS; i++) {
            float h = 3 + i * 2, bx = x + i * (BAR + GAP);
            int c = i < lit ? colour : Theme.alpha(Tokens.N700, 0.35f);
            if (waiting) c = Theme.alpha(Tokens.N700, 0.35f + 0.65f * (float) Math.max(0, 1 - Math.abs(at - i)));
            if (UiShape.available()) UiShape.shape(bx, bottom - h, bx + BAR, bottom).radius(1).fill(c).draw(ctx);
            else Theme.fill(ctx, Math.round(bx), Math.round(bottom - h), Math.round(bx + BAR), Math.round(bottom), c);
        }
    }
}

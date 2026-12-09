package net.evadeclient.guard;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.EvadeDialog;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;

import java.util.Locale;

/**
 * Shown when {@link InjectionGuard} finds a cheat tool: what it found (a red-edged card with the file named in a
 * chip), the three steps to play again, that the server was told, and a draining countdown. Every way out (the
 * button, Esc, the close cross, or the countdown running out) closes the game.
 */
public final class GuardScreen extends EvadeDialog {
    private static final int COUNTDOWN_S = 30;
    private static final String[] STEPS = {
            "Close the cheat tool or injector.",
            "Take any cheat client out of your mods folder.",
            "Start Evade again.",
    };
    private final String what;
    private final String detail;
    private final String reason;
    private final long shownAt = System.currentTimeMillis();
    private boolean closing;
    private long copiedAt;
    private Act copy;

    public GuardScreen(String reason) {
        super("Evade closed the game", null);
        this.reason = reason == null ? "a cheat tool" : reason;
        // "an injected program (x.dll)" -> "An injected program" + chip "x.dll"
        String w = this.reason, d = null;
        int open = w.lastIndexOf(" (");
        if (open > 0 && w.endsWith(")")) {
            d = w.substring(open + 2, w.length() - 1);
            w = w.substring(0, open);
        }
        this.what = w.isEmpty() ? w : w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1);
        this.detail = d;
    }

    @Override protected int prefWidth() { return 440; }
    @Override protected int prefHeight() { return 330; }
    @Override protected String titleIcon() { return "shield"; }
    @Override protected int titleIconColor() { return Tokens.DANGER; }
    @Override protected String heading() { return "Cheat tool found"; }

    @Override
    protected void init() {
        frame();
        copy = action("Copy details", Button.Variant.GHOST, this::copyDetails).left();
        action("Close game", Button.Variant.PRIMARY, this::onClose);
    }

    private void copyDetails() {
        if (minecraft == null) return;
        minecraft.keyboardHandler.setClipboard("Evade " + EvadeClient.VERSION + " injection guard: found " + reason);
        copiedAt = System.currentTimeMillis();
    }

    @Override
    protected void renderBody(GuiGraphics ctx, int mx, int my) {
        if (copy != null) {
            boolean copied = System.currentTimeMillis() - copiedAt < 2000;
            copy.setLabel(copied ? "Copied" : "Copy details");
            copy.icon(copied ? "check" : null);
        }
        int y = by - 2;

        // What was found: a sunken card with a red edge, the error icon, and the file in a chip.
        int cardH = detail == null ? 36 : 52;
        Paint.surface(ctx, bx, y, bx + bw, y + cardH, Tokens.R_MD, Tokens.SUNKEN.withFill(Tokens.N150), 0, Float.NaN);
        Paint.rect(ctx, bx, y, bx + bw, y + cardH, Tokens.R_MD, Theme.alpha(Tokens.DANGER, 0.07f));
        Paint.rect(ctx, bx, y + 6, bx + 3, y + cardH - 6, 1.5f, Tokens.DANGER);
        Icons.draw(ctx, "error", bx + 14, y + cardH / 2 - 6, 12, Tokens.DANGER);
        kit.text("FOUND IN YOUR GAME", bx + 34, y + 8, Tokens.N700, Role.CAPS);
        kit.text(kit.ellipsize(what, Role.STRONG, bw - 46), bx + 34, y + 20, Tokens.N950, Role.STRONG);
        if (detail != null) {
            String chip = kit.ellipsize(detail, Role.SMALL, bw - 60);
            int cw = kit.width(chip, Role.SMALL) + 12;
            Paint.rect(ctx, bx + 34, y + 33, bx + 34 + cw, y + 45, Tokens.R_XS, Tokens.N250);
            kit.textCentredY(chip, bx + 40, y + 39, Tokens.N900, Role.SMALL);
        }
        y += cardH + 12;

        y = para("Evade doesn't run alongside cheat tools, so it left the server and is closing.",
                bx, y, bw, Tokens.N800, Role.BODY);
        y += 10;

        // To play again: numbered steps.
        kit.text("TO PLAY AGAIN", bx, y, Tokens.N700, Role.CAPS);
        y += 13;
        for (int i = 0; i < STEPS.length; i++) {
            Paint.circle(ctx, bx + 7, y + 4.5f, 14, Tokens.N250);
            String n = String.valueOf(i + 1);
            kit.textCentredY(n, bx + 7 - kit.width(n, Role.SMALL) / 2, y + 4.5f, Tokens.N950, Role.SMALL);
            kit.text(STEPS[i], bx + 22, y, Tokens.N900, Role.BODY);
            y += 17;
        }
        y += 4;

        // The server was told.
        Icons.draw(ctx, "info", bx, y - 1, 11, Tokens.INFO);
        y = para("Servers that use Evade were told, and may kick you until it's gone.", bx + 16, y, bw - 16, Tokens.N800, Role.SMALL);
        y += 12;

        // Countdown: a bar that drains, and the seconds left.
        float gone = Math.min(1f, (System.currentTimeMillis() - shownAt) / (COUNTDOWN_S * 1000f));
        int left = (int) Math.ceil(COUNTDOWN_S * (1f - gone));
        String label = left <= 0 ? "Closing now" : "Closing in " + left + " s";
        int lw = kit.width(label, Role.SMALL);
        int barR = bx + bw - lw - 10;
        Paint.pill(ctx, bx, y + 2, barR, y + 6, Tokens.N250);
        if (gone < 1f) Paint.pill(ctx, bx, y + 2, bx + Math.max(4, (barR - bx) * (1f - gone)), y + 6, Tokens.DANGER);
        kit.textCentredY(label, barR + 10, y + 4, Tokens.N800, Role.SMALL);
        reach(y + 10);
        if (gone >= 1f) onClose();
    }

    @Override
    public boolean shouldCloseOnEsc() { return true; }

    /** Every way out of this screen closes the game. */
    @Override
    public void onClose() {
        if (closing || minecraft == null) return;
        closing = true;
        minecraft.stop();
    }
}

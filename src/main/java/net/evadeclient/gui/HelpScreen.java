package net.evadeclient.gui;

import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Lang;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.SupportInfo;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;

/**
 * Where to go when something is wrong or unclear: the setup guide again, the keys, FPS Doctor, the answers on the
 * site and the Discord, plus the details a helper asks for, copied without anything private ({@link SupportInfo}).
 * Opened by {@code .support} and by Help in Performance &amp; Settings.
 */
public final class HelpScreen extends EvadeDialog {
    public static final String FAQ = "https://evadeclient.com/faq", DISCORD = "https://evadeclient.com/discord";

    private record Row(String icon, String title, String line, String button, Runnable run) {}

    private final Row[] rows = {
            new Row("mods", "New to Evade?", "Pick your play style and FPS mode again, with the tips.", "Open setup",
                    () -> minecraft.setScreen(new SetupWizardScreen(this))),
            new Row("keyboard", "A key does the wrong thing", "Every key in one list, with the ones that clash.", "Keybinds",
                    () -> minecraft.setScreen(new KeybindsScreen(this))),
            new Row("hub:gauge", "Low FPS", "Shows what costs you frames, with a Fix button for each.", "FPS Doctor",
                    () -> minecraft.setScreen(new FpsDoctorScreen(this))),
            new Row("info", "Common questions", "Answers on evadeclient.com.", "Open FAQ", () -> ConfirmLinkScreen.confirmLinkNow(this, FAQ)),
            new Row("friends", "Ask a person", "Copy your details below, then paste them in the Discord.", "Open Discord", () -> ConfirmLinkScreen.confirmLinkNow(this, DISCORD)),
    };

    public HelpScreen(Screen parent) { super("Help", parent); }

    @Override protected int prefWidth() { return 460; }
    @Override protected int prefHeight() { return 380; }
    @Override protected String titleIcon() { return "info"; }

    @Override
    protected void init() {
        frame();
        action("Close", Button.Variant.SECONDARY, this::onClose);
        action("Copy my details", Button.Variant.PRIMARY, () -> {
            minecraft.keyboardHandler.setClipboard(SupportInfo.text());
            Notifications.push("Details copied", "Versions, graphics card and mods. No name, no servers.", true);
        });
    }

    @Override
    protected void renderBody(GuiGraphics ctx, int mx, int my) {
        // Short windows get lower rows, so the last one and the crash note stay above the buttons.
        int room = py + Math.min(prefHeight(), height - 20) - FOOT_H - 20 - by - 24;
        int h = Math.max(26, Math.min(38, room / rows.length - 4)), y = by - 4;
        for (Row r : rows) {
            Paint.rect(ctx, bx, y, bx + bw, y + h, Tokens.R_MD, Tokens.N150);
            float mid = y + h / 2f;
            Icons.draw(ctx, r.icon, bx + 12, Math.round(mid - 7), 14, Tokens.N800);
            int w = Button.width(kit, r.button, Button.Size.SM, null, false), x = bx + 36, room2 = bw - 36 - w - 20;
            boolean two = h >= 34;
            kit.textCentredY(kit.ellipsize(Lang.tr(r.title), Role.STRONG, room2), x, two ? mid - 6.5f : mid, Tokens.N950, Role.STRONG);
            if (two) kit.textCentredY(kit.ellipsize(Lang.tr(r.line), Role.SMALL, room2), x, mid + 6.5f, Tokens.N700, Role.SMALL);
            Button.draw(kit, "help:" + r.button, bx + bw - 10 - w, Math.round(mid - 10), w, Button.Size.SM, Button.Variant.SECONDARY, r.button, null, true, r.run);
            y += h + 4;
        }
        for (String l : kit.wrap(Lang.tr("Game crashed? In the Evade Launcher, open Game, then Logs, and press Share log."), Role.SMALL, bw, 2)) {
            kit.text(l, bx, y + 4, Tokens.N700, Role.SMALL);
            y += 11;
        }
        reach(y + 4);
    }
}

package net.evadeclient.gui;

import net.evadeclient.gui.kit.Button;
import net.evadeclient.skins.SkinLibraryScreen;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.function.Supplier;

/**
 * The account you're playing on, from the pill on the title screen: who it is, where to change its skin, and how to play
 * on another one. The game is handed its sign-in by the launcher when it starts and Evade never sees or stores one, so
 * changing accounts happens there.
 */
public final class AccountScreen extends EvadeDialog {
    private final Supplier<PlayerSkin> skin;

    public AccountScreen(Screen parent, Supplier<PlayerSkin> skin) {
        super("Your account", parent);
        this.skin = skin;
    }

    @Override protected int prefWidth() { return 380; }
    @Override protected int prefHeight() { return 230; }
    @Override protected String titleIcon() { return "profiles"; }

    @Override
    protected void init() {
        frame();
        action("Change skin", Button.Variant.SECONDARY, () -> minecraft.setScreen(new SkinLibraryScreen(this)));
        action("Done", Button.Variant.PRIMARY, this::onClose);
    }

    @Override
    protected void renderBody(GuiGraphics ctx, int mx, int my) {
        int y = by, fs = 40;
        if (skin != null) PlayerFaceRenderer.draw(ctx, skin.get(), bx, y, fs, Theme.fa(0xFFFFFFFF));
        boolean microsoft = minecraft.getUser().getXuid().isPresent();
        kit.textCentredY(kit.ellipsize(minecraft.getUser().getName(), Role.TITLE, bw - fs - 14), bx + fs + 14, y + 12, Tokens.N950, Role.TITLE);
        Theme.disc(ctx, bx + fs + 14, y + 27, 5, microsoft ? Tokens.OK : Tokens.N600);
        kit.textCentredY(microsoft ? "Signed in with Microsoft" : "Offline profile, for singleplayer and offline servers", bx + fs + 26, y + 29, Tokens.N700, Role.SMALL);
        y += fs + 16;
        y = note("info", Tokens.N600, "To play on another account, close the game, choose that account in the launcher and press Play.", y);
        reach(y);
    }
}

package net.evadeclient.gui;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.title.FriendsStrip;
import net.evadeclient.gui.title.Intro;
import net.evadeclient.gui.title.RecentServers;
import net.evadeclient.gui.title.ServerRow;
import net.evadeclient.gui.title.TitleArt;
import net.evadeclient.gui.title.TitleBackground;
import net.evadeclient.gui.title.TitleButton;
import net.evadeclient.gui.title.TitleButton.Style;
import net.evadeclient.gui.title.TitleScene;
import net.evadeclient.gui.title.TitleTip;
import net.evadeclient.gui.title.WardrobeTeaser;
import net.evadeclient.gui.title.WhatsNew;
import net.evadeclient.gui.title.PanoramaYaw;
import net.evadeclient.module.misc.Clips;
import net.evadeclient.module.misc.TitleScreenModule;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screens.LoadingOverlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.SafetyScreen;
import net.minecraft.client.gui.screens.options.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screens.options.LanguageSelectScreen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.worldselection.SelectWorldScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.PlayerSkin;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Evade's main menu (the Title Screen module), opened in place of the vanilla title screen.
 *
 * <p><b>Layout.</b> One centred column does the work: the logo, Singleplayer, Multiplayer, then Evade Menu, Clips, Mods
 * (with Mod Menu) and Options, Quit. Beside it, straight on the backdrop with no boxes: on the left who you are (and
 * which friends are online) and what's new; on the right you, standing in what you wear, with the Wardrobe button. Under
 * it all runs the quick-join strip: the servers you played on last, each with its players, ping and live signal bars.
 * Small windows keep the column alone, with a Rejoin button in place of the strip.
 *
 * <p><b>Design units.</b> Everything is laid out in "design px" (the GUI size divided by a whole number {@link #zoom})
 * and drawn under that matrix scale, so at 1080p with GUI scale 1, or at 4K, it fills the screen instead of sitting in
 * the middle as a postage stamp. Text is rasterised for the real device pixels (see {@link TitleArt#zoom}), shapes are
 * SDFs, so everything stays crisp. Mouse input is mapped the same way.
 *
 * <p><b>Colour.</b> The accent is on the logo and the two calls to action, nowhere else. The backdrop is darkened by one
 * dithered radial falloff, and stays dark in every theme ({@link Tokens#scene}).
 *
 * <p><b>Motion.</b> The first showing plays a short staggered entrance (a click or key skips it); after that everything
 * fades in quickly. When the loading screen hands over, its logo flies into this screen's logo slot (shared element,
 * see {@link EvadeSplash}) while the menu fades in behind it. Animations Reduced: no parallax, no slides, a 120 ms
 * fade; Off: still.
 *
 * <p>It keeps what matters from the vanilla screen: the multiplayer-disabled checks (with their reason as a
 * tooltip), the multiplayer warning, language and accessibility buttons, the clickable copyright notice, narration
 * of every button, keyboard and controller navigation (Tab, arrows, Enter), and Escape doing nothing. With Mod Menu
 * installed, Mods opens its list through its public API.
 */
public class EvadeTitleScreen extends Screen {
    private static final Component COPYRIGHT = Component.translatable("title.credits");
    /** The backdrop's motion state, kept across showings so the parallax doesn't jump. */
    private static final TitleScene SCENE = new TitleScene();
    /** Design size the zoom aims for (the layout works from about 320x200 up). */
    private static final int DESIGN_W = 960, DESIGN_H = 540;
    private static final int FRIENDS_H = 22, CHIP_H = 22, CHIP_GAP = 18;
    /** The quick-join strip: its label, the gap under it, a server's plate and the space above it all. */
    private static final int STRIP_LABEL = 18, STRIP_H = 40, STRIP_GAP = 8;
    /**
     * Parallax depths (design px at the screen's edge): side cards, centre stack, logo. Close together, so the
     * centred group stays visibly centred wherever the mouse is (CRITIQUE7: with the mouse in a corner the cards and
     * the logo slid 7-9 px off the column's centre line).
     */
    private static final float P_CARDS = 2.5f, P_STACK = 1.5f, P_LOGO = 0.5f;

    // ---- frame cost (CPU time of this screen's own drawing, for the gametest's report)
    private static double costEmaMicros;
    /** Layers, for the gametest's per-layer cost profile: a set bit leaves that layer out. Always 0 in play. */
    public static final int L_PANORAMA = 1, L_VEILS = 2, L_EMBERS = 4, L_VIGNETTE = 8, L_CARDS = 16, L_PREVIEW = 32,
            /** Everything drawn in front of the backdrop (the gametest's check of the logo stage). */ L_UI = 64;
    public static int skipLayersForTest;

    private static boolean layer(int bit) {
        return (skipLayersForTest & bit) == 0;
    }

    private final Intro intro = new Intro();
    private boolean begun, returning, refresh = true;
    /** The loading screen flew its logo into ours: our logo is simply there (no entrance of its own). */
    private boolean handed;
    private Supplier<PlayerSkin> skin;

    // ---- design units
    /** Design px to GUI px (a whole number, 1 unless the screen is much bigger than the design). */
    private int zoom = 1;
    /** The screen in design px. */
    private int W, H;

    // ---- layout (set by layout(), read by render; design px)
    private boolean wide, compact;
    private int margin;
    private int colX, colW, colBottom;
    private int logoX, logoY, markSize;
    /** The side columns: left (you, what's new) and right (your look), both cardsW wide. */
    private int leftX, rightX, cardsW;
    private int friendsY = -1, newsY = -1, newsH, teaserY = -1, teaserH;
    /** The quick-join strip under everything, from leftX to the right column's edge. */
    private int stripY = -1;
    /** A tall narrow window: the side cards become chips under the column. */
    private boolean chips;
    private boolean friends;
    private int figX1, figY1, figX2, figY2;
    private int footerCy;
    private int versionX;
    private boolean showVersion;
    private String versionText = "";
    /** The newest release's headline, wrapped to the left column. */
    private final List<String> newsLines = new ArrayList<>(4);
    private String playerName = "", accountNote = "";
    private boolean microsoft;
    /** The account pill in the top right corner, when there is room for it. */
    private TitleButton pill;

    // ---- tooltip
    private AbstractWidget tipFor, tipShown;
    private double tipSince, tipGone;
    private float tipAlpha;
    /** A key was pressed on this showing: keyboard focus may show its tooltip (not a focus left over from before). */
    private boolean keyboardUsed;

    public EvadeTitleScreen() {
        super(Component.translatable("narrator.screen.title"));
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public boolean canInterruptWithAnotherScreen() { return true; }

    /** Title Screen turned off while this menu is open (or was its parent): back to the vanilla one. */
    @Override
    public void tick() {
        if (TitleScreenModule.active() == null && minecraft != null) {
            minecraft.setScreen(new net.minecraft.client.gui.screens.TitleScreen());
            return;
        }
        RecentServers.get().tick();
    }

    @Override
    public void removed() {
        Tokens.scene = false;
        RecentServers.get().cancel();
        TitleArt.zoom(1);
        returning = true;
        refresh = true;
    }

    // ------------------------------------------------------------------ design units

    /** The whole-number zoom from GUI px to design px: how many times the design fits, divided by the GUI scale. */
    private int computeZoom() {
        if (minecraft == null) return 1;
        var win = minecraft.getWindow();
        int gs = Math.max(1, win.getGuiScale());
        double fit = Math.min(win.getWidth() / (double) DESIGN_W, win.getHeight() / (double) DESIGN_H);
        return Math.max(1, (int) Math.floor(Math.floor(fit) / gs));
    }

    /** Tests: the design-px to GUI-px zoom. */
    public int zoomForTest() { return zoom; }

    private MouseButtonEvent scaled(MouseButtonEvent c) {
        return zoom == 1 ? c : new MouseButtonEvent(c.x() / zoom, c.y() / zoom, c.buttonInfo());
    }

    // ------------------------------------------------------------------ building

    @Override
    protected void init() {
        Tokens.scene = true;
        zoom = computeZoom();
        TitleArt.zoom(zoom);
        W = width / zoom;
        H = height / zoom;
        TitleScreenModule mod = TitleScreenModule.active();
        boolean anims = Motion.level() != Motion.Level.OFF;
        // The first entrance starts on the first frame after the loading screen has gone (see render).
        if (begun && returning) {
            intro.restart(anims);
            handed = false;
        }
        returning = false;
        keyboardUsed = false;
        tipFor = null;
        tipShown = null;

        RecentServers recent = RecentServers.get();
        if (refresh) {
            recent.refresh(mod);
            refresh = false;
        }
        recent.pingStale((mod == null || mod.serverStatus.get()) && minecraft.allowsMultiplayer());
        if (skin == null) {
            Supplier<PlayerSkin> base = minecraft.getSkinManager().createLookup(minecraft.getGameProfile(), false);
            java.util.UUID me = minecraft.getGameProfile().id();
            skin = () -> net.evadeclient.skins.SkinLibrary.ownSkin(me, base.get()); // a skin just put on shows at once
        }

        Component mpDisabled = multiplayerDisabledText();
        String[] last = mod != null && mod.lastServerButton.get() ? mod.lastServerEntry() : null;
        boolean mods = FabricLoader.getInstance().isModLoaded("modmenu");

        Metrics k = layout(mod, last != null, mods);
        if (stripY >= 0) last = null; // the strip starts with that server already
        framePanorama();

        // ---- the action column: one primary, then glass
        int y = logoY + markSize + k.logoGap;
        double d = 60;
        int x = colX;
        float sy = 8f;

        add(new TitleButton(x, y, colW, k.primH, Component.translatable("menu.singleplayer"), Style.PRIMARY, "profiles",
                () -> minecraft.setScreen(new SelectWorldScreen(this))).intro(intro, d, 0, sy).plane(P_STACK))
                .tip("Play your worlds, or create a new one");
        y += k.primH + k.gap; d += 30;

        // Two ways to play, two calls to action; the grid under them is neutral.
        TitleButton mp = add(new TitleButton(x, y, colW, k.primH, Component.translatable("menu.multiplayer"), Style.PRIMARY, "users",
                this::openMultiplayer).intro(intro, d, 0, sy).plane(P_STACK));
        if (mpDisabled != null) {
            mp.active = false;
            mp.tip(mpDisabled);
        } else {
            mp.tip("Join servers and play with friends");
            if (FriendsStrip.available()) mp.trailing(EvadeTitleScreen::friendsNote, () -> FriendsStrip.onlineCount() > 0 ? Tokens.OK : 0);
        }
        y += k.primH + k.gap; d += 30;

        if (last != null) {
            String name = last[0], address = last[1];
            RecentServers.Entry e = recent.entry(address);
            TitleButton rejoin = add(new TitleButton(x, y, colW, k.rowH, Component.literal(net.evadeclient.util.Lang.fmt("Rejoin {0}", name)), Style.SECONDARY, "reset",
                    () -> join(name, address)).prefix("Rejoin", name).intro(intro, d, 0, sy).plane(P_STACK));
            if (e != null) rejoin.favicon(e::favicon).trailing(e::shortStatus, e::dot);
            rejoin.tip(net.evadeclient.util.Lang.fmt("Join {0} again", address));
            if (mpDisabled != null) rejoin.active = false;
            y += k.rowH + k.gap; d += 30;
        }
        y += k.gap;

        // The secondary actions in a two-column grid: Evade Menu, Evade Clips, (Mods), Options, Quit Game. With an odd
        // count the last one (Quit) spans the row.
        List<TitleButton> tiles = new ArrayList<>(5);
        tiles.add(new TitleButton(0, y, 0, k.rowH, Component.literal("Evade Menu"), Style.SECONDARY, "evade",
                () -> minecraft.setScreen(EvadeMenu.open(null, this))).tip("Mods, HUD, profiles and settings of Evade"));
        tiles.add(new TitleButton(0, y, 0, k.rowH, Component.literal("Evade Clips"), Style.SECONDARY, "clips", this::openClips)
                .tip("Open Evade Clips, or your clips folder"));
        if (mods) tiles.add(new TitleButton(0, y, 0, k.rowH, Component.literal("Mods"), Style.SECONDARY, "mods", this::openModMenu)
                .tip("Every mod installed, with its own settings"));
        tiles.add(new TitleButton(0, y, 0, k.rowH, Component.literal(Component.translatable("menu.options").getString().replace("...", "…")), Style.SECONDARY, "settings",
                () -> minecraft.setScreen(new OptionsScreen(this, minecraft.options))).tip("Minecraft’s video, sound and control settings"));
        tiles.add(new TitleButton(0, y, 0, k.rowH, Component.translatable("menu.quit"), Style.SECONDARY, "power", () -> minecraft.stop())
                .danger().tip("Close Minecraft"));
        int half = (colW - k.gap) / 2;
        // STRONG labels when every one fits its half (icon, gap and padding included), else LABEL: never cut a name.
        Role gridRole = Role.STRONG;
        int need = Math.round(k.rowH * 0.6f) + Math.round(k.rowH * 0.5f) + 12; // padding, icon and gap (see TitleButton)
        for (TitleButton t : tiles) if (TitleArt.width(t.getMessage().getString(), Role.STRONG) + need > half) gridRole = Role.LABEL;
        for (int i = 0; i < tiles.size(); i++) {
            TitleButton t = tiles.get(i);
            boolean span = i == tiles.size() - 1 && tiles.size() % 2 == 1;
            int col = i % 2, row = i / 2;
            t.setX(span ? x : x + col * (colW - half));
            t.setY(y + row * (k.rowH + k.gap));
            t.setWidth(span ? colW : half);
            add(t.centered(true).role(gridRole).intro(intro, d + i * 24, 0, sy).plane(P_STACK));
        }
        int rows = (tiles.size() + 1) / 2;
        y += rows * k.rowH + (rows - 1) * k.gap;
        colBottom = y;

        // ---- the side columns and the strip, or (tall narrow windows) the same things as chips under the column
        if (wide) addSideWidgets(recent, mpDisabled);
        else if (chips) addChips(recent, mpDisabled, colBottom + CHIP_GAP, d + 90);
        addAccountPill();

        // ---- footer, on the card columns' edges: language, accessibility, wardrobe (28 px plates), What's new as a
        // chip when it has no card, the version, and the copyright notice
        int fb = 28, fy = footerCy - fb / 2;
        int fl = wide ? leftX : 8;
        int fr = wide ? rightX + cardsW : W - 8;
        int fx = fl;
        add(new TitleButton(fx, fy, fb, fb, Component.translatable("options.language"), Style.ICON, "server",
                () -> minecraft.setScreen(new LanguageSelectScreen(this, minecraft.options, minecraft.getLanguageManager())))
                .intro(intro, 260, 0, 4).plane(P_CARDS)).tip(Component.translatable("options.language"));
        fx += fb + 6;
        add(new TitleButton(fx, fy, fb, fb, Component.translatable("options.accessibility"), Style.ICON, "access",
                () -> minecraft.setScreen(new AccessibilityOptionsScreen(this, minecraft.options)))
                .intro(intro, 280, 0, 4).plane(P_CARDS)).tip(Component.translatable("options.accessibility"));
        fx += fb + 6;
        if (WardrobeTeaser.available() && teaserY < 0) {
            add(new TitleButton(fx, fy, fb, fb, Component.literal("Wardrobe"), Style.ICON, "wardrobe", this::openWardrobe)
                    .intro(intro, 300, 0, 4).plane(P_CARDS)).tip("Wardrobe: capes, wings, hats, bandanas and emotes");
            fx += fb + 6;
        }
        int cw = TitleArt.width(COPYRIGHT.getString(), Role.SMALL);
        versionX = fx + 10;

        // The required notice, clickable to the credits like vanilla's, in the menu's own type.
        add(new TitleButton(fr - cw, footerCy - 5, cw, 10, COPYRIGHT, Style.LINK, null,
                () -> minecraft.setScreen(new CreditsAndAttributionScreen(this))).intro(intro, 260, 0, 4).plane(P_CARDS))
                .tip("Credits and attribution");

        // The client's own version line is named as such ("Evade Client"), so it never reads as the launcher's.
        versionText = "Minecraft " + SharedConstants.getCurrentVersion().name() + ", " + EvadeClient.NAME + " Client " + EvadeClient.VERSION;
        showVersion = (mod == null || mod.showVersion.get())
                && versionX + TitleArt.monoWidth(versionText, Role.SMALL) + 10 < fr - cw;
    }

    /** The panorama turn chosen for this layout (NaN: spin as vanilla). */
    private float panoramaTurn = Float.NaN;
    private static int framedPacks;

    /**
     * Art-directs the panorama: the turn at which the panorama behind the logo and a 24 px margin is calm
     * (see {@link PanoramaYaw}). Re-read when the enabled resource packs change.
     */
    private void framePanorama() {
        int packs = minecraft.getResourcePackRepository().getSelectedIds().hashCode();
        if (packs != framedPacks) { framedPacks = packs; PanoramaYaw.reload(); }
        var win = minecraft.getWindow();
        float k = zoom * (float) Math.max(1, win.getGuiScale());
        float fw = win.getWidth(), fh = win.getHeight();
        if (fw <= 0 || fh <= 0) return;
        int lw = TitleArt.lockupWidth(markSize);
        float bx1 = (logoX - 64) * k, by1 = (logoY - 32) * k, bx2 = (logoX + lw + 64) * k, by2 = (logoY + markSize + 32) * k; // the logo plus room around it
        panoramaTurn = PanoramaYaw.best(2 * bx1 / fw - 1, 1 - 2 * by2 / fh, 2 * bx2 / fw - 1, 1 - 2 * by1 / fh, fw / fh, 10f,
                TitleScene.SWAY + TitleScene.YAW_RANGE);
    }

    /** "3 online" for the Multiplayer button (it fits uncut; the account card says "friends online" in full), or nothing. */
    private static String friendsNote() {
        int n = FriendsStrip.onlineCount();
        return n == 0 ? "" : net.evadeclient.util.Lang.fmt("{0} online", n);
    }

    private <T extends AbstractWidget> T add(T w) {
        return addRenderableWidget(w);
    }

    /** Control sizes for this screen height (design px). */
    private record Metrics(int primH, int rowH, int gap, int logoGap, int buttons) {}

    private Metrics metrics(boolean rejoin) {
        compact = H < 330;
        int primH, rowH, gap, logoGap;
        if (H < 236) { primH = 22; rowH = 20; gap = 3; logoGap = 8; }
        else if (compact) { primH = 26; rowH = 22; gap = 4; logoGap = 14; }
        else if (H >= 500) { primH = 32; rowH = 28; gap = 6; logoGap = 30; }
        else { primH = 26; rowH = 22; gap = 5; logoGap = 20; }
        int buttons = 2 * primH + gap + (rejoin ? gap + rowH : 0) + gap + gap + gridRows * rowH + (gridRows - 1) * gap;
        return new Metrics(primH, rowH, gap, logoGap, buttons);
    }

    /** Rows in the secondary grid (4 or 5 buttons: 2 or 3 rows). */
    private int gridRows = 2;

    /**
     * Works out where everything goes for this window size (design px): the full menu when it fits, else the column
     * alone (and, in tall narrow windows, chips under it).
     */
    private Metrics layout(TitleScreenModule mod, boolean rejoin, boolean mods) {
        gridRows = mods ? 3 : 2;
        footerCy = H - 18;
        margin = Math.round(Math.max(16, Math.min(64, W * 0.05f)));
        friendsY = newsY = teaserY = stripY = -1;
        friends = false;
        newsLines.clear();
        boolean sides = mod == null || mod.sidePanels.get();
        wide = sides && W >= 560;
        chips = false;
        if (wide) {
            Metrics k = metrics(false);
            if (placeFull(mod, k)) return k;
            wide = false;
            friendsY = newsY = teaserY = stripY = -1;
            friends = false;
        }
        chips = sides && H >= 420 && H >= W * 1.2f;
        return placeColumn(metrics(rejoin));
    }

    /** The column alone, centred, its middle a little above the screen's. */
    private Metrics placeColumn(Metrics k) {
        int bottom = H - 40;
        markSize = H < 236 ? 22 : Math.round(Math.max(26, Math.min(84, H * 0.15f)));
        colW = Math.min(260, W - 32);
        colX = (W - colW) / 2;
        while (markSize > 26 && TitleArt.lockupWidth(markSize) > colW + 24) markSize--;
        int block = markSize + k.logoGap + k.buttons + (chips ? CHIP_GAP + 2 * CHIP_H + 6 : 0);
        int top = bottom - 24 >= block ? 24 : 8;
        logoY = Math.max(top, Math.min(bottom - block, Math.round(H * 0.46f - block / 2f)));
        logoX = W / 2 - TitleArt.lockupWidth(markSize) / 2;
        return k;
    }

    /**
     * The full menu: the column in the middle, the side columns between the logo's cap line and the last button, and the
     * strip under all three. False when the window is too small for it.
     */
    private boolean placeFull(TitleScreenModule mod, Metrics k) {
        int bottom = H - 40, top = H >= 330 ? 20 : 8;
        int gapSide = Math.round(Math.max(18, Math.min(72, W * 0.06f)));
        markSize = Math.round(Math.max(26, Math.min(64, H * 0.12f)));
        colW = Math.round(Math.max(196, Math.min(248, W * 0.26f)));
        cardsW = Math.min(Math.round(Math.max(150, Math.min(232, W * 0.23f))), (W - 2 * margin - colW - 2 * gapSide) / 2);
        if (cardsW < 140) return false;
        int block = markSize + k.logoGap + k.buttons;
        int strip = STRIP_LABEL + STRIP_H, gap = Math.round(Math.max(16, Math.min(44, H * 0.075f)));
        while (gap > 14 && block + gap + strip > bottom - top) gap--;
        if (block + gap + strip > bottom - top) return false;

        colX = (W - colW) / 2;
        leftX = colX - gapSide - cardsW;
        rightX = colX + colW + gapSide;
        logoY = Math.max(top, Math.min(bottom - block - gap - strip, Math.round(H * 0.48f - (block + gap + strip) / 2f)));
        logoX = W / 2 - TitleArt.lockupWidth(markSize) / 2;
        int capY = logoY + Math.round(markSize * (80f / 512f)), baseY = logoY + block;
        stripY = baseY + gap;

        // Left: friends online at the top, what's new at the foot (you are the pill in the top right corner).
        friends = (mod == null || mod.friendsOnline.get()) && FriendsStrip.available();
        friendsY = capY;
        wrap(WhatsNew.HEADLINE, cardsW, Role.STRONG, newsLines, 4);
        newsH = 16 + newsLines.size() * 13 + 8 + 10;
        newsY = baseY - newsH;
        if (friends && newsY < friendsY + FRIENDS_H + 10) newsY = -1; // a short window: the changelog stays on the website

        // Right: you, standing on the same line as the last button, the Wardrobe button under your feet.
        if ((mod == null || mod.cosmeticsPreview.get()) && WardrobeTeaser.available()) {
            teaserY = capY;
            teaserH = baseY - capY;
            int figH = teaserH - k.rowH - 12, figW = Math.round(figH * 0.62f), cx = rightX + cardsW / 2;
            figX1 = cx - figW / 2;
            figX2 = figX1 + figW;
            figY1 = teaserY;
            figY2 = figY1 + figH;
        }
        return true;
    }

    private void addSideWidgets(RecentServers recent, Component mpDisabled) {
        double d = 120;
        if (friends) {
            add(new FriendsStrip(leftX, friendsY, cardsW, FRIENDS_H, this::openFriends, intro, d + 40)
                    .plane(P_CARDS)).tip("Open Friends in the Evade menu");
        }
        if (newsY >= 0) {
            String more = "Read the changelog";
            add(new TitleButton(leftX, newsY + newsH - 10, TitleArt.width(more, Role.SMALL) + 12, 10, Component.literal(more), Style.LINK, "external",
                    () -> ConfirmLinkScreen.confirmLinkNow(this, WhatsNew.URL)).intro(intro, d + 60, -8, 0).plane(P_CARDS))
                    .tip(net.evadeclient.util.Lang.fmt("Everything new in {0}, on evadeclient.com", WhatsNew.VERSION));
        }
        if (teaserY >= 0) {
            int bh = Math.min(28, teaserY + teaserH - figY2 - 12), bw = Math.min(cardsW, 128);
            add(new TitleButton(rightX + (cardsW - bw) / 2, teaserY + teaserH - bh, bw, bh, Component.literal("Wardrobe"), Style.SECONDARY, "wardrobe",
                    this::openWardrobe).centered(true).intro(intro, d + 60, 8, 0).plane(P_CARDS))
                    .tip("Capes, wings, hats, bandanas and emotes");
        }

        // The quick-join strip.
        int x1 = leftX, x2 = rightX + cardsW, py = stripY + STRIP_LABEL;
        String all = "All servers";
        int lw = TitleArt.width(all, Role.SMALL) + 10;
        TitleButton allLink = add(new TitleButton(x2 - lw, stripY, lw, 10, Component.literal(all), Style.LINK, "chevron_r",
                this::openMultiplayer).intro(intro, d + 90, 0, 8).plane(P_CARDS));
        allLink.tip(mpDisabled != null ? mpDisabled : Component.literal("Your full server list"));
        if (mpDisabled != null) allLink.active = false;
        List<RecentServers.Entry> entries = recent.entries();
        if (entries.isEmpty()) {
            int bw = TitleArt.width("Add a server", Role.STRONG) + 46;
            TitleButton a = add(new TitleButton(x2 - 8 - bw, py + 8, bw, STRIP_H - 16, Component.literal("Add a server"),
                    Style.SECONDARY, "plus", this::openMultiplayer).centered(true).intro(intro, d + 120, 0, 8).plane(P_CARDS));
            a.tip("Open your server list to add one");
            if (mpDisabled != null) a.active = false;
            return;
        }
        int n = entries.size(), w = (x2 - x1 - 2 * STRIP_GAP) / 3; // always a third: one server doesn't stretch across the screen
        for (int i = 0; i < n; i++) {
            RecentServers.Entry e = entries.get(i);
            int x = i == 2 ? x2 - w : x1 + i * (w + STRIP_GAP);
            ServerRow row = add(new ServerRow(x, py, w, STRIP_H, e, this::join, intro, d + 100 + i * 25).plane(P_CARDS));
            if (mpDisabled != null) {
                row.active = false;
                row.tip(mpDisabled.getString());
            } else {
                row.tip(net.evadeclient.util.Lang.fmt("Join {0}", net.evadeclient.module.misc.StreamerMode.hidesServerAddress() ? e.name() : e.info.ip));
            }
        }
    }

    /**
     * Tall narrow windows (a phone-shaped window): the side cards collapse into chips under the stack, in two
     * centred rows: your profile (opens Friends), what's new (the changelog), the Wardrobe and your last server.
     */
    private void addChips(RecentServers recent, Component mpDisabled, int y, double d) {
        List<TitleButton> row = new ArrayList<>(4);
        String name = TitleArt.ellipsize(minecraft.getUser().getName(), 90, Role.LABEL);
        row.add(new TitleButton(0, 0, 0, CHIP_H, Component.literal(name), Style.CHIP, "profiles", this::openFriends)
                .tip("Friends and your profile"));
        row.add(new TitleButton(0, 0, 0, CHIP_H, Component.literal("What’s new " + WhatsNew.VERSION), Style.CHIP, "star",
                () -> ConfirmLinkScreen.confirmLinkNow(this, WhatsNew.URL)).tip(WhatsNew.HEADLINE));
        if (WardrobeTeaser.available()) row.add(new TitleButton(0, 0, 0, CHIP_H, Component.literal("Wardrobe"), Style.CHIP, "wardrobe",
                this::openWardrobe).tip("Capes, wings, hats, bandanas and emotes"));
        List<RecentServers.Entry> entries = recent.entries();
        if (!entries.isEmpty()) {
            RecentServers.Entry e = entries.get(0);
            TitleButton s = new TitleButton(0, 0, 0, CHIP_H, Component.literal(TitleArt.ellipsize(e.name(), 90, Role.LABEL)), Style.CHIP, "server",
                    () -> join(e)).tip(net.evadeclient.util.Lang.fmt("Join {0}", net.evadeclient.module.misc.StreamerMode.hidesServerAddress() ? e.name() : e.info.ip));
            if (mpDisabled != null) s.active = false;
            row.add(s);
        }
        // Measure, then lay out in up to two centred rows.
        int[] widths = new int[row.size()];
        for (int i = 0; i < row.size(); i++) widths[i] = TitleArt.width(row.get(i).getMessage().getString(), Role.LABEL) + 10 + 7 + 2 * CHIP_H / 2 + 4;
        int gap = 6, i = 0;
        for (int r = 0; r < 2 && i < row.size(); r++) {
            int start = i, used = 0;
            while (i < row.size() && used + widths[i] + (i > start ? gap : 0) <= W - 24) used += widths[i++] + (i - 1 > start ? gap : 0);
            if (i == start) i++; // a chip wider than the screen: alone on its row
            int cx = (W - used) / 2;
            for (int j = start; j < i; j++) {
                TitleButton c = row.get(j);
                c.setX(cx);
                c.setY(y + r * (CHIP_H + 6));
                c.setWidth(Math.min(widths[j], W - 24));
                add(c.intro(intro, d + j * 30, 0, 6).plane(P_STACK));
                cx += widths[j] + gap;
            }
        }
    }

    /** Greedy word wrap of {@code s} into at most {@code max} lines of {@code w} px (the last one ellipsized). */
    private static void wrap(String s, int w, Role r, List<String> out, int max) {
        String[] words = s.split(" ");
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            String tryLine = line.isEmpty() ? words[i] : line + " " + words[i];
            if (TitleArt.width(tryLine, r) <= w || line.isEmpty()) {
                line.setLength(0);
                line.append(tryLine);
            } else {
                if (out.size() == max - 1) {
                    StringBuilder rest = new StringBuilder(line);
                    for (int j = i; j < words.length; j++) rest.append(' ').append(words[j]);
                    out.add(TitleArt.ellipsize(rest.toString(), w, r));
                    return;
                }
                out.add(line.toString());
                line.setLength(0);
                line.append(words[i]);
            }
        }
        if (!line.isEmpty()) out.add(TitleArt.ellipsize(line.toString(), w, r));
    }

    // ------------------------------------------------------------------ input (mapped to design px)

    /** A click while the entrance plays finishes it (and does nothing else); otherwise as usual. */
    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (intro.full() && intro.skip()) return true;
        MouseButtonEvent c = scaled(click);
        if (teaserY >= 0 && c.button() == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && c.x() >= figX1 && c.x() < figX2 && c.y() >= figY1 && c.y() < figY2) {
            openWardrobe();
            return true;
        }
        return super.mouseClicked(c, doubled);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        return super.mouseReleased(scaled(click));
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double offsetX, double offsetY) {
        return super.mouseDragged(scaled(click), offsetX / zoom, offsetY / zoom);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        return super.mouseScrolled(mouseX / zoom, mouseY / zoom, horizontal, vertical);
    }

    @Override
    public void mouseMoved(double mouseX, double mouseY) {
        super.mouseMoved(mouseX / zoom, mouseY / zoom);
    }

    /** Escape, Space or Enter while the entrance plays finish it; any other key also does, and still works. */
    @Override
    public boolean keyPressed(KeyEvent input) {
        keyboardUsed = true;
        if (intro.full() && intro.skip() && (input.isEscape() || input.isSelection())) return true;
        return super.keyPressed(input);
    }

    // ------------------------------------------------------------------ actions

    private Component multiplayerDisabledText() {
        if (minecraft.allowsMultiplayer()) return null;
        if (minecraft.isNameBanned()) return Component.translatable("title.multiplayer.disabled.banned.name");
        var ban = minecraft.multiplayerBan();
        if (ban != null) {
            return ban.expires() != null ? Component.translatable("title.multiplayer.disabled.banned.temporary")
                    : Component.translatable("title.multiplayer.disabled.banned.permanent");
        }
        return Component.translatable("title.multiplayer.disabled");
    }

    private void openMultiplayer() {
        if (!minecraft.options.skipMultiplayerWarning) { minecraft.setScreen(new SafetyScreen(this)); return; }
        TitleScreenModule tsm = EvadeClient.modules == null ? null : EvadeClient.modules.get(TitleScreenModule.class);
        minecraft.setScreen(tsm == null || tsm.serverList.get() ? new ServerBrowserScreen(this) : new JoinMultiplayerScreen(this));
    }

    private void openWardrobe() {
        minecraft.setScreen(new net.evadeclient.cosmetics.WardrobeScreen(this));
    }

    /** The Evade menu on its Friends page; closing it comes back here. */
    private void openFriends() {
        EvadeMenu.openFriendsForTest(0); // jumps the menu's page (the hook is public; it isn't test-only in effect)
        minecraft.setScreen(EvadeMenu.open(null, this));
    }

    private void openClips() {
        Clips clips = EvadeClient.modules == null ? null : EvadeClient.modules.get(Clips.class);
        if (clips == null) return;
        clips.command(new String[]{"clips"});
    }

    /** Mod Menu's mod list, through its public API ({@code ModMenuApi.createModsScreen}). */
    private void openModMenu() {
        try {
            Class<?> api = Class.forName("com.terraformersmc.modmenu.api.ModMenuApi");
            Object screen = api.getMethod("createModsScreen", Screen.class).invoke(null, this);
            if (screen instanceof Screen s) {
                minecraft.setScreen(s);
                return;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            EvadeClient.LOG.warn("Couldn’t open Mod Menu’s mod list", e);
        }
        Notifications.push("Title Screen", "Couldn’t open the mod list", false);
    }

    private void join(RecentServers.Entry e) {
        join(e.info.name == null || e.info.name.isBlank() ? e.info.ip : e.info.name, e.info.ip); // the real name, not Streamer Mode's stand-in
    }

    /**
     * Connects to a server, with its server list entry (and resource pack choice) when it has one. Until the
     * multiplayer warning has been accepted it shows that first, as the Multiplayer button does.
     */
    private void join(String name, String address) {
        if (!minecraft.allowsMultiplayer()) return;
        if (!minecraft.options.skipMultiplayerWarning) {
            minecraft.setScreen(new SafetyScreen(this));
            return;
        }
        ServerData info = null;
        try {
            ServerList list = new ServerList(minecraft);
            list.load();
            info = list.get(address);
        } catch (RuntimeException e) {
            EvadeClient.LOG.warn("Title Screen couldn’t read the server list", e);
        }
        if (info == null) info = new ServerData(name, address, ServerData.Type.OTHER);
        ConnectScreen.startConnecting(new JoinMultiplayerScreen(this), minecraft, ServerAddress.parseString(address), info, false, null);
    }

    // ------------------------------------------------------------------ the loading screen's hand-over

    /** Whether Evade's loading screen is over this menu now (it may be flying its logo into ours). */
    private boolean underSplash() {
        return minecraft != null && minecraft.getOverlay() instanceof LoadingOverlay;
    }

    /**
     * Where this menu's logo mark sits, in device pixels: {x, y, mark size, design px per unit (device)} and its
     * design mark size in [4]. False before the first layout. The loading screen flies its logo here.
     */
    public boolean logoSlot(float[] out) {
        if (minecraft == null || markSize <= 0 || W <= 0) return false;
        float k = zoom * (float) Math.max(1, minecraft.getWindow().getGuiScale());
        out[0] = logoX * k;
        out[1] = logoY * k;
        out[2] = markSize * k;
        out[3] = k;
        out[4] = markSize;
        return true;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        long t0 = System.nanoTime();
        TitleScreenModule mod = TitleScreenModule.active();
        var cs = net.evadeclient.module.client.ClientSettings.class;
        if (EvadeClient.modules != null && EvadeClient.modules.get(cs) != null) EvadeClient.modules.get(cs).applyTheme();
        Tokens.refresh();
        TitleArt.zoom(zoom);
        int GW = width, GH = height;
        boolean motion = TitleArt.anims();
        boolean light = TitleScreenModule.lightEffects();
        // Under the loading screen the mouse reads (0, 0): hold the parallax centred so the hand-over lands true.
        boolean parallax = (mod == null || mod.parallax.get()) && !light && !underSplash();
        SCENE.update(mouseX, mouseY, GW, GH, parallax, motion);
        String bg = mod == null ? "Panorama" : mod.backgroundMode();
        net.evadeclient.gui.title.OwnPanorama.sync();
        boolean own = bg.equals("My Panorama") && net.evadeclient.gui.title.OwnPanorama.takenAt() > 0;
        boolean panorama = own || bg.equals("Panorama") || bg.equals("My Panorama");
        if (panorama) {
            // The game's is held at its best side; yours turns all the way round.
            if (layer(L_PANORAMA)) SCENE.panorama(ctx, GW, GH, motion, false, own ? Float.NaN : panoramaTurn);
        } else {
            switch (bg) {
                case "Evade Animated" -> TitleBackground.animated(ctx, GW, GH);
                case "Solid Color" -> ctx.fill(0, 0, GW, GH, 0xFF000000 | mod.backgroundColor.get());
                case "Custom Image" -> {
                    // A picture gets the same treatment as the panorama (blur, the darker veil); none falls back to the grid.
                    panorama = TitleBackground.image(ctx, GW, GH, mod.imageFile.get());
                    if (!panorama) TitleBackground.grid(ctx, GW, GH, 0);
                }
                default -> TitleBackground.grid(ctx, GW, GH, 0);
            }
        }
        if (panorama && mod != null && mod.blur.get() && !light) {
            try {
                ctx.blurBeforeThisStratum();
            } catch (IllegalStateException ignored) {
                // Something already blurred this frame.
            }
        }
        float base = Theme.fade;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            Theme.fade = 1f;
            m.scale(zoom, zoom);
            boolean shader = TitleArt.gpu() && !light;
            if (layer(L_VEILS)) veils(ctx, panorama, light, shader);
            // Embers between the veil and the vignette: they read as depth, and the edges swallow them. Light: none.
            if (layer(L_EMBERS) && !light && (mod == null || mod.embers.get())) SCENE.embers(ctx, W, H, intro.p(200, 1400), motion, false);
            if (layer(L_VIGNETTE)) vignette(ctx, light, shader);
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
        cost(t0);
    }

    /** Centre of the stage: the middle of the CTA block. */
    private float stageY() {
        return (logoY + colBottom) / 2f;
    }

    /**
     * The veil. Full (shader): one dithered radial falloff over the whole screen at the spec's 0.30 in the middle,
     * deeper toward the edges (the side columns sit in its shade). Light, Classic or without the shader: one flat
     * {@code n0 @ 0.55} veil, the cheapest possible pass (every pixel blended once, no gradient).
     */
    private void veils(GuiGraphics ctx, boolean panorama, boolean light, boolean shader) {
        if (shader) {
            float c = panorama ? 0.30f : 0.10f, e = panorama ? 0.78f : 0.60f;
            TitleArt.stage(ctx, W, H, W / 2f, stageY(), Theme.alpha(Tokens.N0, c), Theme.alpha(Tokens.N0, e));
            return;
        }
        ctx.fill(0, 0, W, H, Theme.alpha(0xFF000000 | (Tokens.N0 & 0xFFFFFF), panorama ? 0.55f : 0.30f));
    }

    /**
     * Full only: the logo stage (a dithered dark pool right behind the logotype, so no block of the panorama ever
     * competes with the letters), a cool dark sky at the top and a deep floor under the footer.
     */
    private void vignette(GuiGraphics ctx, boolean light, boolean shader) {
        // The logo stage (every mode): a dithered dark plate right behind the logotype, 0.75 x the logo's
        // width across and 1.8 x its letter height tall, so no block of the panorama competes with the letters.
        float lw = TitleArt.lockupWidth(markSize);
        float cx = logoX + lw / 2f + TitleScene.planeX(P_LOGO), cy = logoY + markSize * 0.5f + TitleScene.planeY(P_LOGO);
        float letters = markSize * 0.69f;
        if (shader || TitleArt.gpu() && light) {
            TitleArt.pool(ctx, cx, cy, lw * 0.75f, letters * 1.8f, Theme.alpha(Tokens.N0, 0.55f));
        } else {
            TitleArt.glow(ctx, Math.round(cx), Math.round(cy), Math.round(lw * 1.6f), Math.round(letters * 3.8f), 0x8C000000);
        }
        if (light) return;
        if (shader) {
            int floorTop = Math.round(H * 0.66f);
            UiShape.shape(0, floorTop, W, H).vertical(0x00000000, Theme.alpha(Tokens.N0, 0.50f)).draw(ctx);
            UiShape.shape(0, 0, W, Math.round(H * 0.24f)).vertical(Theme.alpha(0xFF04070E, 0.50f), 0x0004070E).draw(ctx);
            return;
        }
        // Classic / no shader: the texture vignette.
        TitleArt.vignette(ctx, W, H, 0x90000000);
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        long t0 = System.nanoTime();
        TitleArt.zoom(zoom);
        boolean splash = underSplash();
        boolean flying = splash && EvadeSplash.flying();
        if (!begun && (minecraft.getOverlay() == null || EvadeSplash.handingOver())) {
            intro.begin(Motion.level() != Motion.Level.OFF);
            begun = true;
            handed = flying || EvadeSplash.handingOver() && EvadeSplash.flies();
        }
        int mx = Math.floorDiv(mouseX, zoom), my = Math.floorDiv(mouseY, zoom);
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.scale(zoom, zoom);
            if (!layer(L_UI)) return;
            if (!flying) drawLogo(ctx);
            if (wide && layer(L_CARDS)) drawSides(ctx);
            cost(t0);
            super.render(ctx, mx, my, delta);
            t0 = System.nanoTime();
            float c = intro.p(260, 320);
            if (showVersion && c > 0.01f) {
                float base = Theme.fade;
                Theme.fade = c;
                m.pushMatrix();
                plane(ctx); // the footer lines up with the card columns, so it moves with them
                TitleArt.monoMid(ctx, versionText, versionX, footerCy, TitleArt.onDark(Tokens.N700), Role.SMALL);
                m.popMatrix();
                Theme.fade = base;
            }
            drawTooltip(ctx, splash);
        } finally {
            m.popMatrix();
        }
        cost(t0);
    }

    /**
     * The floating tooltip: the hovered control's (after 450 ms) or, once a key has been pressed on this screen, the
     * keyboard-focused one's. The tall centre buttons show theirs inline instead (see {@link TitleButton#inlineTip}).
     * It is placed clear of the target, the cards and the other controls, fades out in 90 ms when it goes, and is
     * dropped at once under the loading screen and when the screen is shown again.
     */
    private void drawTooltip(GuiGraphics ctx, boolean splash) {
        double now = Intro.now();
        if (splash || !intro.done()) { tipFor = null; tipShown = null; return; }
        AbstractWidget target = null;
        boolean keyboard = keyboardUsed && minecraft.getLastInputType().isKeyboard();
        for (var child : children()) {
            if (!(child instanceof AbstractWidget w) || !(child instanceof TitleTip t) || t.tip() == null || !w.visible) continue;
            if (child instanceof TitleButton b && b.inlineTip()) continue;
            if (w.isHovered() || keyboard && w.isFocused()) { target = w; break; }
        }
        if (target != tipFor) {
            // The old one fades out (if it was showing); the new one waits its delay.
            if (tipFor != null && tipAlpha > 0.01f) { tipShown = tipFor; tipGone = now; }
            tipFor = target;
            tipSince = now;
            tipAlpha = 0f;
        }
        if (target != null) {
            double delay = keyboard && target.isFocused() ? 0 : 450;
            tipAlpha = Motion.standard((float) ((now - tipSince - delay) / Math.max(1, Motion.duration(Motion.DUR_QUICK))));
            if (Motion.level() == Motion.Level.OFF && now - tipSince >= delay) tipAlpha = 1f;
            if (tipAlpha > 0.01f) tooltipFor(ctx, target, tipAlpha);
        }
        if (tipShown != null && tipShown != target) {
            float a = 1f - Motion.standard((float) ((now - tipGone) / Math.max(1, Motion.duration(Motion.DUR_FAST))));
            if (a > 0.01f) tooltipFor(ctx, tipShown, a);
            else tipShown = null;
        }
    }

    private void tooltipFor(GuiGraphics ctx, AbstractWidget w, float a) {
        List<int[]> avoid = new ArrayList<>(16);
        int heavy = 6;
        if (newsY >= 0) avoid.add(new int[]{leftX, newsY, leftX + cardsW, newsY + newsH, heavy});
        if (teaserY >= 0) avoid.add(new int[]{rightX, teaserY, rightX + cardsW, teaserY + teaserH, heavy});
        int lw = TitleArt.lockupWidth(markSize);
        avoid.add(new int[]{logoX, logoY, logoX + lw, logoY + markSize, heavy});
        for (var child : children()) {
            if (child == w || !(child instanceof AbstractWidget o) || !o.visible) continue;
            avoid.add(new int[]{o.getX(), o.getY(), o.getX() + o.getWidth(), o.getY() + o.getHeight(), 2});
        }
        TitleArt.tooltip(ctx, ((TitleTip) w).tip(), w.getX(), w.getY(), w.getX() + w.getWidth(), w.getY() + w.getHeight(), W, H, a, avoid);
    }

    /** Adds this frame's time since {@code t0} to the running frame cost (an average over about a second). */
    private static void cost(long t0) {
        double us = (System.nanoTime() - t0) / 1000.0;
        costEmaMicros += (us - costEmaMicros) * 0.02;
    }

    /**
     * The logo's entrance: the mark slides in and settles, and the wordmark is revealed left to right
     * behind it. A replay (coming back) is a quick fade. Handed over by the
     * loading screen, it is simply there.
     */
    private void drawLogo(GuiGraphics ctx) {
        float in = handed ? 1f : intro.p(0, 520);
        if (in <= 0.001f) return;
        boolean moves = intro.moves() && !handed;
        float base = Theme.fade;
        var m = ctx.pose();
        int lw = TitleArt.lockupWidth(markSize);
        int letter = TitleArt.wordLetter(markSize);
        int wx = TitleArt.wordX(logoX, markSize);
        m.pushMatrix();
        try {
            // The logo floats against the cards (its own parallax plane).
            m.translate(Theme.snap(ctx, TitleScene.planeX(P_LOGO)), Theme.snap(ctx, (moves ? (1f - in) * 10f : 0f) + TitleScene.planeY(P_LOGO)));
            Theme.fade = in;
            m.pushMatrix();
            if (moves) m.translate(Theme.snap(ctx, (1f - in) * -14f), 0);
            TitleArt.mark(ctx, logoX, logoY, markSize, Theme.fa(net.evadeclient.util.Logo.markTint()));
            m.popMatrix();
            float wordIn = handed ? 1f : intro.full() ? intro.p(120, 640) : in;
            if (wordIn > 0.001f) {
                Theme.fade = Math.min(1f, wordIn * 1.4f);
                int ww = lw - (wx - logoX);
                int reveal = Math.round((ww + 8) * wordIn);
                boolean clip = wordIn < 0.999f && moves;
                if (clip) ctx.enableScissor(wx - 2, logoY - markSize, wx + reveal, logoY + markSize * 2);
                TitleArt.word(ctx, wx, logoY + (markSize - letter) / 2, letter, Theme.fa(0xFFF2F2F5));
                if (clip) ctx.disableScissor();
            }
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
    }

    // ------------------------------------------------------------------ the side columns and the strip

    private void drawSides(GuiGraphics ctx) {
        float in = intro.p(120, 360);
        if (in <= 0.001f) return;
        float base = begin(ctx, in, -8, 0);
        try {
            if (newsY >= 0) drawNews(ctx);
        } finally {
            end(ctx, base);
        }
        if (teaserY >= 0) drawFigure(ctx, intro.p(150, 360));
        in = intro.p(210, 360);
        if (stripY < 0 || in <= 0.001f) return;
        base = begin(ctx, in, 0, 8);
        try {
            TitleArt.textMid(ctx, "Jump back in", leftX, stripY + 5, TitleArt.onDark(Tokens.N800), Role.LABEL);
            if (RecentServers.get().entries().isEmpty()) {
                int x2 = rightX + cardsW, y = stripY + STRIP_LABEL;
                if (TitleArt.gpu()) UiShape.shape(leftX, y, x2, y + STRIP_H).radius(Tokens.R_MD).fill(Theme.alpha(Tokens.N150, 0.70f))
                        .border(Theme.alpha(0xFFFFFFFF, 0.07f), 1).draw(ctx);
                else Theme.round(ctx, leftX, y, x2, y + STRIP_H, Theme.alpha(Tokens.N150, 0.70f), 6);
                TitleArt.textMid(ctx, "Servers you join show up here, one click away.", leftX + 14, y + STRIP_H / 2f, TitleArt.onDark(Tokens.N700), Role.BODY);
            }
        } finally {
            end(ctx, base);
        }
    }

    /** Starts drawing at intro progress {@code in}, sliding in from (dx, dy); returns the fade to restore. */
    private float begin(GuiGraphics ctx, float in, float dx, float dy) {
        float base = Theme.fade;
        ctx.pose().pushMatrix();
        Theme.fade = base * in;
        plane(ctx);
        if (intro.moves()) ctx.pose().translate(Theme.snap(ctx, dx * (1f - in)), Theme.snap(ctx, dy * (1f - in)));
        return base;
    }

    private void end(GuiGraphics ctx, float base) {
        Theme.fade = base;
        ctx.pose().popMatrix();
    }

    /** The side columns' parallax plane. */
    private static void plane(GuiGraphics ctx) {
        ctx.pose().translate(Theme.snap(ctx, TitleScene.planeX(P_CARDS)), Theme.snap(ctx, TitleScene.planeY(P_CARDS)));
    }

    private static final int PILL_H = 28;

    /**
     * Who you are, in the top right corner: your face, your name and whether it's a Microsoft account. A click opens the
     * account window. Left out where it would touch the logo, and where the chips under the column already show it.
     */
    private void addAccountPill() {
        pill = null;
        if (chips) return;
        microsoft = minecraft.getUser().getXuid().isPresent();
        accountNote = microsoft ? "Microsoft" : "Offline";
        playerName = TitleArt.ellipsize(minecraft.getUser().getName(), 110, Role.STRONG);
        int noteW = TitleArt.width(accountNote, Role.SMALL), nameW = TitleArt.width(playerName, Role.STRONG);
        int w = 5 + 18 + 8 + nameW + 12 + 5 + 5 + noteW + 12;
        int right = wide ? rightX + cardsW : W - 8, y = wide ? Math.max(8, Math.min(20, logoY - PILL_H - 8)) : 8;
        if (logoX + TitleArt.lockupWidth(markSize) + 8 > right - w && logoY < y + PILL_H + 6) return;
        if (wide && teaserY >= 0 && teaserY < y + PILL_H + 6 && figX2 > right - w) return;
        pill = new TitleButton(right - w, y, w, PILL_H, Component.literal(minecraft.getUser().getName() + ", " + accountNote), Style.CHIP, null,
                () -> minecraft.setScreen(new AccountScreen(this, skin))).content(this::drawAccount).intro(intro, 120, 0, -6).plane(P_CARDS);
        add(pill).tip("Your account");
    }

    private void drawAccount(GuiGraphics ctx, int x1, int y1, int x2, int y2, float h) {
        int fs = 18, x = x1 + 5, cy = (y1 + y2) / 2;
        if (skin != null) PlayerFaceRenderer.draw(ctx, skin.get(), x, cy - fs / 2, fs, Theme.fa(0xFFFFFFFF));
        x += fs + 8;
        TitleArt.textMid(ctx, playerName, x, cy, TitleArt.onDark(Tokens.N950), Role.STRONG);
        x += TitleArt.width(playerName, Role.STRONG) + 12;
        Theme.disc(ctx, x, cy - 2, 5, microsoft ? Tokens.OK : Tokens.N600);
        TitleArt.textMid(ctx, accountNote, x + 10, cy, TitleArt.onDark(Theme.lerpColor(Tokens.N700, Tokens.N900, h)), Role.SMALL);
    }

    /** What's new: the version, and the newest release in one sentence. */
    private void drawNews(GuiGraphics ctx) {
        String label = "What’s new";
        TitleArt.textMid(ctx, label, leftX, newsY + 5, TitleArt.onDark(Tokens.N700), Role.SMALL);
        TitleArt.monoMid(ctx, WhatsNew.VERSION, leftX + TitleArt.width(label, Role.SMALL) + 6, newsY + 5, TitleArt.onDark(Tokens.N700), Role.SMALL);
        int y = newsY + 16;
        for (String l : newsLines) {
            TitleArt.text(ctx, l, leftX, y, TitleArt.onDark(Tokens.N900), Role.STRONG);
            y += 13;
        }
    }

    /** You, in your own skin and what you wear, on a lit floor. Clicking it opens the Wardrobe. */
    private void drawFigure(GuiGraphics ctx, float in) {
        if (in <= 0.001f) return;
        float base = begin(ctx, in, 0, 0);
        try {
            if (!TitleArt.classic()) WardrobeTeaser.floor(ctx, figX1 - 4, figY1, figX2 + 4, figY2, in);
        } finally {
            end(ctx, base);
        }
        if (!layer(L_PREVIEW) || skin == null) return;
        // The 3D figure is placed in screen space, not by the matrix, and appears once the column has arrived.
        Theme.fade = base * in;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            int k = zoom, ox = Math.round(TitleScene.planeX(P_CARDS) * k), oy = Math.round(TitleScene.planeY(P_CARDS) * k);
            m.scale(1f / k, 1f / k);
            WardrobeTeaser.figure(ctx, skin.get(), figX1 * k + ox, figY1 * k + oy, figX2 * k + ox, figY2 * k + oy,
                    TitleArt.anims() && !TitleScreenModule.lightEffects(), in);
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
    }

    // ------------------------------------------------------------------ for the gametest

    /** CPU time this screen spends drawing a frame, in microseconds (a running average). */
    public static double frameCostMicros() { return costEmaMicros; }

    /** The logo stage's box (logo and a 24 px margin) in GUI px: {x1, y1, x2, y2} (gametest). */
    public int[] logoStageBox() {
        int z = zoom, lw = TitleArt.lockupWidth(markSize);
        return new int[]{(logoX - 24) * z, (logoY - 24) * z, (logoX + lw + 24) * z, (logoY + markSize + 24) * z};
    }

    /** The panorama turn this layout is framed at (NaN: spinning), for the gametest. */
    public float panoramaTurn() { return panoramaTurn; }

    /** Design px to GUI px (gametest). */
    public int zoom() { return zoom; }

    /** Whether the side rails are showing (and which cards): "wide", "teaser", "friends", "news". */
    public List<String> shownParts() {
        List<String> out = new ArrayList<>();
        if (wide) out.add("wide");
        if (teaserY >= 0) out.add("teaser");
        if (friends) out.add("friends");
        if (newsY >= 0) out.add("news");
        if (stripY >= 0) out.add("servers");
        if (chips) out.add("chips");
        return out;
    }

    /**
     * Every box on the screen by name ({x1, y1, x2, y2} in GUI px): the logo, the cards and each widget. Used to
     * check nothing overlaps and everything stays on screen at every size.
     */
    public Map<String, int[]> boxes() {
        Map<String, int[]> out = new LinkedHashMap<>();
        int z = zoom;
        out.put("logo", new int[]{logoX * z, logoY * z, (logoX + TitleArt.lockupWidth(markSize)) * z, (logoY + markSize) * z});
        if (newsY >= 0) out.put("card:news", new int[]{leftX * z, newsY * z, (leftX + cardsW) * z, (newsY + newsH) * z});
        if (teaserY >= 0) out.put("card:teaser", new int[]{rightX * z, teaserY * z, (rightX + cardsW) * z, (teaserY + teaserH) * z});
        if (stripY >= 0) out.put("card:servers", new int[]{leftX * z, stripY * z, (rightX + cardsW) * z, (stripY + STRIP_LABEL + STRIP_H) * z});
        int i = 0;
        for (var child : children()) {
            if (child instanceof AbstractWidget w) {
                out.put("w" + (i++) + ":" + w.getMessage().getString(), new int[]{w.getX() * z, w.getY() * z,
                        (w.getX() + w.getWidth()) * z, (w.getY() + w.getHeight()) * z});
            }
        }
        return out;
    }
}

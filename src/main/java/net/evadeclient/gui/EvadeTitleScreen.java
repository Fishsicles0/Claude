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
import net.evadeclient.gui.kit.Paint;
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
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Evade's main menu (the Title Screen module), opened in place of the vanilla title screen.
 *
 * <p><b>Layout in design units.</b> The menu is laid out in "design px" (the GUI size divided by a whole number
 * {@link #zoom}) and drawn under that matrix scale, so at 1080p with GUI scale 1, or at 4K, it fills the screen
 * instead of sitting in the middle as a postage stamp. Text is rasterised for the real device pixels (see
 * {@link TitleArt#zoom}), shapes are SDFs, so everything stays crisp. Mouse input is mapped the same way.
 *
 * <p><b>Depth.</b> Four planes with parallax: the panorama (it turns with the cursor), the embers, the side cards and
 * the centre stack, with the logo floating against them. Light comes from one place: the centre stage is the only
 * zone with glow (an additive, dithered red under-light and the logo's breathing halo); the world around it sinks into
 * one dithered radial falloff. The single red call to action is Singleplayer; everything else is dark glass.
 *
 * <p>The centre column: the logo, Singleplayer (primary), Multiplayer (with friends online), an optional Rejoin, a
 * row of utility tiles (Evade Menu, Clips, Mods with Mod Menu, Options) and Quit as a ghost. On wide screens glass
 * cards fill the rails: the account (with the friends strip) and "What's new" on the left; the Wardrobe (you, turning
 * on a lit floor disc) and "Continue playing" on the right. Narrower screens drop the cards and keep a Wardrobe icon
 * in the footer.
 *
 * <p><b>Motion.</b> The first showing plays a staggered entrance (a click or key skips it); after that everything
 * fades in quickly. When the loading screen hands over, its logo flies into this screen's logo slot (shared element,
 * see {@link EvadeSplash}) while the menu fades in behind it. Animations Reduced: no parallax, no slides or
 * breathing, a 120 ms fade; Off: still.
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
    private static final int FRIENDS_H = 24, CARD_GAP = 10, CHIP_H = 22, CHIP_GAP = 18;
    /**
     * Parallax depths (design px at the screen's edge): side cards, centre stack, logo. Close together, so the
     * centred group stays visibly centred wherever the mouse is (CRITIQUE7: with the mouse in a corner the cards and
     * the logo slid 7-9 px off the column's centre line).
     */
    private static final float P_CARDS = 2.5f, P_STACK = 1.5f, P_LOGO = 0.5f;

    // ---- frame cost (CPU time of this screen's own drawing, for the gametest's report)
    private static double costEmaMicros;
    /** Layers, for the gametest's per-layer cost profile: a set bit leaves that layer out. Always 0 in play. */
    public static final int L_PANORAMA = 1, L_VEILS = 2, L_EMBERS = 4, L_VIGNETTE = 8, L_GLOWS = 16, L_CARDS = 32, L_PREVIEW = 64,
            /** Everything drawn in front of the backdrop (the gametest's check of the logo stage). */ L_UI = 128;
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
    /** The side rails: left (account, what's new) and right (wardrobe, continue playing), both cardsW wide. */
    private int leftX, rightX, cardsW;
    private int accountY = -1, accountH = 80, serversY = -1, serversH, newsY = -1, newsH, teaserY = -1, teaserH;
    /** A tall narrow window: the side cards become chips under the column. */
    private boolean chips;
    private boolean friends;
    private int figX1, figY1, figX2, figY2;
    private int footerCy;
    private int versionX;
    private boolean showVersion;
    private String versionText = "";
    /** What's new, laid out: {kind ("v" version line, "h" headline, "p" highlight, "q" its 2nd line), text, y}. */
    private final List<Object[]> newsItems = new ArrayList<>(16);
    /** The responsive tier in use (see {@link #layout}). */
    private enum Tier { THREE, SIDE, NARROW }
    private Tier tier = Tier.THREE;
    /** Your Look as a compact row (the one-column tier). */
    private boolean compactTeaser;
    private final List<String> teaserLines = new ArrayList<>(3);
    private String greeting = "", playerName = "", accountNote = "";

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
        // The Your Look card's line is laid out once: when your cosmetics finish loading after the menu opened (it
        // said "Nothing equipped yet", then the count only after a resize), lay the menu out again.
        if (teaserY >= 0 && ++summaryTicks % 10 == 0 && !WardrobeTeaser.summary().equals(summaryShown)) rebuildWidgets();
    }

    /** The Your Look line the current layout was made for, and a tick counter for checking it. */
    private String summaryShown;
    private int summaryTicks;

    @Override
    public void removed() {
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

        summaryShown = WardrobeTeaser.summary();
        Metrics k = layout(mod, last != null, mods);
        framePanorama();

        // ---- the action column: one primary, then glass
        int y = logoY + markSize + tagH + k.logoGap;
        double d = 60;
        int x = colX;
        float sy = 8f;

        add(new TitleButton(x, y, colW, k.primH, Component.translatable("menu.singleplayer"), Style.PRIMARY, "profiles",
                () -> minecraft.setScreen(new SelectWorldScreen(this))).intro(intro, d, 0, sy).plane(P_STACK))
                .tip("Play your worlds, or create a new one");
        y += k.primH + k.gap; d += 30;

        // Multiplayer is a primary too, as in the 2.9 menu the owner asked to keep (two red actions, then the grid).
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
            add(t.centered(true).glass().role(gridRole).intro(intro, d + i * 24, 0, sy).plane(P_STACK));
        }
        int rows = (tiles.size() + 1) / 2;
        y += rows * k.rowH + (rows - 1) * k.gap;
        colBottom = y;

        // ---- side cards, or (tall narrow windows) the same things as chips under the column
        if (wide) addCardWidgets(recent, mpDisabled);
        else if (chips) addChips(recent, mpDisabled, colBottom + CHIP_GAP, d + 90);

        // ---- footer, on the card columns' edges: language, accessibility, wardrobe (28 px plates), What's new as a
        // chip when it has no card, the version, and the copyright notice
        int fb = 28, fy = footerCy - fb / 2;
        int fl = tier == Tier.THREE ? leftX : wide ? margin : 8;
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
                    .intro(intro, 300, 0, 4).plane(P_CARDS)).tip("Wardrobe: capes, wings, hats, pets and emotes");
            fx += fb + 6;
        }
        int cw = TitleArt.width(COPYRIGHT.getString(), Role.SMALL);
        if (tier == Tier.SIDE) {
            String label = "What’s new " + WhatsNew.VERSION;
            int chipW = TitleArt.width(label, Role.LABEL) + 10 + 7 + CHIP_H + 4;
            if (fx + 6 + chipW + 12 < fr - cw) {
                add(new TitleButton(fx + 6, footerCy - CHIP_H / 2, chipW, CHIP_H, Component.literal(label), Style.CHIP, "star",
                        () -> ConfirmLinkScreen.confirmLinkNow(this, WhatsNew.URL)).intro(intro, 320, 0, 4).plane(P_CARDS)).tip(WhatsNew.HEADLINE);
                fx += 6 + chipW;
            }
        }
        versionX = fx + 10;

        // The required notice, clickable to the credits like vanilla's, in the menu's own type.
        add(new TitleButton(fr - cw, footerCy - 5, cw, 10, COPYRIGHT, Style.LINK, null,
                () -> minecraft.setScreen(new CreditsAndAttributionScreen(this))).intro(intro, 260, 0, 4).plane(P_CARDS))
                .tip("Credits and attribution");

        // The client's own version line is named as such ("Evade Client"), so it never reads as the launcher's.
        versionText = "Minecraft " + SharedConstants.getCurrentVersion().name() + "  ·  " + EvadeClient.NAME + " Client " + EvadeClient.VERSION;
        showVersion = (mod == null || mod.showVersion.get())
                && versionX + TitleArt.width(versionText, Role.SMALL) + 10 < fr - cw;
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
    private record Metrics(int primH, int rowH, int tileH, int quitH, int gap, int logoGap, int buttons) {}

    private Metrics metrics(boolean rejoin) {
        compact = H < 330;
        int primH, rowH, tileH, quitH, gap, logoGap;
        if (H < 236) { primH = 22; rowH = 20; tileH = 30; quitH = 16; gap = 3; logoGap = 8; }
        else if (compact) { primH = 28; rowH = 24; tileH = 36; quitH = 18; gap = 5; logoGap = 14; }
        // The 2.9 proportions the owner preferred: slim buttons with air round them, not tall slabs.
        else if (H >= 500) { primH = 30; rowH = 26; tileH = 60; quitH = 26; gap = 6; logoGap = 24; }
        else { primH = 26; rowH = 22; tileH = 46; quitH = 22; gap = 5; logoGap = 22; }
        int rows = gridRows;
        int buttons = 2 * primH + gap + (rejoin ? gap + rowH : 0) + gap + gap + rows * rowH + (rows - 1) * gap;
        return new Metrics(primH, rowH, tileH, quitH, gap, logoGap, buttons);
    }

    /**
     * Works out where everything goes for this window size (design px), on a responsive ladder:
     * <ul>
     *   <li><b>Three columns</b> (wide, from 820 px): the centre stack between two card columns. Both columns start
     *   at the logo's cap line (the top of the "E") and end on Quit's baseline. Left: the account (its content plus
     *   padding) and What's new filling the rest with as many releases as fit, never cutting a highlight. Right: Your
     *   Look filling (the hero) and Continue playing.</li>
     *   <li><b>One side column</b> (600-820 px, e.g. 1080p at GUI 3, 1366x768): the stack centred on the left; on the
     *   right the account, Your Look as a compact row and Continue playing filling the rest. What's new becomes a
     *   footer chip. Your Look is never dropped before What's new.</li>
     *   <li><b>Narrow</b>: the stack alone; tall narrow windows add chips under it.</li>
     * </ul>
     * The whole stage is centred on the optical centre (46% of the height).
     */
    /** Rows in the secondary grid (4 or 5 buttons: 2 or 3 rows). */
    private int gridRows = 2;

    private Metrics layout(TitleScreenModule mod, boolean rejoin, boolean mods) {
        gridRows = mods ? 3 : 2;
        margin = Math.round(Math.max(14, Math.min(64, W * 0.04f)));
        boolean panels = mod == null || mod.sidePanels.get();
        Metrics k = metrics(rejoin);
        tier = !panels || H < 300 ? Tier.NARROW : W >= 600 ? Tier.THREE : Tier.NARROW; // THREE steps down to SIDE when it doesn't fit
        Metrics m = place(mod, k, tier);
        if (m == null && tier == Tier.THREE) m = place(mod, k, tier = Tier.SIDE);
        if (m == null) m = place(mod, k, tier = Tier.NARROW);
        return m;
    }

    /** Lays out the stage for {@code t}; null when the cards don't fit that tier (the caller steps down). */
    private Metrics place(TitleScreenModule mod, Metrics k, Tier t) {
        wide = t != Tier.NARROW;
        chips = t == Tier.NARROW && (mod == null || mod.sidePanels.get()) && H >= 420 && H >= W * 1.2f;
        footerCy = H - 18;
        int bottom = H - 40;
        markSize = H < 236 ? 22 : Math.round(Math.max(26, Math.min(84, H * 0.15f)));
        int chipsH = chips ? CHIP_GAP + 2 * CHIP_H + 6 : 0;
        int block = markSize + k.logoGap + k.buttons + chipsH;
        int top = bottom - 24 >= block ? 24 : 8;

        int gapSide = 24;
        tagH = 0;
        if (t == Tier.THREE) return placeCentred(mod, k, top, bottom);
        cardsW = t == Tier.THREE ? Math.round(Math.max(190, Math.min(280, W * 0.235f)))
                : t == Tier.SIDE ? Math.round(Math.max(200, Math.min(280, W * 0.32f))) : 0;
        int region1 = margin, region2 = W - margin;
        if (t == Tier.THREE) { region1 = margin + cardsW + gapSide; region2 = W - margin - cardsW - gapSide; }
        else if (t == Tier.SIDE) region2 = W - margin - cardsW - gapSide;
        int room = region2 - region1;
        colW = t == Tier.NARROW ? Math.min(260, W - 32) : Math.min(room, Math.round(Math.max(216, Math.min(320, W * 0.28f))));
        if (t != Tier.NARROW && colW < 200) return null;
        int stackCx = (region1 + region2) / 2;
        // One side column: the stack and the cards centred as one group (the owner: keep it in the centre).
        int sideGap = gapSide;
        if (t == Tier.SIDE) stackCx = (W - (colW + sideGap + cardsW)) / 2 + colW / 2;
        colX = stackCx - colW / 2;
        // The logo no wider than the buttons plus a little (CRITIQUE12: on a tall window it ran to the screen edges).
        while (markSize > 26 && TitleArt.lockupWidth(markSize) > colW + 24) markSize--;
        block = markSize + k.logoGap + k.buttons + chipsH;
        // The optical centre: the stage's middle at 46% of the height.
        int blockTop = Math.max(top, Math.min(bottom - block, Math.round(H * 0.46f - block / 2f)));
        logoY = blockTop;
        logoX = stackCx - TitleArt.lockupWidth(markSize) / 2;

        accountY = serversY = newsY = teaserY = -1;
        friends = false;
        newsItems.clear();
        teaserLines.clear();
        if (t == Tier.NARROW) return k;
        leftX = margin;
        rightX = t == Tier.SIDE ? colX + colW + sideGap : W - margin - cardsW;
        int capY = logoY + Math.round(markSize * (80f / 512f));
        int baseY = logoY + markSize + k.logoGap + k.buttons;
        int avail = baseY - capY;
        friends = (mod == null || mod.friendsOnline.get()) && FriendsStrip.available();
        boolean wardrobe = (mod == null || mod.cosmeticsPreview.get()) && WardrobeTeaser.available();
        int nServers = RecentServers.get().entries().size();
        // Empty: the header, the one empty-state line, a gap and the Add a server button (CRITIQUE6: sized for the old
        // two ghost rows, it left a void under the line).
        int serversMin = 34 + (nServers == 0 ? 16 + 14 + 24 : nServers * 30) + 12;
        int accountContent = 36 + 24; // the face and its padding
        accountH = accountContent + (friends ? FRIENDS_H : 0);
        compactTeaser = t == Tier.SIDE;

        if (t == Tier.THREE) {
            // Left: account, then What's new filling the rest.
            accountY = capY;
            newsY = accountY + accountH + CARD_GAP;
            newsH = avail - accountH - CARD_GAP;
            if (!fillNews(newsH)) return null;
            // Right: Your Look (the hero) filling, then Continue playing.
            serversH = Math.max(nServers == 0 ? 96 : 110, serversMin);
            teaserH = wardrobe ? avail - serversH - CARD_GAP : 0;
            if (wardrobe && teaserH < 150) return null; // never drop Your Look: step down a tier instead
            if (wardrobe) {
                teaserY = capY;
                serversY = teaserY + teaserH + CARD_GAP;
                int figH = Math.round(teaserH * 0.88f);
                int figW = Math.round(figH * 0.5f);
                figX1 = rightX + 10;
                figX2 = figX1 + figW;
                figY2 = teaserY + teaserH - Math.round(teaserH * 0.06f) - 8; // the floor ring keeps the card padding (CRITIQUE6)
                figY1 = figY2 - figH;
                wrap(WardrobeTeaser.summary(), rightX + cardsW - 14 - (figX2 + 12), Role.STRONG, teaserLines, 2);
            } else {
                serversY = capY;
                serversH = avail;
            }
        } else {
            // One column: account, Your Look as a compact row, Continue playing filling the rest.
            int y = capY;
            accountY = y;
            y += accountH + CARD_GAP;
            if (wardrobe) {
                teaserH = 72;
                teaserY = y;
                y += teaserH + CARD_GAP;
                figX1 = rightX + 12;
                figX2 = figX1 + 34;
                figY1 = teaserY + 6;
                figY2 = teaserY + teaserH - 4;
                wrap(WardrobeTeaser.summary(), rightX + cardsW - 14 - (figX2 + 12), Role.STRONG, teaserLines, 1);
            }
            serversY = y;
            serversH = Math.max(capY + avail - y, 64);
            if (serversY + serversH > bottom + 6) return null;
        }

        // The account card's text.
        int hour = LocalTime.now().getHour();
        greeting = hour < 5 ? "Good night" : hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
        playerName = TitleArt.ellipsize(minecraft.getUser().getName(), cardsW - 70, Role.STRONG);
        accountNote = minecraft.getUser().getXuid().isPresent() ? "Microsoft account" : "Offline profile";
        return k;
    }

    /**
     * Three columns, centred (the 2.9 menu the owner asked to keep): the logo and the actions in the middle, and the
     * cards hugging them on both sides, each sized to its content: the account and a short What's new on the left,
     * Your Look and Continue playing on the right. The whole group sits in the middle of the screen, the two card
     * stacks centred on the action column. Null when the group doesn't fit (the caller steps down a tier).
     */
    /** The tagline's height under the logo (0: none; only the centred layout has it). */
    private int tagH;

    private Metrics placeCentred(TitleScreenModule mod, Metrics k, int top, int bottom) {
        // 2.9's proportions (the owner's photo): a slim centre column, the cards standing well apart from it.
        int gapSide = Math.round(Math.max(20, Math.min(90, W * 0.06f)));
        markSize = Math.round(Math.max(26, Math.min(60, H * 0.12f)));
        cardsW = Math.round(Math.max(170, Math.min(236, W * 0.22f)));
        colW = Math.round(Math.max(196, Math.min(236, W * 0.24f)));
        if (cardsW + gapSide + colW + gapSide + cardsW > W - 24) gapSide = Math.max(16, (W - 24 - 2 * cardsW - colW) / 2);
        int groupW = cardsW + gapSide + colW + gapSide + cardsW;
        if (groupW > W - 2 * 12) return null;
        int stackCx = W / 2;
        colX = stackCx - colW / 2;
        leftX = colX - gapSide - cardsW;
        rightX = colX + colW + gapSide;

        accountY = serversY = newsY = teaserY = -1;
        friends = (mod == null || mod.friendsOnline.get()) && FriendsStrip.available();
        newsItems.clear();
        teaserLines.clear();
        compactTeaser = false;
        boolean wardrobe = (mod == null || mod.cosmeticsPreview.get()) && WardrobeTeaser.available();
        int nServers = RecentServers.get().entries().size();
        accountH = 36 + 24 + (friends ? FRIENDS_H : 0);
        newsH = fillNewsShort(0);
        teaserH = wardrobe ? 132 : 0;
        serversH = 34 + (nServers == 0 ? 16 + 14 + 24 : Math.min(3, nServers) * 30) + 12;

        tagH = H >= 330 ? 14 : 0; // "Your game, sharper" under the logo, as in 2.9
        int block = markSize + tagH + k.logoGap + k.buttons;
        int lh = accountH + CARD_GAP + newsH;
        int rh = (wardrobe ? teaserH + CARD_GAP : 0) + serversH;
        // Both card stacks the same height, ending on the last button's bottom edge: three columns with one bottom
        // line (CRITIQUE7). The shorter stack's flexible card takes the difference: What's new shows highlights in
        // it, Your Look grows.
        // As in 2.9: each card stack keeps its own content height, and both are centred on the middle of the
        // logo-and-buttons block.
        int side = Math.max(lh, rh);
        int cluster = Math.max(block, side);
        if (cluster > bottom - top) return null;
        int blockTop = Math.max(top, Math.min(bottom - block, Math.round(H * 0.48f - block / 2f)));
        logoY = blockTop;
        logoX = stackCx - TitleArt.lockupWidth(markSize) / 2;
        int mid = blockTop + block / 2;
        int ly = Math.max(top, Math.min(bottom - lh, mid - lh / 2)), ry = Math.max(top, Math.min(bottom - rh, mid - rh / 2));
        accountY = ly;
        newsY = ly + accountH + CARD_GAP;
        if (wardrobe) {
            teaserY = ry;
            int figH = Math.round(teaserH * 0.80f), figW = Math.round(figH * (cardsW < 220 ? 0.38f : 0.5f)); // narrow: a slimmer stand
            figX1 = rightX + 12;
            figX2 = figX1 + figW;
            figY2 = teaserY + teaserH - 14;
            figY1 = figY2 - figH;
            int tw = rightX + cardsW - 14 - (figX2 + 12);
            wrap(WardrobeTeaser.summary(), tw, Role.STRONG, teaserLines, 2);
            // No lone last word ("Nothing equipped / yet"): rewrap narrower so the two lines balance.
            if (teaserLines.size() == 2 && !teaserLines.get(1).contains(" ")) {
                teaserLines.clear();
                wrap(WardrobeTeaser.summary(), Math.round(tw * 0.7f), Role.STRONG, teaserLines, 2);
            }
            serversY = ry + teaserH + CARD_GAP;
        } else {
            serversY = ry;
        }
        int hour = LocalTime.now().getHour();
        greeting = hour < 5 ? "Good night" : hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
        playerName = TitleArt.ellipsize(minecraft.getUser().getName(), cardsW - 70, Role.STRONG);
        accountNote = minecraft.getUser().getXuid().isPresent() ? "Microsoft account" : "Offline profile";
        return k;
    }

    /**
     * What's new, short: the newest release's headline (up to three lines), then its highlights while they fit in a
     * card {@code h} tall (0: the headline only), and the changelog link. Returns the card's height.
     */
    private int fillNewsShort(int h) {
        List<String> head = new ArrayList<>(3);
        WhatsNew.Release r = WhatsNew.RELEASES.get(0);
        wrap(r.headline(), cardsW - 28, Role.STRONG, head, 3);
        int by = 36;
        for (String l : head) { newsItems.add(new Object[]{"h", l, by}); by += 12; }
        int min = by + 8 + 22;
        if (h <= min) return min;
        by += 4;
        for (String p : r.points()) {
            List<String> pl = new ArrayList<>(2);
            wrap(p, cardsW - 38, Role.SMALL, pl, 3); // never cut a highlight short
            if (by + pl.size() * 10 + 5 > h - 30) break;
            boolean first = true;
            for (String l : pl) { newsItems.add(new Object[]{first ? "p" : "q", l, by}); by += 10; first = false; }
            by += 5;
        }
        return h;
    }

    /**
     * Fills What's new for a card {@code h} tall: the newest release's headline and highlights, then earlier releases
     * (a version line, headline and highlights) while whole items fit. Nothing is ever cut mid-highlight; bullets wrap
     * to at most two lines. False when not even the newest release fits.
     */
    private boolean fillNews(int h) {
        int textW = cardsW - 28;
        int y = 36, limit = h - 30; // under the header; above the changelog link
        boolean first = true;
        for (WhatsNew.Release r : WhatsNew.RELEASES) {
            List<Object[]> block = new ArrayList<>();
            int by = y;
            if (!first) {
                by += 6;
                block.add(new Object[]{"v", r.version() + "  ·  " + r.date(), by});
                by += 13;
            }
            List<String> head = new ArrayList<>(2);
            wrap(r.headline(), textW, Role.STRONG, head, 2);
            for (String l : head) { block.add(new Object[]{"h", l, by}); by += 12; }
            by += 4;
            int kept = 0;
            for (String p : r.points()) {
                List<String> pl = new ArrayList<>(2);
                wrap(p, textW - 10, Role.SMALL, pl, 2);
                int ph = pl.size() * 10 + 5;
                if (by + ph > limit) break;
                boolean firstLine = true;
                for (String l : pl) { block.add(new Object[]{firstLine ? "p" : "q", l, by}); by += 10; firstLine = false; }
                by += 5;
                kept++;
            }
            if (by > limit || (kept == 0 && !r.points().isEmpty() && !first)) break;
            if (first && head.size() * 12 + 36 > limit) return false;
            newsItems.addAll(block);
            y = by;
            first = false;
        }
        if (newsItems.isEmpty()) return false;
        // Spread what is left evenly over the gaps between items (at most 8 px each), so the card has no void above
        // its link: the content breathes to fill it instead.
        int gaps = 0;
        for (int i = 1; i < newsItems.size(); i++) if (!"q".equals(newsItems.get(i)[0])) gaps++;
        if (gaps > 0) {
            int spare = Math.max(0, limit - y), each = Math.min(8, spare / gaps), add = 0;
            for (int i = 1; i < newsItems.size(); i++) {
                if (!"q".equals(newsItems.get(i)[0])) add += each;
                newsItems.get(i)[2] = (int) newsItems.get(i)[2] + add;
            }
        }
        return true;
    }

    private void addCardWidgets(RecentServers recent, Component mpDisabled) {
        int x = rightX, w = cardsW;
        double d = 140;
        if (accountY >= 0 && friends) {
            add(new FriendsStrip(x0(accountY) + 6, accountY + accountH - FRIENDS_H - 2, w - 12, FRIENDS_H - 4, this::openFriends, intro, d + 40)
                    .plane(P_CARDS)).tip("Open Friends in the Evade menu");
        }
        if (accountY >= 0) d += 45;
        if (teaserY >= 0) {
            int bh = compactTeaser ? 22 : 26;
            int bx = figX2 + 12, bw = x + w - 14 - bx;
            int by = compactTeaser ? teaserY + teaserH - 10 - bh : teaserY + teaserH - 14 - bh;
            add(new TitleButton(bx, by, bw, bh, Component.literal("Wardrobe"), Style.SECONDARY, "wardrobe",
                    this::openWardrobe).centered(true).onCard().intro(intro, d + 30, 12, 0).plane(P_CARDS))
                    .tip("Capes, wings, hats, pets and emotes");
            d += 45;
        }
        // Continue playing: the server rows and a link to the full list.
        String all = "All servers";
        int lw = TitleArt.width(all, Role.SMALL) + 10;
        if (14 + TitleArt.capsWidth("Continue playing", Role.CAPS, 1.0f) + 10 + lw + 14 > w) {
            all = "All"; // a narrow card: the header keeps its room
            lw = TitleArt.width(all, Role.SMALL) + 10;
        }
        TitleButton allLink = add(new TitleButton(x + w - 14 - lw, serversY + 12, lw, 10, Component.literal(all), Style.LINK, "chevron_r",
                this::openMultiplayer).onCard().intro(intro, d, 12, 0).plane(P_CARDS));
        allLink.tip(mpDisabled != null ? mpDisabled : Component.literal("Your full server list"));
        if (mpDisabled != null) allLink.active = false;
        List<RecentServers.Entry> entries = recent.entries();
        int ry = serversY + 34;
        double rd = d + 20;
        for (RecentServers.Entry e : entries) {
            if (ry + 28 > serversY + serversH - 6) break;
            ServerRow row = add(new ServerRow(x + 6, ry, w - 12, 28, e, this::join, intro, rd).plane(P_CARDS));
            if (mpDisabled != null) {
                row.active = false;
                row.tip(mpDisabled.getString());
            } else {
                row.tip(net.evadeclient.util.Lang.fmt("Join {0}", net.evadeclient.module.misc.StreamerMode.hidesServerAddress() ? e.name() : e.info.ip));
            }
            ry += 30;
            rd += 25;
        }
        if (entries.isEmpty()) {
            // The empty state: a ghost list (drawn with the card) and one action.
            int bh = 24;
            TitleButton a = add(new TitleButton(x + 14, serversY + serversH - 12 - bh, w - 28, bh, Component.literal("Add a server"),
                    Style.SECONDARY, "plus", this::openMultiplayer).centered(true).onCard().intro(intro, rd, 12, 0).plane(P_CARDS));
            a.tip("Open your server list to add one");
            if (mpDisabled != null) a.active = false;
        }
        d += 45;
        if (newsY >= 0) {
            String more = "Read the changelog";
            int mw = TitleArt.width(more, Role.SMALL) + 12;
            add(new TitleButton(leftX + 14, newsY + newsH - 22, mw, 10, Component.literal(more), Style.LINK, "external",
                    () -> ConfirmLinkScreen.confirmLinkNow(this, WhatsNew.URL)).onCard().intro(intro, d + 20, -12, 0).plane(P_CARDS))
                    .tip(net.evadeclient.util.Lang.fmt("Everything new in {0}, on evadeclient.com", WhatsNew.VERSION));
        }
    }

    /** The account card's x: the left column in three columns, the side column otherwise. */
    private int x0(int y) {
        return tier == Tier.THREE ? leftX : rightX;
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
                this::openWardrobe).tip("Capes, wings, hats, pets and emotes"));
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
        join(e.name(), e.info.ip);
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
        boolean panorama = bg.equals("Panorama");
        if (panorama) {
            if (layer(L_PANORAMA)) SCENE.panorama(ctx, GW, GH, motion, false, panoramaTurn);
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
            if (layer(L_GLOWS) && !light) glows(ctx, motion, shader);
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

    /**
     * The only light on the stage (Full): a warm red under-light rising from below the centre, the logo's slow
     * breathing halo and a faint rim of red along the floor of the centre stack, all additive and dithered.
     */
    private void glows(GuiGraphics ctx, boolean motion, boolean shader) {
        double t = Intro.now() / 1000.0;
        float breathe = motion ? 0.5f + 0.5f * (float) Math.sin(t * Math.PI * 2 / 7.0) : 0.5f;
        float in = Math.max(intro.p(0, 900), handed ? 1f : 0f);
        float lw = TitleArt.lockupWidth(markSize);
        float cx = logoX + lw / 2f + TitleScene.planeX(P_LOGO);
        float cy = logoY + markSize / 2f + TitleScene.planeY(P_LOGO);
        int red = Tokens.A600;
        // 2.9's big warm glow behind the logo (the owner preferred it): the red light the whole menu sits in.
        TitleArt.softGlow(ctx, cx, cy, markSize * 4.5f, markSize * 3f, Theme.alpha(red, (0.32f + 0.06f * breathe) * in));
        // The warm under-light (spec 7.1): the world is lit from below the stage, so the panorama reads, not murk.
        TitleArt.softGlow(ctx, W / 2f, H * 1.02f, W * 0.70f, H * 0.50f, Theme.alpha(red, (0.24f + 0.04f * (1f - breathe)) * in));
        TitleArt.softGlow(ctx, W / 2f, colBottom + 26, colW * 0.9f, 34, Theme.alpha(Tokens.A500, 0.10f * in));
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
            if (wide && layer(L_CARDS)) drawCards(ctx, mx, my);
            cost(t0);
            super.render(ctx, mx, my, delta);
            t0 = System.nanoTime();
            float c = intro.p(260, 320);
            if (showVersion && c > 0.01f) {
                float base = Theme.fade;
                Theme.fade = c;
                m.pushMatrix();
                plane(ctx); // the footer lines up with the card columns, so it moves with them
                TitleArt.textMid(ctx, versionText, versionX, footerCy, TitleArt.onDark(Tokens.N700), Role.SMALL);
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
            tipAlpha = Motion.clamp01((float) ((now - tipSince - delay) / Math.max(1, Motion.duration(Motion.DUR_QUICK))));
            if (Motion.level() == Motion.Level.OFF && now - tipSince >= delay) tipAlpha = 1f;
            if (tipAlpha > 0.01f) tooltipFor(ctx, target, tipAlpha);
        }
        if (tipShown != null && tipShown != target) {
            float a = 1f - Motion.clamp01((float) ((now - tipGone) / Math.max(1, Motion.duration(Motion.DUR_FAST))));
            if (a > 0.01f) tooltipFor(ctx, tipShown, a);
            else tipShown = null;
        }
    }

    private void tooltipFor(GuiGraphics ctx, AbstractWidget w, float a) {
        List<int[]> avoid = new ArrayList<>(16);
        int heavy = 6;
        if (accountY >= 0) avoid.add(new int[]{x0(accountY), accountY, x0(accountY) + cardsW, accountY + accountH, heavy});
        if (newsY >= 0) avoid.add(new int[]{leftX, newsY, leftX + cardsW, newsY + newsH, heavy});
        if (teaserY >= 0) avoid.add(new int[]{rightX, teaserY, rightX + cardsW, teaserY + teaserH, heavy});
        if (serversY >= 0) avoid.add(new int[]{rightX, serversY, rightX + cardsW, serversY + serversH, heavy});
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
     * The logo's entrance: the mark slides in and settles, the wordmark is revealed left to right behind it, the
     * then a light sweeps once across. A replay (coming back) is a quick fade. Handed over by the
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
            if (tagH > 0) {
                String tl = "Your game, sharper";
                int tx = logoX + (lw - TitleArt.capsWidth(tl, Role.CAPS_SM, 1.6f)) / 2;
                Theme.fade = handed ? 1f : intro.p(380, 460);
                // Classic remaps n800 to a dark panel grey; over the dark panorama it read at about 2:1 (CRITIQUE7).
                TitleArt.caps(ctx, tl, tx, logoY + markSize + 4, Theme.square ? 0xFFB4B4B4 : Tokens.N800, Role.CAPS_SM, 1.6f);
            }
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
        if (!handed) sweep(ctx);
    }

    /**
     * A soft light sweeping once across the logo after it arrives: the logo drawn again in white through a narrow
     * scissor that moves left to right, in nested bands so its edges are soft.
     */
    private void sweep(GuiGraphics ctx) {
        if (!intro.full()) return;
        double t = intro.elapsed() - 760;
        if (t < 0 || t > 900) return;
        float p = Motion.cubicOut((float) (t / 900));
        int lw = TitleArt.lockupWidth(markSize);
        int band = Math.max(12, markSize);
        int cx = logoX - band + Math.round((lw + 2 * band) * p);
        float fadeOut = 1f - Math.max(0f, (float) (t - 600) / 300f);
        float base = Theme.fade;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(Theme.snap(ctx, TitleScene.planeX(P_LOGO)), Theme.snap(ctx, TitleScene.planeY(P_LOGO)));
            for (int i = 0; i < 4; i++) {
                int half = band / 2 - i * band / 9;
                if (half <= 0) break;
                ctx.enableScissor(cx - half, logoY - 2, cx + half, logoY + markSize + 2);
                Theme.fade = 0.16f * fadeOut;
                TitleArt.lockup(ctx, logoX, logoY, markSize, 0xFFFFFFFF, 0xFFFFFFFF);
                ctx.disableScissor();
            }
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
    }

    // ------------------------------------------------------------------ side cards

    private void drawCards(GuiGraphics ctx, int mx, int my) {
        int x = rightX, l = leftX, w = cardsW;
        double d = 140;
        if (accountY >= 0) {
            int ax = x0(accountY);
            float in = card(ctx, ax, accountY, w, accountH, d, mx, my);
            if (in > 0) drawAccount(ctx, ax, accountY, w, in);
            d += 45;
        }
        if (teaserY >= 0) {
            float in = card(ctx, x, teaserY, w, teaserH, d, mx, my);
            if (in > 0) drawTeaser(ctx, x, teaserY, w, in);
            d += 45;
        }
        float in = card(ctx, x, serversY, w, serversH, d, mx, my);
        if (in > 0) {
            float base = beginCard(ctx, x, in);
            try {
                header(ctx, "Continue playing", x + 14, serversY, x + w - 10);
                if (RecentServers.get().entries().isEmpty()) ghostRows(ctx, x + 14, serversY + 36, w - 28, serversY + serversH - 12 - 24 - 6);
            } finally {
                endCard(ctx, base);
            }
        }
        d += 45;
        if (newsY >= 0) {
            float nin = card(ctx, l, newsY, w, newsH, d, mx, my);
            if (nin > 0) {
                float base = beginCard(ctx, l, nin);
                try {
                    drawNews(ctx, l, newsY, w);
                } finally {
                    endCard(ctx, base);
                }
            }
        }
    }

    /** What's new: the date and version badge in the header line, the headline, as many highlights as fit. */
    private void drawNews(GuiGraphics ctx, int l, int y, int w) {
        header(ctx, "What’s new", l + 14, y, l + w - 10);
        // The version as a small neutral chip (n250 with a faint rim; Classic: a vanilla slot). Neutral, so the two
        // red buttons stay the only red on the screen (CRITIQUE7).
        int pw = TitleArt.width(WhatsNew.VERSION, Role.SMALL) + 12;
        int px2 = l + w - 14, px1 = px2 - pw;
        if (TitleArt.classic()) TitleArt.slot(ctx, px1, y + 9, px2, y + 23);
        else if (TitleArt.gpu()) UiShape.shape(px1, y + 9, px2, y + 23).pill().fill(Theme.alpha(Tokens.N250, 0.85f))
                .border(Theme.alpha(0xFFFFFFFF, 0.08f), 1).draw(ctx);
        else Theme.pill(ctx, px1, y + 9, px2, y + 23, Theme.alpha(Tokens.N250, 0.85f));
        TitleArt.textMid(ctx, WhatsNew.VERSION, px1 + 6, y + 16f, TitleArt.classic() ? 0xFFFFFFFF : Tokens.N900, Role.SMALL);
        // The date sits in the header line, before the badge, the same place older releases show theirs (CRITIQUE4).
        int dw = TitleArt.width(WhatsNew.DATE, Role.SMALL);
        // Only when it clears the header word (a narrow card keeps the badge alone).
        if (l + 14 + TitleArt.capsWidth("What’s new", Role.CAPS, 1.0f) + 10 < px1 - 8 - dw)
            TitleArt.textMid(ctx, WhatsNew.DATE, px1 - 8 - dw, y + 16f, TitleArt.ink(Tokens.N600), Role.SMALL);
        for (Object[] it : newsItems) {
            String kind = (String) it[0], text = (String) it[1];
            int ly = y + (int) it[2];
            switch (kind) {
                case "v" -> TitleArt.text(ctx, text, l + 14, ly, TitleArt.ink(Tokens.N600), Role.SMALL);
                case "h" -> TitleArt.text(ctx, text, l + 14, ly, TitleArt.ink(Tokens.N950), Role.STRONG);
                default -> {
                    // A short slanted red tick (the Evade motif) instead of a bullet, on a highlight's first line.
                    if (kind.equals("p")) TitleButton.slant(ctx, l + 15, ly + 2.5f, l + 17, ly + 7.5f, Theme.alpha(Tokens.A500, 0.9f));
                    TitleArt.text(ctx, text, l + 24, ly, TitleArt.ink(Tokens.N800), Role.SMALL);
                }
            }
        }
    }

    /**
     * The empty "Continue playing": a server glyph and one line (CRITIQUE3: the old grey ghost rows read as a loading
     * skeleton sitting next to the empty-state text, so the card said "loading" and "empty" at once).
     */
    private static void ghostRows(GuiGraphics ctx, int x, int y, int w, int maxY) {
        if (y + 16 > maxY) return;
        int c = TitleArt.classic() ? 0xFF555555 : Tokens.N600;
        net.evadeclient.util.Icons.draw(ctx, "server", x, y, 16, TitleArt.ink(c));
        TitleArt.textMid(ctx, "Servers you join show up here.", x + 24, y + 8, TitleArt.ink(Tokens.N700), Role.SMALL);
    }

    private static void rect(GuiGraphics ctx, float x1, float y1, float x2, float y2, float r, int color) {
        if (TitleArt.gpu()) UiShape.shape(x1, y1, x2, y2).radius(r).fill(color).draw(ctx);
        else Theme.round(ctx, Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2), color, Math.round(r));
    }

    /** A card's header from x1 to x2: tracked caps in n700 and a fading hairline under it. */
    private static void header(GuiGraphics ctx, String title, int x1, int y, int x2) {
        TitleArt.caps(ctx, title, x1, y + 12, TitleArt.ink(net.evadeclient.render.ui.Glass.text(Tokens.N700)), Role.CAPS, 1.0f);
        if (TitleArt.classic()) Theme.fill(ctx, x1, y + 26, x2 - 4, y + 27, 0xFF8B8B8B);
        else if (TitleArt.gpu()) UiShape.shape(x1 - 4, y + 26, x2, y + 26 + 1f / Theme.deviceScale(ctx))
                .mirror(0x12FFFFFF, 0x00FFFFFF, true, 0.35f).draw(ctx);
        else Theme.fadeLine(ctx, x1 - 4, y + 26, x2, 0x12FFFFFF);
    }

    /**
     * Draws a card's body as it slides in. Its material is the kit's: {@link Paint#surface} at a translucent card
     * elevation (the kit owns glass: when it upgrades the surface, these cards follow). Light effects drop the
     * wide ambient shadow (only the edges run the shader). Classic: vanilla's light chrome with a bevel. Returns
     * its intro progress.
     */
    private float card(GuiGraphics ctx, int x, int y, int w, int h, double delay, int mx, int my) {
        float in = intro.p(delay, 380);
        if (in <= 0.001f) return 0f;
        float base = Theme.fade;
        var m = ctx.pose();
        m.pushMatrix();
        try {
            Theme.fade = in;
            plane(ctx);
            if (intro.moves()) m.translate(Theme.snap(ctx, slide(x) * (1f - in)), 0);
            boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
            if (TitleArt.classic()) {
                TitleArt.bevel(ctx, x, y, x + w, y + h, TitleArt.C_CHROME, 0xFFFFFFFF, TitleArt.C_DARK, true, false);
            } else if (net.evadeclient.render.ui.Glass.on() && TitleArt.gpu() && !TitleScreenModule.lightEffects()) {
                // Light effects (Auto on weak and software GPUs) keep the plain surface: the glass's backdrop capture
                // and blur cost about 60% of the frame there (measured: 14.7 against vanilla's 36.4 fps).
                // Evade Glass (CARD): the panorama refracts through a thick lip, frosted and tinted in the middle;
                // the specular leans toward the cursor. Content keeps 14 px from the edge (past the lip).
                Paint.glass(ctx, x, y, x + w, y + h, Tokens.R_LG, net.evadeclient.gui.kit.GlassStyle.CARD, over ? 0.6f : 0f, mx, my, 0, 0);
            } else {
                boolean light = TitleScreenModule.lightEffects();
                var e = Tokens.E2.withFill(Theme.alpha(Tokens.N100, Tokens.reduceTransparency ? 1f : 0.82f));
                if (light) e = e.noAmbient();
                Paint.surface(ctx, x, y, x + w, y + h, Tokens.R_LG, e, over ? 0.6f : 0f, over ? mx - x : w * 0.3f);
            }
        } finally {
            Theme.fade = base;
            m.popMatrix();
        }
        return in;
    }

    /** The side cards' parallax plane. */
    private static void plane(GuiGraphics ctx) {
        ctx.pose().translate(Theme.snap(ctx, TitleScene.planeX(P_CARDS)), Theme.snap(ctx, TitleScene.planeY(P_CARDS)));
    }

    /** Cards slide in from their own side: the left rail from the left, the right rail from the right. */
    private float slide(int x) {
        return x < W / 2 ? -12f : 12f;
    }

    /** Starts drawing a card's contents at intro progress {@code in} (fade and slide); returns the fade to restore. */
    private float beginCard(GuiGraphics ctx, int x, float in) {
        float base = Theme.fade;
        ctx.pose().pushMatrix();
        Theme.fade = base * in;
        plane(ctx);
        if (intro.moves()) ctx.pose().translate(Theme.snap(ctx, slide(x) * (1f - in)), 0);
        return base;
    }

    private void endCard(GuiGraphics ctx, float base) {
        Theme.fade = base;
        ctx.pose().popMatrix();
    }

    /** The account card (80 px): your face, the greeting, your name and account; the friends strip along its foot. */
    private void drawAccount(GuiGraphics ctx, int x, int y, int w, float in) {
        float base = beginCard(ctx, x, in);
        try {
            int body = friends ? accountH - FRIENDS_H : accountH;
            int fs = Math.min(36, body - 20), fx = x + 14, fy = y + (body - fs) / 2;
            if (TitleArt.classic()) TitleArt.slot(ctx, fx - 2, fy - 2, fx + fs + 2, fy + fs + 2);
            else {
                if (TitleArt.gpu()) UiShape.shape(fx, fy, fx + fs, fy + fs).radius(Tokens.R_SM).fill(Theme.alpha(0xFF000000, 0.5f))
                        .asShadow(2f, 1.5f, true).draw(ctx);
                Theme.round(ctx, fx - 1, fy - 1, fx + fs + 1, fy + fs + 1, 0xFF0A0B0E, 5);
            }
            if (skin != null) PlayerFaceRenderer.draw(ctx, skin.get(), fx, fy, fs, Theme.fa(0xFFFFFFFF));
            if (!TitleArt.classic()) Theme.hairline(ctx, fx - 1, fy - 1, fx + fs + 1, fy + fs + 1, 0x26FFFFFF, 5);
            int tx = fx + fs + 12;
            float mid = y + body / 2f;
            TitleArt.caps(ctx, greeting, tx, Math.round(mid - 17), TitleArt.ink(Tokens.N700), Role.CAPS_SM, 1.4f);
            TitleArt.textMid(ctx, playerName, tx, mid - 1, TitleArt.ink(Tokens.N950), Role.STRONG);
            boolean ms = accountNote.startsWith("Microsoft");
            dot(ctx, tx + 2, mid + 12, 4, ms ? Tokens.OK : TitleArt.ink(Tokens.N600));
            TitleArt.textMid(ctx, accountNote, tx + 8, mid + 12, TitleArt.ink(Tokens.N700), Role.SMALL);
            if (friends) {
                int ly = y + body;
                if (TitleArt.classic()) Theme.fill(ctx, x + 12, ly, x + w - 12, ly + 1, 0xFF8B8B8B);
                else if (TitleArt.gpu()) UiShape.shape(x + 12, ly, x + w - 12, ly + 1f / Theme.deviceScale(ctx))
                        .mirror(0x14FFFFFF, 0x00FFFFFF, true, 0.4f).draw(ctx);
                else Theme.fill(ctx, x + 10, ly, x + w - 10, ly + 1, 0x14FFFFFF);
            }
        } finally {
            endCard(ctx, base);
        }
    }

    private static void dot(GuiGraphics ctx, float cx, float cy, float d, int color) {
        if (TitleArt.gpu()) UiShape.shape(cx - d / 2, cy - d / 2, cx + d / 2, cy + d / 2).radius(d / 2).fill(color).draw(ctx);
        else Theme.disc(ctx, Math.round(cx - d / 2), Math.round(cy - d / 2), Math.round(d), color);
    }

    /**
     * Your Look: you, filling 85% of the card's height, turning on a lit floor (the hero of the card), with the header,
     * a line about what you wear and the Wardrobe button beside you.
     */
    private void drawTeaser(GuiGraphics ctx, int x, int y, int w, float in) {
        float base = beginCard(ctx, x, in);
        int tx = figX2 + 12;
        try {
            if (compactTeaser) {
                // The compact row: you, small, then what you wear above the Wardrobe button.
                TitleArt.caps(ctx, "Your look", tx, y + 10, TitleArt.ink(Tokens.N700), Role.CAPS_SM, 1.2f);
                if (!teaserLines.isEmpty()) TitleArt.text(ctx, teaserLines.get(0), tx, y + 20, TitleArt.ink(Tokens.N950), Role.SMALL);
            } else {
                header(ctx, "Your look", tx, y, x + w - 10);
                // The text block sits centred between the header and the Wardrobe button.
                int blockH = teaserLines.size() * 12 + 13;
                int ty = y + 30 + Math.max(6, (teaserH - 30 - 40 - blockH) / 2);
                for (String line : teaserLines) {
                    TitleArt.text(ctx, line, tx, ty, TitleArt.ink(Tokens.N950), Role.STRONG);
                    ty += 12;
                }
                String sub = TitleArt.ellipsize("Click to try things on", x + w - 14 - tx, Role.SMALL);
                TitleArt.text(ctx, sub, tx, ty + 3, TitleArt.ink(Tokens.N700), Role.SMALL);
            }
            if (!TitleArt.classic()) WardrobeTeaser.floor(ctx, figX1 - 4, figY1, figX2 + 4, figY2, in);
        } finally {
            endCard(ctx, base);
        }
        // Outside the card's slide: the 3D figure is placed in screen space and appears once the card has arrived.
        float fb = Theme.fade;
        Theme.fade = fb * in;
        try {
            if (layer(L_PREVIEW) && skin != null) {
                float px = TitleScene.planeX(P_CARDS), py = TitleScene.planeY(P_CARDS);
                int k = zoom;
                int ox = Math.round(px * k), oy = Math.round(py * k);
                var m = ctx.pose();
                m.pushMatrix();
                m.scale(1f / k, 1f / k); // the figure's special element is placed in GUI px, not by the matrix
                try {
                    WardrobeTeaser.figure(ctx, skin.get(), figX1 * k + ox, figY1 * k + oy, figX2 * k + ox, figY2 * k + oy,
                            TitleArt.anims() && !TitleScreenModule.lightEffects(), in);
                } finally {
                    m.popMatrix();
                }
            }
        } finally {
            Theme.fade = fb;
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
        out.put("logo", new int[]{logoX * z, logoY * z, (logoX + TitleArt.lockupWidth(markSize)) * z, (logoY + markSize + tagH) * z});
        if (accountY >= 0) out.put("card:account", new int[]{x0(accountY) * z, accountY * z, (x0(accountY) + cardsW) * z, (accountY + accountH) * z});
        if (newsY >= 0) out.put("card:news", new int[]{leftX * z, newsY * z, (leftX + cardsW) * z, (newsY + newsH) * z});
        if (teaserY >= 0) out.put("card:teaser", new int[]{rightX * z, teaserY * z, (rightX + cardsW) * z, (teaserY + teaserH) * z});
        if (serversY >= 0) out.put("card:servers", new int[]{rightX * z, serversY * z, (rightX + cardsW) * z, (serversY + serversH) * z});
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

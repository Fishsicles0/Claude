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
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.PlayerSkinDrawer;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.SplashOverlay;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerWarningScreen;
import net.minecraft.client.gui.screen.option.AccessibilityOptionsScreen;
import net.minecraft.client.gui.screen.option.CreditsAndAttributionScreen;
import net.minecraft.client.gui.screen.option.LanguageOptionsScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.client.input.KeyInput;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.ServerList;
import net.minecraft.entity.player.SkinTextures;
import net.minecraft.text.Text;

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
    private static final Text COPYRIGHT = Text.translatable("title.credits");
    /** The backdrop's motion state, kept across showings so the parallax doesn't jump. */
    private static final TitleScene SCENE = new TitleScene();
    /** Design size the zoom aims for (the layout works from about 320x200 up). */
    private static final int DESIGN_W = 960, DESIGN_H = 540;
    private static final int FRIENDS_H = 24, CARD_GAP = 10, CHIP_H = 22, CHIP_GAP = 18;
    /** Parallax depths (design px at the screen's edge): side cards, centre stack, logo (floats against them). */
    private static final float P_CARDS = 5f, P_STACK = 1.5f, P_LOGO = -3f;

    // ---- frame cost (CPU time of this screen's own drawing, for the gametest's report)
    private static double costEmaMicros;
    /** Layers, for the gametest's per-layer cost profile: a set bit leaves that layer out. Always 0 in play. */
    public static final int L_PANORAMA = 1, L_VEILS = 2, L_EMBERS = 4, L_VIGNETTE = 8, L_GLOWS = 16, L_CARDS = 32, L_PREVIEW = 64;
    public static int skipLayersForTest;

    private static boolean layer(int bit) {
        return (skipLayersForTest & bit) == 0;
    }

    private final Intro intro = new Intro();
    private boolean begun, returning, refresh = true;
    /** The loading screen flew its logo into ours: our logo is simply there (no entrance of its own). */
    private boolean handed;
    private Supplier<SkinTextures> skin;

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
    private boolean tagline;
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
    private final List<String> newsLines = new ArrayList<>(4);
    private final List<List<String>> newsPoints = new ArrayList<>(3);
    private final List<String> teaserLines = new ArrayList<>(3);
    private String greeting = "", playerName = "", accountNote = "";

    // ---- tooltip
    private ClickableWidget tipFor, tipShown;
    private double tipSince, tipGone;
    private float tipAlpha;
    /** A key was pressed on this showing: keyboard focus may show its tooltip (not a focus left over from before). */
    private boolean keyboardUsed;

    public EvadeTitleScreen() {
        super(Text.translatable("narrator.screen.title"));
    }

    @Override public boolean shouldCloseOnEsc() { return false; }
    @Override public boolean shouldPause() { return false; }
    @Override public boolean canInterruptOtherScreen() { return true; }

    /** Title Screen turned off while this menu is open (or was its parent): back to the vanilla one. */
    @Override
    public void tick() {
        if (TitleScreenModule.active() == null && client != null) {
            client.setScreen(new net.minecraft.client.gui.screen.TitleScreen());
            return;
        }
        RecentServers.get().tick();
    }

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
        if (client == null) return 1;
        var win = client.getWindow();
        int gs = Math.max(1, win.getScaleFactor());
        double fit = Math.min(win.getFramebufferWidth() / (double) DESIGN_W, win.getFramebufferHeight() / (double) DESIGN_H);
        return Math.max(1, (int) Math.floor(Math.floor(fit) / gs));
    }

    private Click scaled(Click c) {
        return zoom == 1 ? c : new Click(c.x() / zoom, c.y() / zoom, c.buttonInfo());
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
        recent.pingStale((mod == null || mod.serverStatus.get()) && client.isMultiplayerEnabled());
        if (skin == null) skin = client.getSkinProvider().supplySkinTextures(client.getGameProfile(), false);

        Text mpDisabled = multiplayerDisabledText();
        String[] last = mod != null && mod.lastServerButton.get() ? mod.lastServerEntry() : null;
        boolean mods = FabricLoader.getInstance().isModLoaded("modmenu");

        Metrics k = layout(mod, last != null, mods);

        // ---- the action column: one primary, then glass
        int y = logoY + markSize + (tagline ? 14 : 0) + k.logoGap;
        double d = 60;
        int x = colX;
        float sy = 8f;

        add(new TitleButton(x, y, colW, k.primH, Text.translatable("menu.singleplayer"), Style.PRIMARY, "profiles",
                () -> client.setScreen(new SelectWorldScreen(this))).intro(intro, d, 0, sy).plane(P_STACK))
                .tip("Play your worlds, or create a new one");
        y += k.primH + k.gap; d += 30;

        TitleButton mp = add(new TitleButton(x, y, colW, k.primH, Text.translatable("menu.multiplayer"), Style.SECONDARY, "users",
                this::openMultiplayer).intro(intro, d, 0, sy).plane(P_STACK).glass());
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
            TitleButton rejoin = add(new TitleButton(x, y, colW, k.rowH, Text.literal("Rejoin " + name), Style.SECONDARY, "reset",
                    () -> join(name, address)).prefix("Rejoin", name).intro(intro, d, 0, sy).plane(P_STACK));
            if (e != null) rejoin.favicon(e::favicon).trailing(e::shortStatus, e::dot);
            rejoin.tip("Join " + address + " again");
            if (mpDisabled != null) rejoin.active = false;
            y += k.rowH + k.gap; d += 30;
        }
        y += k.gap;

        // The utility tiles: Evade Menu, Clips, (Mods), Options.
        int n = mods ? 4 : 3;
        int tw = (colW - (n - 1) * k.gap) / n;
        int extra = colW - (tw * n + (n - 1) * k.gap);
        int tx = x;
        List<TitleButton> tiles = new ArrayList<>(4);
        tiles.add(new TitleButton(0, y, 0, k.tileH, Text.literal("Evade Menu"), Style.TILE, "evade",
                () -> client.setScreen(EvadeMenu.open(null, this))).tip("Mods, HUD, profiles and settings of Evade"));
        tiles.add(new TitleButton(0, y, 0, k.tileH, Text.literal("Evade Clips"), Style.TILE, "clips", this::openClips)
                .tip("Open Evade Clips, or your clips folder"));
        if (mods) tiles.add(new TitleButton(0, y, 0, k.tileH, Text.literal("Mods"), Style.TILE, "mods", this::openModMenu)
                .tip("Every mod installed, with its own settings"));
        tiles.add(new TitleButton(0, y, 0, k.tileH, Text.translatable("menu.options"), Style.TILE, "settings",
                () -> client.setScreen(new OptionsScreen(this, client.options))).tip("Minecraft's video, sound and control settings"));
        for (int i = 0; i < tiles.size(); i++) {
            TitleButton t = tiles.get(i);
            int w = tw + (i < extra ? 1 : 0);
            t.setX(tx);
            t.setWidth(w);
            add(t.intro(intro, d + i * 24, 0, sy).plane(P_STACK));
            tx += w + k.gap;
        }
        y += k.tileH + k.gap;
        d += 30;

        Text quitText = Text.translatable("menu.quit");
        int qw = Math.min(colW, TitleArt.width(quitText.getString(), Role.STRONG) + 14 + 7 + 2 * Math.round(k.quitH * 0.5f));
        add(new TitleButton(x + (colW - qw) / 2, y, qw, k.quitH, quitText, Style.GHOST, "power", () -> client.scheduleStop())
                .centered(true).danger().intro(intro, d + 60, 0, sy * 0.5f).plane(P_STACK));
        colBottom = y + k.quitH;

        // ---- side cards, or (tall narrow windows) the same things as chips under the column
        if (wide) addCardWidgets(recent, mpDisabled);
        else if (chips) addChips(recent, mpDisabled, colBottom + CHIP_GAP, d + 90);

        // ---- footer: language, accessibility, wardrobe, version, copyright (24 px hit targets)
        int fb = 24, fy = footerCy - fb / 2, fx = (wide ? margin : 8) - 4;
        add(new TitleButton(fx, fy, fb, fb, Text.translatable("options.language"), Style.ICON, "server",
                () -> client.setScreen(new LanguageOptionsScreen(this, client.options, client.getLanguageManager())))
                .intro(intro, 260, 0, 4)).tip(Text.translatable("options.language"));
        fx += fb;
        add(new TitleButton(fx, fy, fb, fb, Text.translatable("options.accessibility"), Style.ICON, "access",
                () -> client.setScreen(new AccessibilityOptionsScreen(this, client.options)))
                .intro(intro, 280, 0, 4)).tip(Text.translatable("options.accessibility"));
        fx += fb;
        if (WardrobeTeaser.available()) {
            add(new TitleButton(fx, fy, fb, fb, Text.literal("Wardrobe"), Style.ICON, "wardrobe", this::openWardrobe)
                    .intro(intro, 300, 0, 4)).tip("Wardrobe: capes, wings, hats, pets and emotes");
            fx += fb;
        }
        versionX = fx + 8;

        // The required notice, clickable to the credits like vanilla's, in the menu's own type.
        int cw = TitleArt.width(COPYRIGHT.getString(), Role.SMALL);
        int rx = wide ? W - margin : W - 8;
        add(new TitleButton(rx - cw, footerCy - 5, cw, 10, COPYRIGHT, Style.LINK, null,
                () -> client.setScreen(new CreditsAndAttributionScreen(this))).intro(intro, 260, 0, 4))
                .tip("Credits and attribution");

        // The client's own version line is named as such ("Evade Client"), so it never reads as the launcher's.
        versionText = "Minecraft " + SharedConstants.getGameVersion().name() + "  ·  " + EvadeClient.NAME + " Client " + EvadeClient.VERSION;
        showVersion = (mod == null || mod.showVersion.get())
                && versionX + TitleArt.width(versionText, Role.SMALL) + 10 < rx - cw;
    }

    /** "3 friends on" for the Multiplayer button, or nothing when none are. */
    private static String friendsNote() {
        int n = FriendsStrip.onlineCount();
        return n == 0 ? "" : n + (n == 1 ? " friend on" : " friends on");
    }

    private <T extends ClickableWidget> T add(T w) {
        return addDrawableChild(w);
    }

    /** Control sizes for this screen height (design px). */
    private record Metrics(int primH, int rowH, int tileH, int quitH, int gap, int logoGap, int buttons) {}

    private Metrics metrics(boolean rejoin) {
        compact = H < 330;
        int primH, rowH, tileH, quitH, gap, logoGap;
        if (H < 236) { primH = 22; rowH = 20; tileH = 30; quitH = 16; gap = 3; logoGap = 8; }
        else if (compact) { primH = 28; rowH = 24; tileH = 36; quitH = 18; gap = 5; logoGap = 12; }
        else if (H >= 500) { primH = 40; rowH = 30; tileH = 54; quitH = 24; gap = 8; logoGap = 30; }
        else { primH = Tokens.H_XL; rowH = Tokens.H_LG; tileH = 46; quitH = 22; gap = 7; logoGap = 26; }
        int buttons = 2 * primH + gap + (rejoin ? gap + rowH : 0) + gap + gap + tileH + gap + quitH;
        return new Metrics(primH, rowH, tileH, quitH, gap, logoGap, buttons);
    }

    /**
     * Works out where everything goes for this window size (design px). The centre stack (logo to Quit) is the
     * anchor: on wide screens both side columns start at the logo's cap line (the top of the "E") and end on Quit's
     * baseline, their cards sharing that height (left: the account, then What's new filling the rest; right: Your
     * Look filling, then Continue playing). Tall narrow windows add a row of chips under the stack instead.
     */
    private Metrics layout(TitleScreenModule mod, boolean rejoin, boolean mods) {
        margin = Math.round(Math.max(14, Math.min(64, W * 0.045f)));
        int cardW = Math.round(Math.max(172, Math.min(252, W * 0.228f)));
        int bw = Math.round(Math.max(216, Math.min(300, W * 0.28f)));
        boolean panels = mod == null || mod.sidePanels.get();
        int railRoom = (W - bw) / 2 - margin - 20;
        wide = panels && H >= 250 && railRoom >= cardW;
        chips = !wide && panels && H >= 420 && H >= W * 1.2f;
        Metrics k = metrics(rejoin);

        footerCy = H - 15;
        int bottom = H - 34;
        markSize = H < 236 ? 22 : Math.round(Math.max(26, Math.min(76, H * 0.125f)));
        tagline = !compact;
        int chipsH = chips ? CHIP_GAP + 2 * CHIP_H + 6 : 0;
        int block = markSize + (tagline ? 14 : 0) + k.logoGap + k.buttons + chipsH;
        int topBar = 24;
        int top = bottom - topBar >= block ? topBar : 8;

        colW = wide ? bw : Math.min(260, W - 32);
        colX = (W - colW) / 2;
        int blockTop = top + Math.max(0, Math.round((bottom - top - block) * 0.48f));
        logoY = blockTop;
        logoX = (W - TitleArt.lockupWidth(markSize)) / 2;

        accountY = serversY = newsY = teaserY = -1;
        friends = false;
        newsLines.clear();
        newsPoints.clear();
        teaserLines.clear();
        if (!wide) return k;
        cardsW = Math.min(cardW, railRoom);
        leftX = margin;
        rightX = W - margin - cardsW;
        // One top line and one baseline for both columns: the logo's cap line and Quit's bottom.
        int capY = logoY + Math.round(markSize * (80f / 512f));
        int baseY = logoY + markSize + (tagline ? 14 : 0) + k.logoGap + k.buttons;
        int avail = baseY - capY;

        // Left: the account (80) and What's new taking the rest.
        friends = (mod == null || mod.friendsOnline.get()) && FriendsStrip.available();
        accountH = Math.min(80, Math.max(56, avail / 3));
        accountY = capY;
        int newsAvail = avail - accountH - CARD_GAP;
        wrap(WhatsNew.HEADLINE, cardsW - 28, Role.STRONG, newsLines, 2);
        int newsMin = 34 + newsLines.size() * 12 + 30;
        if (newsAvail >= newsMin) {
            newsY = accountY + accountH + CARD_GAP;
            newsH = newsAvail;
            // As many highlights as fit between the headline and the link.
            int room = newsH - newsMin - 4;
            for (String p : WhatsNew.POINTS) {
                List<String> pl = new ArrayList<>(2);
                wrap(p, cardsW - 28 - 10, Role.SMALL, pl, 2);
                int ph = pl.size() * 10 + 5;
                if (ph > room) break;
                newsPoints.add(pl);
                room -= ph;
            }
        }

        // Right: Your Look taking the rest, then Continue playing (at least 110).
        int nServers = RecentServers.get().entries().size();
        serversH = Math.max(110, 34 + (nServers == 0 ? 2 * 26 + 4 + 12 + 10 + 24 : nServers * 30) + 12);
        teaserH = avail - serversH - CARD_GAP;
        boolean teaser = (mod == null || mod.cosmeticsPreview.get()) && WardrobeTeaser.available() && teaserH >= 100;
        if (teaser) {
            teaserY = capY;
            serversY = teaserY + teaserH + CARD_GAP;
            // The figure fills 85% of the card's height on a lit floor, left; the text and the button on the right.
            int figH = Math.round(teaserH * 0.85f);
            int figW = Math.round(figH * 0.5f);
            figX1 = rightX + 12;
            figX2 = figX1 + figW;
            figY2 = teaserY + teaserH - Math.round(teaserH * 0.07f);
            figY1 = figY2 - figH;
            wrap(WardrobeTeaser.summary(), rightX + cardsW - 14 - (figX2 + 12), Role.STRONG, teaserLines, 2);
        } else {
            serversY = capY;
            serversH = Math.max(serversH, Math.min(avail, 150));
        }

        // The account card's text.
        int hour = LocalTime.now().getHour();
        greeting = hour < 5 ? "Good night" : hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
        playerName = TitleArt.ellipsize(client.getSession().getUsername(), cardsW - 70, Role.STRONG);
        accountNote = client.getSession().getXuid().isPresent() ? "Microsoft account" : "Offline profile";
        return k;
    }

    private void addCardWidgets(RecentServers recent, Text mpDisabled) {
        int x = rightX, w = cardsW;
        double d = 140;
        if (accountY >= 0 && friends) {
            add(new FriendsStrip(leftX + 6, accountY + accountH - FRIENDS_H - 2, w - 12, FRIENDS_H - 4, this::openFriends, intro, d + 40)
                    .plane(P_CARDS)).tip("Open Friends in the Evade menu");
        }
        if (accountY >= 0) d += 45;
        if (teaserY >= 0) {
            int bx = figX2 + 12, bw = x + w - 14 - bx, bh = 24;
            add(new TitleButton(bx, teaserY + teaserH - 12 - bh, bw, bh, Text.literal("Wardrobe"), Style.SECONDARY, "wardrobe",
                    this::openWardrobe).centered(true).onCard().intro(intro, d + 30, 12, 0).plane(P_CARDS))
                    .tip("Capes, wings, hats, pets and emotes");
            d += 45;
        }
        // Continue playing: the server rows and a link to the full list.
        String all = "All servers";
        int lw = TitleArt.width(all, Role.SMALL) + 10;
        if (14 + TitleArt.capsWidth("Continue playing", Role.CAPS, 1.0f) + 10 + lw + 14 > w) {
            all = "All"; // a narrow rail: the header keeps its room
            lw = TitleArt.width(all, Role.SMALL) + 10;
        }
        TitleButton allLink = add(new TitleButton(x + w - 14 - lw, serversY + 12, lw, 10, Text.literal(all), Style.LINK, "chevron_r",
                this::openMultiplayer).onCard().intro(intro, d, 12, 0).plane(P_CARDS));
        allLink.tip(mpDisabled != null ? mpDisabled : Text.literal("Your full server list"));
        if (mpDisabled != null) allLink.active = false;
        List<RecentServers.Entry> entries = recent.entries();
        int ry = serversY + 34;
        double rd = d + 20;
        for (RecentServers.Entry e : entries) {
            ServerRow row = add(new ServerRow(x + 6, ry, w - 12, 28, e, this::join, intro, rd).plane(P_CARDS));
            if (mpDisabled != null) {
                row.active = false;
                row.tip(mpDisabled.getString());
            } else {
                row.tip("Join " + e.info.address);
            }
            ry += 30;
            rd += 25;
        }
        if (entries.isEmpty()) {
            // The empty state: a ghost list (drawn with the card) and one action.
            int bh = 24;
            TitleButton a = add(new TitleButton(x + 14, serversY + serversH - 12 - bh, w - 28, bh, Text.literal("Add a server"),
                    Style.SECONDARY, "plus", this::openMultiplayer).centered(true).onCard().intro(intro, rd, 12, 0).plane(P_CARDS));
            a.tip("Open your server list to add one");
            if (mpDisabled != null) a.active = false;
        }
        d += 45;
        if (newsY >= 0) {
            String more = "Read the changelog";
            int mw = TitleArt.width(more, Role.SMALL) + 12;
            add(new TitleButton(leftX + 14, newsY + newsH - 22, mw, 10, Text.literal(more), Style.LINK, "external",
                    () -> ConfirmLinkScreen.open(this, WhatsNew.URL)).onCard().intro(intro, d + 20, -12, 0).plane(P_CARDS))
                    .tip("Everything new in " + WhatsNew.VERSION + ", on evadeclient.com");
        }
    }

    /**
     * Tall narrow windows (a phone-shaped window): the side cards collapse into chips under the stack, in two
     * centred rows: your profile (opens Friends), what's new (the changelog), the Wardrobe and your last server.
     */
    private void addChips(RecentServers recent, Text mpDisabled, int y, double d) {
        List<TitleButton> row = new ArrayList<>(4);
        String name = TitleArt.ellipsize(client.getSession().getUsername(), 90, Role.LABEL);
        row.add(new TitleButton(0, 0, 0, CHIP_H, Text.literal(name), Style.CHIP, "profiles", this::openFriends)
                .tip("Friends and your profile"));
        row.add(new TitleButton(0, 0, 0, CHIP_H, Text.literal("What's new " + WhatsNew.VERSION), Style.CHIP, "star",
                () -> ConfirmLinkScreen.open(this, WhatsNew.URL)).tip(WhatsNew.HEADLINE));
        if (WardrobeTeaser.available()) row.add(new TitleButton(0, 0, 0, CHIP_H, Text.literal("Wardrobe"), Style.CHIP, "wardrobe",
                this::openWardrobe).tip("Capes, wings, hats, pets and emotes"));
        List<RecentServers.Entry> entries = recent.entries();
        if (!entries.isEmpty()) {
            RecentServers.Entry e = entries.get(0);
            TitleButton s = new TitleButton(0, 0, 0, CHIP_H, Text.literal(TitleArt.ellipsize(e.name(), 90, Role.LABEL)), Style.CHIP, "server",
                    () -> join(e)).tip("Join " + e.info.address);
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
    public boolean mouseClicked(Click click, boolean doubled) {
        if (intro.full() && intro.skip()) return true;
        Click c = scaled(click);
        if (teaserY >= 0 && c.button() == 0 && c.x() >= figX1 && c.x() < figX2 && c.y() >= figY1 && c.y() < figY2) {
            openWardrobe();
            return true;
        }
        return super.mouseClicked(c, doubled);
    }

    @Override
    public boolean mouseReleased(Click click) {
        return super.mouseReleased(scaled(click));
    }

    @Override
    public boolean mouseDragged(Click click, double offsetX, double offsetY) {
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
    public boolean keyPressed(KeyInput input) {
        keyboardUsed = true;
        if (intro.full() && intro.skip() && (input.isEscape() || input.isEnterOrSpace())) return true;
        return super.keyPressed(input);
    }

    // ------------------------------------------------------------------ actions

    private Text multiplayerDisabledText() {
        if (client.isMultiplayerEnabled()) return null;
        if (client.isUsernameBanned()) return Text.translatable("title.multiplayer.disabled.banned.name");
        var ban = client.getMultiplayerBanDetails();
        if (ban != null) {
            return ban.expires() != null ? Text.translatable("title.multiplayer.disabled.banned.temporary")
                    : Text.translatable("title.multiplayer.disabled.banned.permanent");
        }
        return Text.translatable("title.multiplayer.disabled");
    }

    private void openMultiplayer() {
        client.setScreen(client.options.skipMultiplayerWarning ? new MultiplayerScreen(this) : new MultiplayerWarningScreen(this));
    }

    private void openWardrobe() {
        client.setScreen(new net.evadeclient.cosmetics.WardrobeScreen(this));
    }

    /** The Evade menu on its Friends page; closing it comes back here. */
    private void openFriends() {
        EvadeMenu.openFriendsForTest(0); // jumps the menu's page (the hook is public; it isn't test-only in effect)
        client.setScreen(EvadeMenu.open(null, this));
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
                client.setScreen(s);
                return;
            }
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            EvadeClient.LOG.warn("Couldn't open Mod Menu's mod list", e);
        }
        Notifications.push("Title Screen", "Couldn't open the mod list", false);
    }

    private void join(RecentServers.Entry e) {
        join(e.name(), e.info.address);
    }

    /**
     * Connects to a server, with its server list entry (and resource pack choice) when it has one. Until the
     * multiplayer warning has been accepted it shows that first, as the Multiplayer button does.
     */
    private void join(String name, String address) {
        if (!client.isMultiplayerEnabled()) return;
        if (!client.options.skipMultiplayerWarning) {
            client.setScreen(new MultiplayerWarningScreen(this));
            return;
        }
        ServerInfo info = null;
        try {
            ServerList list = new ServerList(client);
            list.loadFile();
            info = list.get(address);
        } catch (RuntimeException e) {
            EvadeClient.LOG.warn("Title Screen couldn't read the server list", e);
        }
        if (info == null) info = new ServerInfo(name, address, ServerInfo.ServerType.OTHER);
        ConnectScreen.connect(new MultiplayerScreen(this), client, ServerAddress.parse(address), info, false, null);
    }

    // ------------------------------------------------------------------ the loading screen's hand-over

    /** Whether Evade's loading screen is over this menu now (it may be flying its logo into ours). */
    private boolean underSplash() {
        return client != null && client.getOverlay() instanceof SplashOverlay;
    }

    /**
     * Where this menu's logo mark sits, in device pixels: {x, y, mark size, design px per unit (device)} and its
     * design mark size in [4]. False before the first layout. The loading screen flies its logo here.
     */
    public boolean logoSlot(float[] out) {
        if (client == null || markSize <= 0 || W <= 0) return false;
        float k = zoom * (float) Math.max(1, client.getWindow().getScaleFactor());
        out[0] = logoX * k;
        out[1] = logoY * k;
        out[2] = markSize * k;
        out[3] = k;
        out[4] = markSize;
        return true;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void renderBackground(DrawContext ctx, int mouseX, int mouseY, float delta) {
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
            if (layer(L_PANORAMA)) SCENE.panorama(ctx, GW, GH, motion, false);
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
                ctx.applyBlur();
            } catch (IllegalStateException ignored) {
                // Something already blurred this frame.
            }
        }
        float base = Theme.fade;
        var m = ctx.getMatrices();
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
    private void veils(DrawContext ctx, boolean panorama, boolean light, boolean shader) {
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
    private void vignette(DrawContext ctx, boolean light, boolean shader) {
        if (light) return;
        float lw = TitleArt.lockupWidth(markSize);
        float cx = logoX + lw / 2f + TitleScene.planeX(P_LOGO), cy = logoY + markSize * 0.55f + TitleScene.planeY(P_LOGO);
        if (shader) {
            TitleArt.pool(ctx, cx, cy, lw * 0.70f, markSize * 1.6f, Theme.alpha(Tokens.N0, 0.55f));
            int floorTop = Math.round(H * 0.66f);
            UiShape.shape(0, floorTop, W, H).vertical(0x00000000, Theme.alpha(Tokens.N0, 0.50f)).draw(ctx);
            UiShape.shape(0, 0, W, Math.round(H * 0.24f)).vertical(Theme.alpha(0xFF04070E, 0.50f), 0x0004070E).draw(ctx);
            return;
        }
        // Classic / no shader: the texture vignette and a dark pool behind the logo.
        TitleArt.vignette(ctx, W, H, 0x90000000);
        TitleArt.glow(ctx, Math.round(cx), Math.round(cy), Math.round(lw * 1.5f), Math.round(markSize * 3.2f), 0x8C000000);
    }

    /**
     * The only light on the stage (Full): a warm red under-light rising from below the centre, the logo's slow
     * breathing halo and a faint rim of red along the floor of the centre stack, all additive and dithered.
     */
    private void glows(DrawContext ctx, boolean motion, boolean shader) {
        double t = Intro.now() / 1000.0;
        float breathe = motion ? 0.5f + 0.5f * (float) Math.sin(t * Math.PI * 2 / 7.0) : 0.5f;
        float in = Math.max(intro.p(0, 900), handed ? 1f : 0f);
        float lw = TitleArt.lockupWidth(markSize);
        float cx = logoX + lw / 2f + TitleScene.planeX(P_LOGO);
        float cy = logoY + markSize / 2f + TitleScene.planeY(P_LOGO);
        int red = Tokens.A600;
        TitleArt.softGlow(ctx, cx - lw * 0.18f, cy, lw * 0.62f, markSize * 1.45f, Theme.alpha(red, (0.22f + 0.05f * breathe) * in));
        // The warm under-light (spec 7.1): the world is lit from below the stage, so the panorama reads, not murk.
        TitleArt.softGlow(ctx, W / 2f, H * 1.02f, W * 0.70f, H * 0.50f, Theme.alpha(red, (0.24f + 0.04f * (1f - breathe)) * in));
        TitleArt.softGlow(ctx, W / 2f, colBottom + 26, colW * 0.9f, 34, Theme.alpha(Tokens.A500, 0.10f * in));
    }

    @Override
    public void render(DrawContext ctx, int mouseX, int mouseY, float delta) {
        long t0 = System.nanoTime();
        TitleArt.zoom(zoom);
        boolean splash = underSplash();
        boolean flying = splash && EvadeSplash.flying();
        if (!begun && (client.getOverlay() == null || EvadeSplash.handingOver())) {
            intro.begin(Motion.level() != Motion.Level.OFF);
            begun = true;
            handed = flying || EvadeSplash.handingOver() && EvadeSplash.flies();
        }
        int mx = Math.floorDiv(mouseX, zoom), my = Math.floorDiv(mouseY, zoom);
        var m = ctx.getMatrices();
        m.pushMatrix();
        try {
            m.scale(zoom, zoom);
            if (!flying) drawLogo(ctx);
            if (wide && layer(L_CARDS)) drawCards(ctx, mx, my);
            cost(t0);
            super.render(ctx, mx, my, delta);
            t0 = System.nanoTime();
            float c = intro.p(260, 320);
            if (showVersion && c > 0.01f) {
                float base = Theme.fade;
                Theme.fade = c;
                TitleArt.textMid(ctx, versionText, versionX, footerCy, Tokens.N600, Role.SMALL);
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
    private void drawTooltip(DrawContext ctx, boolean splash) {
        double now = Intro.now();
        if (splash || !intro.done()) { tipFor = null; tipShown = null; return; }
        ClickableWidget target = null;
        boolean keyboard = keyboardUsed && client.getNavigationType().isKeyboard();
        for (var child : children()) {
            if (!(child instanceof ClickableWidget w) || !(child instanceof TitleTip t) || t.tip() == null || !w.visible) continue;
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

    private void tooltipFor(DrawContext ctx, ClickableWidget w, float a) {
        List<int[]> avoid = new ArrayList<>(16);
        int heavy = 6;
        if (accountY >= 0) avoid.add(new int[]{leftX, accountY, leftX + cardsW, accountY + accountH, heavy});
        if (newsY >= 0) avoid.add(new int[]{leftX, newsY, leftX + cardsW, newsY + newsH, heavy});
        if (teaserY >= 0) avoid.add(new int[]{rightX, teaserY, rightX + cardsW, teaserY + teaserH, heavy});
        if (serversY >= 0) avoid.add(new int[]{rightX, serversY, rightX + cardsW, serversY + serversH, heavy});
        int lw = TitleArt.lockupWidth(markSize);
        avoid.add(new int[]{logoX, logoY, logoX + lw, logoY + markSize + (tagline ? 14 : 0), heavy});
        for (var child : children()) {
            if (child == w || !(child instanceof ClickableWidget o) || !o.visible) continue;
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
     * tagline fades up, then a light sweeps once across. A replay (coming back) is a quick fade. Handed over by the
     * loading screen, it is simply there.
     */
    private void drawLogo(DrawContext ctx) {
        float in = handed ? 1f : intro.p(0, 520);
        if (in <= 0.001f) return;
        boolean moves = intro.moves() && !handed;
        float base = Theme.fade;
        var m = ctx.getMatrices();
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
            if (tagline) {
                String tl = "Your game, sharper";
                int tx = logoX + (lw - TitleArt.capsWidth(tl, Role.CAPS_SM, 2.2f)) / 2;
                int ty = logoY + markSize + 3;
                Theme.fade = intro.p(380, 460);
                TitleArt.caps(ctx, tl, tx, ty, Tokens.N700, Role.CAPS_SM, 2.2f);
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
    private void sweep(DrawContext ctx) {
        if (!intro.full()) return;
        double t = intro.elapsed() - 760;
        if (t < 0 || t > 900) return;
        float p = Motion.cubicOut((float) (t / 900));
        int lw = TitleArt.lockupWidth(markSize);
        int band = Math.max(12, markSize);
        int cx = logoX - band + Math.round((lw + 2 * band) * p);
        float fadeOut = 1f - Math.max(0f, (float) (t - 600) / 300f);
        float base = Theme.fade;
        var m = ctx.getMatrices();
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

    private void drawCards(DrawContext ctx, int mx, int my) {
        int x = rightX, l = leftX, w = cardsW;
        double d = 140;
        if (accountY >= 0) {
            float in = card(ctx, l, accountY, w, accountH, d, mx, my);
            if (in > 0) drawAccount(ctx, l, accountY, w, in);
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
                if (RecentServers.get().entries().isEmpty()) ghostRows(ctx, x + 14, serversY + 36, w - 28);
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

    /** What's new: the version badge, the headline, as many highlights as fit, the date by the changelog link. */
    private void drawNews(DrawContext ctx, int l, int y, int w) {
        header(ctx, "What's new", l + 14, y, l + w - 10);
        // The version as a small accent badge (red400 on a deep red tint; Classic: a vanilla slot).
        int pw = TitleArt.width(WhatsNew.VERSION, Role.SMALL) + 12;
        int px2 = l + w - 14, px1 = px2 - pw;
        if (TitleArt.classic()) TitleArt.slot(ctx, px1, y + 9, px2, y + 23);
        else if (TitleArt.gpu()) UiShape.shape(px1, y + 9, px2, y + 23).pill().fill(Theme.alpha(Tokens.A900, 0.55f))
                .border(Theme.alpha(Tokens.A500, 0.35f), 1).draw(ctx);
        else Theme.pill(ctx, px1, y + 9, px2, y + 23, Theme.alpha(Theme.RED, 0.22f));
        TitleArt.textMid(ctx, WhatsNew.VERSION, px1 + 6, y + 16f, TitleArt.classic() ? 0xFFFFFFFF : Tokens.A400, Role.SMALL);
        int ly = y + 36;
        for (String line : newsLines) {
            TitleArt.text(ctx, line, l + 14, ly, TitleArt.ink(Tokens.N950), Role.STRONG);
            ly += 12;
        }
        ly += 5;
        for (List<String> point : newsPoints) {
            // A short slanted red tick (the Evade motif) instead of a bullet.
            TitleButton.slant(ctx, l + 15, ly + 2.5f, l + 17, ly + 7.5f, Theme.alpha(Tokens.A500, 0.9f));
            for (String pl : point) {
                TitleArt.text(ctx, pl, l + 24, ly, TitleArt.ink(Tokens.N800), Role.SMALL);
                ly += 10;
            }
            ly += 5;
        }
        int dw = TitleArt.width(WhatsNew.DATE, Role.SMALL);
        TitleArt.textMid(ctx, WhatsNew.DATE, l + w - 14 - dw, y + newsH - 17f, TitleArt.ink(Tokens.N600), Role.SMALL);
    }

    /** The empty "Continue playing": two ghost rows (a favicon square and two bars each), so the card shows its shape. */
    private static void ghostRows(DrawContext ctx, int x, int y, int w) {
        for (int i = 0; i < 2; i++) {
            float a = i == 0 ? 0.5f : 0.32f;
            int ry = y + i * 26;
            int c = TitleArt.classic() ? Theme.alpha(0xFF8B8B8B, a) : Theme.alpha(0xFFFFFFFF, 0.13f * a);
            rect(ctx, x, ry, x + 18, ry + 18, 3, c);
            rect(ctx, x + 26, ry + 2, x + 26 + Math.round((w - 26) * (i == 0 ? 0.62f : 0.48f)), ry + 8, 3, c);
            rect(ctx, x + 26, ry + 12, x + 26 + Math.round((w - 26) * (i == 0 ? 0.40f : 0.30f)), ry + 16, 2, c);
        }
        TitleArt.textMid(ctx, "Servers you join show up here.", x, y + 2 * 26 + 6, TitleArt.ink(Tokens.N700), Role.SMALL);
    }

    private static void rect(DrawContext ctx, float x1, float y1, float x2, float y2, float r, int color) {
        if (TitleArt.gpu()) UiShape.shape(x1, y1, x2, y2).radius(r).fill(color).draw(ctx);
        else Theme.round(ctx, Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2), color, Math.round(r));
    }

    /** A card's header from x1 to x2: tracked caps in n700 and a fading hairline under it. */
    private static void header(DrawContext ctx, String title, int x1, int y, int x2) {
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
    private float card(DrawContext ctx, int x, int y, int w, int h, double delay, int mx, int my) {
        float in = intro.p(delay, 380);
        if (in <= 0.001f) return 0f;
        float base = Theme.fade;
        var m = ctx.getMatrices();
        m.pushMatrix();
        try {
            Theme.fade = in;
            plane(ctx);
            if (intro.moves()) m.translate(Theme.snap(ctx, slide(x) * (1f - in)), 0);
            boolean over = mx >= x && mx < x + w && my >= y && my < y + h;
            if (TitleArt.classic()) {
                TitleArt.bevel(ctx, x, y, x + w, y + h, TitleArt.C_CHROME, 0xFFFFFFFF, TitleArt.C_DARK, true, false);
            } else if (net.evadeclient.render.ui.Glass.on() && TitleArt.gpu() && !TitleScreenModule.lightEffects()) {
                // (Light effects: the plain surface below; glass is a Full-effects material on the title.)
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
    private static void plane(DrawContext ctx) {
        ctx.getMatrices().translate(Theme.snap(ctx, TitleScene.planeX(P_CARDS)), Theme.snap(ctx, TitleScene.planeY(P_CARDS)));
    }

    /** Cards slide in from their own side: the left rail from the left, the right rail from the right. */
    private float slide(int x) {
        return x < W / 2 ? -12f : 12f;
    }

    /** Starts drawing a card's contents at intro progress {@code in} (fade and slide); returns the fade to restore. */
    private float beginCard(DrawContext ctx, int x, float in) {
        float base = Theme.fade;
        ctx.getMatrices().pushMatrix();
        Theme.fade = base * in;
        plane(ctx);
        if (intro.moves()) ctx.getMatrices().translate(Theme.snap(ctx, slide(x) * (1f - in)), 0);
        return base;
    }

    private void endCard(DrawContext ctx, float base) {
        Theme.fade = base;
        ctx.getMatrices().popMatrix();
    }

    /** The account card (80 px): your face, the greeting, your name and account; the friends strip along its foot. */
    private void drawAccount(DrawContext ctx, int x, int y, int w, float in) {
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
            if (skin != null) PlayerSkinDrawer.draw(ctx, skin.get(), fx, fy, fs, Theme.fa(0xFFFFFFFF));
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

    private static void dot(DrawContext ctx, float cx, float cy, float d, int color) {
        if (TitleArt.gpu()) UiShape.shape(cx - d / 2, cy - d / 2, cx + d / 2, cy + d / 2).radius(d / 2).fill(color).draw(ctx);
        else Theme.disc(ctx, Math.round(cx - d / 2), Math.round(cy - d / 2), Math.round(d), color);
    }

    /**
     * Your Look: you, filling 85% of the card's height, turning on a lit floor (the hero of the card), with the header,
     * a line about what you wear and the Wardrobe button beside you.
     */
    private void drawTeaser(DrawContext ctx, int x, int y, int w, float in) {
        float base = beginCard(ctx, x, in);
        int tx = figX2 + 12;
        try {
            header(ctx, "Your look", tx, y, x + w - 10);
            int ty = y + 36;
            for (String line : teaserLines) {
                TitleArt.text(ctx, line, tx, ty, TitleArt.ink(Tokens.N950), Role.STRONG);
                ty += 12;
            }
            String sub = TitleArt.ellipsize("Click to try things on", x + w - 14 - tx, Role.SMALL);
            TitleArt.text(ctx, sub, tx, ty + 3, TitleArt.ink(Tokens.N700), Role.SMALL);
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
                var m = ctx.getMatrices();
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
        out.put("logo", new int[]{logoX * z, logoY * z, (logoX + TitleArt.lockupWidth(markSize)) * z, (logoY + markSize + (tagline ? 14 : 0)) * z});
        if (accountY >= 0) out.put("card:account", new int[]{leftX * z, accountY * z, (leftX + cardsW) * z, (accountY + accountH) * z});
        if (newsY >= 0) out.put("card:news", new int[]{leftX * z, newsY * z, (leftX + cardsW) * z, (newsY + newsH) * z});
        if (teaserY >= 0) out.put("card:teaser", new int[]{rightX * z, teaserY * z, (rightX + cardsW) * z, (teaserY + teaserH) * z});
        if (serversY >= 0) out.put("card:servers", new int[]{rightX * z, serversY * z, (rightX + cardsW) * z, (serversY + serversH) * z});
        int i = 0;
        for (var child : children()) {
            if (child instanceof ClickableWidget w) {
                out.put("w" + (i++) + ":" + w.getMessage().getString(), new int[]{w.getX() * z, w.getY() * z,
                        (w.getX() + w.getWidth()) * z, (w.getY() + w.getHeight()) * z});
            }
        }
        return out;
    }
}

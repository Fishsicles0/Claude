package net.evadeclient.installer;

import javax.imageio.ImageIO;
import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * The Evade Launcher's window, painted by hand in the client's black and red look: a sidebar with four pages (Home,
 * Instances, Mods, Settings). All state lives in plain fields that {@link LauncherApp} fills in and the actions it
 * implements; the screenshot mode fills them with sample data instead.
 */
public final class LauncherView extends JPanel {
    public static final int W = 1280, H = 720;
    /** The sidebar's width, and the content area right of it. */
    static final int RAIL = 200, CX = RAIL + 24, CW = W - CX - 24;

    enum Page { HOME, INSTANCES, VERSIONS, MODS, COSMETICS, CLIPS, GAME, SETTINGS }

    /** Something the launcher told the player (the bell lists them). */
    record Notice(String title, String body, long at, boolean error) {}

    /** Where Play is: updating the instance, opening the Minecraft Launcher, waiting for the player there, or stuck. */
    enum Play { IDLE, UPDATING, LAUNCHING, LAUNCHED, NO_LAUNCHER, ERROR }

    // palette: the Obsidian tokens (see Obsidian; mirrors the in-game client's util/Tokens)
    static final Color BG = Obsidian.N100, CARD = Obsidian.N200, CARD_2 = Obsidian.N250,
            BORDER = Obsidian.N350, RED = Obsidian.RED600, RED_HI = Obsidian.RED400,
            TEXT = Obsidian.N950, DIM = Obsidian.N800, FAINT = Obsidian.N700 /* 5.7:1 on cards */, OK = Obsidian.OK,
            AMBER = Obsidian.WARN, FIELD = Obsidian.N150,
            /** the rail's panel, page hairlines, and panels raised over the page */
            RAIL_BG = Obsidian.N50, HAIRLINE = Obsidian.white(.07f), RAISED = Obsidian.N250;

    /** What the launcher does when the player clicks; {@link LauncherApp} implements these. */
    interface Actions {
        default void play() {}
        /** Stop the running update while it is still downloading (nothing has been changed yet). */
        default void cancelUpdate() {}
        default void setupInstall() {}
        default void retryRelease() {}
        /** Download, check and start the newer launcher the player agreed to (see SelfUpdate). */
        default void updateLauncher() {}
        default void select(Launcher.Instance i) {}
        default void createInstance(String name, String copyFrom) {}
        /** Versions page: play Minecraft {@code mc} (its instance, made first when there's none). */
        default void playVersion(String mc) {}
        default void signIn() {}
        default void cancelSignIn() {}
        default void signOut() {}
        default void rename(Launcher.Instance i, String name) {}
        default void duplicate(Launcher.Instance i) {}
        default void delete(Launcher.Instance i) {}
        default void instanceChanged(Launcher.Instance i) {}
        default void copySettings(Launcher.Instance to, String from) {}
        default void showMods(Launcher.Instance i) {}
        default void toggleMod(Mods.Entry e) {}
        default void removeMod(Mods.Entry e) {}
        default void search(String query, boolean more) {}
        default void installMod(Mods.Hit h) {}
        default void settingsChanged() {}
        default void changeMinecraftDir() {}
        default void browseJava() {}
        default void openFolder(Path p) {}
        default void openUrl(String url) {}
        default void openLauncherAgain() {}
        default void close() { System.exit(0); }
        default void saveServer(int index, String name, String address) {}
        default void removeServer(int index) {}
        default void refreshServers() {}
        default void copyText(String text) {}
        default void clipsPage(String id) {}
        default void setReplay(boolean on) {}
        default void saveClip() {}
        default void noticesSeen() {}
        default void removeLegacyClips() {}
        default void pageShown(Page p) {}
        default void manageAccount() {}
        default void takeOverClips() {}
        /** F5: reload what the page shows. */
        default void refresh(Page p) {}
        /** An instance was added outside the usual actions (imported): reload the list. */
        default void instancesChanged() {}
    }

    // ------------------------------------------------------------------ links (empty = not shown)
    static final String DISCORD = "https://evadeclient.com/discord", YOUTUBE = "", TIKTOK = ""; // the site page links the official invite

    final Font inter, interBold, interSemi, mono, monoBold;
    private final Font interDisplay;
    final Image mark, word;

    // ------------------------------------------------------------------ state (EDT only)
    Actions actions = new Actions() {};
    Page page = Page.HOME;
    /** The Mods page (installed content, Modrinth browser, worlds, modpacks); see {@link ContentPage}. */
    ContentPage content;
    /** The Cosmetics page (store front, bundles, collections, equip); see {@link CosmeticsPage}. */
    CosmeticsPage cosmetics;
    Launcher.Settings settings = new Launcher.Settings();
    List<Launcher.Instance> instances = new ArrayList<>();
    /** The instance shown on the Instances page. */
    String focusedId = Launcher.DEFAULT_ID;
    InstallerCore.Release release;
    String releaseError;
    /** When the release list was last fetched successfully (0: never), and whether the latest attempt failed. */
    long releaseCheckedAt;
    boolean releaseCheckFailed;
    List<News.Entry> news = List.of();
    String newsError;
    boolean newsLoading = true;
    /** The built-in Evade Clips (null when it couldn't start, e.g. the old separate app holds its folder). */
    net.evadeclient.clips.ui.App clips;
    /** The Clips pages, shown inside the Clips section (null until the window exists). */
    javax.swing.JComponent clipsHost;
    /** Clips is still starting (the window opens first, Clips joins it a moment later). */
    boolean clipsStarting;
    /** Opens once the window has been painted for the first time. */
    final java.util.concurrent.CountDownLatch painted = new java.util.concurrent.CountDownLatch(1);
    /** Which Clips page is open ("library", "record", "editor", "settings"). */
    String clipsPage = "library";
    /** Why Clips isn't available (shown on its page), or null. */
    String clipsNote;
    /** The old separate Evade Clips app is still installed (Settings offers to remove it). */
    boolean legacyClips;
    String version = LauncherInfo.VERSION;

    // home: player, servers, notices, slides
    String playerName;
    /** Microsoft sign-in: offered (Microsoft approved Evade's app), done, or waiting for the player in the browser. */
    boolean signInOffered, signedIn, signingIn;
    /** The last Play started the game itself, without the Minecraft Launcher. */
    boolean startedDirectly;
    String playerUuid;
    Image playerFace;
    final Map<String, ServerPing.Status> serverStatus = new HashMap<>();
    final Map<String, Image> serverIcons = new HashMap<>();
    /** Addresses being pinged now / that didn't answer. */
    final Set<String> serverPinging = new HashSet<>(), serverDown = new HashSet<>();
    final List<Notice> notices = new ArrayList<>();
    int unread;
    /** News pictures fetched from a news item's "image" (url -> picture). */
    final Map<String, Image> newsImages = new HashMap<>();
    /** Home's photos by name (loaded in the background). */
    final Map<String, Image> heroImages = new java.util.concurrent.ConcurrentHashMap<>();
    /** Open over the page: "bell", "server:<index>", or null. */
    String overlay;
    /** The old separate Evade Clips app holds Clips' folder (a banner offers to close it); while it's closing. */
    boolean clipsBlocked, clipsBusy;

    Play play = Play.IDLE;
    /** True while the first-run install runs from the Home page's setup card. */
    boolean setup;
    double progress, shownProgress;
    /** Bytes downloaded by the running install or update, for its speed line. */
    final TransferMeter meter = new TransferMeter();
    /** The launcher's own update: 0..1 while it downloads (the window becomes its update screen), negative otherwise. */
    double selfUpdate = -1;
    String selfUpdateVersion = "";

    boolean selfUpdating() { return selfUpdate >= 0 && selfUpdate <= 1; }
    String status = "", error = "";
    List<String> skipped = List.of();
    /** Which instance Play is working on (its name, for the messages). */
    String playName = "";

    // first-run options
    private final int recommendedGb = InstallerCore.recommendedMemory(), totalGb = InstallerCore.totalMemoryGb();
    private final int[] memoryChoices = InstallerCore.memoryOptions();
    int setupMemory = InstallerCore.clampMemory(recommendedGb);
    boolean setupCopy = true, setupVoice = true, setupPerf = true, setupShaders = false;

    // mods page
    boolean browse;
    List<Mods.Entry> mods = List.of();
    List<Mods.Hit> hits = List.of();
    int hitsTotal;
    boolean searching;
    String searchError;
    String lastQuery = "";
    Set<String> installedProjects = new HashSet<>();
    /** Modrinth project id -> "installing", "installed" or an error message. */
    final Map<String, String> modState = new HashMap<>();
    double modProgress;

    // overlays
    private String toast;
    private long toastAt;
    Popup popup;
    Modal modal;
    /** The game's state, logs, crashes and instance settings (GamePages paints them). */
    final GamePages game;
    /** Appearance, keyboard shortcuts, instance groups/pins/sorting, zip export/import, What's new. */
    final ViewExtras extras;
    /** Import from other launchers, drag and drop, templates, optional extras, safe mode, shortcuts, memory advice. */
    final LauncherTools tools;
    /** The Versions page (pick which Minecraft to play); see {@link VersionsPage}. */
    final VersionsPage versions;

    record Popup(String id, int x, int y, int w, List<String[]> items) {}
    record Modal(String kind, String title, String body, String confirm, Launcher.Instance target, Mods.Entry mod, int index) {
        Modal(String kind, String title, String body, String confirm, Launcher.Instance target, Mods.Entry mod) {
            this(kind, title, body, confirm, target, mod, -1);
        }
    }
    private String modalCopyFrom = null;

    /** Set when the window has per-pixel alpha (rounded, anti-aliased corners). */
    boolean roundCorners;

    // input
    final LinkedHashMap<String, Rectangle> hitMap = new LinkedHashMap<>();
    final Map<String, float[]> scroll = new HashMap<>(); // id -> {target, shown}
    private final Map<String, int[]> scrollAreas = new LinkedHashMap<>(); // id -> {x, y, w, h, contentH}
    Rectangle clip;
    String hovered;
    private Point dragFrom;
    /**
     * The whole window drawn smaller on small screens (1 = full size): everything is laid out in the 1280×720
     * design size and painted through this scale, so it stays sharp (vector shapes and text, no bitmap stretch).
     */
    float uiScale = 1f;
    /** The smallest scale used: below it text gets too small to read. */
    static final float MIN_SCALE = 0.7f;

    /** Picks the scale that fits a usable screen area of {@code w}×{@code h} (from 1 down to {@link #MIN_SCALE}). */
    static float fitScale(int w, int h) {
        float s = Math.min(1f, Math.min((w - 12) / (float) W, (h - 12) / (float) H));
        return Math.max(MIN_SCALE, s);
    }

    void setUiScale(float s) {
        uiScale = s;
        setPreferredSize(new java.awt.Dimension(Math.round(W * s), Math.round(H * s)));
        for (JTextField f : new JTextField[]{searchField, modalField, modalField2, javaField}) f.setFont(inter.deriveFont(13f * s));
        bgLayers.clear();
        revalidate();
        repaint();
    }

    /** A mouse position in design coordinates. */
    private Point logical(MouseEvent e) {
        return new Point(Math.round(e.getX() / uiScale), Math.round(e.getY() / uiScale));
    }

    private Rectangle toScreen(Rectangle r) {
        if (r == null || uiScale == 1f) return r;
        int x = Math.round(r.x * uiScale), y = Math.round(r.y * uiScale);
        return new Rectangle(x, y, Math.round((r.x + r.width) * uiScale) - x, Math.round((r.y + r.height) * uiScale) - y);
    }
    private final long start = System.currentTimeMillis();
    boolean animating;

    final JTextField searchField, modalField, modalField2, javaField;
    private boolean syncingFields;

    // cached layers
    /** The window's background at each device scale it was painted at ("scale|round" -> layer). */
    private final Map<String, BufferedImage> bgLayers = new HashMap<>();

    public LauncherView() {
        inter = font("/evade/inter-medium.ttf");
        interBold = font("/evade/inter-bold.ttf");
        Font semi = font("/evade/inter-semibold.ttf");
        interSemi = semi.getFamily().equals(Font.SANS_SERIF) ? interBold : semi;
        interDisplay = font("/evade/inter-display-bold.ttf");
        mono = font("/evade/jetbrains-mono-medium.ttf");
        monoBold = font("/evade/jetbrains-mono-bold.ttf");
        mark = image("/evade/mark.png");
        word = image("/evade/word.png");
        setPreferredSize(new java.awt.Dimension(W, H));
        setLayout(null);
        setOpaque(true);

        searchField = field("Search Modrinth for Fabric mods");
        modalField = field("Instance name");
        modalField2 = field("Address");
        javaField = field("");
        add(searchField);
        add(modalField);
        add(modalField2);
        add(javaField);
        modalField2.addActionListener(e -> confirmModal());
        Thread loader = new Thread(() -> {
            Image img = image("/evade/hero/" + photo + ".jpg");
            if (img.getWidth(null) > 1) heroImages.put(photo, img);
            SwingUtilities.invokeLater(this::repaint);
        }, "hero-images");
        loader.setDaemon(true);
        loader.start();
        content = new ContentPage(this);
        cosmetics = new CosmeticsPage(this);
        searchField.addActionListener(e -> actions.search(searchField.getText(), false));
        Timer debounce = new Timer(450, e -> {
            if (!searchField.getText().strip().equals(lastQuery.strip())) actions.search(searchField.getText(), false);
        });
        debounce.setRepeats(false);
        searchField.getDocument().addDocumentListener(onChange(() -> { if (!syncingFields) debounce.restart(); }));
        modalField.addActionListener(e -> confirmModal());
        javaField.getDocument().addDocumentListener(onChange(() -> {
            if (syncingFields) return;
            settings.javaPath = javaField.getText().strip();
            actions.settingsChanged();
        }));

        AbstractAction escape = new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                if (popup != null) popup = null;
                else if (overlay != null) overlay = null;
                else if (modal != null) { modal = null; requestFocusInWindow(); }
                else if (content != null && content.sheet != null) content.sheet = null;
                repaint();
            }
        };
        setFocusable(true);
        for (JComponent c : new JComponent[]{this, searchField, modalField, modalField2, javaField}) {
            c.getInputMap(JComponent.WHEN_FOCUSED).put(KeyStroke.getKeyStroke("ESCAPE"), "escape");
            c.getActionMap().put("escape", escape);
        }
        game = new GamePages(this);
        extras = new ViewExtras(this);
        extras.installKeys();
        tools = new LauncherTools(this);
        versions = new VersionsPage(this);

        MouseAdapter ma = new MouseAdapter() {
            @Override public void mouseMoved(MouseEvent e) {
                mouse = logical(e);
                updateHover(mouse);
            }
            @Override public void mouseExited(MouseEvent e) { mouse = null; hovered = null; setCursor(Cursor.getDefaultCursor()); repaint(); }
            @Override public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                if (e.getButton() == MouseEvent.BUTTON1) { pressed = hit(logical(e)); repaint(); }
                if (logical(e).y < 44 && hit(logical(e)) == null) dragFrom = e.getPoint();
            }
            @Override public void mouseReleased(MouseEvent e) { dragFrom = null; if (pressed != null) { pressed = null; repaint(); } }
            @Override public void mouseDragged(MouseEvent e) {
                if (dragFrom == null) return;
                Window w = SwingUtilities.getWindowAncestor(LauncherView.this);
                if (w != null) w.setLocation(e.getXOnScreen() - dragFrom.x, e.getYOnScreen() - dragFrom.y);
            }
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON1) click(hit(logical(e)));
            }
            @Override public void mouseWheelMoved(MouseWheelEvent e) { wheel(logical(e), e.getPreciseWheelRotation()); }
        };
        addMouseListener(ma);
        addMouseMotionListener(ma);
        addMouseWheelListener(ma);
        new Timer(16, e -> {
            shownProgress += (progress - shownProgress) * 0.18;
            boolean scrolling = false;
            for (float[] s : scroll.values()) {
                if (Math.abs(s[0] - s[1]) > 0.5f) { s[1] += (s[0] - s[1]) * 0.3f; scrolling = true; }
                else s[1] = s[0];
            }
            boolean busy = play == Play.UPDATING || play == Play.LAUNCHING || selfUpdating() || searching || modState.containsValue("installing");
            TaskbarProgress.sync(this, play == Play.UPDATING ? progress : play == Play.LAUNCHING ? -1 : selfUpdating() ? selfUpdate : Double.NaN, play == Play.ERROR);
            boolean showing = isShowing();
            if (LauncherTheme.reduceMotion()) { for (float[] s : scroll.values()) s[1] = s[0]; scrolling = false; }
            if (showing && (animating || scrolling || busy || toast != null || Math.abs(progress - shownProgress) > 1e-4)) repaint();
        }).start();
    }

    private JTextField field(String placeholder) {
        JTextField f = new JTextField();
        f.setOpaque(false);
        f.setBorder(new EmptyBorder(0, 0, 0, 0));
        f.setForeground(TEXT);
        f.setCaretColor(RED_HI);
        f.setSelectionColor(new Color(225, 29, 46, 110));
        f.setSelectedTextColor(Color.WHITE);
        f.setFont(inter.deriveFont(13f));
        f.putClientProperty("placeholder", placeholder);
        f.setVisible(false);
        return f;
    }

    private static DocumentListener onChange(Runnable r) {
        return new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { r.run(); }
            @Override public void removeUpdate(DocumentEvent e) { r.run(); }
            @Override public void changedUpdate(DocumentEvent e) { r.run(); }
        };
    }

    // ------------------------------------------------------------------ model helpers

    Launcher.Instance selected() {
        for (Launcher.Instance i : instances) if (i.id.equals(settings.selected)) return i;
        return instances.isEmpty() ? null : instances.get(0);
    }

    Launcher.Instance focused() {
        for (Launcher.Instance i : instances) if (i.id.equals(focusedId)) return i;
        return selected();
    }

    /** Nothing is installed anywhere yet: Home shows the guided first install. */
    boolean firstRun() {
        if (setup && play != Play.IDLE) return true;
        for (Launcher.Instance i : instances) if (i.installed != null) return false;
        return instances.size() <= 1;
    }

    void toast(String s) {
        toast = s;
        toastAt = System.currentTimeMillis();
        repaint();
    }

    void showPage(Page p) {
        page = p;
        popup = null;
        overlay = null;
        if (p == Page.MODS && selected() != null) actions.showMods(selected());
        if (p == Page.COSMETICS) cosmetics.shown();
        actions.pageShown(p);
        repaint();
    }

    // ------------------------------------------------------------------ input

    private String hit(Point p) {
        List<Map.Entry<String, Rectangle>> l = new ArrayList<>(hitMap.entrySet());
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).getValue().contains(p)) return l.get(i).getKey();
        return null;
    }

    private void updateHover(Point p) {
        String was = hovered;
        hovered = hit(p);
        if (!Objects.equals(was, hovered)) {
            hoverAt = System.currentTimeMillis();
            repaint();
            if (hovered != null) tipTimer.restart();
        }
        boolean hand = hovered != null && !hovered.startsWith("x-") && !hovered.equals("dismiss");
        setCursor(hand ? Cursor.getPredefinedCursor(Cursor.HAND_CURSOR) : Cursor.getDefaultCursor());
    }

    void wheel(Point p, double rot) {
        List<Map.Entry<String, int[]>> l = new ArrayList<>(scrollAreas.entrySet());
        for (int i = l.size() - 1; i >= 0; i--) {
            int[] a = l.get(i).getValue();
            if (!new Rectangle(a[0], a[1], a[2], a[3]).contains(p)) continue;
            float[] s = scroll.computeIfAbsent(l.get(i).getKey(), k -> new float[2]);
            s[0] = (float) Math.max(0, Math.min(Math.max(0, a[4] - a[3]), s[0] + rot * 48));
            repaint();
            return;
        }
    }

    float scrollOf(String id) {
        float[] s = scroll.get(id);
        return s == null ? 0 : s[1];
    }

    void resetScroll(String id) { scroll.remove(id); }

    void click(String id) {
        if (id == null) return;
        lastClick = id;
        lastClickAt = System.currentTimeMillis();
        Window w = SwingUtilities.getWindowAncestor(this);
        Launcher.Instance sel = selected(), foc = focused();
        if (popup != null && !id.startsWith("pop:")) {
            popup = null;
            if (id.equals("dismiss")) { repaint(); return; }
        }
        if (overlay != null && !id.startsWith("ov-") && !id.equals("close") && !id.equals("min")) {
            overlay = null;
            if (id.equals("dismiss") || id.equals("bell")) { repaint(); return; }
        }
        if (extras.click(id)) { repaint(); return; }
        if (tools.click(id)) { repaint(); return; }
        if (content.click(id)) { repaint(); return; }
        if (versions.click(id)) { repaint(); return; }
        if (cosmetics.click(id)) { repaint(); return; }
        switch (id) {
            case "close" -> { if (play != Play.UPDATING) actions.close(); }
            case "upd-cancel" -> { if (play == Play.UPDATING && updateCancellable) actions.cancelUpdate(); }
            case "upd-pause" -> { if (play == Play.UPDATING) { InstallerCore.paused = !InstallerCore.paused; repaint(); } }
            case "min" -> { if (w instanceof java.awt.Frame f) f.setState(java.awt.Frame.ICONIFIED); }
            case "nav-home" -> showPage(Page.HOME);
            case "nav-instances" -> showPage(Page.INSTANCES);
            case "nav-versions" -> { versions.focus = null; showPage(Page.VERSIONS); }
            case "nav-mods" -> showPage(Page.MODS);
            case "nav-cosmetics" -> showPage(Page.COSMETICS);
            case "nav-clips" -> showPage(Page.CLIPS);
            case "nav-game" -> showPage(Page.GAME);
            case "bell" -> { overlay = "bell"; unread = 0; actions.noticesSeen(); }
            case "ov-clear" -> { notices.clear(); unread = 0; overlay = null; actions.noticesSeen(); }
            case "servers-refresh" -> actions.refreshServers();
            case "ov-copy" -> { Launcher.Server sv = overlayServer(); if (sv != null) { actions.copyText(sv.address()); overlay = null; } }
            case "ov-edit" -> { int i = overlayIndex(); overlay = null; if (i >= 0) openServerModal(i); }
            case "ov-remove" -> { int i = overlayIndex(); overlay = null; if (i >= 0) actions.removeServer(i); }
            case "clips-replay" -> { if (clips != null) actions.setReplay(!clips.settings.replayEnabled); }
            case "clips-save" -> actions.saveClip();
            case "clips-go" -> { showPage(Page.CLIPS); actions.clipsPage("library"); }
            case "clips-legacy" -> actions.removeLegacyClips();
            case "clips-takeover" -> { if (!clipsBusy) actions.takeOverClips(); }
            case "status-pill" -> showPage(Page.CLIPS);
            case "manage-account" -> actions.manageAccount();
            case "link-site" -> actions.openUrl(InstallerCore.SITE);
            case "link-docs" -> actions.openUrl(InstallerCore.SITE + "/docs");
            case "link-changelog" -> actions.openUrl(InstallerCore.SITE + "/changelog");
            case "link-discord" -> actions.openUrl(DISCORD);
            case "play-copy-error" -> {
                try {
                    String text = "Evade Launcher " + version + " · " + (playName.isEmpty() ? "" : playName + ": ") + error;
                    java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null);
                    toast("Copied. Paste it in Discord so we can help");
                } catch (RuntimeException e) { toast("Couldn't reach the clipboard"); }
            }
            case "link-youtube" -> actions.openUrl(YOUTUBE);
            case "link-tiktok" -> actions.openUrl(TIKTOK);
            case "nav-settings" -> showPage(Page.SETTINGS);
            case "side-instance", "home-switch", "mods-instance" -> {
                List<String[]> items = new ArrayList<>();
                for (Launcher.Instance i : instances) items.add(new String[]{"pop:sel:" + i.id, i.name, i.id.equals(settings.selected) ? "✓" : ""});
                Rectangle r = hitMap.get(id);
                int pw = 240, ph = items.size() * 38 + 12;
                int px = id.equals("side-instance") ? r.x : Math.min(W - 28 - pw, r.x);
                int py = id.equals("side-instance") ? r.y - 12 - items.size() * 38 : r.y + r.height + 6;
                if (py + ph > H - 12) py = r.y - 6 - ph;
                popup = new Popup(id, px, Math.max(12, py), pw, items);
            }
            case "play" -> { if (play == Play.IDLE || play == Play.ERROR || play == Play.NO_LAUNCHER) actions.play(); }
            case "ms-signin" -> actions.signIn();
            case "ms-cancel" -> actions.cancelSignIn();
            case "account-menu" -> {
                Rectangle r = hitMap.get(id);
                popup = new Popup(id, r.x, r.y - 6 - 3 * 38 - 12, 220, new ArrayList<>(List.of(new String[]{"pop:acc-switch", "Switch account", ""},
                        new String[]{"pop:acc-manage", "Manage on minecraft.net", ""}, new String[]{"pop:acc-out", "Sign out", ""})));
            }
            case "play-again" -> actions.openLauncherAgain();
            case "play-done" -> { play = Play.IDLE; skipped = List.of(); }
            case "get-launcher" -> actions.openUrl(Launcher.GET_LAUNCHER);
            case "setup-install" -> {
                if (release != null) actions.setupInstall();
                else if (releaseError != null) actions.retryRelease();
            }
            case "setup-retry" -> actions.setupInstall();
            case "setup-back" -> { play = Play.IDLE; setup = false; error = ""; }
            case "retry-release" -> actions.retryRelease();
            case "setup-folder", "set-folder" -> actions.changeMinecraftDir();
            case "s-copy" -> setupCopy = !setupCopy;
            case "s-voice" -> setupVoice = !setupVoice;
            case "s-perf" -> setupPerf = !setupPerf;
            case "s-shaders" -> setupShaders = !setupShaders;
            case "news-all" -> actions.openUrl(InstallerCore.SITE + "/changelog");
            // instances
            case "inst-new" -> openModal(new Modal("create", "New instance", "A separate game folder with its own mods, settings and worlds, and its own profile in the Minecraft Launcher.", "Create", null, null), "");
            case "inst-use" -> { if (foc != null) actions.select(foc); }
            case "inst-rename" -> { if (foc != null) openModal(new Modal("rename", "Rename instance", "The launcher profile is renamed too.", "Rename", foc, null), foc.name); }
            case "inst-dup" -> { if (foc != null) actions.duplicate(foc); }
            case "inst-del" -> {
                if (foc != null && !foc.isDefault() && game.running(foc)) toast(foc.name + " is running. Close the game first.");
                else if (foc != null && !foc.isDefault()) openModal(new Modal("delete", "Delete " + foc.name + "?",
                        InstanceTrash.summarize(foc.dir).text(foc.name), "Delete", foc, null), null);
            }
            case "inst-folder" -> { if (foc != null) actions.openFolder(foc.dir); }
            case "inst-repair" -> {
                if (foc == null) break;
                if (game.running(foc)) { toast(foc.name + " is running. Close the game first."); break; }
                // A dirty instance reinstalls Evade's own files on the next Play: everything is downloaded again into
                // staging, checked against its SHA-512, then swapped in. Worlds, settings and the player's own mods stay.
                foc.dirty = true;
                actions.instanceChanged(foc);
                toast("Repair is set: press Play and Evade downloads its files again and checks each one");
            }
            case "inst-mods" -> { if (foc != null) { actions.select(foc); showPage(Page.MODS); } }
            case "inst-copy" -> {
                if (foc == null) break;
                List<String[]> items = new ArrayList<>();
                items.add(new String[]{"pop:copy:vanilla", "Minecraft (your normal game)", ""});
                for (Launcher.Instance i : instances) if (i != foc) items.add(new String[]{"pop:copy:" + i.id, i.name, ""});
                Rectangle r = hitMap.get(id);
                popup = new Popup(id, r.x, r.y + r.height + 6, Math.max(r.width, 260), items);
            }
            case "inst-perf" -> { if (foc != null) { foc.perf = !foc.perf; foc.dirty = true; actions.instanceChanged(foc); } }
            case "inst-shaders" -> { if (foc != null) { foc.shaders = !foc.shaders; foc.dirty = true; actions.instanceChanged(foc); } }
            case "inst-voice" -> { if (foc != null) { foc.voice = !foc.voice; foc.dirty = true; actions.instanceChanged(foc); } }
            case "inst-packs" -> { if (foc != null) { foc.packs = !foc.packs; foc.dirty = true; actions.instanceChanged(foc); } }
            case "inst-lights" -> { if (foc != null) { foc.lights = !foc.lights; foc.dirty = true; actions.instanceChanged(foc); } }
            // mods
            case "tab-installed" -> { browse = false; actions.showMods(sel); }
            case "tab-browse" -> {
                browse = true;
                if (hits.isEmpty() && !searching) actions.search(searchField.getText(), false);
            }
            case "mods-folder" -> { if (sel != null) actions.openFolder(sel.dir.resolve("mods")); }
            case "mods-more" -> { if (!searching) actions.search(lastQuery, true); }
            case "search-retry" -> actions.search(searchField.getText(), false);
            // settings
            case "set-close" -> { settings.closeOnPlay = !settings.closeOnPlay; actions.settingsChanged(); }
            case "set-updates" -> { settings.checkUpdates = !settings.checkUpdates; actions.settingsChanged(); }
            case "set-gpu" -> {
                settings.preferGpu = !settings.preferGpu;
                actions.settingsChanged();
                java.nio.file.Path mc = settings.minecraftDir();
                new Thread(settings.preferGpu ? () -> GpuPreference.apply(mc) : GpuPreference::undo, "gpu-preference").start();
            }
            case "set-replay" -> { if (clips != null) actions.setReplay(!clips.settings.replayEnabled); }
            case "set-tray" -> { if (clips != null) { clips.settings.minimizeToTray = !clips.settings.minimizeToTray; clips.settings.save(); } }
            case "java-browse" -> actions.browseJava();
            case "java-clear" -> { setJavaText(""); settings.javaPath = ""; actions.settingsChanged(); }
            case "open-mc" -> actions.openFolder(settings.minecraftDir());
            case "open-inst" -> { if (sel != null) actions.openFolder(sel.dir); }
            case "open-clips" -> actions.openFolder(clips != null ? clips.library.root() : InstallerCore.clipsDataDir());
            case "open-data" -> actions.openFolder(Launcher.dataDir());
            case "site" -> actions.openUrl(InstallerCore.SITE);
            // modal
            case "modal-ok" -> confirmModal();
            case "modal-cancel" -> modal = null;
            case "modal-copy" -> {
                List<String[]> items = new ArrayList<>();
                items.add(new String[]{"pop:mcopy:none", "Nothing (fresh settings)", modalCopyFrom == null ? "✓" : ""});
                items.add(new String[]{"pop:mcopy:vanilla", "Minecraft (your normal game)", "vanilla".equals(modalCopyFrom) ? "✓" : ""});
                for (Launcher.Instance i : instances) items.add(new String[]{"pop:mcopy:" + i.id, i.name, i.id.equals(modalCopyFrom) ? "✓" : ""});
                Rectangle r = hitMap.get(id);
                popup = new Popup(id, r.x, r.y + r.height + 6, r.width, items);
            }
            default -> {
                if (id.startsWith("gp-")) game.click(id);
                else if (id.startsWith("pop:")) popupClick(id.substring(4));
                else if (id.startsWith("mem:")) {
                    int gb = InstallerCore.clampMemory(Integer.parseInt(id.substring(4)));
                    if (page == Page.HOME) setupMemory = gb;
                    else if (page == Page.SETTINGS) { settings.defaultMemoryGb = gb; actions.settingsChanged(); }
                    else if (foc != null && foc.memoryGb != gb) { foc.memoryGb = gb; actions.instanceChanged(foc); }
                } else if (id.startsWith("inst:")) {
                    focusedId = id.substring(5);
                } else if (id.startsWith("mod-toggle:")) {
                    Mods.Entry e = modAt(id);
                    if (e != null) actions.toggleMod(e);
                } else if (id.startsWith("mod-remove:")) {
                    Mods.Entry e = modAt(id);
                    if (e != null) openModal(new Modal("remove-mod", "Remove " + e.name() + "?", e.fileName() + " is deleted from this instance's mods folder.", "Remove", null, e), null);
                } else if (id.startsWith("hit-install:")) {
                    int n = Integer.parseInt(id.substring(12));
                    if (n < hits.size()) {
                        Mods.Hit h = hits.get(n);
                        String st = modState.get(h.projectId());
                        if (!"installing".equals(st) && !"installed".equals(st) && !installedProjects.contains(h.projectId())
                                && InstallerCore.optionForSlug(h.slug()) == null) actions.installMod(h);
                    }
                } else if (id.startsWith("server:")) {
                    int n = Integer.parseInt(id.substring(7));
                    overlay = "server:" + n;
                } else if (id.startsWith("join:")) {
                    game.join(Integer.parseInt(id.substring(5)));
                } else if (id.startsWith("server-add")) {
                    if (settings.servers.size() < Launcher.MAX_SERVERS) openServerModal(-1);
                } else if (id.startsWith("server-x:")) {
                    actions.removeServer(Integer.parseInt(id.substring(9)));
                } else if (id.startsWith("ctab:")) {
                    String t = id.substring(5);
                    if (!t.equals("editor") || clipsEditorOpen()) actions.clipsPage(t);
                } else if (id.startsWith("news:")) {
                    int n = Integer.parseInt(id.substring(5));
                    if (n < news.size() && news.get(n).url() != null) actions.openUrl(news.get(n).url());
                }
            }
        }
        repaint();
    }

    private Mods.Entry modAt(String id) {
        int n = Integer.parseInt(id.substring(id.indexOf(':') + 1));
        return n < mods.size() ? mods.get(n) : null;
    }

    private void popupClick(String what) {
        Popup p = popup;
        popup = null;
        if (extras.popup(what)) { repaint(); return; }
        if (tools.popup(what)) { repaint(); return; }
        if (what.equals("acc-manage")) actions.manageAccount();
        else if (what.equals("acc-switch")) actions.signIn();
        else if (what.equals("acc-out")) actions.signOut();
        else if (what.startsWith("sel:")) {
            for (Launcher.Instance i : instances) if (i.id.equals(what.substring(4))) actions.select(i);
        } else if (what.startsWith("copy:")) {
            Launcher.Instance foc = focused();
            if (foc != null) actions.copySettings(foc, what.substring(5));
        } else if (what.startsWith("mcopy:")) {
            String v = what.substring(6);
            modalCopyFrom = v.equals("none") ? null : v;
        }
        if (p != null) repaint();
    }

    private int overlayIndex() {
        if (overlay == null || !overlay.startsWith("server:")) return -1;
        int i = Integer.parseInt(overlay.substring(7));
        return i < settings.servers.size() ? i : -1;
    }

    private Launcher.Server overlayServer() {
        int i = overlayIndex();
        return i < 0 ? null : settings.servers.get(i);
    }

    private boolean clipsEditorOpen() {
        return clipsHost instanceof net.evadeclient.clips.ui.ClipsPages p && p.editor.clip() != null;
    }

    /** Add (index -1) or edit a server: a name and an address. */
    void openServerModal(int index) {
        Launcher.Server sv = index >= 0 && index < settings.servers.size() ? settings.servers.get(index) : null;
        openModal(new Modal("server", sv == null ? "Add a server" : "Edit server",
                "It shows in your Servers row and at the top of the Multiplayer list in game.", sv == null ? "Add" : "Save", null, null, index),
                sv == null ? "" : sv.name());
        syncingFields = true;
        modalField2.setText(sv == null ? "" : sv.address());
        syncingFields = false;
    }

    void notice(String title, String body, boolean error) {
        notices.add(0, new Notice(title, body == null ? "" : body, System.currentTimeMillis(), error));
        while (notices.size() > 30) notices.remove(notices.size() - 1);
        if (!"bell".equals(overlay)) unread++;
        repaint();
    }

    void openModal(Modal m, String text) {
        modal = m;
        modalCopyFrom = m.kind().equals("create") ? Launcher.DEFAULT_ID : null;
        if (m.kind().equals("create")) tools.template = InstanceTemplates.BLANK;
        if (text != null) {
            syncingFields = true;
            modalField.setText(text);
            syncingFields = false;
            modalField.selectAll();
            SwingUtilities.invokeLater(modalField::requestFocusInWindow);
        }
    }

    private void confirmModal() {
        Modal m = modal;
        if (m == null) return;
        String text = modalField.getText().strip();
        if (m.kind().startsWith("c:")) { modal = null; content.confirm(m, text); requestFocusInWindow(); repaint(); return; }
        switch (m.kind()) {
            case "create" -> {
                if (text.isEmpty()) return;
                if (!tools.createInstance(text, modalCopyFrom)) actions.createInstance(text, modalCopyFrom);
            }
            case "rename" -> {
                if (text.isEmpty()) return;
                actions.rename(m.target(), text);
            }
            case "delete" -> actions.delete(m.target());
            case "server" -> {
                String addr = modalField2.getText().strip();
                if (addr.isEmpty() || addr.contains(" ")) { modalField2.requestFocusInWindow(); return; }
                actions.saveServer(m.index(), text.isEmpty() ? addr : text, addr);
            }
            case "remove-mod" -> actions.removeMod(m.mod());
            case "self-update" -> actions.updateLauncher();
            case "group" -> {
                if (text.isEmpty()) return;
                extras.setGroup(m.target(), text);
            }
            default -> { }
        }
        modal = null;
        requestFocusInWindow();
        repaint();
    }

    void setJavaText(String s) {
        syncingFields = true;
        javaField.setText(s == null ? "" : s);
        syncingFields = false;
    }

    // ------------------------------------------------------------------ painting

    /** Where the Clips pages were placed last frame (design coordinates). */
    private Rectangle clipsBoxShown;

    /** Window corner radius. */
    static final int RADIUS = 16;

    /** Paints everything (children too) through the theme's colours. */
    @Override public void paint(Graphics g) {
        super.paint(LauncherTheme.wrap(g));
    }

    /**
     * With a theme that changes colours, a child's own repaint (a text field's caret, the Clips pages) goes through
     * this view too, so it's drawn in the theme's colours.
     */
    @Override protected boolean isPaintingOrigin() { return !LauncherTheme.identity(); }

    private int themeGen = -1;

    /** The theme, accent or text size changed: redraw cached layers. */
    void themeChanged() {
        bgLayers.clear();
        themeGen = LauncherTheme.generation();
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        // A repaint only inside the (opaque) Clips pages doesn't need the whole launcher painted under it.
        Rectangle dirty = g0.getClipBounds();
        if (dirty != null && page == Page.CLIPS && clipsHost != null && clipsHost.isVisible() && clipsHost.isOpaque() && !hitMap.isEmpty()
                && modal == null && overlay == null && popup == null && clipsBoxShown != null && toScreen(clipsBoxShown).contains(dirty)) return;
        if (themeGen != LauncherTheme.generation()) { themeGen = LauncherTheme.generation(); bgLayers.clear(); }
        Graphics2D g = ThemedGraphics.withText((Graphics2D) g0.create());
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        if (uiScale != 1f) g.scale(uiScale, uiScale);
        nextFrame();
        hitMap.clear();
        tips.clear();
        scrollAreas.clear();
        animating = false;
        Rectangle search = null, java = null, modalBox = null, clipsBox = null;
        game.frameStart();
        paintBackground(g);
        paintRail(g);
        switch (page) {
            case HOME -> { if (firstRun()) paintSetup(g); else paintHome(g); }
            case INSTANCES -> paintInstances(g);
            case VERSIONS -> versions.paint(g);
            case MODS -> search = content.paint(g);
            case COSMETICS -> cosmetics.paint(g);
            case CLIPS -> clipsBox = clipsBoxShown = paintClips(g);
            case GAME -> game.paintPage(g);
            case SETTINGS -> java = paintSettings(g);
        }
        if (page != Page.GAME) game.hideFields();
        paintTopRight(g);
        if (modal != shownModal) { shownModal = modal; modalAt = System.currentTimeMillis(); }
        if (!Objects.equals(overlay, shownOverlay)) { shownOverlay = overlay; overlayAt = System.currentTimeMillis(); }
        if (popup != shownPopup) { if (shownPopup == null || popup == null) popupAt = System.currentTimeMillis(); shownPopup = popup; }
        if (modal != null) {
            hitMap.clear();
            Graphics2D mg = entering(g, modalAt, 200, 0);
            modalBox = paintModal(mg);
            mg.dispose();
        }
        if (overlay != null && modal == null) {
            Rectangle close = hitMap.get("close"), min = hitMap.get("min"), bell = hitMap.get("bell");
            hitMap.clear();
            hitMap.put("dismiss", new Rectangle(0, 0, W, H));
            if (close != null) hitMap.put("close", close);
            if (min != null) hitMap.put("min", min);
            if (bell != null) hitMap.put("bell", bell);
            Graphics2D og = entering(g, overlayAt, 220, 8);
            if (overlay.equals("bell")) paintNotices(og);
            else if (overlay.equals("whatsnew")) extras.paintWhatsNew(og);
            else if (overlay.equals("keys")) extras.paintKeys(og);
            else if (tools.paintOverlay(og, overlay)) { /* import, optional extras */ }
            else if (overlayServer() != null) paintServerCard(og, overlayIndex());
            else overlay = null;
            og.dispose();
        }
        if (popup != null) {
            if (modal == null) {
                // Clicks outside the menu close it (the window buttons still work).
                Rectangle close = hitMap.get("close"), min = hitMap.get("min");
                hitMap.clear();
                hitMap.put("dismiss", new Rectangle(0, 0, W, H));
                if (close != null) hitMap.put("close", close);
                if (min != null) hitMap.put("min", min);
            } else {
                hitMap.put("dismiss", new Rectangle(0, 0, W, H));
            }
            Graphics2D pg = entering(g, popupAt, 160, -6);
            paintPopup(pg);
            pg.dispose();
        }
        // The launcher updating itself takes the whole window (only Minimize and dragging still work).
        boolean takeover = selfUpdating();
        if (!takeover) selfUpdateShownAt = 0;
        if (takeover) {
            Rectangle min = hitMap.get("min");
            hitMap.clear();
            hitMap.put("dismiss", new Rectangle(0, 0, W, H));
            if (min != null) hitMap.put("min", min);
            search = java = modalBox = clipsBox = null;
        }
        // Real text fields sit where the painted boxes are; any covered by a menu or dialog hide meanwhile.
        Rectangle pop = popup != null ? new Rectangle(popup.x(), popup.y(), popup.w(), popup.items().size() * 38 + 12) : null;
        place(searchField, modal == null ? search : null, pop);
        place(javaField, modal == null ? java : null, pop);
        place(modalField, modalBox, pop);
        place(modalField2, modalBox == null || !modal.kind().equals("server") ? null
                : new Rectangle(modalBox.x, modalBox.y + 78, modalBox.width, modalBox.height), pop);
        content.placeFields(modal != null || overlay != null || takeover, pop);
        cosmetics.placeFields(modal != null || overlay != null || takeover, pop);
        if (clipsHost != null) {
            boolean show = clipsBox != null && modal == null && popup == null && overlay == null;
            Rectangle cb = toScreen(clipsBox);
            if (show && !cb.equals(clipsHost.getBounds())) { clipsHost.setBounds(cb); clipsHost.revalidate(); }
            if (clipsHost.isVisible() != show) clipsHost.setVisible(show);
        }
        game.paintOverlay(g);
        tools.paintDrag(g);
        if (takeover) paintSelfUpdate(g);
        g.dispose();
        if (painted.getCount() > 0 && !snapshotting) { painted.countDown(); StartTrace.mark("first painting done"); }
    }

    /** The toast and the rail's labels go over everything, the embedded Clips pages included. */
    @Override protected void paintChildren(Graphics g0) {
        super.paintChildren(g0);
        if (toast == null && (hovered == null || !tips.containsKey(hovered))) return;
        Graphics2D g = ThemedGraphics.withText((Graphics2D) g0.create());
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        if (uiScale != 1f) g.scale(uiScale, uiScale);
        paintTooltip(g);
        if (toast != null) paintToast(g);
        g.dispose();
    }

    void place(JTextField f, Rectangle r, Rectangle covered) {
        boolean show = r != null && (covered == null || !covered.intersects(r));
        r = toScreen(r);
        if (show && !r.equals(f.getBounds())) f.setBounds(r);
        if (f.isVisible() != show) f.setVisible(show);
    }

    /** The window: the page, the sidebar a step darker, and hairlines between them and round the edge. */
    private void paintBackground(Graphics2D g) {
        double scale = g.getTransform().getScaleX();
        String key = scale + "|" + roundCorners;
        BufferedImage bgLayer = bgLayers.get(key);
        if (bgLayer == null) {
            if (bgLayers.size() > 3) bgLayers.clear();
            bgLayer = deviceImage(W, H, scale);
            Graphics2D b = LauncherTheme.wrap(bgLayer.createGraphics());
            b.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            b.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            b.scale(bgLayer.getWidth() / (double) W, bgLayer.getHeight() / (double) H);
            int r = roundCorners ? RADIUS : 0;
            b.setColor(BG);
            b.fill(Obsidian.rr(0, 0, W, H, r));
            Shape was = b.getClip();
            b.clipRect(0, 0, RAIL, H);
            b.setColor(RAIL_BG);
            b.fill(Obsidian.rr(0, 0, W, H, r));
            b.setClip(was);
            b.setColor(HAIRLINE);
            b.fill(new Rectangle2D.Double(RAIL, 0, Obsidian.px(b), H));
            Obsidian.border(b, 0, 0, W, H, r, HAIRLINE);
            b.dispose();
            bgLayers.put(key, bgLayer);
        }
        blit(g, bgLayer, 0, 0);
    }

    /** Draws a picture already made at device pixels, one to one (no resampling), with its corner at ({@code x},{@code y}). */
    static void blit(Graphics2D g, BufferedImage im, double x, double y) {
        AffineTransform t = g.getTransform();
        int px = (int) Math.round(x * t.getScaleX() + t.getTranslateX()), py = (int) Math.round(y * t.getScaleY() + t.getTranslateY());
        g.setTransform(new AffineTransform());
        g.drawImage(im, px, py, null);
        g.setTransform(t);
    }

    private static BufferedImage deviceImage(int w, int h, double scale) {
        return new BufferedImage(Math.max(1, (int) Math.round(w * scale)), Math.max(1, (int) Math.round(h * scale)), BufferedImage.TYPE_INT_ARGB_PRE);
    }

    /** A soft drop shadow under something raised above the page (menus, dialogs, toasts). */
    void shadow(Graphics2D g, int x, int y, int w, int h) {
        Obsidian.elevate(g, x, y, w, h, Obsidian.R_MD, Obsidian.E4, 0);
    }

    /** A card on the page: a slightly lighter surface with a hairline edge ({@code raised}: a dialog, over the page). */
    void card(Graphics2D g, int x, int y, int w, int h, boolean raised) {
        Obsidian.surface(g, x, y, w, h, Obsidian.R_LG, raised ? Obsidian.E5 : Obsidian.E2, CARD, 0);
    }

    /** A panel over the page (menus, the bell's list): a card with a shadow. */
    void raised(Graphics2D g, int x, int y, int w, int h) {
        Obsidian.surface(g, x, y, w, h, Obsidian.R_LG, Obsidian.E4, CARD, 0);
    }

    // ------------------------------------------------------------------ sidebar and top bar

    private static final String[][] NAV = {{"nav-home", "Home", "home"}, {"nav-instances", "Instances", "instances"}, {"nav-versions", "Versions", "layers"},
            {"nav-mods", "Mods", "puzzle"}, {"nav-cosmetics", "Cosmetics", "sparkles"}, {"nav-clips", "Clips", "clip"}, {"nav-game", "Game", "pulse"}};
    private static final Page[] NAV_PAGES = {Page.HOME, Page.INSTANCES, Page.VERSIONS, Page.MODS, Page.COSMETICS, Page.CLIPS, Page.GAME};
    /** A sidebar row's height, and the sidebar's inner margin. */
    static final int RAIL_ITEM = 38, RAIL_PAD = 12;

    private static int railY(int i) { return i == NAV.length ? H - 24 - 52 - 8 - RAIL_ITEM : 92 + i * (RAIL_ITEM + 4); }

    private record Scaled(Image img, int w, int h, int tint) {}
    /** Pictures scaled to the size they're drawn at, the most recently used kept. */
    private final Map<Scaled, BufferedImage> smoothed = new java.util.LinkedHashMap<>(64, .75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<Scaled, BufferedImage> e) { return size() > 160; }
    };

    /**
     * A picture scaled down (the sidebar's logo, cosmetics): averaged at device pixels, halving as it goes, so its edges stay
     * clean where one bicubic step would skip pixels and look jagged. {@code tint} recolours it (the light theme).
     */
    void smooth(Graphics2D g, Image img, int x, int y, int w, int h, Color tint) {
        AffineTransform t = g.getTransform();
        int dw = Math.max(1, (int) Math.round(w * t.getScaleX())), dh = Math.max(1, (int) Math.round(h * t.getScaleY()));
        Scaled key = new Scaled(img, dw, dh, tint != null ? tint.getRGB() : 0);
        BufferedImage s = smoothed.get(key);
        if (s == null) {
            int cw = Math.max(1, img.getWidth(null)), ch = Math.max(1, img.getHeight(null));
            s = step(img, cw, ch);
            while (cw / 2 >= dw && ch / 2 >= dh) { cw /= 2; ch /= 2; s = step(s, cw, ch); }
            s = step(s, dw, dh);
            if (tint != null) {
                Graphics2D b = s.createGraphics();
                b.setComposite(AlphaComposite.SrcIn);
                b.setColor(tint);
                b.fillRect(0, 0, dw, dh);
                b.dispose();
            }
            smoothed.put(key, s);
        }
        blit(g, s, x, y);
    }

    private static BufferedImage step(Image from, int w, int h) {
        BufferedImage o = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D b = o.createGraphics();
        b.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        b.drawImage(from, 0, 0, w, h, null);
        b.dispose();
        return o;
    }

    private void paintRail(Graphics2D g) {
        smooth(g, mark, RAIL_PAD + 10, 26, 30, 30, null);
        int wh = 15, ww = (int) Math.round(wh * word.getWidth(null) / (double) Math.max(1, word.getHeight(null)));
        smooth(g, word, RAIL_PAD + 50, 34, ww, wh, LauncherTheme.light() ? LauncherTheme.map(TEXT) : null);
        // one selection that glides between rows
        int sel = page == Page.SETTINGS ? NAV.length : Arrays.asList(NAV_PAGES).indexOf(page);
        if (sel >= 0) {
            int ty = railY(sel);
            float[] gy = goo("rail-sel", ty, ty + RAIL_ITEM);
            Obsidian.selected(g, Obsidian.rr(RAIL_PAD, gy[0], RAIL - 2 * RAIL_PAD, gy[1] - gy[0], Obsidian.R_SM), 1f);
        }
        for (int i = 0; i < NAV.length; i++) railButton(g, NAV[i][0], railY(i), NAV[i][2], NAV[i][1], page == NAV_PAGES[i]);
        railButton(g, "nav-settings", railY(NAV.length), "gear", "Settings", page == Page.SETTINGS);
        // what Clips is doing, on its row: recording, instant replay on, or needing attention
        Color dot = null;
        if (clipsBlocked) dot = AMBER;
        else if (clips != null) {
            var st = clips.status;
            // "On" only while instant replay is switched on: turned off, capture can take a moment (or, if its
            // ffmpeg was ended by hand, never) to report that it stopped, and the dot stayed lit.
            if (st.recording()) dot = RED_HI;
            else if (clips.settings.replayEnabled && st.state() == net.evadeclient.clips.core.CaptureEngine.State.LIVE) dot = OK;
        }
        if (dot != null) {
            g.setColor(dot);
            g.fill(new Ellipse2D.Double(RAIL - RAIL_PAD - 20, railY(5) + RAIL_ITEM / 2.0 - 3.5, 7, 7));
        }
        paintAccount(g, RAIL_PAD, H - 24 - 52, RAIL - 2 * RAIL_PAD, 52);
    }

    private void railButton(Graphics2D g, String id, int y, String iconKind, String label, boolean on) {
        int x = RAIL_PAD, w = RAIL - 2 * RAIL_PAD;
        float t = anim(id, id.equals(hovered));
        float a = anim(id + "-on", on);
        float p = press(id);
        if (t > 0.01f && a < 0.99f) {
            g.setColor(Obsidian.alpha(CARD, t * (1 - a)));
            g.fill(Obsidian.rr(x, y + p, w, RAIL_ITEM, Obsidian.R_SM));
        }
        Color c = mix(mix(DIM, TEXT, t), TEXT, a);
        icon(g, iconKind, x + 22, Math.round(y + RAIL_ITEM / 2f + p), 17, c);
        g.setFont(semi(13.5f, label));
        g.setColor(c);
        g.drawString(label, x + 42, y + 24 + p);
        hit(id, new Rectangle(x, y, w, RAIL_ITEM));
    }

    /** The bottom of the sidebar: the player's face and name (their Minecraft account), or how to sign in. */
    private void paintAccount(Graphics2D g, int x, int y, int w, int h) {
        String id = signingIn ? "ms-cancel" : signedIn ? "account-menu" : signInOffered ? "ms-signin" : playerName != null ? "manage-account" : "play-again";
        float t = anim(id, id.equals(hovered));
        float p = press(id);
        g.setColor(mix(CARD, Obsidian.N250, t));
        g.fill(Obsidian.rr(x, y + p, w, h, Obsidian.R_SM));
        int s = 32, fx = x + 10, fy = Math.round(y + (h - s) / 2f + p);
        if (playerFace != null && playerFace.getWidth(null) > 1) {
            Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, playerFace.getWidth(null) <= s * 2 ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            Shape was = g.getClip();
            g.clip(Obsidian.rr(fx, fy, s, s, Obsidian.R_XS));
            g.drawImage(playerFace, fx, fy, s, s, null);
            g.setClip(was);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
        } else {
            g.setColor(Obsidian.N300);
            g.fill(Obsidian.rr(fx, fy, s, s, Obsidian.R_XS));
            icon(g, "user", fx + s / 2, fy + s / 2, 16, DIM);
        }
        String name = signingIn ? "Finish in browser" : playerName != null ? playerName : signInOffered ? "Sign in" : "Not signed in";
        String sub = signingIn ? "Click to cancel" : signedIn ? "Signed in" : signInOffered ? playerName != null ? "Sign in" : "With Microsoft" : playerName != null ? "Minecraft account" : "Open Minecraft";
        g.setFont(semi(13f, name));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, name, w - 62), x + 52, y + 23 + p);
        g.setFont(inter.deriveFont(11.5f));
        g.setColor(DIM);
        g.drawString(ellipsizeEnd(g, sub, w - 62), x + 52, y + 39 + p);
        hit(id, new Rectangle(x, y, w, h));
        tip(id, signingIn ? "Stop waiting for the browser" : signedIn ? "Your account" : signInOffered ? "Sign in with Microsoft: Play then starts Minecraft directly" : playerName != null ? "Manage your Minecraft account" : "Sign in once in the Minecraft Launcher");
        game.name(id, name + ", " + sub);
    }

    /** Whether the top right sits on Home's photo (its buttons then need their own ground). */
    private boolean overPhoto() { return firstRun() || page == Page.HOME && play == Play.IDLE; }

    private void topGround(Graphics2D g, double x, double y, double w, double h, float t) {
        if (overPhoto()) {
            g.setColor(Obsidian.alpha(mix(BG, Obsidian.N250, t), .78f));
            g.fill(Obsidian.rr(x, y, w, h, Obsidian.R_SM));
        } else if (t > 0.01f) {
            g.setColor(Obsidian.alpha(Obsidian.N250, t));
            g.fill(Obsidian.rr(x, y, w, h, Obsidian.R_SM));
        }
    }

    static final int TOP_Y = 22, TOP_S = 36;

    /** A square top-bar button (bell, minimise, close). */
    private void topButton(Graphics2D g, String id, int x, String iconKind, boolean danger) {
        int y = TOP_Y, s = TOP_S;
        float t = anim(id, id.equals(hovered) || id.equals(overlay));
        float p = press(id);
        topGround(g, x, y + p, s, s, t);
        if (danger && t > 0.01f) {
            int was = ThemedGraphics.danger(g);
            g.setColor(Obsidian.alpha(RED, t));
            g.fill(Obsidian.rr(x, y + p, s, s, Obsidian.R_SM));
            ThemedGraphics.mode(g, was);
        }
        Color c = danger ? mix(overPhoto() ? TEXT : DIM, Color.WHITE, t) : mix(overPhoto() ? TEXT : DIM, TEXT, t);
        if (iconKind.equals("min") || iconKind.equals("close")) {
            g.setColor(c);
            g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double cx = x + s / 2.0, cy = y + s / 2.0 + p;
            if (iconKind.equals("close")) {
                g.draw(new Line2D.Double(cx - 5, cy - 5, cx + 5, cy + 5));
                g.draw(new Line2D.Double(cx + 5, cy - 5, cx - 5, cy + 5));
            } else g.draw(new Line2D.Double(cx - 5.5, cy, cx + 5.5, cy));
            g.setStroke(new BasicStroke(1f));
        } else icon(g, iconKind, x + s / 2, (int) Math.round(y + s / 2 + p), 17, c);
        hitMap.put(id, new Rectangle(x, y, s, s));
        tip(id, switch (id) { case "close" -> "Close"; case "min" -> "Minimise"; case "bell" -> "Notifications"; default -> null; });
    }

    /** Right end of the top bar: what Clips is doing, notifications, minimise and close. */
    private void paintTopRight(Graphics2D g) {
        int mode = overPhoto() ? ThemedGraphics.island(g) : -1;
        int cx = W - 20 - TOP_S, mx = cx - TOP_S - 4, bx = mx - TOP_S - 12;
        topButton(g, "close", cx, "close", true);
        topButton(g, "min", mx, "min", false);
        topButton(g, "bell", bx, "bell", false);
        if (unread > 0) {
            String n = unread > 9 ? "9+" : String.valueOf(unread);
            g.setFont(interBold.deriveFont(10f));
            int bw = Math.max(16, g.getFontMetrics().stringWidth(n) + 9);
            double nx = bx + TOP_S - bw + 4, ny = TOP_Y - 4;
            g.setColor(Obsidian.N950);
            g.fill(Obsidian.rr(nx, ny, bw, 16, 8));
            g.setColor(BG);
            center(g, n, (int) Math.round(nx), (int) ny, bw, 16);
        }
        // instant replay or a recording (opens Clips)
        String text;
        Color dot;
        if (clipsBlocked) { text = "Clips needs attention"; dot = AMBER; }
        else if (clipsStarting) { text = "Clips is starting"; dot = FAINT; }
        else if (clips == null) { text = "Clips is off"; dot = FAINT; }
        else {
            var st = clips.status;
            boolean rec = st.recording(), live = clips.settings.replayEnabled && st.state() == net.evadeclient.clips.core.CaptureEngine.State.LIVE;
            text = rec ? "Recording " + net.evadeclient.clips.ui.Theme.time(st.recordingSeconds()) : live ? "Clips is on"
                    : clips.settings.replayEnabled ? "Clips starts with Minecraft" : "Clips is off";
            dot = rec ? RED_HI : live ? OK : FAINT;
            if (rec) animating = true; // the clock runs
        }
        g.setFont(inter.deriveFont(12.5f));
        int pw = g.getFontMetrics().stringWidth(text) + 38, px = bx - 8 - pw;
        float t = anim("status-pill", "status-pill".equals(hovered));
        topGround(g, px, TOP_Y, pw, TOP_S, t);
        g.setColor(dot);
        g.fill(new Ellipse2D.Double(px + 14, TOP_Y + TOP_S / 2.0 - 3.5, 7, 7));
        g.setColor(mix(overPhoto() ? TEXT : DIM, TEXT, t));
        g.drawString(text, px + 28, TOP_Y + 22.5f);
        hit("status-pill", new Rectangle(px, TOP_Y, pw, TOP_S));
        if (mode >= 0) ThemedGraphics.mode(g, mode);
    }

    /** A page title in the top bar, with an optional line under it. */
    void pageTitle(Graphics2D g, String title, String sub) {
        g.setFont(display(28f));
        g.setColor(TEXT);
        g.drawString(title, CX - 1, 52);
        if (sub != null) {
            g.setFont(inter.deriveFont(13f));
            g.setColor(DIM);
            g.drawString(ellipsizeEnd(g, sub, CW - 120), CX, 78);
        }
    }

    // ------------------------------------------------------------------ home

    /** Height of Home's photo; the dock with Play sits across its lower edge. */
    private static final int HERO_H = 404, DOCK_Y = 360, DOCK_H = 80;

    private void paintHome(Graphics2D g) {
        Launcher.Instance sel = selected();
        boolean idle = play == Play.IDLE;
        // the photo keeps the dark look in every theme (light text on a dimmed picture)
        int mode = ThemedGraphics.island(g);
        int hh = idle ? HERO_H : DOCK_Y + DOCK_H;
        paintPhoto(g, RAIL + 1, 0, W - RAIL - 1, hh, !idle);
        int sx = CX + 8, sy = 84, sw = CW - 16, sh = hh - 84 - 24;
        switch (play) {
            case UPDATING, LAUNCHING -> paintHeroProgress(g, sx, sy, sw, sh);
            case LAUNCHED -> paintHeroLaunched(g, sx, sy, sw, sh);
            case NO_LAUNCHER -> paintHeroNoLauncher(g, sx, sy, sw, sh);
            case ERROR -> paintHeroError(g, sx, sy, sw, sh);
            default -> paintHeroIdle(g, sel, sx, sw);
        }
        ThemedGraphics.mode(g, mode);
        if (idle) paintDock(g, sel, CX, DOCK_Y, CW, DOCK_H);
        int by = DOCK_Y + DOCK_H + 24, bh = H - 24 - by;
        if (!game.paintHomeCrash(g, CX, by, CW, bh)) {
            int serversW = 616, gap = 40;
            paintServers(g, CX, by, serversW, bh);
            paintNews(g, CX + serversW + gap, by, CW - serversW - gap, bh);
        }
        // the photo covered the window's own hairline
        Obsidian.border(g, 0, 0, W, H, roundCorners ? RADIUS : 0, Obsidian.white(.07f));
    }

    /** Home's photos (Evade Network, shot in the game): a different one each day. */
    static final String[] PHOTOS = {"photo-keep", "photo-spawn", "photo-hub", "photo-temple"};
    /** Which photo Home shows. */
    String photo = PHOTOS[(int) Math.floorMod(java.time.LocalDate.now().toEpochDay(), (long) PHOTOS.length)];

    /** Finished photo layers at device resolution: key -> image. */
    private final Map<String, BufferedImage> heroLayers = new LinkedHashMap<>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, BufferedImage> e) { return size() > 3; }
    };

    /** The photo across the top of Home, melting into the page at its foot; {@code dim} pushes it back behind a message. */
    private void paintPhoto(Graphics2D g, int x, int y, int w, int h, boolean dim) {
        Image img = heroImages.get(photo);
        float in = anim("photo-in", img != null);
        if (img == null || in <= 0.01f) return;
        AffineTransform t = g.getTransform();
        double sx = t.getScaleX(), sy = t.getScaleY();
        int dx = (int) Math.round(x * sx + t.getTranslateX()), dy = (int) Math.round(y * sy + t.getTranslateY());
        int dw = (int) Math.round((x + w) * sx + t.getTranslateX()) - dx, dh = (int) Math.round((y + h) * sy + t.getTranslateY()) - dy;
        if (dw <= 0 || dh <= 0) return;
        String key = photo + "|" + dim + "|" + dw + "x" + dh + "|" + LauncherTheme.light() + "|" + roundCorners;
        BufferedImage layer = heroLayers.get(key);
        if (layer == null) {
            layer = new BufferedImage(dw, dh, BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D b = layer.createGraphics();
            b.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            b.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            b.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            b.scale(dw / (double) w, dh / (double) h);
            cover(b, img, 0, 0, w, h, 0.5);
            Color ink = BG;
            if (dim) {
                b.setColor(Obsidian.alpha(ink, .86f));
                b.fillRect(0, 0, w, h);
            } else {
                // only as dark as the text on it needs: the window buttons at the top, the name at the lower left
                b.setPaint(Obsidian.linear(0, 0, 0, 96, Obsidian.alpha(ink, .50f), Obsidian.alpha(ink, 0)));
                b.fillRect(0, 0, w, 96);
                b.setPaint(Obsidian.linear(0, 0, w * 0.62, 0, Obsidian.alpha(ink, .62f), Obsidian.alpha(ink, 0)));
                b.fillRect(0, 0, w, h);
            }
            b.setPaint(Obsidian.linear(0, h * 0.42, 0, h, new float[]{0f, .55f, 1f}, Obsidian.alpha(ink, 0), Obsidian.alpha(ink, .52f), Obsidian.alpha(ink, LauncherTheme.light() ? .62f : 1f)));
            b.fill(new Rectangle2D.Double(0, h * 0.42, w, h * 0.58));
            if (roundCorners) {
                b.setComposite(AlphaComposite.DstIn);
                b.setColor(Color.BLACK);
                BufferedImage mask = new BufferedImage(dw, dh, BufferedImage.TYPE_INT_ARGB_PRE);
                Graphics2D m = mask.createGraphics();
                m.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                m.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
                m.scale(dw / (double) w, dh / (double) h);
                m.fill(Obsidian.rr(-200, 0, w + 200, h + 200, RADIUS));
                m.dispose();
                b.drawImage(mask, 0, 0, w, h, null);
            }
            b.dispose();
            heroLayers.put(key, layer);
        }
        Graphics2D q = (Graphics2D) g.create();
        q.setTransform(new AffineTransform());
        if (in < 1f) q.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, in));
        q.drawImage(layer, dx, dy, null);
        q.dispose();
    }

    /** What Play will do with the chosen instance, in one line and a colour. */
    private record PlayState(String line, Color dot, String label, boolean ready, boolean retry) {}

    private PlayState playState(Launcher.Instance sel) {
        long now = System.currentTimeMillis();
        boolean checking = release == null && releaseError == null;
        boolean ready = sel != null && (release != null || (releaseError != null && sel.installed != null));
        String[] running = game.heroStatus(sel);
        if (running != null) return new PlayState(running[0], OK, "Playing", ready, false);
        if (sel == null) return new PlayState("Pick an instance to play", FAINT, "Play", false, false);
        boolean updates = sel.installed == null || sel.pending != null || sel.dirty;
        String label = checking ? "Checking" : updates && release != null ? sel.installed == null ? "Install and play" : "Update and play" : "Play";
        if (sel.installed == null) return new PlayState("Evade installs when you press Play", AMBER, label, ready, false);
        if (checking) return new PlayState("Checking for updates", FAINT, label, ready, false);
        if (release == null) return new PlayState("Couldn't check for updates", FAINT, label, ready, true);
        // never "Up to date" on a list that couldn't be refreshed
        if (UpdateStatus.stale(true, releaseCheckedAt, releaseCheckFailed, now)) return new PlayState(UpdateStatus.staleLine(releaseCheckedAt, now), AMBER, label, ready, true);
        if (sel.pending != null) return new PlayState("Update ready: " + sel.pending, AMBER, label, ready, false);
        if (sel.dirty) return new PlayState("Your changes are applied when you press Play", AMBER, label, ready, false);
        return new PlayState("Up to date", OK, label, ready, false);
    }

    private void paintHeroIdle(Graphics2D g, Launcher.Instance sel, int x, int w) {
        g.setFont(display(46f, sel != null ? sel.name : null));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, sel != null ? sel.name : "No instance", w * 2 / 3), x - 2, 296);
        PlayState ps = playState(sel);
        int y = 328;
        g.setColor(ps.dot());
        g.fill(new Ellipse2D.Double(x, y - 9, 8, 8));
        g.setFont(inter.deriveFont(14f));
        g.setColor(TEXT);
        String st = ellipsizeEnd(g, ps.line(), w - 260);
        g.drawString(st, x + 16, y);
        int stw = g.getFontMetrics().stringWidth(st);
        // what the release list says, and how old it is, on the status line's tooltip
        hit("x-update-status", new Rectangle(x, y - 15, stw + 20, 22));
        tip("x-update-status", UpdateStatus.latestLine(release != null ? release.evadeVersion() : null, releaseCheckedAt, System.currentTimeMillis()));
        int nx = x + 16 + stw + 20;
        if (ps.retry()) {
            float t = anim("retry-release", "retry-release".equals(hovered));
            g.setColor(mix(Obsidian.N900, TEXT, t));
            g.drawString("Try again", nx, y);
            int rw = g.getFontMetrics().stringWidth("Try again");
            g.fill(new Rectangle2D.Double(nx, y + 3, rw, 1));
            hit("retry-release", new Rectangle(nx - 6, y - 16, rw + 12, 24));
            return;
        }
        String last = game.lastPlayedLine(sel);
        if (last != null) {
            g.setColor(Obsidian.N900);
            g.drawString(ellipsizeEnd(g, last, x + w - nx), nx, y);
        }
    }

    /** The dock: which Minecraft is about to start (click to switch), Continue or Stop, and Play. */
    private void paintDock(Graphics2D g, Launcher.Instance sel, int x, int y, int w, int h) {
        Obsidian.surface(g, x, y, w, h, Obsidian.R_LG, Obsidian.E2, CARD, 0);
        int pad = 12, bh = h - 2 * pad, playW = 216;
        PlayState ps = playState(sel);
        int px = x + w - pad - playW;
        // while a crash card offers the fix, the fix is the one main button and Play steps down
        if (game.crashCardShown(sel)) secondaryPlay(g, "play", px, y + pad, playW, bh, ps.label(), ps.ready());
        else if (ps.label().equals("Playing")) ghostButton(g, "play", px, y + pad, playW, bh, "Playing", false); // nothing to start: quiet
        else launchButton(g, "play", px, y + pad, playW, bh, ps.label(), ps.ready());
        int left = game.heroButtons(g, sel, px - 12, y + pad, bh);

        float t = anim("home-switch", "home-switch".equals(hovered));
        float p = press("home-switch");
        int sw = Math.min(460, left - 12 - (x + pad));
        if (t > 0.01f) {
            g.setColor(Obsidian.alpha(Obsidian.N250, t));
            g.fill(Obsidian.rr(x + pad, y + pad + p, sw, bh, Obsidian.R_SM));
        }
        int tx = x + pad + 12;
        String mc = sel != null ? sel.mc : InstallerCore.mc();
        g.setFont(monoBold.deriveFont(20f));
        g.setColor(TEXT);
        g.drawString(mc, tx, y + 37 + p);
        int vw = g.getFontMetrics().stringWidth(mc);
        icon(g, "chevrons", tx + vw + 18, Math.round(y + 30 + p), 14, mix(DIM, TEXT, t));
        g.setFont(inter.deriveFont(12.5f));
        g.setColor(DIM);
        String meta = sel == null ? "Create an instance to start"
                : sel.installed == null ? "Fabric and Evade, " + sel.memoryGb + " GB of memory"
                : "Evade " + clientVersion(sel) + ", " + sel.modCount + (sel.modCount == 1 ? " mod, " : " mods, ") + sel.memoryGb + " GB of memory";
        g.drawString(ellipsizeEnd(g, meta, sw - 24), tx, y + 58 + p);
        hit("home-switch", new Rectangle(x + pad, y + pad, sw, bh));
        tip("home-switch", "Switch instance");
        game.name("home-switch", "Switch instance");
    }

    /** Play while a crash card offers the fix: a secondary button (the fix is the one main button). */
    private void secondaryPlay(Graphics2D g, String id, int x, int y, int w, int h, String label, boolean enabled) {
        float t = enabled ? anim(id, id.equals(hovered)) : 0;
        float p = enabled ? press(id) : 0;
        Obsidian.secondary(g, x, y, w, h, Obsidian.R_SM, t, p);
        playLabel(g, id, x, y, w, h, p, label, enabled ? TEXT : Obsidian.N600);
    }

    /** The one red Play button. */
    void launchButton(Graphics2D g, String id, int x, int y, int w, int h, String label, boolean enabled) {
        float t = enabled ? anim(id, id.equals(hovered)) : 0;
        float p = enabled ? press(id) : 0;
        double dy = Obsidian.cta(g, x, y, w, h, Obsidian.R_SM, t, p, enabled);
        playLabel(g, id, x, y, w, h, dy, label, enabled ? Color.WHITE : Obsidian.N700);
    }

    private void playLabel(Graphics2D g, String id, int x, int y, int w, int h, double dy, String label, Color fg) {
        g.setFont(semi(17f, label));
        FontMetrics fm = g.getFontMetrics();
        int iw = 14, gap = 12, tx = x + (w - fm.stringWidth(label) - iw - gap) / 2;
        icon(g, "play", tx + iw / 2, (int) Math.round(y + h / 2.0 + dy), iw, fg);
        g.setColor(fg);
        g.drawString(label, tx + iw + gap, (float) (y + dy + (h - fm.getHeight()) / 2f + fm.getAscent()));
        hit(id, new Rectangle(x, y, w, h));
        game.name(id, label);
    }

    /** A section's heading on Home. */
    private void heading(Graphics2D g, String s, int x, int y) {
        g.setFont(semi(15f, s));
        g.setColor(TEXT);
        g.drawString(s, x, y);
    }

    static final int SERVER_ROW = 46;

    /** The player's servers: who's on, how far away, and Join. A click on a row opens its card. */
    private void paintServers(Graphics2D g, int x, int y, int w, int h) {
        heading(g, "Your servers", x, y + 15);
        int n = settings.servers.size();
        if (n < Launcher.MAX_SERVERS) {
            iconButton(g, "server-add", x + w - 30, y - 5, 30, "plus", false);
            tip("server-add", "Add a server");
        }
        int top = y + 32, room = h - 32;
        if (n == 0) {
            g.setFont(inter.deriveFont(13f));
            g.setColor(DIM);
            g.drawString("Add the servers you play on to see who's online and join from here.", x, top + 20);
            ghostButton(g, "server-add:0", x, top + 40, 140, 36, "Add a server", false, "plus");
            return;
        }
        Rectangle area = new Rectangle(x - 10, top, w + 20, room);
        int off = Math.round(scrollOf("home-servers"));
        Shape was = g.getClip();
        Rectangle clipWas = clip;
        g.clip(area);
        clip = area;
        for (int i = 0; i < n; i++) serverRow(g, i, x, top + i * SERVER_ROW - off, w);
        clip = clipWas;
        scrollArea(g, "home-servers", area, n * SERVER_ROW);
        g.setClip(was);
    }

    private void serverRow(Graphics2D g, int i, int x, int y, int w) {
        Launcher.Server sv = settings.servers.get(i);
        String id = "server:" + i, join = "join:" + i, k = ServersDat.key(sv.address());
        boolean over = id.equals(hovered) || join.equals(hovered) || id.equals(overlay);
        float t = anim(id, over);
        if (t > 0.01f) {
            g.setColor(Obsidian.alpha(CARD, t));
            g.fill(Obsidian.rr(x - 10, y, w + 20, SERVER_ROW, Obsidian.R_SM));
        }
        ServerPing.Status st = serverStatus.get(k);
        serverTile(g, x, y + 7, 32, serverIcons.get(k), sv.name(), t);
        String name = sv.name() != null && !sv.name().isBlank() ? sv.name() : sv.address();
        int tx = x + 46, right = x + w, statsW = 170;
        g.setFont(semi(13.5f, name));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, name, w - 46 - statsW), tx, y + 20);
        g.setFont(inter.deriveFont(12f));
        g.setColor(DIM);
        String sub = st != null && !st.motd().isBlank() ? st.motd().replace('\n', ' ').strip().replaceAll("\\s+", " ") : sv.address();
        g.drawString(ellipsizeEnd(g, sub, w - 46 - statsW), tx, y + 37);
        hit(id, new Rectangle(x - 10, y, w + 20, SERVER_ROW));
        if (over && !id.equals(overlay)) {
            ghostButton(g, join, right - 76, y + 7, 76, 32, "Join", false, "play");
            return;
        }
        if (st == null) {
            boolean down = serverDown.contains(k);
            g.setFont(inter.deriveFont(12.5f));
            g.setColor(FAINT);
            String s = down ? "Offline" : "Checking";
            g.drawString(s, right - g.getFontMetrics().stringWidth(s), y + 28);
            return;
        }
        g.setFont(mono.deriveFont(12.5f));
        FontMetrics fm = g.getFontMetrics();
        String ping = st.pingMs() + " ms", on = String.format(java.util.Locale.ROOT, "%,d", st.online());
        g.setColor(DIM);
        g.drawString(ping, right - fm.stringWidth(ping), y + 28);
        int px = right - 72;
        g.setColor(TEXT);
        g.drawString(on, px - fm.stringWidth(on), y + 28);
        icon(g, "users", px - fm.stringWidth(on) - 14, y + 23, 13, FAINT);
    }

    /** The newest releases and posts, newest first. */
    private void paintNews(Graphics2D g, int x, int y, int w, int h) {
        heading(g, "What's new", x, y + 15);
        textLink(g, "news-all", "See all", x + w, y + 15, 1);
        int top = y + 32, rows = 3, rh = 66;
        if (news.isEmpty()) {
            if (newsLoading) {
                for (int i = 0; i < rows; i++) {
                    g.setColor(CARD);
                    g.fill(Obsidian.rr(x, top + i * rh + 12, w * (i == 1 ? .62 : .8), 12, 6));
                    g.fill(Obsidian.rr(x, top + i * rh + 34, 84, 10, 5));
                }
                return;
            }
            g.setFont(inter.deriveFont(13f));
            g.setColor(DIM);
            int ly = top + 20;
            for (String l : wrapLines(g, newsError != null ? "News couldn't be loaded. " + EvadeInstaller.sentence(newsError) : "Nothing new yet.", w, 4)) { g.drawString(l, x, ly); ly += 19; }
            return;
        }
        for (int i = 0; i < Math.min(rows, news.size()); i++) {
            News.Entry e = news.get(i);
            String id = "news:" + i;
            float t = anim(id, id.equals(hovered));
            int ry = top + i * rh;
            if (t > 0.01f) {
                g.setColor(Obsidian.alpha(CARD, t));
                g.fill(Obsidian.rr(x - 10, ry, w + 20, rh - 4, Obsidian.R_SM));
            }
            Image img = e.image() != null ? newsImages.get(e.image()) : null;
            int tx = x, tw = w;
            if (img != null) {
                Shape was = g.getClip();
                g.clip(Obsidian.rr(x, ry + 6, 78, 44, Obsidian.R_XS));
                cover(g, img, x, ry + 6, 78, 44, 0.5);
                g.setClip(was);
                tx += 92;
                tw -= 92;
            }
            String head = newsHeadline(e);
            g.setFont(semi(13.5f, head));
            g.setColor(TEXT);
            List<String> two = wrapLines(g, head, tw, 2);
            int ly = ry + 20;
            for (String l : two) { g.drawString(l, tx, ly); ly += 17; }
            g.setFont(inter.deriveFont(12f));
            g.setColor(DIM);
            g.drawString(e.date(), tx, ly + 1);
            hit(id, new Rectangle(x - 10, ry, w + 20, rh - 4));
        }
    }

    /**
     * A server's tile: its own favicon inset on a neutral plate (so a colourful favicon reads as a picture, not a
     * coloured button), or the plate with a monogram.
     */
    void serverTile(Graphics2D g, int x, int y, int s, Image icon, String name, float hover) {
        g.setColor(mix(Obsidian.N250, Obsidian.N350, hover));
        g.fill(Obsidian.rr(x, y, s, s, Obsidian.R_XS + 2));
        if (icon != null) {
            int in = Math.max(3, Math.round(s * 0.14f)), is = s - 2 * in;
            Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, icon.getWidth(null) <= is ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
                    : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(icon, x + in, y + in, is, is, null);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
        } else {
            String letter = name == null || name.isBlank() ? "?" : name.strip().substring(0, 1).toUpperCase();
            g.setFont(interSemi.deriveFont(s * 0.44f));
            g.setColor(Obsidian.N900);
            center(g, letter, x, y, s, s);
        }
    }

    /** Draws {@code img} filling the box (cropped, not stretched), aligned by {@code ax} (0 left … 1 right). */
    static void cover(Graphics2D g, Image img, int x, int y, int w, int h, double ax) {
        int iw = img.getWidth(null), ih = img.getHeight(null);
        if (iw <= 0 || ih <= 0) return;
        double s = Math.max(w / (double) iw, h / (double) ih);
        int dw = (int) Math.ceil(iw * s), dh = (int) Math.ceil(ih * s);
        g.drawImage(img, x - (int) Math.round((dw - w) * ax), y - (dh - h) / 2, dw, dh, null);
    }

    // ------------------------------------------------------------------ overlays: server card, notices, friends

    /** The card for a server: what its status ping says, and its address to copy. */
    private void paintServerCard(Graphics2D g, int index) {
        Launcher.Server sv = settings.servers.get(index);
        int cw = 380, ch = 204;
        int row = DOCK_Y + DOCK_H + 24 + 32 + index * SERVER_ROW - Math.round(scrollOf("home-servers"));
        int x = CX + 36, y = Math.max(72, Math.min(H - 24 - ch, row - ch - 6));
        raised(g, x, y, cw, ch);
        String k = ServersDat.key(sv.address());
        Image icon = serverIcons.get(k);
        serverTile(g, x + 20, y + 20, 48, icon, sv.name(), 0);
        g.setFont(interBold.deriveFont(16f));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, sv.name(), cw - 104), x + 82, y + 40);
        g.setFont(inter.deriveFont(12.5f));
        g.setColor(DIM);
        g.drawString(ellipsizeEnd(g, sv.address(), cw - 104), x + 82, y + 60);
        ServerPing.Status st = serverStatus.get(k);
        int ly = y + 96;
        if (st != null) {
            g.setColor(OK);
            g.fill(new Ellipse2D.Double(x + 20, ly - 8, 8, 8));
            g.setFont(interSemi.deriveFont(12.5f));
            g.setColor(TEXT);
            String line = String.format(java.util.Locale.ROOT, "%,d / %,d online", st.online(), st.max());
            g.drawString(line, x + 36, ly);
            int lw = g.getFontMetrics().stringWidth(line);
            g.setFont(inter.deriveFont(12.5f));
            g.setColor(FAINT);
            g.drawString(ellipsizeEnd(g, ", " + st.pingMs() + " ms" + (st.version().isBlank() ? "" : ", " + st.version()), cw - 56 - lw), x + 36 + lw, ly);
            g.setFont(inter.deriveFont(12f));
            g.setColor(DIM);
            int my = ly + 24;
            for (String line2 : wrapLines(g, st.motd().replace('\n', ' '), cw - 40, 2)) { g.drawString(line2, x + 20, my); my += 17; }
        } else {
            boolean down = serverDown.contains(k);
            g.setColor(down ? RED_HI : FAINT);
            g.fill(new Ellipse2D.Double(x + 20, ly - 8, 8, 8));
            g.setFont(inter.deriveFont(12.5f));
            g.setColor(DIM);
            g.drawString(serverPinging.contains(k) ? "Checking…" : down ? "No answer (offline, or the address is wrong)" : "Not checked yet", x + 36, ly);
        }
        int by = y + ch - 56;
        game.serverJoin(g, x + 20, by, 84, 36, index);
        ghostButton(g, "ov-copy", x + 112, by, 96, 36, "Copy", false, "copy");
        ghostButton(g, "ov-edit", x + 216, by, 64, 36, "Edit", false);
        ghostButton(g, "ov-remove", x + 288, by, 72, 36, "Remove", true);
        hitMap.put("ov-card", new Rectangle(x, y, cw, ch));
        for (String id : new String[]{"gp-join", "ov-copy", "ov-edit", "ov-remove"}) { Rectangle r = hitMap.remove(id); if (r != null) hitMap.put(id, r); }
    }

    private void paintNotices(Graphics2D g) {
        int w = 360, x = W - 24 - w, y = 72;
        int rows = Math.min(6, notices.size());
        int h = 64 + Math.max(1, rows) * 60 + 8;
        raised(g, x, y, w, h);
        g.setFont(interBold.deriveFont(15f));
        g.setColor(TEXT);
        g.drawString("Notifications", x + 20, y + 36);
        if (!notices.isEmpty()) textLink(g, "ov-clear", "Clear all", x + w - 20, y + 36, 1);
        if (notices.isEmpty()) {
            g.setFont(inter.deriveFont(12.5f));
            g.setColor(DIM);
            g.drawString("You're all caught up.", x + 20, y + 90);
        }
        int ry = y + 56;
        long now = System.currentTimeMillis();
        for (int i = 0; i < rows; i++) {
            Notice n = notices.get(i);
            g.setColor(new Color(255, 255, 255, 6));
            g.fill(new RoundRectangle2D.Double(x + 10, ry, w - 20, 54, 24, 24));
            g.setColor(n.error() ? new Color(251, 191, 36, 40) : Obsidian.white(.07f));
            g.fill(new RoundRectangle2D.Double(x + 20, ry + 11, 32, 32, 16, 16));
            icon(g, n.error() ? "alert" : "bell", x + 36, ry + 27, 14, n.error() ? AMBER : Obsidian.N800);
            g.setFont(interSemi.deriveFont(13f));
            g.setColor(TEXT);
            String ago = ago(now - n.at());
            g.drawString(ellipsizeEnd(g, n.title(), w - 130), x + 64, ry + 23);
            g.setFont(inter.deriveFont(11f));
            g.setColor(FAINT);
            g.drawString(ago, x + w - 24 - g.getFontMetrics().stringWidth(ago), ry + 23);
            g.setFont(inter.deriveFont(12f));
            g.setColor(DIM);
            g.drawString(ellipsizeEnd(g, n.body(), w - 90), x + 64, ry + 41);
            ry += 60;
        }
        hitMap.put("ov-panel", new Rectangle(x, y, w, h));
        Rectangle clear = hitMap.remove("ov-clear");
        if (clear != null) hitMap.put("ov-clear", clear);
    }

    private static String ago(long ms) {
        long m = ms / 60_000;
        if (m < 1) return "now";
        if (m < 60) return m + " min";
        if (m < 24 * 60) return (m / 60) + " h";
        return (m / 1440) + " d";
    }

    // ------------------------------------------------------------------ clips

    /**
     * The old separate Evade Clips app is running and holds Clips' folder: an amber banner that says so, with a
     * button that closes it and starts the built-in Clips.
     */
    private void clipsBanner(Graphics2D g, int x, int y, int w) {
        int h = 76;
        g.setColor(new Color(251, 191, 36, 22));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 24, 24));
        g.setColor(new Color(251, 191, 36, 70));
        g.draw(new RoundRectangle2D.Double(x + .5, y + .5, w - 1, h - 1, 24, 24));
        g.setColor(new Color(251, 191, 36, 40));
        g.fill(new RoundRectangle2D.Double(x + 18, y + 18, 40, 40, 16, 16));
        icon(g, "alert", x + 38, y + 38, 18, AMBER);
        g.setFont(interSemi.deriveFont(14f));
        g.setColor(TEXT);
        int bw = 168;
        g.drawString(ellipsizeEnd(g, "The old Evade Clips app is still running", w - 110 - bw), x + 72, y + 33);
        g.setFont(inter.deriveFont(12.5f));
        g.setColor(DIM);
        g.drawString(ellipsizeEnd(g, clipsBusy ? "Closing it and starting Clips…" : "Clips is built into the launcher now. Close the old app to use it here.", w - 110 - bw), x + 72, y + 53);
        if (clipsBusy) {
            g.setColor(Obsidian.N350);
            g.fill(new RoundRectangle2D.Double(x + w - 18 - bw, y + 18, bw, 40, 16, 16));
            g.setFont(interSemi.deriveFont(13f));
            g.setColor(DIM);
            center(g, "Closing…", x + w - 18 - bw, y + 18, bw, 40);
            animating = true;
        } else smallPrimary(g, "clips-takeover", x + w - 18 - bw, y + 18, bw, 40, "Close it now", null);
    }

    private Rectangle paintClips(Graphics2D g) {
        pageTitle(g, "Clips", null);
        // segmented tabs
        int ty = 84;
        String[][] tabs = {{"library", "Library"}, {"record", "Record"}, {"editor", "Editor"}, {"settings", "Settings"}};
        int tx = CX + 4, segX = CX;
        g.setFont(interSemi.deriveFont(13f));
        int total = 8;
        int[] widths = new int[tabs.length];
        for (int i = 0; i < tabs.length; i++) {
            int count = tabs[i][0].equals("library") && clips != null ? clips.library.all().size() : -1;
            widths[i] = g.getFontMetrics().stringWidth(tabs[i][1]) + 32 + (count >= 0 ? g.getFontMetrics().stringWidth(String.valueOf(count)) + 16 : 0);
            total += widths[i];
        }
        Obsidian.segTrack(g, segX, ty, total, 44);
        {
            int ox = tx;
            for (int i = 0; i < tabs.length; i++) {
                if (clips != null && clipsPage.equals(tabs[i][0])) {
                    float[] gg = goo("ctab-thumb", ox, ox + widths[i]);
                    Obsidian.gooThumb(g, gg[0], gg[1], ty + 4, 36, gg[2]);
                }
                ox += widths[i];
            }
        }
        for (int i = 0; i < tabs.length; i++) {
            String[] t = tabs[i];
            boolean en = clips != null && (!t[0].equals("editor") || clipsEditorOpen());
            boolean on = clips != null && clipsPage.equals(t[0]);
            String id = "ctab:" + t[0];
            float a = en ? anim(id, id.equals(hovered)) : 0;
            float s = anim(id + "-on", on);
            if (s < 0.99f && a > 0.01f) {
                g.setColor(new Color(255, 255, 255, Math.round(10 * a * (1 - s))));
                g.fill(Obsidian.rr(tx, ty + 4, widths[i], 36, 18));
            }
            g.setFont(interSemi.deriveFont(13f));
            g.setColor(on ? TEXT : en ? mix(FAINT, TEXT, a) : Obsidian.N600);
            g.drawString(t[1], tx + 16, ty + 27);
            if (t[0].equals("library") && clips != null) {
                String c = String.valueOf(clips.library.all().size());
                int lw = g.getFontMetrics().stringWidth(t[1]);
                g.setFont(interBold.deriveFont(10.5f));
                int cw = g.getFontMetrics().stringWidth(c) + 12;
                g.setColor(on ? new Color(255, 255, 255, 50) : new Color(255, 255, 255, 16));
                g.fill(new RoundRectangle2D.Double(tx + 16 + lw + 7, ty + 13, cw, 18, 18, 18));
                g.setColor(on ? Color.WHITE : DIM);
                center(g, c, tx + 16 + lw + 7, ty + 13, cw, 18);
            }
            if (en) hit(id, new Rectangle(tx, ty + 4, widths[i], 36));
            tx += widths[i];
        }
        // replay switch and Save clip on the right
        int rx = CX + CW;
        if (clips != null) {
            smallPrimary(g, "clips-save", rx - 120, ty + 2, 120, 40, "Save clip", "clip");
            g.setFont(inter.deriveFont(13f));
            String rs = "Instant replay";
            int rw2 = g.getFontMetrics().stringWidth(rs);
            int sx = rx - 120 - 20 - 38;
            toggle(g, "clips-replay-sw", sx, ty + 12, clips.settings.replayEnabled, true);
            hit("clips-replay", new Rectangle(sx - 12 - rw2, ty + 2, rw2 + 56, 40));
            g.setColor(DIM);
            g.drawString(rs, sx - 12 - rw2, ty + 27);
        }
        int top = ty + 44 + 16;
        if (clipsBlocked) {
            clipsBanner(g, CX, top, CW);
            top += 76 + 16;
        }
        Rectangle box = new Rectangle(CX, top, CW, H - top - 24);
        if (clips == null || clipsHost == null) {
            card(g, box.x, box.y, box.width, box.height, false);
            g.setColor(new Color(255, 255, 255, 10));
            g.fill(new RoundRectangle2D.Double(box.x + box.width / 2.0 - 32, box.y + box.height / 2.0 - 84, 64, 64, 24, 24));
            icon(g, "clip", box.x + box.width / 2, box.y + box.height / 2 - 52, 26, DIM);
            g.setFont(interBold.deriveFont(17f));
            g.setColor(TEXT);
            center(g, clipsBlocked ? "Clips will open here" : clips == null && !clipsStarting ? "Evade Clips isn't running" : "Opening Evade Clips…", box.x, box.y + box.height / 2 - 6, box.width, 24);
            g.setFont(inter.deriveFont(13f));
            g.setColor(DIM);
            int ly = box.y + box.height / 2 + 34;
            String msg = clipsBlocked ? "Instant replay, your clip library and the editor, once the old app is closed." : clipsNote != null ? clipsNote : "One moment.";
            for (String l : wrapLines(g, msg, Math.min(520, box.width - 80), 3)) { center(g, l, box.x, ly - 13, box.width, 18); ly += 20; }
            return null;
        }
        return box;
    }

    /**
     * Whether the running update can still be cancelled: true while it downloads and checks files into its staging
     * folder, before anything in the instance is swapped (set by LauncherApp).
     */
    volatile boolean updateCancellable;
    /** The player pressed Cancel: the hero says so until the download stops. */
    volatile boolean updateCancelling;

    /** The stages an install moves through, and the progress fraction each one ends at (see InstallerCore.install). */
    private static final String[] UPDATE_STAGES = {"Prepare", "Download", "Extras", "Finish"};
    private static final double[] UPDATE_ENDS = {0.15, 0.75, 0.83, 1.0};

    /**
     * Updating or starting an instance, over the dimmed photo: what's happening, how far along it is in large
     * numerals, and one bar divided at the install's own stages.
     */
    private void paintHeroProgress(Graphics2D g, int x, int y, int w, int h) {
        boolean launching = play == Play.LAUNCHING;
        boolean motion = !LauncherTheme.reduceMotion() && !snapshotting;
        long now = snapshotting ? 2600 : System.currentTimeMillis() - start;
        int by = y + h - 92;
        g.setFont(display(34f, playName));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, launching ? "Opening Minecraft" : "Updating " + playName, w - 240), x - 1, by - 66);
        g.setFont(inter.deriveFont(14.5f));
        g.setColor(Obsidian.N900);
        g.drawString(ellipsizeEnd(g, launching ? signedIn ? "Minecraft starts with " + playName + "." : "The Minecraft Launcher opens with " + playName + " picked." : headline(status), w - 240), x, by - 34);
        if (!launching) {
            String pct = Math.round(shownProgress * 100) + "%";
            g.setFont(monoBold.deriveFont(56f));
            g.setColor(TEXT);
            g.drawString(pct, x + w - g.getFontMetrics().stringWidth(pct), by - 34);
        }
        if (launching) {
            LoadingArt.bar(g, x, by, w, 8, -1, now, motion);
            animating |= motion;
            return;
        }
        // one bar, cut at the stages
        double from = 0;
        for (int i = 0; i < UPDATE_ENDS.length; i++) {
            double x0 = x + w * from + (i > 0 ? 2 : 0), x1 = x + w * UPDATE_ENDS[i] - (i < UPDATE_ENDS.length - 1 ? 2 : 0);
            g.setColor(Obsidian.white(.14f));
            g.fill(Obsidian.rr(x0, by, x1 - x0, 8, 4));
            double part = Math.max(0, Math.min(1, (shownProgress - from) / (UPDATE_ENDS[i] - from)));
            if (part > 0) {
                g.setColor(RED);
                g.fill(Obsidian.rr(x0, by, Math.max(8, (x1 - x0) * part), 8, 4));
            }
            g.setFont(semi(12.5f, UPDATE_STAGES[i]));
            g.setColor(shownProgress >= from ? TEXT : FAINT);
            g.drawString(UPDATE_STAGES[i], (float) x0, by + 28);
            from = UPDATE_ENDS[i];
        }
        int right = x + w;
        // Cancel, while the update is still only downloading into its staging folder (nothing has changed yet).
        if (updateCancellable && !updateCancelling) {
            ghostButton(g, "upd-cancel", right - 92, by + 48, 92, 34, "Cancel", false);
            game.name("upd-cancel", "Cancel the update. Nothing has been changed yet, so this instance stays as it was");
            right -= 100;
        }
        // Pause / Resume while files download (they carry on from the same byte).
        if (!updateCancelling) {
            ghostButton(g, "upd-pause", right - 92, by + 48, 92, 34, InstallerCore.paused ? "Resume" : "Pause", false);
            game.name("upd-pause", InstallerCore.paused ? "Carry on downloading from where it stopped" : "Pause the downloads; Resume carries on from the same spot");
            right -= 108;
        }
        g.setFont(mono.deriveFont(12.5f));
        g.setColor(DIM);
        String stats = updateCancelling ? "Cancelling" : (InstallerCore.paused ? "Paused, " : "") + transferLine();
        g.drawString(ellipsizeEnd(g, stats, right - x), x, by + 70);
    }

    /** The part of a status line before its " · " details ("Downloading ffmpeg · 34 of 101 MB" → "Downloading ffmpeg"). */
    static String headline(String status) {
        if (status == null || status.isBlank()) return "Getting ready";
        int i = status.indexOf(" · ");
        return i > 0 ? status.substring(0, i) : status;
    }

    /** "34.2 MB downloaded · 4.1 MB/s · about 10 s left" for the running install (parts drop out until they're known). */
    String transferLine() {
        List<String> parts = new ArrayList<>();
        long got = meter.total();
        double bps = meter.speed();
        if (got > 0) parts.add(LoadingArt.size(got) + " downloaded");
        if (bps > 32 * 1024) parts.add(LoadingArt.size((long) bps) + "/s");
        String eta = LoadingArt.eta(meter.etaSeconds(progress));
        if (eta != null) parts.add(eta);
        if (parts.isEmpty()) return progress <= 0.001 ? "Checking what this instance needs" + LoadingArt.dots(System.currentTimeMillis(), !LauncherTheme.reduceMotion())
                : "Checking files";
        return String.join(", ", parts);
    }

    private long selfUpdateShownAt;

    /**
     * The launcher updating itself: the whole window becomes Evade's loading screen (the reactor over speed lines, the
     * version, a live percent and speed) until the new copy takes over. Only Minimize and dragging work meanwhile.
     */
    private void paintSelfUpdate(Graphics2D g0) {
        Graphics2D g = (Graphics2D) g0.create();
        long nowAbs = System.currentTimeMillis();
        if (selfUpdateShownAt == 0) selfUpdateShownAt = nowAbs;
        float in = snapshotting || LauncherTheme.reduceMotion() ? 1f : Math.min(1f, (nowAbs - selfUpdateShownAt) / 280f);
        in = in * in * (3 - 2 * in);
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, in));
        boolean motion = !LauncherTheme.reduceMotion() && !snapshotting;
        long now = snapshotting ? 2600 : nowAbs - start;
        Shape win = roundCorners ? Obsidian.rr(0, 0, W, H, RADIUS) : new Rectangle2D.Double(0, 0, W, H);
        g.setColor(BG);
        g.fill(win);
        Obsidian.border(g, 0, 0, W, H, roundCorners ? RADIUS : 0, HAIRLINE);
        boolean restarting = selfUpdate >= 1;
        animating |= motion;
        int ms = 72;
        g.drawImage(mark, (W - ms) / 2, 206, ms, ms, null);
        int ty = 340;
        g.setFont(display(30f));
        g.setColor(TEXT);
        center(g, restarting ? "Restarting Evade Launcher" + LoadingArt.dots(now, motion) : "Updating Evade Launcher", 0, ty - 26, W, 34);
        g.setFont(inter.deriveFont(14f));
        g.setColor(DIM);
        String v = selfUpdateVersion == null || selfUpdateVersion.isBlank() ? "" : "Version " + selfUpdateVersion;
        String line;
        if (restarting) line = v + (v.isEmpty() ? "" : " is ready. ") + "It opens again in a moment.";
        else {
            List<String> parts = new ArrayList<>();
            if (!v.isEmpty()) parts.add(v);
            if (selfUpdate > 0.001) parts.add(Math.round(selfUpdate * 100) + "%");
            long got = meter.total();
            if (got > 0) parts.add(LoadingArt.size(got));
            double bps = meter.speed();
            if (bps > 32 * 1024) parts.add(LoadingArt.size((long) bps) + "/s");
            line = parts.isEmpty() ? "Starting the download" : String.join(", ", parts);
        }
        center(g, line, 0, ty + 12, W, 22);
        int bw = 360;
        LoadingArt.bar(g, (W - bw) / 2.0, ty + 54, bw, 8, restarting || selfUpdate <= 0.001 ? -1 : selfUpdate, now, motion);
        g.setFont(inter.deriveFont(12f));
        g.setColor(FAINT);
        center(g, "It's checked against the SHA-256 on evadeclient.com before it runs. Your instances, worlds and clips stay as they are.", 0, H - 58, W, 20);
        g.dispose();
    }

    /** Text over the dimmed photo: a headline and a paragraph under it. Returns the y after the paragraph. */
    private int message(Graphics2D g, int x, int y, int w, String title, String body, int maxLines) {
        g.setFont(display(34f, title));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, title, w), x - 1, y);
        g.setFont(inter.deriveFont(14.5f));
        g.setColor(Obsidian.N900);
        int ly = y + 34;
        for (String l : wrapLines(g, body, Math.min(w, 660), maxLines)) { g.drawString(l, x, ly); ly += 23; }
        return ly;
    }

    private void paintHeroLaunched(Graphics2D g, int x, int y, int w, int h) {
        int ly = startedDirectly ? message(g, x, y + 92, w, "Minecraft is starting", "Its window opens in a moment. In the game, Right Shift opens the Evade menu.", 3)
                : message(g, x, y + 92, w, "Press Play in the Minecraft Launcher",
                "“" + profileOf(playName) + "” is picked for you there. If the launcher was already open, choose it in the list next to Play. "
                        + "In the game, Right Shift opens the Evade menu.", 3);
        if (!skipped.isEmpty()) {
            String s = skipped.size() == 1 ? "Skipped: " + skipped.get(0) : skipped.size() + " extras were skipped: " + skipped.get(0) + ", …";
            note(g, s, x, ly + 14, w, true);
        }
        int by = y + h - 60;
        ghostButton(g, "play-done", x, by, 110, 44, "Done", false);
        if (!startedDirectly) ghostButton(g, "play-again", x + 120, by, 230, 44, "Open the launcher again", false, "external");
    }

    private String profileOf(String name) {
        for (Launcher.Instance i : instances) if (i.name.equals(name)) return i.profileName();
        return InstallerCore.PROFILE_NAME;
    }

    private void paintHeroNoLauncher(Graphics2D g, int x, int y, int w, int h) {
        String os = InstallerCore.WINDOWS ? "On Windows it's also in the Microsoft Store as “Minecraft Launcher”. "
                : System.getProperty("os.name", "").toLowerCase().contains("mac") ? "Drag it into Applications. " : "";
        message(g, x, y + 92, w, "Get the Minecraft Launcher first", "Evade starts through the official Minecraft Launcher, which signs you in with your "
                + "Microsoft account. Download it from minecraft.net. " + os + "Open it once and sign in, then try again here.", 4);
        int by = y + h - 60;
        bigButton(g, "get-launcher", x, by, 230, 44, "Get it at minecraft.net", true);
        ghostButton(g, "play", x + 240, by, 200, 44, "Try again", false);
    }

    private void paintHeroError(Graphics2D g, int x, int y, int w, int h) {
        message(g, x, y + 92, w, "Couldn't get " + (playName.isEmpty() ? "the game" : playName) + " ready", error, 5);
        int by = y + h - 60;
        bigButton(g, "play", x, by, 150, 44, "Try again", true);
        // help that doesn't need a second window: the exact error to paste, and where to paste it
        ghostButton(g, "play-copy-error", x + 160, by, 150, 44, "Copy the error", false);
        if (!DISCORD.isBlank()) ghostButton(g, "link-discord", x + 320, by, 150, 44, "Ask on Discord", false);
    }

    void badge(Graphics2D g, int cx, int cy, String s) {
        int was = ThemedGraphics.danger(g); // "!" means a problem: red whatever the accent
        g.setColor(Obsidian.alpha(Obsidian.DANGER, .16f));
        g.fill(new Ellipse2D.Double(cx - 20, cy - 20, 40, 40));
        g.setFont(interBold.deriveFont(20f));
        g.setColor(RED_HI);
        center(g, s, cx - 20, cy - 20, 40, 40);
        ThemedGraphics.mode(g, was);
    }

    /** A small dot: green when the instance is up to date, amber when Play will update it first, grey before the check. */
    void statusDot(Graphics2D g, int x, int y, Launcher.Instance i) {
        Color c = FAINT;
        if (i != null) {
            if (i.installed == null || i.dirty || i.pending != null) c = AMBER;
            else if (release != null) c = OK;
        }
        g.setColor(c);
        g.fill(new Ellipse2D.Double(x, y - 4, 7, 7));
    }

    /** A mod's real icon (rounded), or a neutral tile with its initial while there's none; faded when switched off. */
    void modIcon(Graphics2D g, int x, int y, int s, String name, Image img, boolean enabled) {
        Composite c0 = g.getComposite();
        if (!enabled) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.4f));
        if (img != null && img.getWidth(null) > 1) {
            Shape was = g.getClip();
            RoundRectangle2D r = new RoundRectangle2D.Double(x, y, s, s, s * 0.45, s * 0.45);
            g.setColor(Obsidian.N250);
            g.fill(r);
            g.clip(r);
            Object hint = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
            // small pixel-art icons stay crisp; big ones scale smoothly
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, img.getWidth(null) < s ? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
                    : RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(img, x, y, s, s, null);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, hint);
            g.setClip(was);
        } else tile(g, x, y, s, name);
        g.setComposite(c0);
    }

    /** A neutral rounded tile with the first letter of a name (when there's no picture). */
    void tile(Graphics2D g, int x, int y, int s, String name) {
        Shape box = Obsidian.rr(x, y, s, s, s * 0.28);
        g.setColor(Obsidian.N300);
        g.fill(box);
        String letter = name == null || name.isBlank() ? "?" : name.strip().substring(0, 1).toUpperCase();
        g.setFont(interSemi.deriveFont(s * 0.42f));
        g.setColor(Obsidian.N900);
        center(g, letter, x, y, s, s);
    }

    // ------------------------------------------------------------------ first run

    private void paintSetup(Graphics2D g) {
        int cw = 360, cardX = W - 24 - cw, cardY = 76, ch = H - cardY - 24;
        int mode = ThemedGraphics.island(g);
        paintPhoto(g, RAIL + 1, 0, W - RAIL - 1, H, false);
        int x = CX + 8, w = cardX - 40 - x, y = H - 172;
        g.setFont(display(52f));
        g.setColor(TEXT);
        g.drawString("Install Evade", x - 2, y);
        g.setFont(inter.deriveFont(15f));
        g.setColor(Obsidian.N900);
        int ly = y + 38;
        for (String l : wrapLines(g, "It gets its own folder and its own profile in your Minecraft Launcher, so your normal game stays as it is. "
                + "After this, Play keeps it up to date. In the game, Right Shift opens the Evade menu.", w, 4)) { g.drawString(l, x, ly); ly += 24; }
        ThemedGraphics.mode(g, mode);
        Obsidian.border(g, 0, 0, W, H, roundCorners ? RADIUS : 0, Obsidian.white(.07f));
        card(g, cardX, cardY, cw, ch, true);
        int ix = cardX + 24, iw = cw - 48;
        switch (play) {
            case UPDATING -> paintSetupProgress(g, ix, cardY, iw, ch);
            case ERROR -> paintSetupError(g, ix, cardY, iw, ch);
            default -> paintSetupOptions(g, ix, cardY, iw, ch);
        }
    }

    private void paintSetupOptions(Graphics2D g, int x, int y, int w, int h) {
        label(g, "Minecraft folder", x, y + 34);
        box(g, x, y + 44, w, 38);
        g.setFont(inter.deriveFont(12.5f));
        g.setColor(TEXT);
        g.drawString(ellipsize(g, settings.minecraftDir().toString(), w - 92), x + 12, y + 67);
        smallButton(g, "setup-folder", x + w - 72, y + 50, 64, 26, "Change");

        label(g, "Memory", x, y + 110);
        memoryChips(g, x, y + 120, w, setupMemory);
        g.setFont(inter.deriveFont(11f));
        g.setColor(DIM);
        String rec = "Recommended for this PC: " + recommendedGb + " GB";
        g.drawString(rec, x, y + 171);
        if (totalGb > 0) {
            g.setColor(FAINT);
            g.drawString(" of " + totalGb + " GB", x + g.getFontMetrics().stringWidth(rec), y + 171);
        }
        String[][] rows = {{"s-copy", "Copy my settings & servers", ""}, {"s-voice", "Voice chat (Simple Voice Chat)", "Voice chat"},
                {"s-perf", "FPS mods (Sodium & more)", "FPS mods"}, {"s-shaders", "Shaders (Iris + Photon)", "Shaders"}};
        boolean[] values = {setupCopy, setupVoice, setupPerf, setupShaders};
        boolean[] avail = {true, release == null || release.voiceChat() != null, release == null || !release.performance().isEmpty(),
                release == null || release.iris() != null};
        for (int i = 0; i < rows.length; i++) {
            int ry = y + 206 + i * 50;
            switchRow(g, rows[i][0], x, ry, w, avail[i] ? rows[i][1] : rows[i][2], values[i], avail[i]);
        }
        g.setFont(inter.deriveFont(11.5f));
        g.setColor(FAINT);
        g.setFont(inter.deriveFont(12f));
        String info;
        Color ic = DIM;
        if (releaseError != null) { info = EvadeInstaller.sentence(releaseError) + " Check your connection and press Retry."; ic = LauncherTheme.DANGER; }
        else if (release == null) info = "Checking for the latest version…";
        else info = "Evade " + release.evadeVersion() + " for Minecraft " + InstallerCore.mc() + ", with Evade Clips built in";
        List<String> lines = wrapLines(g, info, w - 14, 2);
        int iy = y + h - 108 - 16 * (lines.size() - 1);
        g.setColor(ic);
        g.fill(new Ellipse2D.Double(x, iy - 7, 6, 6));
        for (String line : lines) { g.drawString(line, x + 14, iy); iy += 16; }
        boolean retry = release == null && releaseError != null;
        bigButton(g, "setup-install", x, y + h - 84, w, 50, retry ? "Retry" : "Install Evade Client", release != null || retry);
        g.setFont(inter.deriveFont(11f));
        g.setColor(FAINT);
        center(g, "Requires a Minecraft Java Edition account", x, y + h - 30, w, 14);
    }

    private void paintSetupProgress(Graphics2D g, int x, int y, int w, int h) {
        g.setFont(monoBold.deriveFont(52f));
        g.setColor(TEXT);
        g.drawString(Math.round(shownProgress * 100) + "%", x - 2, y + 96);
        progressBar(g, x, y + 118, w, 8, shownProgress);
        g.setFont(inter.deriveFont(12.5f));
        g.setColor(DIM);
        g.drawString(ellipsizeEnd(g, headline(status), w), x, y + 146);
        g.setFont(inter.deriveFont(11.5f));
        g.setColor(FAINT);
        g.drawString(ellipsizeEnd(g, transferLine(), w), x, y + 166);
        boolean clips = InstallerCore.WINDOWS && release != null && release.ffmpegUrl() != null && !InstallerCore.ffmpegPresent();
        boolean extras = setupVoice || setupPerf || setupShaders;
        List<String> steps = new ArrayList<>(List.of("Fabric Loader", "Fabric API", "Evade Client"));
        List<Double> at = new ArrayList<>(List.of(0.15, 0.55, 0.75));
        if (extras) { steps.add("Extra mods"); at.add(0.83); }
        if (clips) { steps.add("Video engine for Clips"); at.add(0.96); }
        steps.add("Launcher profile");
        at.add(1.0);
        int sy = y + 196;
        for (int i = 0; i < steps.size(); i++) {
            boolean done = progress >= at.get(i);
            boolean active = !done && (i == 0 || progress >= at.get(i - 1));
            stepRow(g, x, sy, steps.get(i), done, active);
            sy += 36;
        }
    }

    private void paintSetupError(Graphics2D g, int x, int y, int w, int h) {
        badge(g, x + w / 2, y + 70, "!");
        g.setFont(interBold.deriveFont(19f));
        g.setColor(TEXT);
        center(g, "Install didn't finish", x, y + 112, w, 26);
        g.setFont(inter.deriveFont(12.5f));
        g.setColor(DIM);
        int ey = y + 160;
        for (String line : wrapLines(g, error, w, 9)) { g.drawString(line, x, ey); ey += 19; }
        bigButton(g, "setup-retry", x, y + h - 98, w, 50, "Try again", true);
        textLink(g, "setup-back", "Change options", x + w / 2, y + h - 26, 2);
    }

    // ------------------------------------------------------------------ instances

    private void paintInstances(Graphics2D g) {
        pageTitle(g, "Instances", "Each has its own mods, settings, worlds and Minecraft Launcher profile.");
        int lx = CX, ly = 100, lw = 320, lh = H - ly - 24;
        card(g, lx, ly, lw, lh, false);
        extras.paintInstanceList(g, lx, ly, lw, lh);
        ghostButton(g, "inst-new", lx + 16, ly + lh - 60, lw - 32, 44, "New instance", false, "plus");
        Launcher.Instance foc = focused();
        if (foc != null) paintInstanceDetail(g, foc, lx + lw + 24, ly, CW - lw - 24, lh);
    }

    /** An instance's tile: Evade's mark for Main, else a neutral tile with its initial. */
    void instanceTile(Graphics2D g, int x, int y, int s, Launcher.Instance i) {
        if (game.paintIcon(g, x, y, s, i)) return;
        if (i.isDefault()) {
            g.setColor(new Color(225, 29, 46, 40));
            g.fill(new RoundRectangle2D.Double(x, y, s, s, s * 0.6, s * 0.6));
            g.drawImage(mark, x + s / 5, y + s / 5, s * 3 / 5, s * 3 / 5, null);
        } else tile(g, x, y, s, i.name);
    }

    /** A settings row: the name (and a line under it) on the left, the control on the right, a hairline below. */
    void rowLabel(Graphics2D g, int x, int y, int h, String title, String sub, boolean last, int w) {
        rowLabel(g, x, y, h, title, sub, last, w, w);
    }

    /** As above, with the line under the name kept within {@code subW} (clear of a control on the right). */
    void rowLabel(Graphics2D g, int x, int y, int h, String title, String sub, boolean last, int w, int subW) {
        g.setFont(semi(13.5f, title));
        g.setColor(TEXT);
        int ty = sub == null ? y + h / 2 + 5 : y + h / 2 - 3;
        g.drawString(title, x, ty);
        if (sub != null) {
            g.setFont(inter.deriveFont(12f));
            g.setColor(FAINT);
            g.drawString(ellipsizeEnd(g, sub, subW), x, ty + 19);
        }
        if (!last) {
            // a 1 device-pixel divider that fades out at both ends
            double py = Obsidian.snapY(g, y + h);
            g.setPaint(Obsidian.linear(x, 0, x + w, 0, new float[]{0f, .06f, .94f, 1f},
                    Obsidian.white(0), Obsidian.white(.075f), Obsidian.white(.075f), Obsidian.white(0)));
            g.fill(new Rectangle2D.Double(x, py, w, Obsidian.px(g)));
        }
    }

    private void paintInstanceDetail(Graphics2D g, Launcher.Instance i, int x, int y, int w, int h) {
        card(g, x, y, w, h, false);
        int ix = x + 28, iw = w - 56;
        instanceTile(g, ix, y + 26, 52, i);
        g.setFont(interBold.deriveFont(22f));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, i.name, iw - 340), ix + 68, y + 50);
        g.setFont(inter.deriveFont(12.5f));
        g.setColor(i.dirty ? AMBER : DIM);
        g.drawString(ellipsizeEnd(g, i.dirty ? "Changed. Applied the next time you press Play." : "Profile “" + i.profileName() + "”", iw - 340), ix + 68, y + 72);
        boolean playing = i.id.equals(settings.selected);
        int toolsRight = ix + iw - 140 - 12;
        if (playing) {
            g.setFont(interSemi.deriveFont(12f));
            String s2 = "Play starts this one";
            int sw = g.getFontMetrics().stringWidth(s2) + 36;
            g.setColor(new Color(52, 211, 153, 26));
            g.fill(new RoundRectangle2D.Double(ix + iw - sw, y + 32, sw, 32, 32, 32));
            g.setColor(OK);
            g.fill(new Ellipse2D.Double(ix + iw - sw + 14, y + 45, 7, 7));
            g.drawString(s2, ix + iw - sw + 28, y + 53);
            toolsRight = ix + iw - sw - 12;
        } else smallPrimary(g, "inst-use", ix + iw - 140, y + 30, 140, 40, "Play this", "play");
        extras.paintInstanceTools(g, i, toolsRight, y + 30);

        int ctl = 300, cx = ix + iw - ctl, ry = y + 94, rh = 60;
        rowLabel(g, ix, ry, rh, "Folder", ellipsize(g, i.dir.toString(), iw - 408), false, iw);
        ghostButton(g, "inst-repair", ix + iw - 376, ry + 12, 120, 36, "Repair", false, "download");
        game.name("inst-repair", "Download Evade's files for this instance again and check each one (worlds, settings and your own mods stay)");
        ghostButton(g, "inst-export", ix + iw - 248, ry + 12, 120, 36, "Export", false, "external");
        ghostButton(g, "inst-folder", ix + iw - 120, ry + 12, 120, 36, "Open", false, "folder");
        game.name("inst-folder", "Open the instance folder in the file manager");
        game.name("inst-export", "Export this instance as a zip");
        ry += rh;
        rowLabel(g, ix, ry, rh, "Memory", tools.memoryLine(i.memoryGb, "How much Minecraft may use"), false, iw, iw - ctl - 12);
        if (tools.memoryWarn(i.memoryGb)) { g.setColor(AMBER); g.fill(new Ellipse2D.Double(ix - 12, ry + rh / 2 + 9, 6, 6)); }
        memoryChips(g, cx, ry + 12, ctl, i.memoryGb);
        ry += rh;
        boolean voice = release == null || release.voiceChat() != null, perf = release == null || !release.performance().isEmpty(), sh = release == null || release.iris() != null;
        String[][] rows = {{"inst-perf", "FPS mods", "Sodium, Lithium and friends"}, {"inst-shaders", "Shaders", ShaderPacks.rowText(i.shaderPacks)},
                {"inst-voice", "Voice chat", "Simple Voice Chat"},
                {"inst-packs", "Resource pack features", "Connected textures, custom items, entities and skies"},
                {"inst-lights", "Dynamic lights", "Held torches light up the area"}};
        boolean packs = release == null || !release.packFeatures().isEmpty(), lights = release == null || release.dynamicLights() != null;
        boolean[] val = {i.perf, i.shaders, i.voice, i.packs, i.lights}, av = {perf, sh, voice, packs, lights};
        if (!i.full()) {
            rows = new String[0][];
            rowLabel(g, ix, ry, rh, "Mods", "Evade is the only mod Minecraft " + i.mc + " needs: its FPS and PvP features are built in", false, iw);
        }
        // Rows tighten on small windows so the buttons below stay clear (the last row is Optional extras).
        int oh = Math.max(40, Math.min(rh - 8, (y + h - 28 - 40 - 10 - ry) / (rows.length + 1)));
        for (int k = 0; k < rows.length; k++) {
            rowLabel(g, ix, ry, oh, rows[k][1], av[k] ? rows[k][2] : "Not available right now", false, iw, k == 1 ? iw - 170 : iw);
            toggle(g, rows[k][0] + "-sw", ix + iw - 44, ry + oh / 2 - 12, val[k], av[k]);
            if (av[k]) hit(rows[k][0], new Rectangle(ix, ry, iw, oh));
            game.name(rows[k][0], rows[k][1] + ", " + (val[k] ? "on" : "off"));
            if (k == 1 && av[k]) tools.shaderPacks.paintRowButton(g, i, ix, ry, oh, iw); // the Shader packs chooser
            ry += oh;
        }
        if (i.full()) tools.paintExtrasRow(g, i, ix, ry, oh, iw);

        int by = y + h - 28 - 40, bw = (iw - 4 * 10) / 5;
        ghostButton(g, "inst-copy", ix, by, bw, 40, "Copy settings", false, "copy");
        ghostButton(g, "inst-rename", ix + (bw + 10), by, bw, 40, "Rename", false);
        ghostButton(g, "inst-dup", ix + 2 * (bw + 10), by, bw, 40, "Duplicate", false, "duplicate");
        ghostButton(g, "inst-more", ix + 3 * (bw + 10), by, bw, 40, "More", false, "list");
        game.name("inst-more", "More: start in safe mode, desktop shortcut, optional extras");
        if (!i.isDefault()) ghostButton(g, "inst-del", ix + 4 * (bw + 10), by, bw, 40, "Delete", true, "trash");
        else {
            g.setFont(inter.deriveFont(12f));
            g.setColor(FAINT);
            center(g, "Main stays", ix + 4 * (bw + 10), by, bw, 40);
        }
    }

    // ------------------------------------------------------------------ mods

    private Rectangle paintMods(Graphics2D g) {
        Launcher.Instance sel = selected();
        pageTitle(g, "Mods", "Mods for one instance. Switching one off keeps it, so you can turn it back on later.");
        // instance picker
        g.setFont(interSemi.deriveFont(12.5f));
        String nm = sel != null ? sel.name : "—";
        int pw = Math.min(220, g.getFontMetrics().stringWidth(nm) + 74);
        int px = CX + CW - pw;
        float t = anim("mods-instance", "mods-instance".equals(hovered));
        g.setColor(mix(CARD_2, Obsidian.N300, t));
        g.fill(new RoundRectangle2D.Double(px, 96, pw, 40, 16, 16));
        icon(g, "instances", px + 22, 116, 15, DIM);
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, nm, pw - 70), px + 40, 121);
        icon(g, "chevron-down", px + pw - 20, 116, 9, DIM);
        hit("mods-instance", new Rectangle(px, 96, pw, 40));

        // tabs
        int ty = 100;
        tab(g, "tab-installed", CX, ty, "Installed", mods.size(), !browse);
        tab(g, "tab-browse", CX + 140, ty, "Browse Modrinth", -1, browse);
        g.setColor(HAIRLINE);
        g.fillRect(CX, ty + 38, CW, 1);

        int y = ty + 52, h = H - y - 24;
        if (!browse) { paintInstalledMods(g, sel, CX, y, CW, h); return null; }
        return paintBrowse(g, CX, y, CW, h);
    }

    void tab(Graphics2D g, String id, int x, int y, String label, int count, boolean on) {
        float t = anim(id, id.equals(hovered));
        g.setFont(on ? semi(13.5f, label) : inter.deriveFont(13.5f));
        g.setColor(on ? TEXT : mix(DIM, TEXT, t));
        g.drawString(label, x, y + 22);
        int w = g.getFontMetrics().stringWidth(label);
        if (count >= 0) {
            g.setFont(interBold.deriveFont(10.5f));
            String c = String.valueOf(count);
            int cw = g.getFontMetrics().stringWidth(c) + 12;
            Obsidian.tag(g, x + w + 8, y + 9, cw, 17, false);
            g.setColor(on ? Obsidian.N900 : FAINT);
            center(g, c, x + w + 8, y + 9, cw, 17);
            w += cw + 8;
        }
        Obsidian.tabIndicator(g, x, y + 34, w, anim(id + "-on", on));
        hit(id, new Rectangle(x - 6, y, w + 12, 36));
        game.name(id, label + " tab" + (count >= 0 ? ", " + count : "") + (on ? ", selected" : ""));
    }

    private void paintInstalledMods(Graphics2D g, Launcher.Instance sel, int x, int y, int w, int h) {
        card(g, x, y, w, h, false);
        if (mods.isEmpty()) {
            g.setFont(interBold.deriveFont(15f));
            g.setColor(TEXT);
            center(g, sel != null && sel.installed == null ? "Nothing installed yet" : "No mods here", x, y + h / 2 - 40, w, 20);
            g.setFont(inter.deriveFont(12.5f));
            g.setColor(DIM);
            center(g, sel != null && sel.installed == null ? "Press Play once to install Evade Client in this instance." : "Find mods under Browse Modrinth.", x, y + h / 2 - 12, w, 18);
            ghostButton(g, "tab-browse", x + w / 2 - 90, y + h / 2 + 16, 180, 36, "Browse Modrinth", false);
            return;
        }
        Rectangle area = new Rectangle(x + 1, y + 8, w - 2, h - 58);
        float off = scrollOf("mods");
        Shape was = g.getClip();
        g.clip(area);
        clip = area;
        int ry = y + 10 - Math.round(off);
        for (int n = 0; n < mods.size(); n++) {
            Mods.Entry e = mods.get(n);
            if (ry + 58 >= area.y && ry <= area.y + area.height) {
                if (n % 2 == 1) {
                    g.setColor(new Color(255, 255, 255, 5));
                    g.fill(new RoundRectangle2D.Double(x + 10, ry, w - 20, 56, 24, 24));
                }
                Color fade = e.enabled() ? TEXT : FAINT;
                modIcon(g, x + 22, ry + 9, 38, e.name(), "Evade".equals(e.option()) && e.name().startsWith("Evade") ? mark : ModIcons.get(e.file(), this::repaint), e.enabled());
                g.setFont(interSemi.deriveFont(13f));
                g.setColor(fade);
                String name = ellipsizeEnd(g, e.name(), 300);
                g.drawString(name, x + 68, ry + 25);
                int vx = x + 68 + g.getFontMetrics().stringWidth(name) + 8;
                g.setFont(inter.deriveFont(11.5f));
                g.setColor(FAINT);
                if (!e.version().isEmpty()) g.drawString(ellipsizeEnd(g, e.version(), 140), vx, ry + 25);
                g.setColor(e.enabled() ? DIM : FAINT);
                String desc = !e.description().isEmpty() ? e.description() : e.fileName();
                g.drawString(ellipsizeEnd(g, desc, w - 330), x + 68, ry + 43);

                int rx = x + w - 30;
                if (e.managed()) {
                    String tag = e.option().equals("Evade") ? "Required" : e.option();
                    g.setFont(interBold.deriveFont(10f));
                    int tw = g.getFontMetrics().stringWidth(tag) + 18;
                    boolean ev = e.option().equals("Evade");
                    g.setColor(ev ? new Color(225, 29, 46, 36) : new Color(255, 255, 255, 12));
                    g.fill(new RoundRectangle2D.Double(rx - tw, ry + 17, tw, 22, 22, 22));
                    g.setColor(ev ? RED_HI : DIM);
                    center(g, tag, rx - tw, ry + 17, tw, 22);
                    if (!ev) {
                        g.setFont(inter.deriveFont(10.5f));
                        g.setColor(FAINT);
                        String m = "set in Instances";
                        g.drawString(m, rx - tw - 10 - g.getFontMetrics().stringWidth(m), ry + 32);
                    }
                } else {
                    iconButton(g, "mod-remove:" + n, rx - 32, ry + 12, 32, "trash", true);
                    toggle(g, "mod-toggle:" + n, rx - 32 - 56, ry + 18, e.enabled(), true);
                    if (!e.enabled()) {
                        g.setFont(inter.deriveFont(11f));
                        g.setColor(FAINT);
                        g.drawString("Off", rx - 32 - 56 - 28, ry + 32);
                    }
                }
            }
            ry += 58;
        }
        int content = ry + Math.round(off) - (y + 10);
        g.setClip(was);
        clip = null;
        scrollArea(g, "mods", area, content);
        g.setColor(BORDER);
        g.fillRect(x + 1, y + h - 50, w - 2, 1);
        g.setFont(inter.deriveFont(11.5f));
        g.setColor(FAINT);
        long off2 = mods.stream().filter(m -> !m.enabled()).count();
        g.drawString(mods.size() + " mods" + (off2 > 0 ? ", " + off2 + " switched off" : "") + ". Evade and its extras are kept up to date by Play", x + 24, y + h - 20);
        ghostButton(g, "mods-folder", x + w - 24 - 170, y + h - 41, 170, 32, "Open mods folder", false);
    }

    private Rectangle paintBrowse(Graphics2D g, int x, int y, int w, int h) {
        // search box
        box(g, x, y, w, 44);
        icon(g, "search", x + 22, y + 22, 14, DIM);
        Rectangle field = new Rectangle(x + 42, y + 8, w - 160, 28);
        if (searchField.getText().isEmpty()) {
            g.setFont(inter.deriveFont(13f));
            g.setColor(FAINT);
            g.drawString((String) searchField.getClientProperty("placeholder"), field.x + 1, y + 27);
        }
        g.setFont(inter.deriveFont(11f));
        g.setColor(FAINT);
        String facet = "Fabric · " + InstallerCore.mc();
        g.drawString(facet, x + w - 18 - g.getFontMetrics().stringWidth(facet), y + 26);

        int ly = y + 58, lh = h - 58;
        card(g, x, ly, w, lh, false);
        if (hits.isEmpty()) {
            g.setFont(inter.deriveFont(12.5f));
            g.setColor(searchError != null ? LauncherTheme.DANGER : DIM);
            String msg = searching ? "Searching Modrinth…" : searchError != null ? EvadeInstaller.sentence(searchError) : "No mods found for “" + lastQuery + "”.";
            center(g, msg, x, ly + lh / 2 - 20, w, 18);
            if (searchError != null && !searching) ghostButton(g, "search-retry", x + w / 2 - 70, ly + lh / 2 + 6, 140, 34, "Try again", false);
            return field;
        }
        Rectangle area = new Rectangle(x + 1, ly + 8, w - 2, lh - 16);
        float off = scrollOf("browse");
        Shape was = g.getClip();
        g.clip(area);
        clip = area;
        int ry = ly + 10 - Math.round(off);
        for (int n = 0; n < hits.size(); n++) {
            Mods.Hit hh = hits.get(n);
            if (ry + 70 >= area.y && ry <= area.y + area.height) {
                if (n % 2 == 1) {
                    g.setColor(new Color(255, 255, 255, 5));
                    g.fill(new RoundRectangle2D.Double(x + 10, ry, w - 20, 68, 24, 24));
                }
                modIcon(g, x + 22, ry + 13, 42, hh.title(), ModIcons.url(hh.iconUrl(), this::repaint), true);
                g.setFont(interSemi.deriveFont(13.5f));
                g.setColor(TEXT);
                String title = ellipsizeEnd(g, hh.title(), 280);
                g.drawString(title, x + 78, ry + 26);
                int titleW = g.getFontMetrics().stringWidth(title);
                g.setFont(inter.deriveFont(11.5f));
                g.setColor(FAINT);
                g.drawString("by " + hh.author() + ", " + Mods.count(hh.downloads()) + " downloads", x + 78 + titleW + 10, ry + 26);
                g.setColor(DIM);
                g.setFont(inter.deriveFont(12f));
                g.drawString(ellipsizeEnd(g, hh.description(), w - 260), x + 78, ry + 47);

                String st = modState.get(hh.projectId());
                String option = InstallerCore.optionForSlug(hh.slug());
                int bx = x + w - 30 - 130;
                if (option != null) {
                    g.setFont(inter.deriveFont(11f));
                    g.setColor(FAINT);
                    center(g, "Part of " + option, bx, ry + 18, 130, 32);
                } else if ("installing".equals(st)) {
                    g.setColor(new Color(0x2A1418));
                    g.fill(new RoundRectangle2D.Double(bx, ry + 18, 130, 32, 16, 16));
                    int pw2 = (int) (130 * Math.max(0.06, modProgress));
                    g.setColor(new Color(225, 29, 46, 140));
                    g.fill(new RoundRectangle2D.Double(bx, ry + 18, pw2, 32, 16, 16));
                    g.setFont(interSemi.deriveFont(12f));
                    g.setColor(TEXT);
                    center(g, "Installing…", bx, ry + 18, 130, 32);
                } else if ("installed".equals(st) || installedProjects.contains(hh.projectId())) {
                    g.setColor(new Color(52, 211, 153, 22));
                    g.fill(new RoundRectangle2D.Double(bx, ry + 18, 130, 32, 16, 16));
                    icon(g, "check", bx + 34, ry + 34, 10, OK);
                    g.setFont(interSemi.deriveFont(12f));
                    g.setColor(OK);
                    g.drawString("Installed", bx + 46, ry + 38);
                } else {
                    smallPrimary(g, "hit-install:" + n, bx, ry + 18, 130, 32, "Install", "download");
                    if (st != null) {
                        g.setFont(inter.deriveFont(10.5f));
                        g.setColor(RED_HI);
                        String m = ellipsizeEnd(g, st, w - 260);
                        g.drawString(m, x + 78, ry + 64);
                    }
                }
            }
            ry += 74;
        }
        if (hits.size() < hitsTotal) {
            ghostButton(g, "mods-more", x + w / 2 - 80, ry + 6, 160, 34, searching ? "Loading…" : "Load more", false);
            ry += 50;
        }
        int content = ry + Math.round(off) - (ly + 10);
        g.setClip(was);
        clip = null;
        scrollArea(g, "browse", area, content);
        return field;
    }

    // ------------------------------------------------------------------ settings

    private Rectangle paintSettings(Graphics2D g) {
        pageTitle(g, "Settings", null);
        int y = 92;
        if (clipsBlocked) {
            clipsBanner(g, CX, y, CW);
            y += 76 + 16;
        }
        int lw = 600, rw = CW - lw - 24;
        // Game on top, Appearance under it (one line per row when the window is short of room)
        int full = 56 + 4 * 66 + 44, room = H - 24 - y - 24;
        boolean compactLook = room - full < ViewExtras.appearanceHeight(false);
        int h = Math.min(full, room - ViewExtras.appearanceHeight(compactLook));
        // ---- Game
        int lx = CX;
        card(g, lx, y, lw, h, false);
        int ix = lx + 28, iw = lw - 56, ctl = 300, cx = ix + iw - ctl;
        g.setFont(interBold.deriveFont(17f));
        g.setColor(TEXT);
        g.drawString("Game", ix, y + 40);
        int ry = y + 56, rh = 66;
        rowLabel(g, ix, ry, rh, "Minecraft folder", ellipsize(g, settings.minecraftDir().toString(), iw - 200), false, iw);
        ghostButton(g, "open-mc", ix + iw - 172, ry + 15, 84, 36, "Open", false);
        ghostButton(g, "set-folder", ix + iw - 80, ry + 15, 80, 36, "Change", false);
        ry += rh;
        rowLabel(g, ix, ry, rh, "Memory for new instances", tools.memoryLine(settings.defaultMemoryGb,
                "Recommended here: " + recommendedGb + " GB" + (totalGb > 0 ? " of " + totalGb + " GB" : "")), false, iw, iw - ctl - 12);
        memoryChips(g, cx, ry + 15, ctl, settings.defaultMemoryGb);
        ry += rh;
        rowLabel(g, ix, ry, rh, "Java", "Optional: leave empty", false, iw);
        int fw = ctl - 88;
        box(g, cx, ry + 15, fw, 36);
        Rectangle field = new Rectangle(cx + 12, ry + 19, fw - 44, 28);
        if (javaField.getText().isEmpty()) {
            g.setFont(inter.deriveFont(12.5f));
            g.setColor(FAINT);
            g.drawString("Minecraft Launcher's own", cx + 13, ry + 38);
        } else {
            float tc = anim("java-clear", "java-clear".equals(hovered));
            icon(g, "close-x", cx + fw - 18, ry + 33, 10, mix(FAINT, TEXT, tc));
            hit("java-clear", new Rectangle(cx + fw - 32, ry + 19, 28, 28));
        }
        ghostButton(g, "java-browse", cx + fw + 8, ry + 15, 80, 36, "Browse", false);
        ry += rh;
        rowLabel(g, ix, ry, rh, "Folders", "Open where things live", true, iw);
        int bw = (ctl - 16) / 3;
        ghostButton(g, "open-inst", cx, ry + 15, bw, 36, "Instance", false);
        ghostButton(g, "open-clips", cx + bw + 8, ry + 15, bw, 36, "Clips", false);
        ghostButton(g, "open-data", cx + 2 * (bw + 8), ry + 15, bw, 36, "Launcher", false);
        g.setFont(inter.deriveFont(12f));
        g.setColor(FAINT);
        int hy = ry + rh + 24;
        String hint = h >= 56 + 4 * 66 + 84 ? "Java: only set one if you know you need it. The Minecraft Launcher picks the right Java for "
                + "each version; a path set here is used by every 1.21.11 instance (javaw.exe on Windows)."
                : ""; // the row already says "Optional: leave empty" (CRITIQUE3: the hint was said twice)
        for (String line : wrapLines(g, hint, iw, 3)) {
            if (hy > y + h - 16) break;
            g.drawString(line, ix, hy);
            hy += 17;
        }
        extras.paintAppearance(g, lx, y + h + 24, lw, H - 24 - (y + h + 24));

        // ---- Launcher
        int rx = lx + lw + 24, jx = rx + 24, jw = rw - 48;
        boolean tray = clips != null && clips.settings.minimizeToTray;
        int lh = (clips != null ? 56 + 4 * 58 + 8 : 56 + 2 * 58 + 8) + (InstallerCore.WINDOWS ? 58 : 0);
        card(g, rx, y, rw, lh, false);
        g.setFont(interBold.deriveFont(17f));
        g.setColor(TEXT);
        g.drawString("Launcher", jx, y + 40);
        int sy = y + 52;
        sy = toggleRow(g, "set-close", jx, sy, jw, "Hide on Play", tray ? "To the tray: Clips keeps recording" : "Once the Minecraft Launcher opens", settings.closeOnPlay, false);
        sy = toggleRow(g, "set-updates", jx, sy, jw, "Launcher updates", "Ask when a newer version is out", settings.checkUpdates, clips == null && !InstallerCore.WINDOWS);
        if (InstallerCore.WINDOWS)
            sy = toggleRow(g, "set-gpu", jx, sy, jw, "Faster graphics card", "Windows graphics setting for Minecraft's Java", settings.preferGpu, clips == null);
        if (clips != null) {
            sy = toggleRow(g, "set-replay", jx, sy, jw, "Instant replay", "Evade Clips records while you play", clips.settings.replayEnabled, false);
            toggleRow(g, "set-tray", jx, sy, jw, "Keep running in the tray", "When the window is closed", tray, true);
        }

        // ---- About
        int ay = y + lh + 24, ah = H - 24 - ay;
        card(g, rx, ay, rw, ah, false);
        g.drawImage(mark, jx, ay + 22, 36, 36, null);
        g.setFont(interBold.deriveFont(15f));
        g.setColor(TEXT);
        g.drawString("Evade Launcher", jx + 48, ay + 38);
        g.setFont(inter.deriveFont(12f));
        g.setColor(FAINT);
        g.drawString(ellipsizeEnd(g, "Launcher " + version + (clientVersion(selected()) != null ? ", Client " + clientVersion(selected()) : "") + "", jw - 48), jx + 48, ay + 56);
        int ly = ay + ah - 20 - 36;
        paintVersionRows(g, jx, ay + 76, jw, ly - 4);
        if (legacyClips && !clipsBlocked) {
            ghostButton(g, "clips-legacy", jx, ly, jw, 36, "Remove the old Evade Clips app", true, "trash");
        } else {
            List<String[]> links = new ArrayList<>();
            links.add(new String[]{"link-site", "Website", "globe"});
            links.add(new String[]{"link-docs", "Guides", "book"});
            links.add(new String[]{"link-changelog", "Changelog", "list"});
            if (!DISCORD.isBlank()) links.add(new String[]{"link-discord", "Discord", "chat"});
            int n = links.size(), lw2 = (jw - (n - 1) * 8) / n;
            for (int i = 0; i < n; i++) ghostButton(g, links.get(i)[0], jx + i * (lw2 + 8), ly, lw2, 36, links.get(i)[1], false, links.get(i)[2]);
        }
        return field;
    }

    /** A label with a line under it on the left and a switch on the right. Returns the y of the next row. */
    int toggleRow(Graphics2D g, String id, int x, int y, int w, String title, String sub, boolean on, boolean last) {
        int h = 58;
        rowLabel(g, x, y, h, title, sub, last, w);
        toggle(g, id + "-sw", x + w - 40, y + h / 2 - 10, on, true);
        hit(id, new Rectangle(x, y, w, h));
        game.name(id, title + ", " + (on ? "on" : "off") + (sub != null ? ". " + sub : ""));
        return y + h;
    }

    /** Evade, Fabric Loader and Fabric API: installed (in the selected instance) and newest, each with its icon. */
    /** The version rows from {@code y}; a row that would reach past {@code bottom} (the buttons) is left out. */
    private void paintVersionRows(Graphics2D g, int x, int y, int w, int bottom) {
        Launcher.Instance sel = selected();
        InstallerCore.Installed in = sel != null ? sel.installed : null;
        Path apiJar = null;
        if (sel != null) {
            for (Mods.Entry e : mods) if ("fabric-api".equals(e.id()) || e.fileName().startsWith("fabric-api")) apiJar = e.file();
            if (apiJar == null && in != null) apiJar = sel.dir.resolve("mods").resolve("fabric-api-" + in.fabricApiVersion() + ".jar");
        }
        Image api = apiJar != null && java.nio.file.Files.isRegularFile(apiJar) ? ModIcons.get(apiJar, this::repaint) : null;
        Object[][] rows = {
                {"Evade Client", mark, in != null ? in.evadeVersion() : "—", release != null ? release.evadeVersion() : "…"},
                {"Fabric Loader", null, in != null ? in.loaderVersion() : "—", release != null ? release.loaderVersion() : "…"},
                {"Fabric API", api, in != null ? InstallerCore.shortVersion(in.fabricApiVersion()) : "—", release != null ? InstallerCore.shortVersion(release.fabricApiVersion()) : "…"}};
        if (sel != null && !sel.full()) rows = java.util.Arrays.copyOf(rows, 2); // no Fabric API on 1.8.9
        // Sodium too (the mod players ask about most): the build in this instance and the one Evade was tested with.
        Object[] sodium = sodiumRow(sel);
        if (sodium != null) {
            Object[][] more = java.util.Arrays.copyOf(rows, rows.length + 1);
            more[rows.length] = sodium;
            rows = more;
        }
        int ry = y;
        // One check column for every row (CRITIQUE3: right-aligned versions of different widths made it ragged).
        g.setFont(interSemi.deriveFont(12.5f));
        int verW = 0;
        for (Object[] r : rows) verW = Math.max(verW, g.getFontMetrics().stringWidth((String) r[3]));
        for (Object[] r : rows) {
            if (ry + 40 > bottom) break;
            modIcon(g, x, ry + 6, 32, (String) r[0], (Image) r[1], true);
            g.setFont(interSemi.deriveFont(13f));
            g.setColor(TEXT);
            g.drawString((String) r[0], x + 46, ry + 27);
            String have = (String) r[2], latest = (String) r[3];
            boolean same = have.equals(latest) || release == null;
            g.setFont(interSemi.deriveFont(12.5f));
            FontMetrics fm = g.getFontMetrics();
            int lx = x + w - fm.stringWidth(latest);
            g.setColor(same ? DIM : RED_HI);
            g.drawString(latest, lx, ry + 27);
            if (!same) {
                g.setFont(inter.deriveFont(12.5f));
                String a = have + "  →  ";
                g.setColor(FAINT);
                g.drawString(a, lx - g.getFontMetrics().stringWidth(a), ry + 27);
            } else icon(g, "check", x + w - verW - 16, ry + 22, 10, release == null ? FAINT : OK);
            ry += 44;
        }
    }

    /** Sodium's row for {@link #paintVersionRows}: installed and Evade's tested build, or null when neither is known. */
    private Object[] sodiumRow(Launcher.Instance sel) {
        Mods.Entry have = null;
        if (sel != null) for (Mods.Entry e : mods) if ("sodium".equals(e.id())) { have = e; break; }
        InstallerCore.ModFile want = null;
        if (release != null && release.performance() != null)
            for (InstallerCore.ModFile f : release.performance()) if ("Sodium".equalsIgnoreCase(f.name())) { want = f; break; }
        if (have == null) return null; // not in this instance (or the mod list hasn't loaded): nothing to compare
        Image icon = ModIcons.get(have.file(), this::repaint);
        String installed = InstallerCore.sodiumShort(have.version());
        return new Object[]{"Sodium", icon, installed, want != null ? InstallerCore.sodiumShort(want.version()) : installed};
    }

    private void settingRow(Graphics2D g, String id, int x, int y, int w, String title, String sub, boolean on) {
        g.setFont(inter.deriveFont(13f));
        g.setColor(TEXT);
        g.drawString(title, x, y + 15);
        g.setFont(inter.deriveFont(11f));
        g.setColor(FAINT);
        g.drawString(sub, x, y + 32);
        toggle(g, id + "-sw", x + w - 38, y + 6, on, true);
        hit(id, new Rectangle(x, y - 2, w, 40));
    }

    // ------------------------------------------------------------------ overlays

    private void paintToast(Graphics2D g) {
        if (toast == null) return;
        long age = System.currentTimeMillis() - toastAt;
        if (age > 3600) { toast = null; return; }
        // enter: dur.base on ease.standard; exit: faster, accelerating away
        float in = Math.min(1f, age / 220f), out = age > 3200 ? Math.min(1f, (age - 3200) / 400f) : 0f;
        in = 1 - (1 - in) * (1 - in) * (1 - in);
        out = out * out;
        float a = LauncherTheme.reduceMotion() ? (age > 3200 ? 1 - out : 1f) : in * (1 - out);
        g.setFont(interSemi.deriveFont(12.5f));
        int tw = g.getFontMetrics().stringWidth(toast) + 50;
        int x = CX + (CW - tw) / 2, y = H - 64 + (LauncherTheme.reduceMotion() ? 0 : Math.round((1 - in) * 12 + out * 6));
        Composite was = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.max(0, Math.min(1, a))));
        Obsidian.surface(g, x, y, tw, 38, 19, Obsidian.E4, Obsidian.N300, 0);
        g.setColor(RED_HI);
        g.fill(new Ellipse2D.Double(x + 16, y + 16, 6, 6));
        g.setColor(TEXT);
        g.drawString(toast, x + 32, y + 24);
        g.setComposite(was);
    }

    private void paintPopup(Graphics2D g) {
        Popup p = popup;
        int h = p.items().size() * 38 + 12;
        Obsidian.surface(g, p.x(), p.y(), p.w(), h, Obsidian.R_MD, Obsidian.E4, CARD, 0);
        int y = p.y() + 6;
        for (String[] it : p.items()) {
            float t = anim(it[0], it[0].equals(hovered));
            if (t > 0) {
                g.setColor(Obsidian.alpha(Obsidian.N400, .55f * t));
                g.fill(Obsidian.rr(p.x() + 6, y, p.w() - 12, 38, Obsidian.R_SM - 2));
            }
            g.setFont(inter.deriveFont(13f));
            g.setColor(TEXT);
            g.drawString(ellipsizeEnd(g, it[1], p.w() - 56), p.x() + 18, y + 24);
            if (!it[2].isEmpty()) icon(g, "check", p.x() + p.w() - 26, y + 19, 10, RED_HI);
            hitMap.put(it[0], new Rectangle(p.x() + 6, y, p.w() - 12, 38));
            y += 38;
        }
    }

    private Rectangle paintModal(Graphics2D g) {
        Modal m = modal;
        scrim(g);
        boolean server = m.kind().equals("server");
        boolean text = m.kind().equals("create") || m.kind().equals("rename") || m.kind().equals("group") || server || m.kind().startsWith("c:text");
        boolean create = m.kind().equals("create");
        int w = 440, h = text ? (create ? 470 : server ? 346 : 256) : 200;
        int x = (W - w) / 2, y = (H - h) / 2;
        card(g, x, y, w, h, true);
        int ix = x + 28, iw = w - 56;
        g.setFont(interBold.deriveFont(19f));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, m.title(), iw), ix, y + 46);
        g.setFont(inter.deriveFont(12.5f));
        g.setColor(DIM);
        int ly = y + 72;
        for (String line : wrapLines(g, m.body(), iw, 3)) { g.drawString(line, ix, ly); ly += 18; }
        Rectangle field = null;
        if (text) {
            int fy = ly + 8;
            label(g, m.kind().startsWith("c:") ? content.fieldLabel(m) : "Name", ix, fy + 6);
            box(g, ix, fy + 16, iw, 40);
            field = new Rectangle(ix + 12, fy + 22, iw - 24, 28);
            if (modalField.getText().isEmpty()) {
                g.setFont(inter.deriveFont(13f));
                g.setColor(FAINT);
                g.drawString(server ? "Optional: shown under the icon" : m.kind().startsWith("c:") ? content.fieldHint(m) : "PvP, Survival, Builds…", ix + 13, fy + 41);
            }
            if (server) {
                label(g, "Address", ix, fy + 84);
                box(g, ix, fy + 94, iw, 40);
                if (modalField2.getText().isEmpty()) {
                    g.setFont(inter.deriveFont(13f));
                    g.setColor(FAINT);
                    g.drawString("play.example.net or 1.2.3.4:25565", ix + 13, fy + 119);
                }
            }
            if (create) {
                label(g, "Copy game settings from", ix, fy + 84);
                String from = "Nothing (fresh settings)";
                if ("vanilla".equals(modalCopyFrom)) from = "Minecraft (your normal game)";
                for (Launcher.Instance i : instances) if (i.id.equals(modalCopyFrom)) from = i.name;
                float t = anim("modal-copy", "modal-copy".equals(hovered));
                Obsidian.secondary(g, ix, fy + 94, iw, 40, Obsidian.R_SM, t, press("modal-copy"));
                g.setFont(inter.deriveFont(13f));
                g.setColor(TEXT);
                g.drawString(from, ix + 13, fy + 119);
                icon(g, "chevron-down", ix + iw - 20, fy + 114, 9, DIM);
                hitMap.put("modal-copy", new Rectangle(ix, fy + 94, iw, 40));
                tools.paintTemplates(g, ix, fy + 156, iw);
            }
        }
        boolean danger = m.kind().equals("delete") || m.kind().equals("remove-mod") || m.kind().startsWith("c:del");
        int bw = 130;
        ghostButton(g, "modal-cancel", x + w - 28 - 2 * bw - 10, y + h - 64, bw, 40, "Cancel", false);
        if (danger) ghostButton(g, "modal-ok", x + w - 28 - bw, y + h - 64, bw, 40, m.confirm(), true, null, true);
        else smallPrimary(g, "modal-ok", x + w - 28 - bw, y + h - 64, bw, 40, m.confirm(), null);
        return field;
    }

    /** A progress bar: a quiet track and a solid red fill. */
    void progressBar(Graphics2D g, int x, int y, int w, int h, double f) {
        LoadingArt.bar(g, x, y, w, h, Math.max(0, f), 0, false);
    }

    /**
     * A one-line status note at baseline {@code y}: quiet text, or (when it asks for attention) the callout: a warning
     * icon and the text on a warn-tinted panel with a hairline, like the game's callouts. Never bare yellow text.
     */
    void note(Graphics2D g, String text, int x, int y, int maxW, boolean warn) {
        g.setFont(inter.deriveFont(12f));
        if (!warn) {
            g.setColor(FAINT);
            g.drawString(ellipsizeEnd(g, text, maxW), x, y);
            return;
        }
        String s = ellipsizeEnd(g, text, maxW - 44);
        int tw = g.getFontMetrics().stringWidth(s) + 44;
        Obsidian.callout(g, x - 2, y - 19, tw, 28, AMBER);
        icon(g, "alert", x + 13, y - 5, 13, AMBER);
        g.setColor(Obsidian.N900);
        g.drawString(s, x + 30, y);
    }

    /** The page pushed back behind a dialog. */
    void scrim(Graphics2D g) {
        g.setColor(Obsidian.alpha(Obsidian.N0, .72f));
        g.fill(Obsidian.rr(0, 0, W, H, roundCorners ? RADIUS : 0));
    }

    // ------------------------------------------------------------------ widgets

    void hit(String id, Rectangle r) {
        if (clip != null) r = r.intersection(clip);
        if (!r.isEmpty()) hitMap.put(id, r);
    }

    void scrollArea(Graphics2D g, String id, Rectangle area, int contentH) {
        scrollAreas.put(id, new int[]{area.x, area.y, area.width, area.height, contentH});
        float[] s = scroll.computeIfAbsent(id, k -> new float[2]);
        float max = Math.max(0, contentH - area.height);
        if (s[0] > max) s[0] = max;
        if (s[1] > max) s[1] = max;
        if (contentH <= area.height) return;
        // overlay scrollbar: 4 wide (6 under the cursor), never red
        Point m = mouse;
        boolean over = m != null && area.contains(m);
        float t = anim("sb:" + id, over);
        int th = Math.max(30, area.height * area.height / contentH);
        int ty = area.y + Math.round((area.height - th) * (s[1] / max));
        double bw = 4 + 2 * t;
        g.setColor(Obsidian.white(.16f + .14f * t));
        g.fill(Obsidian.rr(area.x + area.width - 4 - bw, ty, bw, th, bw / 2));
        // soft fade at the bottom edge so cut-off rows don't end abruptly
        if (s[1] < max - 1) {
            g.setPaint(Obsidian.linear(0, area.y + area.height - 28, 0, area.y + area.height, Obsidian.alpha(CARD, 0), Obsidian.alpha(CARD, .92f)));
            g.fillRect(area.x, area.y + area.height - 28, area.width - 12, 28);
        }
    }

    void memoryChips(Graphics2D g, int x, int y, int w, int value) {
        int[] opts = memoryChoices;
        // a segmented control: a sunken pill track and a raised thumb that glides to the chosen size (never red)
        Obsidian.sunken(g, x, y, w, 36, 18, FIELD, 0);
        int sw = (w - 8) / Math.max(1, opts.length);
        int chosen = -1;
        for (int i = 0; i < opts.length; i++) if (value == opts[i]) chosen = i;
        if (chosen >= 0) {
            float tx = x + 4 + chosen * sw;
            float[] gg = goo("mem-thumb@" + x + "," + y, tx, tx + sw);
            Obsidian.gooThumb(g, gg[0], gg[1], y + 4, 28, gg[2]);
        }
        for (int i = 0; i < opts.length; i++) {
            int sx = x + 4 + i * sw;
            String id = "mem:" + opts[i];
            boolean on = value == opts[i];
            float t = anim(id, id.equals(hovered));
            if (!on && t > 0.01f) {
                g.setColor(new Color(255, 255, 255, Math.round(10 * t)));
                g.fill(Obsidian.rr(sx, y + 4, sw, 28, 14));
            }
            g.setFont(semi(12.5f, "GB"));
            g.setColor(on ? TEXT : mix(FAINT, TEXT, t));
            center(g, opts[i] + " GB", sx, y + 4, sw, 28);
            hit(id, new Rectangle(sx, y + 4, sw, 28));
        }
    }

    private void switchRow(Graphics2D g, String id, int x, int y, int w, String text, boolean value, boolean available) {
        g.setFont(inter.deriveFont(13f));
        if (available) {
            g.setColor(TEXT);
            g.drawString(text, x, y + 14);
            toggle(g, id + "-sw", x + w - 38, y, value, true);
            hit(id, new Rectangle(x, y - 4, w, 28));
        } else {
            g.setColor(FAINT);
            g.drawString(text, x, y + 14);
            int nx = x + g.getFontMetrics().stringWidth(text) + 8;
            g.setFont(inter.deriveFont(11.5f));
            g.drawString(ellipsizeEnd(g, "not available right now", x + w - 46 - nx), nx, y + 14);
            toggle(g, id + "-sw", x + w - 38, y, value, false);
        }
    }

    void toggle(Graphics2D g, String id, int tx, int ry, boolean value, boolean enabled) {
        float on = anim(id + "-on", value);
        String row = id.endsWith("-sw") ? id.substring(0, id.length() - 3) : id;
        float hv = enabled ? anim(id + "-hv", row.equals(hovered) || id.equals(hovered)) : 0;
        Obsidian.toggle(g, tx, ry, on, enabled, hv);
        if (enabled && id.startsWith("mod-toggle:")) hit(id, new Rectangle(tx - 4, ry - 4, 46, 28));
    }

    private void button(Graphics2D g, String id, int x, int y, int w, int h, boolean danger) {
        float t = anim(id, id.equals(hovered));
        int was = danger ? ThemedGraphics.danger(g) : -1;
        g.setColor(mix(new Color(255, 255, 255, 0), danger ? RED : new Color(255, 255, 255, 30), t));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 8, 8));
        if (was >= 0) ThemedGraphics.mode(g, was);
        g.setColor(mix(DIM, TEXT, t));
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        double cx = x + w / 2.0, cy = y + h / 2.0;
        if (danger) {
            g.draw(new Line2D.Double(cx - 4.5, cy - 4.5, cx + 4.5, cy + 4.5));
            g.draw(new Line2D.Double(cx + 4.5, cy - 4.5, cx - 4.5, cy + 4.5));
        } else {
            g.draw(new Line2D.Double(cx - 5, cy, cx + 5, cy));
        }
        g.setStroke(new BasicStroke(1f));
        hitMap.put(id, new Rectangle(x, y, w, h));
    }

    void bigButton(Graphics2D g, String id, int x, int y, int w, int h, String label, boolean enabled) {
        float t = enabled ? anim(id, id.equals(hovered)) : 0;
        float p = enabled ? press(id) : 0;
        double dy = Obsidian.cta(g, x, y, w, h, Obsidian.R_SM + 2, t, p, enabled);
        g.setFont(semi(15f, label));
        g.setColor(enabled ? Color.WHITE : Obsidian.N600);
        center(g, label, x, (int) Math.round(y + dy), w, h);
        hit(id, new Rectangle(x, y, w, h));
        game.name(id, label + (enabled ? "" : ", not available"));
    }

    /** A compact red button, optionally with an icon before the label. */
    void smallPrimary(Graphics2D g, String id, int x, int y, int w, int h, String label, String iconKind) {
        float t = anim(id, id.equals(hovered));
        float p = press(id);
        double dy = Obsidian.cta(g, x, y, w, h, Math.min(h / 2.0, Obsidian.R_SM), t, p, true);
        g.setFont(semi(13f, label));
        FontMetrics fm = g.getFontMetrics();
        int tw = fm.stringWidth(label), iw = iconKind != null ? 12 : 0, gap = iconKind != null ? 8 : 0;
        int tx = x + (w - tw - iw - gap) / 2;
        if (iconKind != null) icon(g, iconKind, tx + iw / 2, (int) Math.round(y + h / 2 + dy), iw, Color.WHITE);
        g.setColor(Color.WHITE);
        g.drawString(label, tx + iw + gap, (float) (y + dy + (h - fm.getHeight()) / 2f + fm.getAscent()));
        hit(id, new Rectangle(x, y, w, h));
        game.name(id, label);
    }

    void ghostButton(Graphics2D g, String id, int x, int y, int w, int h, String label, boolean danger) {
        ghostButton(g, id, x, y, w, h, label, danger, null, false);
    }

    void ghostButton(Graphics2D g, String id, int x, int y, int w, int h, String label, boolean danger, String iconKind) {
        ghostButton(g, id, x, y, w, h, label, danger, iconKind, false);
    }

    void ghostButton(Graphics2D g, String id, int x, int y, int w, int h, String label, boolean danger, String iconKind, boolean solid) {
        float t = anim(id, id.equals(hovered));
        float p = press(id);
        int was = danger ? ThemedGraphics.danger(g) : -1; // Delete stays red whatever the accent
        double r = Math.min(h / 2.0, Obsidian.R_SM);
        if (danger) {
            // danger: a quiet surface with danger text; tinted on hover, filled when it's the dialog's confirm
            Obsidian.shadow(g, x, y, w, h, r, 1.5, 2, .3f);
            Shape box = Obsidian.rr(x, y + p, w, h, r);
            Color d = Obsidian.DANGER;
            g.setColor(solid ? mix(Obsidian.alpha(d, .20f), Obsidian.alpha(d, .30f), t) : mix(Obsidian.N250, mix(Obsidian.N250, d, .16f), t));
            g.fill(box);
            Obsidian.border(g, x, y + p, w, h, r, Obsidian.alpha(d, (solid ? .45f : .22f) + .3f * t));
        } else Obsidian.secondary(g, x, y, w, h, r, t, p);
        g.setFont(semi(13f, label));
        int room = w - 16 - (iconKind != null ? 20 : 0);
        if (g.getFontMetrics().stringWidth(label) > room) g.setFont(semi(12f, label));
        // too narrow for icon and label: the label wins (icons never squeeze a word into "…")
        if (iconKind != null && g.getFontMetrics().stringWidth(label) > room) { iconKind = null; room += 20; }
        if (g.getFontMetrics().stringWidth(label) > room) g.setFont(semi(11.5f, label));
        FontMetrics fm = g.getFontMetrics();
        String s = ellipsizeEnd(g, label, room);
        int tw = fm.stringWidth(s), iw = iconKind != null ? 14 : 0, gap = iconKind != null ? 8 : 0;
        int tx = x + (w - tw - iw - gap) / 2;
        Color fg = danger ? mix(new Color(0xFF7A90), Color.WHITE, solid ? .6f + .4f * t : t * .6f) : mix(Obsidian.N900, TEXT, t);
        if (iconKind != null) icon(g, iconKind, tx + iw / 2, (int) Math.round(y + h / 2 + p), iw, danger ? fg : mix(Obsidian.N700, TEXT, t));
        g.setColor(fg);
        g.drawString(s, tx + iw + gap, (float) (y + p + (h - fm.getHeight()) / 2f + fm.getAscent()));
        if (was >= 0) ThemedGraphics.mode(g, was);
        hit(id, new Rectangle(x, y, w, h));
        game.name(id, label);
    }

    void smallButton(Graphics2D g, String id, int x, int y, int w, int h, String label) {
        float hc = anim(id, id.equals(hovered));
        float p = press(id);
        Obsidian.secondary(g, x, y, w, h, Math.min(h / 2.0, Obsidian.R_SM), hc, p);
        g.setFont(semi(12f, label));
        g.setColor(TEXT);
        center(g, label, x, (int) Math.round(y + p), w, h);
        hit(id, new Rectangle(x, y, w, h));
        game.name(id, label);
    }

    void iconButton(Graphics2D g, String id, int x, int y, int s, String kind, boolean danger) {
        float t = anim(id, id.equals(hovered));
        float p = press(id);
        int was = danger ? ThemedGraphics.danger(g) : -1;
        if (t > 0.005f) {
            g.setColor(danger ? Obsidian.alpha(Obsidian.DANGER, .16f * t) : Obsidian.alpha(Obsidian.N400, .6f * t));
            g.fill(Obsidian.rr(x, y + p, s, s, Obsidian.R_SM - 1));
        }
        icon(g, kind, x + s / 2, (int) Math.round(y + s / 2 + p), 14, mix(FAINT, danger ? Obsidian.DANGER : TEXT, t));
        if (was >= 0) ThemedGraphics.mode(g, was);
        hit(id, new Rectangle(x, y, s, s));
    }

    /** Underline-free text link. align: 0 left, 1 right, 2 centred on x. */
    void textLink(Graphics2D g, String id, String s, int x, int y, int align) {
        float t = anim(id, id.equals(hovered));
        g.setFont(inter.deriveFont(12f));
        int w = g.getFontMetrics().stringWidth(s);
        int lx = align == 1 ? x - w : align == 2 ? x - w / 2 : x;
        g.setColor(mix(FAINT, TEXT, t));
        g.drawString(s, lx, y);
        hit(id, new Rectangle(lx - 6, y - 15, w + 12, 22));
        game.name(id, s);
    }

    private void stepRow(Graphics2D g, int x, int y, String name, boolean done, boolean active) {
        if (done) {
            g.setColor(Obsidian.N350);
            g.fill(new Ellipse2D.Double(x, y, 20, 20));
            g.setColor(TEXT);
            g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D c = new Path2D.Double();
            c.moveTo(x + 5.5, y + 10.5);
            c.lineTo(x + 8.8, y + 13.6);
            c.lineTo(x + 14.5, y + 7);
            g.draw(c);
            g.setStroke(new BasicStroke(1f));
        } else {
            g.setColor(BORDER);
            g.setStroke(new BasicStroke(2f));
            g.draw(new Ellipse2D.Double(x + 1, y + 1, 18, 18));
            if (active) {
                double a = ((System.currentTimeMillis() - start) % 900) / 900.0 * 360;
                g.setColor(TEXT);
                g.draw(new Arc2D.Double(x + 1, y + 1, 18, 18, -a, 100, Arc2D.OPEN));
            }
            g.setStroke(new BasicStroke(1f));
        }
        g.setFont(inter.deriveFont(13f));
        g.setColor(done || active ? TEXT : FAINT);
        g.drawString(name, x + 32, y + 15);
    }

    void box(Graphics2D g, int x, int y, int w, int h) {
        Obsidian.sunken(g, x, y, w, h, Obsidian.R_SM, FIELD, 0);
    }

    /** A small quiet label above a field or a group. */
    void label(Graphics2D g, String s, int x, int y) {
        g.setFont(semi(12f, s));
        g.setColor(DIM);
        g.drawString(s, x, y);
    }

    /** Line icons, drawn with shapes (fonts don't reliably have these glyphs). */
    static void icon(Graphics2D g, String kind, int cx, int cy, int s, Color c) {
        g.setColor(c);
        Graphics2D q = (Graphics2D) g.create();
        q.translate(cx, cy);
        double k = s / 18.0;
        q.scale(k, k);
        // a 1.75px line at the size drawn (the icon box is 18 units)
        q.setStroke(new BasicStroke((float) (1.75 / k), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (kind) {
            case "home" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(-8, -1); p.lineTo(0, -8); p.lineTo(8, -1);
                q.draw(p);
                Path2D b = new Path2D.Double();
                b.moveTo(-6, -2.5); b.lineTo(-6, 8); b.lineTo(6, 8); b.lineTo(6, -2.5);
                q.draw(b);
                q.draw(new RoundRectangle2D.Double(-2, 2.5, 4, 5.5, 1.5, 1.5));
            }
            case "layers" -> {
                for (int i = 0; i < 3; i++) {
                    Path2D p = new Path2D.Double();
                    double o = -5 + i * 5;
                    p.moveTo(-8, o); p.lineTo(0, o - 4); p.lineTo(8, o); p.lineTo(0, o + 4); p.closePath();
                    if (i == 0) q.draw(p);
                    else {
                        Path2D v = new Path2D.Double();
                        v.moveTo(-8, o); v.lineTo(0, o + 4); v.lineTo(8, o);
                        q.draw(v);
                    }
                }
            }
            case "instances" -> {
                // a stack of game windows: the front one with a title bar, one peeking behind it
                q.draw(new RoundRectangle2D.Double(-8, -4, 13, 11, 3, 3));
                q.draw(new Line2D.Double(-8, -0.5, 5, -0.5));
                Path2D back = new Path2D.Double();
                back.moveTo(-4.5, -4); back.lineTo(-4.5, -6); back.quadTo(-4.5, -8, -2.5, -8); back.lineTo(6.5, -8);
                back.quadTo(8.5, -8, 8.5, -6); back.lineTo(8.5, 1.5); back.quadTo(8.5, 3.5, 6.5, 3.5); back.lineTo(5, 3.5);
                q.draw(back);
            }
            case "puzzle" -> {
                // a puzzle piece: what a mod adds to the game
                Path2D p = new Path2D.Double();
                p.moveTo(-7, -4);
                p.lineTo(-2.5, -4); p.curveTo(-3.5, -9, 3.5, -9, 2.5, -4);
                p.lineTo(7, -4); p.lineTo(7, 0.5); p.curveTo(11.5, -0.5, 11.5, 6.5, 7, 5.5);
                p.lineTo(7, 8); p.lineTo(-7, 8); p.lineTo(-7, 4.5);
                p.curveTo(-2.5, 5.5, -2.5, -1.5, -7, -0.5);
                p.closePath();
                AffineTransform fit = AffineTransform.getTranslateInstance(-1.2, 0.6);
                fit.scale(0.92, 0.92);
                q.draw(fit.createTransformedShape(p));
            }
            case "sparkles" -> {
                // shader packs: light (a four-point star and a small one)
                Path2D p = new Path2D.Double();
                double sx0 = -2, sy0 = 1, r = 7, kk = 1.6;
                p.moveTo(sx0, sy0 - r); p.quadTo(sx0 + kk, sy0 - kk, sx0 + r, sy0); p.quadTo(sx0 + kk, sy0 + kk, sx0, sy0 + r);
                p.quadTo(sx0 - kk, sy0 + kk, sx0 - r, sy0); p.quadTo(sx0 - kk, sy0 - kk, sx0, sy0 - r); p.closePath();
                q.draw(p);
                Path2D s2 = new Path2D.Double();
                double ax = 6, ay = -5, ar = 3;
                s2.moveTo(ax, ay - ar); s2.quadTo(ax + .7, ay - .7, ax + ar, ay); s2.quadTo(ax + .7, ay + .7, ax, ay + ar);
                s2.quadTo(ax - .7, ay + .7, ax - ar, ay); s2.quadTo(ax - .7, ay - .7, ax, ay - ar); s2.closePath();
                q.draw(s2);
            }
            case "duplicate" -> {
                q.draw(new RoundRectangle2D.Double(-4, -4, 12, 12, 3, 3));
                Path2D p = new Path2D.Double();
                p.moveTo(-8, 4); p.lineTo(-8, -6); p.quadTo(-8, -8, -6, -8); p.lineTo(4, -8);
                q.draw(p);
                q.draw(new Line2D.Double(2, -0.5, 2, 4.5));
                q.draw(new Line2D.Double(-0.5, 2, 4.5, 2));
            }
            case "cube" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(0, -8.5); p.lineTo(7.5, -4.3); p.lineTo(7.5, 4.3); p.lineTo(0, 8.5); p.lineTo(-7.5, 4.3); p.lineTo(-7.5, -4.3); p.closePath();
                q.draw(p);
                Path2D in = new Path2D.Double();
                in.moveTo(-7.5, -4.3); in.lineTo(0, 0); in.lineTo(7.5, -4.3); in.moveTo(0, 0); in.lineTo(0, 8.5);
                q.draw(in);
            }
            case "gear" -> {
                q.draw(new Ellipse2D.Double(-2.8, -2.8, 5.6, 5.6));
                Path2D p = new Path2D.Double();
                int teeth = 8;
                for (int i = 0; i < teeth * 2; i++) {
                    double a = Math.PI * 2 * i / (teeth * 2) - Math.PI / 2;
                    double r1 = 8.2, r2 = 6.0;
                    double a0 = a - Math.PI / (teeth * 2) * 0.55, a1 = a + Math.PI / (teeth * 2) * 0.55;
                    double r = i % 2 == 0 ? r1 : r2;
                    if (i == 0) p.moveTo(Math.cos(a0) * r, Math.sin(a0) * r);
                    else p.lineTo(Math.cos(a0) * r, Math.sin(a0) * r);
                    p.lineTo(Math.cos(a1) * r, Math.sin(a1) * r);
                }
                p.closePath();
                q.draw(p);
            }
            case "play" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(-6, -8); p.lineTo(8, 0); p.lineTo(-6, 8); p.closePath();
                q.fill(p);
            }
            case "chevrons" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(-5, -3.5); p.lineTo(0, -8.5); p.lineTo(5, -3.5);
                p.moveTo(-5, 3.5); p.lineTo(0, 8.5); p.lineTo(5, 3.5);
                q.draw(p);
            }
            case "user" -> {
                q.draw(new Ellipse2D.Double(-4, -8.5, 8, 8));
                Path2D p = new Path2D.Double();
                p.moveTo(-7.5, 8.5); p.curveTo(-7.5, 0.8, 7.5, 0.8, 7.5, 8.5);
                q.draw(p);
            }
            case "chevron-down", "chevron-up" -> {
                double d = kind.equals("chevron-up") ? -1 : 1;
                Path2D p = new Path2D.Double();
                p.moveTo(-7, -3.5 * d); p.lineTo(0, 3.5 * d); p.lineTo(7, -3.5 * d);
                q.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                q.draw(p);
            }
            case "check" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(-8, 0); p.lineTo(-2.5, 6); p.lineTo(8.5, -6);
                q.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                q.draw(p);
            }
            case "plus" -> {
                q.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                q.draw(new Line2D.Double(-7, 0, 7, 0));
                q.draw(new Line2D.Double(0, -7, 0, 7));
            }
            case "search" -> {
                q.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                q.draw(new Ellipse2D.Double(-8, -8, 12.5, 12.5));
                q.draw(new Line2D.Double(3, 3, 8, 8));
            }
            case "trash" -> {
                q.draw(new Line2D.Double(-7.5, -5, 7.5, -5));
                q.draw(new Line2D.Double(-2.5, -8, 2.5, -8));
                Path2D p = new Path2D.Double();
                p.moveTo(-5.5, -5); p.lineTo(-4.5, 8); p.lineTo(4.5, 8); p.lineTo(5.5, -5);
                q.draw(p);
                q.draw(new Line2D.Double(-1.5, -1.5, -1.5, 4.5));
                q.draw(new Line2D.Double(1.5, -1.5, 1.5, 4.5));
            }
            case "clip" -> {
                // a film frame with a record dot
                q.draw(new RoundRectangle2D.Double(-8.5, -6.5, 17, 13, 3.5, 3.5));
                q.fill(new Ellipse2D.Double(-3, -3, 6, 6));
                q.draw(new Line2D.Double(-8.5, -2.5, -6, -2.5));
                q.draw(new Line2D.Double(6, 2.5, 8.5, 2.5));
            }
            case "bell" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(-6.5, 4.5); p.lineTo(-6.5, -1.5); p.curveTo(-6.5, -6, -3.5, -8, 0, -8); p.curveTo(3.5, -8, 6.5, -6, 6.5, -1.5);
                p.lineTo(6.5, 4.5); p.lineTo(8, 6); p.lineTo(-8, 6); p.closePath();
                q.draw(p);
                q.draw(new Line2D.Double(-2, 8.5, 2, 8.5));
            }
            case "globe" -> {
                q.draw(new Ellipse2D.Double(-8, -8, 16, 16));
                q.draw(new Ellipse2D.Double(-3.5, -8, 7, 16));
                q.draw(new Line2D.Double(-8, 0, 8, 0));
            }
            case "book" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(0, -5); p.curveTo(-3, -7.5, -6, -7.5, -8.5, -6.5); p.lineTo(-8.5, 6.5); p.curveTo(-6, 5.5, -3, 5.5, 0, 7.5);
                p.curveTo(3, 5.5, 6, 5.5, 8.5, 6.5); p.lineTo(8.5, -6.5); p.curveTo(6, -7.5, 3, -7.5, 0, -5); p.lineTo(0, 7.5);
                q.draw(p);
            }
            case "list" -> {
                for (int i = -1; i <= 1; i++) {
                    q.fill(new Ellipse2D.Double(-8.5, i * 5.5 - 1.2, 2.4, 2.4));
                    q.draw(new Line2D.Double(-3.5, i * 5.5, 8, i * 5.5));
                }
            }
            case "chat" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(-8, -6); p.lineTo(8, -6); p.lineTo(8, 4); p.lineTo(-1, 4); p.lineTo(-5, 8); p.lineTo(-5, 4); p.lineTo(-8, 4); p.closePath();
                q.draw(p);
            }
            case "video" -> {
                q.draw(new RoundRectangle2D.Double(-8.5, -6, 17, 12, 4, 4));
                Path2D p = new Path2D.Double();
                p.moveTo(-2, -3); p.lineTo(3.5, 0); p.lineTo(-2, 3); p.closePath();
                q.fill(p);
            }
            case "music" -> {
                q.draw(new Line2D.Double(2, -8, 2, 4));
                q.draw(new Line2D.Double(2, -8, 7, -5.5));
                q.fill(new Ellipse2D.Double(-4.5, 1.5, 7, 6));
            }
            case "user-plus" -> {
                q.draw(new Ellipse2D.Double(-6.5, -8, 7, 7));
                Path2D p = new Path2D.Double();
                p.moveTo(-9, 8); p.curveTo(-9, 2.5, -6, 0.5, -3, 0.5); p.curveTo(0, 0.5, 3, 2.5, 3, 8);
                q.draw(p);
                q.draw(new Line2D.Double(6.5, -4, 6.5, 2));
                q.draw(new Line2D.Double(3.5, -1, 9.5, -1));
            }
            case "users" -> {
                q.draw(new Ellipse2D.Double(-7.5, -8, 7, 7));
                Path2D p = new Path2D.Double();
                p.moveTo(-10, 8); p.curveTo(-10, 2.5, -7, 0.5, -4, 0.5); p.curveTo(-1, 0.5, 2, 2.5, 2, 8);
                q.draw(p);
                q.draw(new Arc2D.Double(1.5, -8, 7, 7, -90, 230, Arc2D.OPEN));
                Path2D p2 = new Path2D.Double();
                p2.moveTo(4.5, 0.6); p2.curveTo(7.5, 0.8, 10, 3, 10, 8);
                q.draw(p2);
            }
            case "external" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(-1, -7); p.lineTo(-7, -7); p.lineTo(-7, 7); p.lineTo(7, 7); p.lineTo(7, 1);
                q.draw(p);
                q.draw(new Line2D.Double(0, 0, 7.5, -7.5));
                Path2D h = new Path2D.Double();
                h.moveTo(2.5, -7.5); h.lineTo(7.5, -7.5); h.lineTo(7.5, -2.5);
                q.draw(h);
            }
            case "arrow-left" -> {
                q.draw(new Line2D.Double(-7.5, 0, 7.5, 0));
                Path2D p = new Path2D.Double();
                p.moveTo(-2, -5.5); p.lineTo(-7.5, 0); p.lineTo(-2, 5.5);
                q.draw(p);
            }
            case "arrow-right" -> {
                q.draw(new Line2D.Double(-7.5, 0, 7.5, 0));
                Path2D p = new Path2D.Double();
                p.moveTo(2, -5.5); p.lineTo(7.5, 0); p.lineTo(2, 5.5);
                q.draw(p);
            }
            case "alert" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(0, -8); p.lineTo(8.5, 7); p.lineTo(-8.5, 7); p.closePath();
                q.draw(p);
                q.draw(new Line2D.Double(0, -2.5, 0, 2));
                q.fill(new Ellipse2D.Double(-1.1, 3.6, 2.2, 2.2));
            }
            case "close-x" -> {
                q.draw(new Line2D.Double(-6, -6, 6, 6));
                q.draw(new Line2D.Double(6, -6, -6, 6));
            }
            case "copy" -> {
                q.draw(new RoundRectangle2D.Double(-4, -4, 12, 12, 3, 3));
                Path2D p = new Path2D.Double();
                p.moveTo(-8, 4); p.lineTo(-8, -6); p.quadTo(-8, -8, -6, -8); p.lineTo(4, -8);
                q.draw(p);
            }
            case "folder" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(-8, 6.5); p.lineTo(-8, -6.5); p.lineTo(-2.5, -6.5); p.lineTo(-0.5, -4); p.lineTo(8, -4); p.lineTo(8, 6.5); p.closePath();
                q.draw(p);
            }
            case "pulse" -> {
                Path2D p = new Path2D.Double();
                p.moveTo(-9, 0); p.lineTo(-4.5, 0); p.lineTo(-2, -6.5); p.lineTo(2, 6.5); p.lineTo(4.5, 0); p.lineTo(9, 0);
                q.draw(p);
            }
            case "download" -> {
                q.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                q.draw(new Line2D.Double(0, -8, 0, 3));
                Path2D p = new Path2D.Double();
                p.moveTo(-5, -2); p.lineTo(0, 3.5); p.lineTo(5, -2);
                q.draw(p);
                q.draw(new Line2D.Double(-7, 8, 7, 8));
            }
            default -> { }
        }
        q.dispose();
    }

    // ------------------------------------------------------------------ text helpers

    static void center(Graphics2D g, String s, int x, int y, int w, int h) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, x + (w - fm.stringWidth(s)) / 2f, y + (h - fm.getHeight()) / 2f + fm.getAscent());
    }

    private static void wrap(Graphics2D g, String text, int x, int y, int w, int lh) {
        for (String line : wrapLines(g, text, w, 20)) {
            g.drawString(line, x, y);
            y += lh;
        }
    }

    /** Word-wraps text to at most maxLines lines of width w; the last line ends in "…" if text is left over. */
    static List<String> wrapLines(Graphics2D g, String text, int w, int maxLines) {
        FontMetrics fm = g.getFontMetrics();
        List<String> lines = new ArrayList<>();
        String[] words = text.split(" ");
        StringBuilder line = new StringBuilder();
        int i = 0;
        for (; i < words.length; i++) {
            String test = line.isEmpty() ? words[i] : line + " " + words[i];
            if (fm.stringWidth(test) > w && !line.isEmpty()) {
                if (lines.size() == maxLines - 1) break;
                lines.add(line.toString());
                line = new StringBuilder(words[i]);
            } else line = new StringBuilder(test);
        }
        if (i < words.length) {
            StringBuilder rest = new StringBuilder(line);
            for (; i < words.length; i++) rest.append(' ').append(words[i]);
            lines.add(ellipsizeEnd(g, rest.toString(), w, true));
        } else if (!line.isEmpty()) {
            lines.add(ellipsizeEnd(g, line.toString(), w));
        }
        return lines;
    }

    /** "3.0.3: Polish round three", or just the summary when it already names the release ("Evade 3.1: …"). */
    static String newsHeadline(News.Entry e) {
        if (e.summary().isEmpty()) return e.title();
        String v = e.title().replaceAll("\\.0$", "");
        return e.summary().contains(v) ? e.summary() : e.title() + ": " + e.summary();
    }

    static String ellipsizeEnd(Graphics2D g, String s, int w) {
        return ellipsizeEnd(g, s, w, false);
    }

    private static String ellipsizeEnd(Graphics2D g, String s, int w, boolean forceDots) {
        FontMetrics fm = g.getFontMetrics();
        if (!forceDots && fm.stringWidth(s) <= w) return s;
        String e = "…";
        for (int i = s.length(); i > 0; i--) {
            // Never end on a dangling separator ("2 GB ·…"): cut back to the word before it.
            String t = s.substring(0, i).replaceAll("[\\s·,:–—-]+$", "") + e;
            if (fm.stringWidth(t) <= w && (forceDots || i < s.length())) return t;
        }
        return e;
    }

    static String ellipsize(Graphics2D g, String s, int w) {
        FontMetrics fm = g.getFontMetrics();
        if (fm.stringWidth(s) <= w) return s;
        String e = "…";
        for (int i = 1; i < s.length(); i++) {
            String t = e + s.substring(i);
            if (fm.stringWidth(t) <= w) {
                // A path is cut at a folder boundary ("…/AppData/…", not "…yer/AppData/…").
                int sl = s.indexOf('/', i), bs = s.indexOf('\\', i);
                int cut = sl < 0 ? bs : bs < 0 ? sl : Math.min(sl, bs);
                if (cut >= 0 && cut < s.length() - 1) return e + s.substring(cut);
                return t;
            }
        }
        return e;
    }

    // ------------------------------------------------------------------ misc

    /**
     * Hover/selection state of {@code id} easing toward on (1) or off (0): a critically damped spring (Obsidian's
     * spring.snappy), frame-rate independent, instant under reduced motion.
     */
    float anim(String id, boolean target) {
        return Math.max(0f, Math.min(1f, spring(id, target ? 1f : 0f, 26f)));
    }

    /** How far {@code id} is pressed in (0..1): fast in, eased out (the press dip). */
    float press(String id) {
        return Math.max(0f, Math.min(1f, spring(id + "#press", id != null && id.equals(pressed) && id.equals(hovered) ? 1f : 0f, 48f)));
    }

    /** A value gliding toward {@code to} on a critically damped spring of angular frequency {@code omega}. */
    float spring(String id, float to, float omega) {
        float[] s = springs.get(id);
        if (s == null) { springs.put(id, new float[]{to, 0, frameNo}); return to; }
        if (s[2] != frameNo) {
            s[2] = frameNo;
            {
                if (LauncherTheme.reduceMotion()) omega = Math.max(omega, 40f); // Reduced: quick and critically damped
                float left = frameDt;
                while (left > 0) {
                    float h = Math.min(left, 1f / 240f);
                    float a = omega * omega * (to - s[0]) - 2f * omega * s[1];
                    s[1] += a * h;
                    s[0] += s[1] * h;
                    left -= h;
                }
                if (Math.abs(to - s[0]) < 0.002f * Math.max(1f, Math.abs(to)) && Math.abs(s[1]) < 0.02f * Math.max(1f, Math.abs(to))) { s[0] = to; s[1] = 0; }
            }
        }
        if (s[0] != to) animating = true;
        return s[0];
    }

    /**
     * The gooey glide of an indicator spanning [{@code ta}, {@code tb}]: its leading edge springs fast and its trailing
     * edge slower, so it stretches toward the new place, pinches at the waist, then snaps together. Under reduced motion
     * both edges move together (no stretch). Returns {start, end, pinch 0..1}.
     */
    float[] goo(String id, float ta, float tb) {
        float[] sa = springs.get(id + "#a"), sb = springs.get(id + "#b");
        float ca = sa == null ? ta : sa[0], cb = sb == null ? tb : sb[0];
        float move = (ta + tb) / 2 - (ca + cb) / 2;
        boolean calm = LauncherTheme.reduceMotion();
        float fast = 30f, slow = calm ? 30f : 13f;
        float a = spring(id + "#a", ta, move > 0.5f ? slow : fast);
        float b = spring(id + "#b", tb, move < -0.5f ? slow : fast);
        float span = Math.max(1f, tb - ta);
        float pinch = calm ? 0 : Math.max(0, Math.min(1, ((b - a) - span) / span * 1.4f));
        return new float[]{a, b, pinch};
    }

    /** id -> {value, velocity, frame it was last stepped}. */
    private final Map<String, float[]> springs = new HashMap<>();
    /** Seconds since the last painted frame (fixed while rendering screenshots), and the frame's number. */
    private float frameDt = 1f / 60f;
    private int frameNo;
    private long lastFrameNanos;
    private boolean snapshotting;
    /** Tooltips registered while painting (id -> text); shown 450ms after the pointer settles on one. */
    final Map<String, String> tips = new HashMap<>();
    private long hoverAt;
    private final Timer tipTimer = new Timer(460, e -> repaint());
    { tipTimer.setRepeats(false); }

    void tip(String id, String text) { if (text != null) tips.put(id, text); }

    /**
     * The tooltip (e5, r.sm): placed under its control (above when there's no room), never over it, fading in.
     */
    private void paintTooltip(Graphics2D g) {
        String id = hovered, text = id == null ? null : tips.get(id);
        Rectangle r = id == null ? null : hitMap.get(id);
        if (text == null || r == null || overlay != null || modal != null || popup != null) return;
        long age = System.currentTimeMillis() - hoverAt;
        if (age < 450) return;
        float a = Math.min(1f, (age - 450) / 150f);
        if (a < 1f) animating = true;
        g.setFont(semi(12f, text));
        int tw = g.getFontMetrics().stringWidth(text) + 22, th = 28;
        int tx = Math.max(8, Math.min(W - 8 - tw, r.x + r.width / 2 - tw / 2));
        int ty = r.y + r.height + 8;
        if (ty + th > H - 8) ty = r.y - 8 - th;
        Composite was = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
        int dy = LauncherTheme.reduceMotion() ? 0 : Math.round((1 - a) * -4);
        Obsidian.surface(g, tx, ty + dy, tw, th, Obsidian.R_SM, Obsidian.E5.noAmbient(), Obsidian.N300, 0);
        g.setColor(TEXT);
        center(g, text, tx, ty + dy, tw, th);
        g.setComposite(was);
    }

    private Object shownModal, shownPopup;
    private String shownOverlay;
    private long modalAt, overlayAt, popupAt;

    /**
     * A copy of {@code g} for something that just appeared: it fades in over {@code ms} (ease.standard) while sliding
     * {@code rise} px into place. Reduced motion: a short crossfade only.
     */
    private Graphics2D entering(Graphics2D g, long at, int ms, int rise) {
        Graphics2D q = (Graphics2D) g.create();
        if (snapshotting) return q;
        boolean calm = LauncherTheme.reduceMotion();
        long age = System.currentTimeMillis() - at;
        int dur = calm ? Math.min(ms, 120) : ms;
        if (age >= dur) return q;
        float t = Math.max(0, age / (float) dur);
        float e = 1 - (1 - t) * (1 - t) * (1 - t);
        q.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, Math.min(1f, Math.max(0f, calm ? t : e * 1.15f))));
        if (!calm && rise != 0) q.translate(0, (1 - e) * rise);
        animating = true;
        return q;
    }

    /**
     * The Evade Client version an instance runs: one source of truth for every label (Home pill, Settings, Game page,
     * instance rows): the version installed in it, else the latest release Play would install. Null when unknown.
     */
    String clientVersion(Launcher.Instance i) {
        if (i != null && i.installed != null) return i.installed.evadeVersion();
        return release != null ? release.evadeVersion() : null;
    }

    /** The last control clicked and when (primary buttons "ignite" when pressed). */
    String lastClick;
    long lastClickAt;

    /** The pointer in design coordinates (null when it's outside the window). */
    Point mouse;
    /** The control under a held mouse button (drawn pressed in). */
    String pressed;

    private void nextFrame() {
        long now = System.nanoTime();
        frameDt = snapshotting ? 1f / 30f : lastFrameNanos == 0 ? 1f / 60f : Math.max(1f / 500f, Math.min(1f / 12f, (now - lastFrameNanos) / 1e9f));
        lastFrameNanos = now;
        frameNo = (frameNo + 1) & 0xFFFFF; // kept small: springs store it in a float
    }

    static Color mix(Color a, Color b, float t) {
        t = Math.max(0, Math.min(1, t));
        return new Color(
                Math.round(a.getRed() + (b.getRed() - a.getRed()) * t),
                Math.round(a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                Math.round(a.getBlue() + (b.getBlue() - a.getBlue()) * t),
                Math.round(a.getAlpha() + (b.getAlpha() - a.getAlpha()) * t));
    }

    /**
     * The STRONG role (row names, button labels, tabs, caps): Inter SemiBold like the game, falling back to Bold for
     * text the SemiBold subset can't draw (names in other scripts).
     */
    Font semi(float size, String text) {
        Font f = interSemi;
        if (text != null && f.canDisplayUpTo(text) != -1) f = interBold;
        return f.deriveFont(size);
    }

    /** The display role: Inter Display Bold, tight (its spacing is built in), falling back to Inter Bold. */
    Font display(float size) { return interDisplay.deriveFont(size); }

    /** {@link #display} for text the display cut may not cover (names in other scripts). */
    Font display(float size, String text) {
        return (text != null && interDisplay.canDisplayUpTo(text) != -1 ? interBold : interDisplay).deriveFont(size);
    }

    private static Font font(String path) {
        try (InputStream in = LauncherView.class.getResourceAsStream(path)) {
            return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (Exception e) {
            return new Font(Font.SANS_SERIF, Font.PLAIN, 12);
        }
    }

    static Image image(String path) {
        try (InputStream in = LauncherView.class.getResourceAsStream(path)) {
            BufferedImage img = in == null ? null : ImageIO.read(in);
            if (img == null) System.err.println("[launcher] no picture at " + path);
            return img != null ? argb(img) : new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        } catch (Throwable e) {
            System.err.println("[launcher] couldn't read " + path + ": " + e);
            return new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        }
    }

    /**
     * The picture as plain 32-bit ARGB. JPEGs decode as 3-byte BGR, which some window surfaces (a translucent,
     * round-cornered window on Linux) silently fail to draw.
     */
    static BufferedImage argb(BufferedImage img) {
        if (img.getType() == BufferedImage.TYPE_INT_ARGB || img.getType() == BufferedImage.TYPE_INT_ARGB_PRE) return img;
        BufferedImage out = new BufferedImage(img.getWidth(), img.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(img, 0, 0, null);
        g.dispose();
        return out;
    }

    /** Opens a popup the way a click on {@code id} would (for screenshots). */
    void openPopupFor(String id) {
        snapshot(1f);
        click(id);
    }

    /** Opens a dialog (for screenshots). */
    void openModalForShots(String kind, String text) {
        Launcher.Instance foc = focused();
        if (kind.equals("create")) click("inst-new");
        else if (kind.equals("delete")) click("inst-del");
        else if (kind.equals("rename")) click("inst-rename");
        if (text != null) {
            syncingFields = true;
            modalField.setText(text);
            syncingFields = false;
        }
        if (foc == null) modal = null;
    }

    void closeOverlays() {
        popup = null;
        modal = null;
        overlay = null;
    }

    /** Keeps scrolled lists inside their content (headless layout doesn't do it). */
    private static void clampViewports(java.awt.Component c) {
        if (c instanceof javax.swing.JViewport v && v.getView() != null) {
            Point p = v.getViewPosition();
            int maxY = Math.max(0, v.getView().getHeight() - v.getExtentSize().height);
            if (p.y > maxY || p.y < 0) v.setViewPosition(new Point(0, Math.max(0, Math.min(p.y, maxY))));
        }
        if (c instanceof java.awt.Container k) for (java.awt.Component ch : k.getComponents()) clampViewports(ch);
    }

    /** Lays out a component tree without a window (screenshots run headless, where validate() does nothing). */
    private static void layoutTree(java.awt.Component c) {
        if (c instanceof java.awt.Container k) {
            k.doLayout();
            for (java.awt.Component ch : k.getComponents()) layoutTree(ch);
        }
    }

    /** Renders the current state to an image (screenshots and tests). */
    BufferedImage snapshot(float scale) {
        int vw = Math.round(W * uiScale), vh = Math.round(H * uiScale);
        BufferedImage img = new BufferedImage(Math.round(vw * scale), Math.round(vh * scale), BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.scale(scale, scale);
        g.setComposite(AlphaComposite.SrcOver);
        setSize(vw, vh);
        shownProgress = progress;
        for (float[] s : scroll.values()) s[1] = s[0];
        boolean was = roundCorners;
        roundCorners = true;
        snapshotting = true;
        // Lay the text fields out first (they're positioned while painting), then paint everything with them.
        paintComponent(img.createGraphics());
        if (clipsHost != null && clipsHost.isVisible()) {
            // twice: a scrolling list sizes itself from its width, which the first pass sets
            layoutTree(clipsHost);
            layoutTree(clipsHost);
            clampViewports(clipsHost);
        }
        paint(g);
        snapshotting = false;
        roundCorners = was;
        g.dispose();
        return img;
    }
}

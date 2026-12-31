package net.evadeclient.installer;

import net.evadeclient.clips.ui.App;
import net.evadeclient.clips.ui.ClipsPages;

import javax.imageio.ImageIO;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import java.awt.AWTException;
import java.awt.Color;
import java.awt.Frame;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Wires the launcher window to the model: loads settings and instances, checks for updates and news in the
 * background, and carries out what the player clicks. Long work runs off the UI thread; results come back with
 * invokeLater. Play = bring the instance up to date if needed, put the player's servers in its Multiplayer list,
 * make its profile the most recently used one, then open the official Minecraft Launcher (which does the sign-in
 * and runs the game).
 * <p>
 * Evade Clips runs inside the same program ({@link #clips}): its pages are the Clips section, and when the window is
 * closed while instant replay is on, the program stays in the system tray (Open Evade, Save clip, Quit).
 */
final class LauncherApp implements LauncherView.Actions {
    private final InstallerCore core = new InstallerCore();
    private final LauncherView view = new LauncherView();
    private final Launcher.Settings settings = Launcher.loadSettings();
    private final ExecutorService work = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "launcher-work");
        t.setDaemon(true);
        return t;
    });
    private final AtomicInteger searchSeq = new AtomicInteger();
    /** The built-in Evade Clips, or null when it couldn't start ({@link LauncherView#clipsNote} says why). */
    private App clips;
    private ClipsPages clipsPages;
    private JFrame frame;
    private TrayIcon tray;
    private volatile boolean busy;
    /** Game state, logs, crashes and instance settings (files the Evade mod shares with the launcher). */
    private final GameController game;
    private boolean started, ffmpegOffered;
    /** Started by a desktop shortcut (--play): close again once the Minecraft Launcher has the instance. */
    boolean closeAfterQuickPlay;

    /** {@code clipsLater}: Clips is still starting and arrives through {@link #clipsStarted}. */
    LauncherApp(App clips, String clipsNote, boolean blocked, boolean clipsLater) {
        view.clipsStarting = clipsLater;
        view.clipsNote = clipsNote;
        view.clipsBlocked = blocked;
        view.actions = this;
        view.settings = settings;
        view.version = EvadeInstaller.launcherVersion();
        view.setupMemory = settings.defaultMemoryGb;
        view.setJavaText(settings.javaPath);
        view.legacyClips = AppHost.legacyAppInstalled();
        view.extras.persist = true;
        view.extras.setPrefs(UiPrefs.load());
        game = new GameController(view, settings, work, this::play, this::reloadInstances, () -> tray, () -> frame);
        view.tools.attach(settings, work, this::reloadInstances, this::quickPlay);
        ModIcons.registerWebp();
        if (clips != null) attach(clips);
    }

    /** Clips finished starting after the window opened (null: it couldn't start). */
    void clipsStarted(App app) {
        view.clipsStarting = false;
        if (app == null) {
            view.clipsNote = "Evade Clips couldn't start. Restart the launcher to try again.";
            view.repaint();
            return;
        }
        attach(app);
        app.toast = new net.evadeclient.clips.ui.Toast();
        app.showWindow = this::showWindow;
        installTray();
        if (view.page == LauncherView.Page.CLIPS) pageShown(LauncherView.Page.CLIPS);
        view.repaint();
        Thread warm = new Thread(LauncherApp::warmClips, "clips-warm-up");
        warm.setDaemon(true);
        warm.setPriority(Thread.MIN_PRIORITY);
        warm.start();
    }

    /**
     * Loads the code Clips' pages are made of ahead of time, so the first click on Clips doesn't hold the window up.
     * Only classes and a text document of its own: no part of the window is touched from here.
     */
    private static void warmClips() {
        try {
            Thread.sleep(1500); // the first page's pictures and lists go first
            ClassLoader cl = LauncherApp.class.getClassLoader();
            for (String part : new String[]{"clips.ui.LibraryPanel", "clips.ui.RecordPanel", "clips.ui.EditorPanel", "clips.ui.SettingsPanel",
                    "clips.ui.Timeline", "clips.ui.VideoPlayer", "clips.ui.SetupCheck", "clips.core.CaptureSource", "clips.core.EditSpec", "clips.core.EditPresets"})
                warm(cl, "net.evadeclient." + part);
            for (String c : new String[]{"JMenuItem", "JMenu", "JCheckBox", "JToggleButton", "JScrollPane", "JPopupMenu", "JComboBox", "JList", "JSlider",
                    "JTabbedPane", "JSpinner", "JFormattedTextField", "JProgressBar", "JToolTip", "BoxLayout"}) warm(cl, "javax.swing." + c);
            for (String c : new String[]{"ComboBox", "PopupMenu", "List", "Label", "Viewport", "ScrollBar", "Button", "ScrollPane", "ToggleButton", "CheckBox",
                    "Slider", "TabbedPane", "Spinner", "FormattedTextField", "ProgressBar"}) warm(cl, "com.formdev.flatlaf.ui.Flat" + c + "UI");
            for (String c : new String[]{"BlockView", "InlineView", "ParagraphView", "ImageView"}) warm(cl, "javax.swing.text.html." + c);
            // the first formatted text reads Java's own style sheet and page grammar
            var kit = new javax.swing.text.html.HTMLEditorKit();
            kit.read(new java.io.StringReader("<html><body width=100>Evade<br><b>Clips</b></body></html>"), kit.createDefaultDocument(), 0);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception | LinkageError e) {
            System.err.println("Clips warm-up: " + e); // it opens the slower way
        }
    }

    private static void warm(ClassLoader cl, String name) {
        try { Class.forName(name, true, cl); } catch (ClassNotFoundException | LinkageError ignored) { }
    }

    /** Waits (at most {@code ms}) until the window has been painted once, so start-up work doesn't slow it down. */
    void awaitFirstPaint(long ms) {
        try { view.painted.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    /** Wires the built-in Clips into the launcher (at start, or once the old separate app was closed). */
    private void attach(App app) {
        clips = app;
        view.clips = app;
        app.onNotice((title, body, error) -> SwingUtilities.invokeLater(() -> view.notice(title, body, error)));
        app.screenshotSources = () -> ContentPage.screenshotSources(view);
        // Clips reports four times a second; the window only shows its state and the recording's length
        Object[] shown = new Object[1];
        app.engine.onStatus(st -> SwingUtilities.invokeLater(() -> {
            Object now = List.of(st.state(), st.recording(), st.recording() ? (int) st.recordingSeconds() : 0, app.settings.replayEnabled, String.valueOf(st.message()));
            if (now.equals(shown[0])) return;
            shown[0] = now;
            view.repaint();
        }));
        clips.window = frame;
        clips.openEditor = c -> SwingUtilities.invokeLater(() -> {
            addClipsPages();
            if (c == null) { clipsPages.editor.close(); clipsPage("library"); return; }
            showClips();
            clipsPages.editor.open(c);
            clipsPage("editor");
        });
    }

    /**
     * The old separate Evade Clips app holds Clips' folder: close it, then start the built-in Clips here (pages,
     * tray, control server for Evade Client).
     */
    @Override public void takeOverClips() {
        view.clipsBusy = true;
        view.repaint();
        work.submit(() -> {
            App app = AppHost.takeOver();
            ui(() -> {
                view.clipsBusy = false;
                if (app == null) {
                    view.toast("Clips is still held by another program. Quit Evade from the tray (or end Java in Task Manager), then try again.");
                    return;
                }
                view.clipsBlocked = false;
                view.clipsNote = null;
                attach(app);
                app.toast = new net.evadeclient.clips.ui.Toast();
                app.showWindow = this::showWindow;
                installTray();
                net.evadeclient.clips.ClipsApp.watchShowRequests(app);
                new Thread(app::start, "clips-startup").start();
                view.toast("Evade Clips is running in the launcher now");
                view.legacyClips = AppHost.legacyAppInstalled();
            });
        });
    }

    @Override public void manageAccount() { openUrl("https://www.minecraft.net/msaprofile"); }

    /** Starts the background work (versions, news, player, servers). Call once, on the UI thread. */
    void startBackground() {
        if (started) return;
        started = true;
        reloadInstances();
        view.news = News.cached();
        retryRelease();
        loadNews();
        loadProfile();
        loadServerIcons();
        game.start();
        refreshServers();
        startupChecks();
        view.tools.start();
        if (view.legacyClips && !settings.legacyClipsHandled)
            view.notice("Evade Clips is built in now", "The separate Evade Clips app isn't needed any more. Remove it in Settings.", false);
    }

    // ------------------------------------------------------------------ window and tray

    /** Shows the window (creating it the first time), restored and in front. */
    void showWindow() {
        if (frame == null) createFrame();
        frame.setVisible(true);
        if ((frame.getExtendedState() & Frame.ICONIFIED) != 0) frame.setExtendedState(frame.getExtendedState() & ~Frame.ICONIFIED);
        frame.setAlwaysOnTop(true);
        frame.toFront();
        frame.requestFocus();
        frame.setAlwaysOnTop(false);
        view.repaint();
    }

    /** Opens the window on the Clips section. */
    void showClips() {
        showWindow();
        view.showPage(LauncherView.Page.CLIPS);
    }

    private void createFrame() {
        startBackground();
        frame = new JFrame("Evade Launcher");
        frame.setUndecorated(true);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowClosing(java.awt.event.WindowEvent e) { close(); }
        });
        frame.setContentPane(view);
        boolean perPixel = perPixelTranslucency();
        if (perPixel) {
            try {
                frame.setBackground(new Color(0, 0, 0, 0));
            } catch (RuntimeException e) {
                perPixel = false;
                frame.setBackground(LauncherView.BG);
            }
        }
        view.setOpaque(!perPixel);
        view.roundCorners = perPixel;
        if (clips != null) clips.window = frame;
        // Ctrl+1 … 6 switch pages and Alt+1 … 4 open Clips' pages (ViewExtras.installKeys).
        view.setUiScale(screenScale());
        frame.pack();
        frame.setResizable(false);
        if (!perPixel) {
            float k = view.uiScale;
            try { frame.setShape(new RoundRectangle2D.Double(0, 0, LauncherView.W * k, LauncherView.H * k, 22 * k, 22 * k)); } catch (Exception ignored) { }
        }
        frame.setIconImages(List.of(LauncherView.image("/evade/icon-128.png")));
        frame.setLocationRelativeTo(null);
    }

    /**
     * How big the window can be drawn: it fits the usable area of the screen (its bounds minus the taskbar), e.g.
     * 1366×768 at 125% leaves about 1092×582. {@code -Devade.uiScale=0.8} forces a scale.
     */
    private static float screenScale() {
        String forced = System.getProperty("evade.uiScale");
        if (forced != null) {
            try { return Math.max(0.5f, Math.min(1f, Float.parseFloat(forced))); } catch (NumberFormatException ignored) { }
        }
        try {
            java.awt.GraphicsConfiguration gc = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration();
            java.awt.Rectangle b = gc.getBounds();
            java.awt.Insets in = java.awt.Toolkit.getDefaultToolkit().getScreenInsets(gc);
            return LauncherView.fitScale(b.width - in.left - in.right, b.height - in.top - in.bottom);
        } catch (RuntimeException e) {
            return 1f;
        }
    }

    /** Builds Clips' pages the first time they're needed (they take a moment, so opening the launcher doesn't wait for them). */
    private void addClipsPages() {
        if (clipsPages != null || clips == null) return;
        clipsPages = new ClipsPages(clips);
        clipsPages.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        clipsPages.setVisible(false);
        clipsPages.onPageChanged(p -> { view.clipsPage = p; view.repaint(); });
        view.clipsHost = clipsPages;
        view.add(clipsPages);
    }

    /** Start-up, off the UI thread: gets the window's backdrop drawn while the rest loads. */
    static void drawAhead() {
        Thread t = new Thread(() -> {
            try {
                double dpi = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice().getDefaultConfiguration().getDefaultTransform().getScaleX();
                LauncherView.drawBackgroundAhead(dpi * screenScale(), perPixelTranslucency());
            } catch (RuntimeException | Error e) { /* the window draws it itself */ }
        }, "backdrop-start");
        t.setDaemon(true);
        t.start();
    }

    private static boolean perPixelTranslucency() {
        try {
            return GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice()
                    .isWindowTranslucencySupported(GraphicsDevice.WindowTranslucency.PERPIXEL_TRANSLUCENT);
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** The tray icon: Open Evade, Save clip, Quit. Clicking the icon opens the window. */
    void installTray() {
        if (clips == null || tray != null || !SystemTray.isSupported()) return;
        Image icon = LauncherView.image("/evade/icon-128.png");
        PopupMenu m = new PopupMenu();
        MenuItem open = new MenuItem("Open Evade");
        open.addActionListener(e -> SwingUtilities.invokeLater(this::showWindow));
        MenuItem save = new MenuItem("Save clip");
        save.addActionListener(e -> saveClip());
        MenuItem quit = new MenuItem("Quit");
        quit.addActionListener(e -> SwingUtilities.invokeLater(this::quit));
        m.add(open);
        m.addSeparator();
        m.add(save);
        m.addSeparator();
        m.add(quit);
        tray = new TrayIcon(icon, "Evade", m);
        tray.setImageAutoSize(true);
        tray.addActionListener(e -> SwingUtilities.invokeLater(this::showWindow));
        try { SystemTray.getSystemTray().add(tray); } catch (AWTException | RuntimeException e) { tray = null; }
    }

    /** Whether closing the window leaves the program running in the tray (instant replay on, tray available). */
    private boolean keepsRunning() {
        return clips != null && tray != null && clips.settings.replayEnabled && clips.settings.minimizeToTray;
    }

    /** Closes the window: to the tray while instant replay is on, else the program quits. */
    private void hideWindow() {
        if (!keepsRunning()) { quit(); return; }
        if (frame != null) frame.setVisible(false);
        if (clipsPages != null) clipsPages.hidden();
        Obsidian.dropLayers();
        view.clipsPage = "library";
        if (clips != null && !clips.settings.shownTrayHint) {
            tray.displayMessage("Evade is still running", "Instant replay keeps going. Right-click the tray icon to quit.", TrayIcon.MessageType.INFO);
            clips.settings.shownTrayHint = true;
            clips.settings.save();
        }
    }

    /** Quits the whole program (Clips saves what it's recording first). */
    void quit() {
        if (busy) {
            showWindow();
            view.toast("Wait a moment: the update is still running");
            return;
        }
        if (frame != null) frame.setVisible(false);
        if (tray != null) try { SystemTray.getSystemTray().remove(tray); } catch (RuntimeException ignored) { }
        new Thread(() -> {
            game.finishPending();
            if (clips != null) clips.shutdown();
            System.exit(0);
        }, "quit").start();
    }

    // ------------------------------------------------------------------ loading

    private void reloadInstances() {
        List<Launcher.Instance> list = Launcher.listInstances(settings);
        for (Launcher.Instance i : list) Launcher.check(i, view.release);
        view.instances = list;
        if (list.stream().noneMatch(i -> i.id.equals(settings.selected))) settings.selected = Launcher.DEFAULT_ID;
        if (list.stream().noneMatch(i -> i.id.equals(view.focusedId))) view.focusedId = settings.selected;
        InstallerCore.showVersion(shownVersion());
        view.extras.instancesReloaded();
        view.repaint();
    }

    @Override public void instancesChanged() { reloadInstances(); }

    /** F5: reload what the page shows. */
    @Override public void refresh(LauncherView.Page p) {
        switch (p) {
            case HOME -> { loadNews(); refreshServers(); retryRelease(); view.toast("Refreshing news, servers and updates"); }
            case INSTANCES -> { reloadInstances(); view.toast("Instances reloaded"); }
            case MODS -> {
                Launcher.Instance sel = view.selected();
                if (sel != null) showMods(sel);
                String id = switch (view.content.tab) {
                    case BROWSE -> "c-retry";
                    case WORLDS -> "c-wreload";
                    default -> "c-check";
                };
                view.content.click(id);
            }
            case COSMETICS -> { view.cosmetics.load(); view.toast("Cosmetics reloaded"); }
            case GAME -> { reloadInstances(); view.toast("Game info reloaded"); }
            default -> { }
        }
        view.repaint();
    }

    /**
     * Quiet checks a few seconds after start, reported in the bell: updates for the mods and packs the player
     * added, and a newer launcher when it doesn't update itself. Then "What's new" once per launcher version.
     */
    private void startupChecks() {
        javax.swing.Timer t = new javax.swing.Timer(1500, e -> {
            if (StartupChecks.showWhatsNew(view.extras.prefs, view.version, view.firstRun()) && view.modal == null && view.overlay == null)
                view.extras.showWhatsNew();
        });
        t.setRepeats(false);
        t.start();
        work.submit(() -> {
            try { Thread.sleep(5000); } catch (InterruptedException e) { return; }
            LaunchCount.send(); // one anonymous "a launcher opened" for the site's daily total (see LaunchCount)
            List<Launcher.Instance> list = new ArrayList<>();
            try { SwingUtilities.invokeAndWait(() -> list.addAll(view.instances)); } catch (Exception e) { return; }
            StartupChecks.modUpdates(list, (i, n) -> ui(() -> view.notice(StartupChecks.plural(n, "update") + " for " + i.name,
                    "Mods or packs you added have newer versions. Open Mods to update them.", false)));
            SelfUpdate.Update u = SelfUpdate.check();
            if (u != null) ui(() -> offerLauncherUpdate(u));
        });
        // The launcher stays open after Play (often for hours): look for a new Evade and a new launcher every 10 minutes.
        java.util.concurrent.ScheduledExecutorService every = java.util.concurrent.Executors.newSingleThreadScheduledExecutor(r -> {
            Thread th = new Thread(r, "evade-update-check"); th.setDaemon(true); return th; });
        every.scheduleWithFixedDelay(() -> {
            if (busy) return;
            ui(this::retryRelease);
            ui(this::loadNews); // the NEW card follows the release list
            SelfUpdate.Update u = SelfUpdate.check();
            if (u != null && (launcherUpdate == null || !u.version().equals(launcherUpdate.version()))) ui(() -> offerLauncherUpdate(u));
        }, RECHECK_EVERY, RECHECK_EVERY, java.util.concurrent.TimeUnit.MILLISECONDS);
    }

    /** The newer launcher found at start, waiting for the player's yes. */
    private SelfUpdate.Update launcherUpdate;

    /** Tells the player a newer launcher is out and, unless they turned that off, asks whether to update now. */
    private void offerLauncherUpdate(SelfUpdate.Update u) {
        launcherUpdate = u;
        view.notice("Evade Launcher v" + u.version() + " is out", settings.checkUpdates
                ? "You have v" + LauncherInfo.VERSION + ". Not now? It asks again the next time you open it."
                : "You have v" + LauncherInfo.VERSION + ". Turn on \"Launcher updates\" in Settings, or download it from evadeclient.com.", false);
        if (settings.checkUpdates && view.modal == null && !busy)
            view.openModal(new LauncherView.Modal("self-update", "Update the Evade Launcher?", "Version " + u.version() + " is out (you have "
                    + LauncherInfo.VERSION + "). It's checked against the SHA-256 on evadeclient.com before it runs, then the launcher restarts.",
                    "Update", null, null), null);
    }

    @Override public void updateLauncher() {
        SelfUpdate.Update u = launcherUpdate;
        if (u == null) return;
        if (busy) { view.toast("Wait a moment: an install is still running"); return; }
        // The whole window becomes the update screen until the new launcher takes over (it shows its own start-up
        // splash, "Finishing the update"), so the window never just vanishes.
        busy = true;
        view.meter.reset();
        view.selfUpdate = 0;
        view.selfUpdateVersion = u.version();
        view.repaint();
        work.submit(() -> {
            boolean ok = SelfUpdate.install(u, f -> ui(() -> view.selfUpdate = Math.max(view.selfUpdate, f)), view.meter::add);
            if (ok) {
                ui(() -> view.selfUpdate = 1);
                // let "Restarting" show for a moment before the window closes
                try { Thread.sleep(650); } catch (InterruptedException ignored) { }
                ui(() -> { busy = false; quit(); });
            } else ui(() -> {
                busy = false;
                view.selfUpdate = -1;
                view.notice("The launcher update didn't finish", "Nothing was changed. Try again later, or download it from evadeclient.com.", true);
            });
        });
    }

    /** The selected instance's Minecraft version: the release list Home, Play and the pages are about. */
    private String shownVersion() {
        Launcher.Instance i = view.selected();
        return i != null ? i.mc : GameVersions.DEFAULT.id();
    }

    /** Release lists already fetched, per Minecraft version (each version has its own Evade build and mods). */
    private final java.util.Map<String, InstallerCore.Release> releases = new java.util.concurrent.ConcurrentHashMap<>();

    /** Points the pages at the selected instance's version, and its release list when one is known (else fetches it). */
    private void showVersionOfSelected() {
        String mc = shownVersion();
        InstallerCore.showVersion(mc);
        if (view.release != null && view.release.minecraft().equals(mc)) return;
        view.release = releases.get(mc);
        if (view.release == null) retryRelease();
    }

    @Override public void retryRelease() {
        view.releaseError = null;
        view.repaint();
        String mc = shownVersion();
        work.submit(() -> {
            try {
                InstallerCore.Release r = core.fetchRelease(mc);
                releases.put(mc, r);
                ui(() -> {
                    if (!mc.equals(shownVersion())) return; // another version was picked meanwhile
                    releaseAt = System.currentTimeMillis();
                    view.release = r;
                    view.releaseError = null;
                    view.releaseCheckedAt = releaseAt;
                    view.releaseCheckFailed = false;
                    for (Launcher.Instance i : view.instances) {
                        Launcher.check(i, r);
                        if (i.installed != null && i.pending != null && notified.add(i.id + "|" + i.pending))
                            view.notice("Update ready for " + i.name, i.pending + ". Press Play to update.", false);
                    }
                    if (MsAuth.approved != view.signInOffered) loadProfile(); // the site's switch for Microsoft sign-in
                    if (playWhenReleased) { playWhenReleased = false; play(); }
                });
            } catch (Exception e) {
                Throwable c = e instanceof ExecutionException && e.getCause() != null ? e.getCause() : e;
                String msg = c.getMessage() != null ? c.getMessage() : c.getClass().getSimpleName();
                ui(() -> {
                    if (!mc.equals(shownVersion())) return;
                    view.releaseError = msg;
                    view.releaseCheckFailed = true;
                    if (playWhenReleased) { playWhenReleased = false; play(); } // shows why it can't
                });
            }
        });
    }

    private void loadNews() {
        if (view.news.isEmpty()) view.newsLoading = true; // a refresh keeps showing the news it has
        work.submit(() -> {
            try {
                List<News.Entry> n = News.fetch(core);
                ui(() -> { view.news = n; view.newsError = null; view.newsLoading = false; });
                loadNewsImages(n);
            } catch (Exception e) {
                ui(() -> { view.newsError = e.getMessage(); view.newsLoading = false; });
            }
        });
    }

    /** Pictures named by news items (only the three shown), fetched with a short timeout. */
    private void loadNewsImages(List<News.Entry> n) {
        var http = java.net.http.HttpClient.newBuilder().connectTimeout(java.time.Duration.ofSeconds(4))
                .followRedirects(java.net.http.HttpClient.Redirect.NORMAL).build();
        for (int i = 0; i < Math.min(3, n.size()); i++) {
            String url = n.get(i).image();
            if (url == null) continue;
            try {
                var res = http.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(url)).timeout(java.time.Duration.ofSeconds(6))
                        .header("User-Agent", LauncherInfo.USER_AGENT).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray());
                if (res.statusCode() != 200 || res.body().length > 4_000_000) continue;
                BufferedImage raw = ImageIO.read(new java.io.ByteArrayInputStream(res.body()));
                BufferedImage img = raw == null ? null : LauncherView.argb(raw);
                if (img != null) ui(() -> view.newsImages.put(url, img));
            } catch (Exception ignored) { /* the card shows an Evade picture instead */ }
        }
    }

    /** The Minecraft Launcher's signed-in player (name and skin face) for the profile card. */
    final MsAuth account = new MsAuth(MsAuth.Endpoints.LIVE, new SecretStore(Launcher.dataDir().resolve("account.json")));
    private volatile boolean stopSignIn;

    /** Microsoft's sign-in page in the browser; on its own thread, since the player can take minutes there. */
    @Override public void signIn() {
        if (view.signingIn || !MsAuth.approved) return;
        view.signingIn = true;
        stopSignIn = false;
        view.repaint();
        Thread t = new Thread(() -> {
            String msg;
            boolean ok = false;
            try {
                MsAuth.Session s = account.signIn(url -> {
                    if (!EvadeInstaller.openPath(url)) ui(() -> view.toast("Couldn't open your browser. Set a default browser in Windows and try again."));
                }, () -> stopSignIn);
                msg = "Signed in as " + s.name() + ". Play now starts Minecraft directly.";
                ok = true;
            } catch (MsAuth.AuthException e) {
                msg = e.getMessage();
            } catch (Exception e) {
                msg = "Sign-in didn't finish. " + EvadeInstaller.friendly(e);
            }
            String m = msg;
            boolean done = ok;
            ui(() -> {
                view.signingIn = false;
                // the browser is in front: come back, and leave a failure's reason up long enough to read
                if (done || stopSignIn) view.toast(m);
                else view.longToast(m);
                loadProfile();
                if (!stopSignIn) showWindow();
            });
        }, "microsoft-sign-in");
        t.setDaemon(true);
        t.start();
    }

    @Override public void cancelSignIn() { stopSignIn = true; }

    @Override public void signOut() {
        account.signOut();
        view.toast("Signed out. Play opens the Minecraft Launcher again.");
        loadProfile();
    }

    /**
     * Starts the game itself for a signed-in player. False (with the reason in {@code skipped}) when that didn't work:
     * the Minecraft Launcher then does it, as it does for everyone not signed in here.
     */
    private boolean startDirectly(Launcher.Instance i, List<String> skipped, InstallerCore.Progress p) {
        try {
            MsAuth.Session who = account.session();
            com.google.gson.JsonObject prof = InstallerCore.readProfile(settings.minecraftDir(), i.profileKey());
            DirectLaunch d = new DirectLaunch(settings.minecraftDir(), Launcher.dataDir().resolve("java"), p);
            DirectLaunch.start(d.prepare(InstallerCore.versionId(i.mc), i.dir, prof != null ? prof : new com.google.gson.JsonObject(), who), i.dir);
            return true;
        } catch (MsAuth.AuthException e) {
            if (e.signInAgain) { account.signOut(); loadProfile(); }
            skipped.add(e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            skipped.add(EvadeInstaller.friendly(e));
        }
        return false;
    }

    private void loadProfile() {
        Path mc = settings.minecraftDir();
        work.submit(() -> {
            boolean own = MsAuth.approved && account.signedIn(), offer = MsAuth.approved;
            Profile.Account mine = own ? account.account() : null, a = mine != null ? mine : Profile.read(mc);
            ui(() -> {
                view.signInOffered = offer;
                view.signedIn = mine != null;
                view.playerName = a != null ? a.name() : null;
                view.playerUuid = a != null ? a.uuid() : null;
                view.playerFace = null;
                view.playerBody = null;
            });
            if (a == null) return;
            BufferedImage face = Profile.face(a.uuid());
            if (face != null) ui(() -> { if (a.uuid().equals(view.playerUuid)) view.playerFace = face; });
            BufferedImage body = Profile.body(a.uuid());
            if (body != null) ui(() -> { if (a.uuid().equals(view.playerUuid)) view.playerBody = body; });
        });
    }

    void ui(Runnable r) {
        SwingUtilities.invokeLater(() -> {
            r.run();
            view.repaint();
        });
    }

    private void fail(String what, Exception e) {
        String msg = EvadeInstaller.friendly(e);
        ui(() -> view.toast(what + ": " + msg));
    }

    // ------------------------------------------------------------------ servers

    private static Path iconFile(String address) {
        String name;
        try {
            byte[] d = java.security.MessageDigest.getInstance("SHA-1").digest(ServersDat.key(address).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            name = java.util.HexFormat.of().formatHex(d);
        } catch (Exception e) {
            name = Integer.toHexString(ServersDat.key(address).hashCode());
        }
        return Launcher.dataDir().resolve("server-icons").resolve(name + ".png");
    }

    /** Icons saved from earlier pings, so the row has pictures before (or without) a network answer. */
    private void loadServerIcons() {
        List<Launcher.Server> list = List.copyOf(settings.servers);
        work.submit(() -> {
            for (Launcher.Server s : list) {
                try {
                    Path f = iconFile(s.address());
                    if (!Files.exists(f)) continue;
                    BufferedImage raw = ImageIO.read(f.toFile());
                    BufferedImage img = raw == null ? null : LauncherView.argb(raw);
                    String k = ServersDat.key(s.address());
                    if (img != null) ui(() -> view.serverIcons.putIfAbsent(k, img));
                } catch (Exception ignored) { }
            }
        });
    }

    /** Pings every server (3 s timeout each, all at once) for its icon, players and MOTD. */
    @Override public void refreshServers() {
        for (Launcher.Server s : List.copyOf(settings.servers)) ping(s.address());
    }

    private void ping(String address) {
        String k = ServersDat.key(address);
        if (!view.serverPinging.add(k)) return;
        view.repaint();
        work.submit(() -> {
            try {
                ServerPing.Status st = ServerPing.ping(address);
                BufferedImage icon = null;
                if (st.favicon() != null) {
                    try {
                        icon = ImageIO.read(new java.io.ByteArrayInputStream(st.favicon()));
                        if (icon != null) icon = LauncherView.argb(icon);
                        if (icon != null) {
                            Path f = iconFile(address);
                            Files.createDirectories(f.getParent());
                            Files.write(f, st.favicon());
                        }
                    } catch (Exception ignored) { }
                }
                BufferedImage ic = icon;
                ui(() -> {
                    view.serverPinging.remove(k);
                    view.serverDown.remove(k);
                    view.serverStatus.put(k, st);
                    if (ic != null) view.serverIcons.put(k, ic);
                });
            } catch (Exception e) {
                ui(() -> {
                    view.serverPinging.remove(k);
                    view.serverStatus.remove(k);
                    view.serverDown.add(k);
                });
            }
        });
    }

    @Override public void saveServer(int index, String name, String address) {
        String addr = address.strip();
        String k = ServersDat.key(addr);
        for (int i = 0; i < settings.servers.size(); i++) {
            if (i != index && ServersDat.key(settings.servers.get(i).address()).equals(k)) {
                view.toast(settings.servers.get(i).name() + " is already in your servers");
                return;
            }
        }
        Launcher.Server sv = new Launcher.Server(name.strip().isEmpty() ? addr : name.strip(), addr);
        if (index >= 0 && index < settings.servers.size()) settings.servers.set(index, sv);
        else if (settings.servers.size() < Launcher.MAX_SERVERS) settings.servers.add(sv);
        else return;
        Launcher.saveSettings(settings);
        ping(addr);
        syncServersEverywhere();
        view.toast(index >= 0 ? "Saved " + sv.name() : "Added " + sv.name() + ". It's in your Multiplayer list too.");
    }

    @Override public void removeServer(int index) {
        if (index < 0 || index >= settings.servers.size()) return;
        Launcher.Server sv = settings.servers.remove(index);
        if (settings.servers.isEmpty()) view.serversEditing = false;
        Launcher.saveSettings(settings);
        syncServersEverywhere();
        view.toast("Removed " + sv.name());
    }

    /** The launcher's servers as Multiplayer-list entries, with the icons their pings gave. */
    private List<ServersDat.Entry> serverEntries() {
        List<ServersDat.Entry> out = new ArrayList<>();
        for (Launcher.Server s : settings.servers) {
            String icon = null;
            ServerPing.Status st = view.serverStatus.get(ServersDat.key(s.address()));
            try {
                if (st != null && st.favicon() != null) icon = Base64.getEncoder().encodeToString(st.favicon());
                else if (Files.exists(iconFile(s.address()))) icon = Base64.getEncoder().encodeToString(Files.readAllBytes(iconFile(s.address())));
            } catch (Exception ignored) { }
            out.add(new ServersDat.Entry(s.name(), s.address(), icon));
        }
        return out;
    }

    /** Puts the servers in every instance that has been installed (their Multiplayer lists stay in step). */
    private void syncServersEverywhere() {
        List<ServersDat.Entry> entries = serverEntries();
        List<Launcher.Instance> list = List.copyOf(view.instances);
        work.submit(() -> {
            for (Launcher.Instance i : list) {
                if (i.installed == null || !Files.isDirectory(i.dir)) continue;
                try { ServersDat.sync(i.dir, entries); }
                catch (Exception e) { System.err.println("servers.dat for " + i.name + ": " + e.getMessage()); }
            }
        });
    }

    @Override public void copyText(String text) {
        try {
            java.awt.Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new java.awt.datatransfer.StringSelection(text), null);
            view.toast("Copied " + text);
        } catch (Exception e) {
            view.toast("Couldn't copy: " + text);
        }
    }

    // ------------------------------------------------------------------ play & install

    /** When the release list was last fetched; the launcher stays open after Play, so it's checked again regularly. */
    private volatile long releaseAt;
    private boolean playAfterCheck;
    /** Play was pressed while the selected version's release list was still loading. */
    private boolean playWhenReleased;
    /** Update notices already shown (instance + reason), so the regular re-check doesn't repeat them. */
    private final java.util.Set<String> notified = new java.util.HashSet<>();
    private static final long RELEASE_MAX_AGE = 60_000, RECHECK_EVERY = 10 * 60_000;

    /** Play doesn't wait longer than this for a fresh version list (a dead connection can take minutes to say so). */
    private static final long CHECK_BEFORE_PLAY_MS = 8_000;

    @Override public void play() {
        Launcher.Instance i = view.selected();
        if (i == null || busy) return;
        if (view.release != null && !view.release.minecraft().equals(i.mc)) showVersionOfSelected();
        if (view.release != null && !playAfterCheck && System.currentTimeMillis() - releaseAt > RELEASE_MAX_AGE) {
            // a list from more than a minute ago may be out of date: get the latest first, then play
            playAfterCheck = true;
            view.toast("Checking for updates…");
            String mc = i.mc;
            work.submit(() -> {
                InstallerCore.Release fresh = null;
                // offline, or no answer in a few seconds: play with what we have
                java.util.concurrent.Future<InstallerCore.Release> ask = work.submit(() -> core.fetchRelease(mc));
                try { fresh = ask.get(CHECK_BEFORE_PLAY_MS, java.util.concurrent.TimeUnit.MILLISECONDS); } catch (Exception e) { ask.cancel(true); }
                InstallerCore.Release f = fresh;
                if (f != null) releases.put(mc, f);
                ui(() -> {
                    if (f != null) {
                        view.release = f;
                        releaseAt = System.currentTimeMillis();
                        view.releaseCheckedAt = releaseAt;
                        view.releaseCheckFailed = false;
                        for (Launcher.Instance x : view.instances) Launcher.check(x, f);
                    } else view.releaseCheckFailed = true; // Home stops saying "Up to date" on the old list
                    try { play(); } finally { playAfterCheck = false; }
                });
            });
            return;
        }
        if (view.release == null && view.releaseError == null && (i.installed == null || i.dirty)) {
            // Its version's list is still on the way (just picked on the Versions page): play once it's here.
            playWhenReleased = true;
            view.toast("Checking for the latest Evade for Minecraft " + i.mc + "…");
            return;
        }
        InstallerCore.Release r = view.release;
        Launcher.check(i, r);
        String reason = i.pending;
        boolean update = i.installed == null || i.dirty || reason != null;
        if (game.blockPlay(i, update && r != null)) return;
        if (update && r == null) {
            if (i.installed == null) {
                view.playName = i.name;
                view.error = view.releaseError != null ? EvadeInstaller.sentence(view.releaseError) + " Evade needs to download its files once. Check your connection and try again."
                        : "Still checking for the latest version. Try again in a moment.";
                view.play = LauncherView.Play.ERROR;
                if (view.releaseError != null) retryRelease();
                view.repaint();
                return;
            }
            update = false; // offline: play what's installed
        }
        runPlay(i, r, update, i.isDefault() && i.installed == null, false);
    }

    @Override public void setupInstall() {
        Launcher.Instance i = view.selected();
        if (i == null || busy || view.release == null) return;
        if (!i.isDefault()) {
            for (Launcher.Instance x : view.instances) if (x.isDefault()) i = x;
            settings.selected = i.id;
        }
        i.memoryGb = view.setupMemory;
        i.perf = view.setupPerf;
        i.voice = view.setupVoice;
        i.shaders = view.setupShaders;
        i.dirty = true;
        settings.defaultMemoryGb = view.setupMemory;
        Launcher.saveSettings(settings);
        view.setup = true;
        runPlay(i, view.release, true, view.setupCopy, true);
    }

    /**
     * Updates the instance if asked (and fetches ffmpeg for Clips the first time), puts the player's servers in its
     * Multiplayer list, writes its profile as the most recently used one, then opens the Minecraft Launcher.
     * {@code setupOnly}: the first install from Home, which ends back on Home instead.
     */
    /** Cancel was pressed for the running update: the download thread stops at its next progress report. */
    private volatile boolean cancelUpdate;

    /** Thrown on the install thread when the player cancels: it unwinds past the download's own error handling, and
     *  InstallerCore's staging folder is deleted on the way out, so the instance is left exactly as it was. */
    static final class UpdateCancelled extends RuntimeException {
        UpdateCancelled() { super("Cancelled", null, false, false); }
    }

    /** Below this fraction an install only downloads into staging (InstallerCore.install swaps files in at 0.75). */
    static final double CANCELLABLE_BELOW = 0.74;

    @Override public void cancelUpdate() {
        if (!busy || view.play != LauncherView.Play.UPDATING || !view.updateCancellable) return;
        cancelUpdate = true;
        InstallerCore.paused = false; // a paused download wakes up to see the cancel
        view.updateCancelling = true;
        view.repaint();
    }

    private void runPlay(Launcher.Instance i, InstallerCore.Release r, boolean update, boolean copySettings, boolean setupOnly) {
        busy = true;
        cancelUpdate = false;
        InstallerCore.paused = false;
        view.updateCancelling = false;
        view.updateCancellable = update;
        view.playName = i.name;
        view.progress = 0;
        view.shownProgress = 0;
        view.status = "";
        view.skipped = List.of();
        view.error = "";
        view.play = update ? LauncherView.Play.UPDATING : LauncherView.Play.LAUNCHING;
        view.meter.reset();
        view.repaint();
        List<ServersDat.Entry> servers = serverEntries();
        work.submit(() -> {
            List<String> skipped = new ArrayList<>();
            try {
                InstallerCore.Progress p = new InstallerCore.Progress() {
                    /** The furthest point reported, on this thread: past {@link #CANCELLABLE_BELOW} Cancel goes away. */
                    double reached;
                    private void checkCancel() {
                        if (reached >= CANCELLABLE_BELOW) return;
                        if (cancelUpdate) throw new UpdateCancelled();
                    }
                    @Override public void update(double f, String msg) {
                        reached = Math.max(reached, f);
                        checkCancel();
                        if (reached >= CANCELLABLE_BELOW && view.updateCancellable) ui(() -> view.updateCancellable = false);
                        ui(() -> {
                            view.progress = Math.max(view.progress, f);
                            if (msg != null) view.status = msg;
                        });
                    }
                    @Override public void bytes(long n) { checkCancel(); view.meter.add(n); }
                };
                if (update) {
                    // ffmpeg for the built-in Clips rides along with an install (only fetched once).
                    boolean ffmpeg = settings.clips && clips != null && !net.evadeclient.clips.core.Ffmpeg.available();
                    // a stale release list (the site moved to a newer client) fails the hash check: refetch it once and retry
                    InstallerCore.Options opts = Launcher.options(settings, i, copySettings, ffmpeg, true);
                    try {
                    skipped.addAll(StaleReleaseRetry.run(r, rel -> core.install(opts, rel, p), () -> core.fetchRelease(i.mc), fresh -> ui(() -> {
                        releases.put(fresh.minecraft(), fresh);
                        view.release = fresh;
                        releaseAt = System.currentTimeMillis();
                        view.releaseCheckedAt = releaseAt;
                        view.releaseCheckFailed = false;
                        for (Launcher.Instance x : view.instances) Launcher.check(x, fresh);
                        loadNews();
                    })));
                    i.dirty = false;
                    } catch (java.io.IOException e) {
                        // The connection failed, not the PC: the version that's installed is untouched, so play that.
                        if (setupOnly || !InstallerCore.connectionTrouble(e) || !InstallerCore.playable(settings.minecraftDir(), i.dir, i.mc)) throw e;
                        System.err.println("Update put off: " + e.getMessage());
                        skipped.add("The update couldn't be downloaded, so this is the version you had. Evade tries again next time");
                    }
                    if (ffmpeg && net.evadeclient.clips.core.Ffmpeg.available()) {
                        net.evadeclient.clips.core.Ffmpeg.configure(clips.settings.ffmpegPath);
                        clips.fireFfmpegChanged();
                    }
                }
                // The player's servers at the top of this instance's Multiplayer list.
                if (!servers.isEmpty() || Files.exists(i.dir.resolve(ServersDat.OWNED_FILE))) {
                    try {
                        Files.createDirectories(i.dir);
                        ServersDat.sync(i.dir, servers);
                    } catch (Exception e) {
                        System.err.println("servers.dat: " + e.getMessage());
                        skipped.add("Your servers weren't added to the Multiplayer list");
                    }
                }
                // The profile, last used now, so the Minecraft Launcher preselects this instance.
                InstallerCore.Options o = Launcher.options(settings, i, false, false, true);
                // An already-open Minecraft Launcher keeps its old selection (it would start the wrong profile).
                boolean direct = !setupOnly && MsAuth.approved && account.signedIn();
                if (!setupOnly && !direct && !EvadeInstaller.closeIdleMinecraftLauncher())
                    skipped.add("The Minecraft Launcher was already running a game: pick \"" + o.profileName() + "\" in it");
                InstallerCore.writeProfiles(o);
                try { game.applyExtras(i); } catch (Exception e) { skipped.add("This instance's own Java, window and icon settings weren't applied"); }
                String java = settings.javaPath == null || settings.javaPath.isBlank() ? null : settings.javaPath.strip();
                i.javaDirWritten = java;
                if (!i.isDefault() || update || java != null || Files.exists(i.dir.resolve(Launcher.INSTANCE_FILE))) Launcher.save(i);
                Launcher.saveSettings(settings);
                if (setupOnly) {
                    ui(() -> {
                        busy = false;
                        view.updateCancellable = false;
                        view.setup = false;
                        view.play = LauncherView.Play.IDLE;
                        view.skipped = List.copyOf(skipped);
                        reloadInstances();
                        view.toast(skipped.isEmpty() ? "Evade Client is installed. Press Play!" : "Installed. " + skipped.size() + " extra" + (skipped.size() == 1 ? " was" : "s were") + " skipped: " + skipped.get(0));
                        view.notice("Evade Client is installed", "Press Play to start it", false);
                    });
                    return;
                }
                ui(() -> {
                    view.updateCancellable = false;
                    view.play = LauncherView.Play.LAUNCHING;
                    view.skipped = List.copyOf(skipped);
                    reloadInstances();
                });
                boolean started = false;
                if (direct) {
                    started = startDirectly(i, skipped, new InstallerCore.Progress() {
                        @Override public void update(double f, String msg) {
                            if (msg == null) return;
                            boolean big = msg.startsWith("Downloading"); // files to fetch: show them like an update
                            ui(() -> {
                                if (big && view.play == LauncherView.Play.LAUNCHING) { view.play = LauncherView.Play.UPDATING; view.progress = 0; view.shownProgress = 0; view.meter.reset(); }
                                else if (!big && view.play == LauncherView.Play.UPDATING) view.play = LauncherView.Play.LAUNCHING;
                                view.progress = f;
                                view.status = msg;
                            });
                        }
                        @Override public void bytes(long n) { view.meter.add(n); }
                    });
                    if (!started) EvadeInstaller.closeIdleMinecraftLauncher();
                }
                boolean itself = started, ok = started || EvadeInstaller.openLauncher();
                ui(() -> {
                    busy = false;
                    view.startedDirectly = itself;
                    view.skipped = List.copyOf(skipped);
                    view.play = ok ? LauncherView.Play.LAUNCHED : LauncherView.Play.NO_LAUNCHER;
                    if (ok && settings.closeOnPlay && skipped.isEmpty()) {
                        javax.swing.Timer t = new javax.swing.Timer(2500, e -> { if (view.play == LauncherView.Play.LAUNCHED) closeAfterPlay(); });
                        t.setRepeats(false);
                        t.start();
                    }
                });
            } catch (UpdateCancelled e) {
                ui(() -> {
                    busy = false;
                    view.updateCancellable = false;
                    view.updateCancelling = false;
                    view.play = LauncherView.Play.IDLE;
                    reloadInstances();
                    view.toast("Update cancelled. Nothing was changed.");
                });
            } catch (Exception e) {
                String msg = EvadeInstaller.friendly(e);
                ui(() -> {
                    busy = false;
                    view.updateCancellable = false;
                    view.updateCancelling = false;
                    view.error = msg;
                    view.play = LauncherView.Play.ERROR;
                    reloadInstances();
                });
            }
        });
    }

    /**
     * A desktop shortcut's request: select the instance, wait for the version check, then Play (update, hand off to
     * the Minecraft Launcher); a launcher started just for it closes once the Minecraft Launcher has it.
     */
    void quickPlay(String id) {
        Launcher.Instance target = null;
        for (Launcher.Instance i : view.instances) if (i.id.equals(id)) target = i;
        if (target == null) { view.toast("That shortcut's instance isn't here any more"); return; }
        Launcher.Instance t = target;
        boolean close = closeAfterQuickPlay;
        closeAfterQuickPlay = false;
        showWindow();
        view.showPage(LauncherView.Page.HOME);
        select(t);
        long since = System.currentTimeMillis();
        javax.swing.Timer wait = new javax.swing.Timer(250, null);
        wait.addActionListener(e -> {
            if (busy) return;
            boolean ready = view.release != null || view.releaseError != null || System.currentTimeMillis() - since > 20_000;
            if (!ready) return;
            wait.stop();
            play();
            if (!close) return;
            javax.swing.Timer watch = new javax.swing.Timer(400, null);
            watch.addActionListener(x -> {
                if (view.play == LauncherView.Play.LAUNCHED) {
                    watch.stop();
                    javax.swing.Timer done = new javax.swing.Timer(2500, y -> { if (view.play == LauncherView.Play.LAUNCHED) closeAfterPlay(); });
                    done.setRepeats(false);
                    done.start();
                } else if (view.play == LauncherView.Play.ERROR || view.play == LauncherView.Play.NO_LAUNCHER || view.play == LauncherView.Play.IDLE && !busy) {
                    watch.stop(); // something to read: stay open
                }
            });
            watch.start();
        });
        wait.start();
    }

    /** "Hide the launcher on Play": to the tray when Clips keeps running there, else the program ends. */
    private void closeAfterPlay() {
        if (keepsRunning()) {
            view.play = LauncherView.Play.IDLE;
            hideWindow();
        } else quit();
    }

    @Override public void openLauncherAgain() {
        work.submit(() -> {
            boolean ok = EvadeInstaller.openLauncher();
            if (!ok) ui(() -> view.play = LauncherView.Play.NO_LAUNCHER);
        });
    }

    // ------------------------------------------------------------------ instances

    @Override public void select(Launcher.Instance i) {
        settings.selected = i.id;
        view.focusedId = i.id;
        Launcher.saveSettings(settings);
        showVersionOfSelected();
        if (view.play != LauncherView.Play.UPDATING && view.play != LauncherView.Play.LAUNCHING) view.play = LauncherView.Play.IDLE;
        if (view.page == LauncherView.Page.MODS) showMods(i);
        if (view.page == LauncherView.Page.GAME) game.pageShown();
        view.repaint();
    }

    /**
     * Versions page: plays Minecraft {@code mc}. Uses the selected instance when it's on that version, else the oldest
     * one that is, else makes "Evade &lt;version&gt;" with the settings (options, servers, Evade layout) of the
     * selected instance, so the first game on a new version still feels like yours.
     */
    @Override public void playVersion(String mc) {
        if (busy) { view.toast("Wait a moment: an install is still running"); return; }
        GameVersions.Version v = GameVersions.of(mc);
        if (v == null) return;
        Launcher.Instance pick = view.selected() != null && mc.equals(view.selected().mc) ? view.selected() : null;
        if (pick == null) for (Launcher.Instance x : view.instances) if (mc.equals(x.mc)) { pick = x; break; }
        if (pick != null) {
            select(pick);
            view.showPage(LauncherView.Page.HOME);
            play();
            return;
        }
        List<Launcher.Instance> all = view.instances;
        String from = settings.selected;
        int mem = settings.defaultMemoryGb;
        view.toast("Setting up Evade for Minecraft " + mc + "…");
        work.submit(() -> {
            try {
                Launcher.Instance made = Launcher.create(settings, all, "Evade " + mc, from, mem, true, false, true, mc);
                ui(() -> {
                    reloadInstances();
                    for (Launcher.Instance x : view.instances) if (x.id.equals(made.id)) select(x);
                    view.showPage(LauncherView.Page.HOME);
                    play();
                });
            } catch (Exception e) {
                fail("Couldn't set up Minecraft " + mc, e);
            }
        });
    }

    @Override public void createInstance(String name, String copyFrom) {
        List<Launcher.Instance> all = view.instances;
        int mem = settings.defaultMemoryGb;
        work.submit(() -> {
            try {
                Launcher.Instance i = Launcher.create(settings, all, name, copyFrom, mem, true, false, true);
                ui(() -> {
                    reloadInstances();
                    view.focusedId = i.id;
                    view.toast(i.name + " is ready. Press Play to install Evade in it.");
                });
            } catch (Exception e) {
                fail("Couldn't create the instance", e);
            }
        });
    }

    @Override public void rename(Launcher.Instance i, String name) {
        String n = Launcher.uniqueName(view.instances, name, i);
        work.submit(() -> {
            try {
                Launcher.rename(settings, i, n);
                ui(() -> { reloadInstances(); view.toast("Renamed to " + n); });
            } catch (Exception e) {
                fail("Couldn't rename it", e);
            }
        });
    }

    @Override public void duplicate(Launcher.Instance i) {
        view.toast("Copying " + i.name + "…");
        List<Launcher.Instance> all = view.instances;
        work.submit(() -> {
            try {
                Launcher.Instance copy = Launcher.duplicate(settings, all, i);
                // A copy of an installed instance can be played straight away: give it its own profile now.
                if (copy.installed != null) InstallerCore.writeProfiles(Launcher.options(settings, copy, false, false, false));
                ui(() -> { reloadInstances(); view.focusedId = copy.id; view.toast("Made " + copy.name); });
            } catch (Exception e) {
                fail("Couldn't copy it", e);
            }
        });
    }

    @Override public void delete(Launcher.Instance i) {
        if (busy) { view.toast("Wait until the update finishes"); return; }
        // Moved aside with a 10-second Undo, then to the Recycle Bin / Trash.
        game.delete(i, () -> {
            if (settings.selected.equals(i.id)) settings.selected = Launcher.DEFAULT_ID;
            view.focusedId = settings.selected;
            Launcher.saveSettings(settings);
            reloadInstances();
        });
    }

    @Override public void instanceChanged(Launcher.Instance i) {
        Launcher.check(i, view.release);
        try {
            Launcher.save(i);
        } catch (Exception e) {
            fail("Couldn't save the change", e);
        }
    }

    @Override public void copySettings(Launcher.Instance to, String from) {
        work.submit(() -> {
            try {
                Launcher.copySettings(settings, view.instances, from, to);
                String src = "vanilla".equals(from) ? "Minecraft" : from;
                for (Launcher.Instance x : view.instances) if (x.id.equals(from)) src = x.name;
                String s = src;
                ui(() -> view.toast("Copied settings from " + s + " to " + to.name));
            } catch (Exception e) {
                fail("Couldn't copy the settings", e);
            }
        });
    }

    // ------------------------------------------------------------------ mods

    @Override public void showMods(Launcher.Instance i) {
        if (i == null) return;
        work.submit(() -> {
            List<Mods.Entry> list = Mods.list(i.dir);
            var projects = Mods.installedProjects(i.dir);
            ui(() -> {
                if (view.selected() != i) return;
                view.mods = list;
                view.installedProjects = projects;
                i.modCount = (int) list.stream().filter(Mods.Entry::enabled).count();
            });
        });
    }

    @Override public void toggleMod(Mods.Entry e) {
        Launcher.Instance i = view.selected();
        work.submit(() -> {
            try {
                Mods.setEnabled(e, !e.enabled());
                ui(() -> view.toast(e.name() + (e.enabled() ? " switched off" : " switched on")));
            } catch (Exception ex) {
                fail("Couldn't switch " + e.name(), ex);
            }
            showMods(i);
        });
    }

    @Override public void removeMod(Mods.Entry e) {
        Launcher.Instance i = view.selected();
        work.submit(() -> {
            try {
                Mods.remove(i.dir, e);
                ui(() -> view.toast("Removed " + e.name()));
            } catch (Exception ex) {
                fail("Couldn't remove " + e.name(), ex);
            }
            showMods(i);
        });
    }

    @Override public void search(String query, boolean more) {
        int seq = searchSeq.incrementAndGet();
        String q = query == null ? "" : query.strip();
        int offset = more ? view.hits.size() : 0;
        view.searching = true;
        view.searchError = null;
        if (!more) {
            view.lastQuery = q;
            view.resetScroll("browse");
        }
        view.repaint();
        work.submit(() -> {
            try {
                Mods.Page page = Mods.search(core, q, offset);
                ui(() -> {
                    if (seq != searchSeq.get()) return;
                    view.searching = false;
                    List<Mods.Hit> l = new ArrayList<>(more ? view.hits : List.of());
                    l.addAll(page.hits());
                    view.hits = l;
                    view.hitsTotal = page.total();
                });
            } catch (Exception e) {
                ui(() -> {
                    if (seq != searchSeq.get()) return;
                    view.searching = false;
                    if (!more) view.hits = List.of();
                    view.searchError = e.getMessage() != null ? e.getMessage() : "Couldn't reach Modrinth";
                });
            }
        });
    }

    @Override public void installMod(Mods.Hit h) {
        Launcher.Instance i = view.selected();
        if (i == null) return;
        view.modState.put(h.projectId(), "installing");
        view.modProgress = 0;
        work.submit(() -> {
            try {
                List<String> names = Mods.install(core, i.dir, h, (f, m) -> ui(() -> view.modProgress = f));
                ui(() -> {
                    view.modState.put(h.projectId(), "installed");
                    view.toast("Installed " + h.title() + (names.size() > 1 ? " and " + (names.size() - 1) + " librar" + (names.size() == 2 ? "y" : "ies") : "") + " in " + i.name);
                });
            } catch (Exception e) {
                String msg = EvadeInstaller.friendly(e);
                ui(() -> view.modState.put(h.projectId(), msg));
            }
            showMods(i);
        });
    }

    // ------------------------------------------------------------------ settings & system

    @Override public void settingsChanged() {
        Launcher.saveSettings(settings);
    }

    @Override public void changeMinecraftDir() {
        JFileChooser fc = new JFileChooser(settings.minecraftDir().toFile());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("Choose your .minecraft folder");
        if (fc.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) return;
        Path p = fc.getSelectedFile().toPath();
        settings.minecraftDir = p.equals(InstallerCore.defaultMinecraftDir()) ? null : p.toString();
        settings.selected = Launcher.DEFAULT_ID;
        Launcher.saveSettings(settings);
        reloadInstances();
        loadProfile();
        view.toast("Minecraft folder: " + p);
    }

    @Override public void browseJava() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle(InstallerCore.WINDOWS ? "Choose javaw.exe" : "Choose the java program");
        if (fc.showOpenDialog(frame) != JFileChooser.APPROVE_OPTION) return;
        settings.javaPath = fc.getSelectedFile().getAbsolutePath();
        view.setJavaText(settings.javaPath);
        Launcher.saveSettings(settings);
        view.repaint();
    }

    @Override public void openFolder(Path p) {
        work.submit(() -> {
            try {
                Files.createDirectories(p);
            } catch (Exception ignored) { }
            if (!EvadeInstaller.openPath(p.toString())) ui(() -> view.toast("Couldn't open " + p));
        });
    }

    @Override public void openUrl(String url) {
        work.submit(() -> {
            if (!EvadeInstaller.openPath(url)) ui(() -> view.toast("Open " + url + " in your browser"));
        });
    }

    // ------------------------------------------------------------------ clips

    @Override public void clipsPage(String id) {
        addClipsPages();
        if (clipsPages == null) return;
        clipsPages.show(id);
        view.clipsPage = clipsPages.page();
        view.repaint();
    }

    @Override public void pageShown(LauncherView.Page p) {
        if (p == LauncherView.Page.GAME) game.pageShown();
        if (p != LauncherView.Page.CLIPS || clips == null || frame == null) return;
        addClipsPages();
        if (clipsPages != null) SwingUtilities.invokeLater(() -> { if (clipsPages.isShowing()) clipsPages.focusLibrary(); });
        // Windows without ffmpeg: offer it once (Clips can't record or edit without it).
        if (InstallerCore.WINDOWS && !ffmpegOffered && !clips.ffmpegDownloading && !net.evadeclient.clips.core.Ffmpeg.available()) {
            ffmpegOffered = true;
            SwingUtilities.invokeLater(() -> net.evadeclient.clips.ClipsApp.offerFfmpeg(clips, frame));
        }
    }

    @Override public void setReplay(boolean on) {
        if (clips == null) return;
        clips.toggleReplay(on);
        view.repaint();
    }

    @Override public void saveClip() {
        if (clips != null) clips.saveClip(0, null, null, null);
    }

    @Override public void noticesSeen() { game.noticesSeen(); view.repaint(); }

    @Override public void removeLegacyClips() {
        view.toast("Removing the old Evade Clips app…");
        work.submit(() -> {
            String result = AppHost.removeLegacyApp();
            ui(() -> {
                settings.legacyClipsHandled = true;
                Launcher.saveSettings(settings);
                view.legacyClips = AppHost.legacyAppInstalled();
                view.toast(result);
            });
        });
    }

    /**
     * At start, after an update: removes the old separate Evade Clips app (closing it if it runs; clips, settings
     * and ffmpeg are kept) and, if it was holding Clips, starts the built-in Clips in its place.
     */
    void cleanUpOldVersions() {
        work.submit(() -> {
            String result = AppHost.removeLegacyApp();
            ui(() -> {
                settings.legacyClipsHandled = true;
                Launcher.saveSettings(settings);
                view.legacyClips = AppHost.legacyAppInstalled();
                if (view.clipsBlocked && clips == null) takeOverClips();
                else view.toast(result);
            });
        });
    }

    @Override public void sidebarToggled() {
        Launcher.saveSettings(settings);
    }

    // ------------------------------------------------------------------ close

    @Override public void close() {
        if (busy) {
            view.toast("Wait a moment: the update is still running");
            return;
        }
        hideWindow();
    }
}

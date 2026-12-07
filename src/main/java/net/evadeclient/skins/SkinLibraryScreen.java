package net.evadeclient.skins;

import com.mojang.blaze3d.platform.NativeImage;
import net.evadeclient.gui.EvadePanelScreen;
import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.EmptyState;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Progress;
import net.evadeclient.gui.kit.Surface;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Skins: your saved skins as full-body cards (they turn round when you point at them). Click one to wear it, right
 * away, no restart. Add skins by dropping PNG files on the window, by putting them in the folder, or by typing a
 * player's name. Above the skins, the capes Mojang gave your account, one click each.
 */
public final class SkinLibraryScreen extends EvadePanelScreen {
    private static final int GAP = 10, MIN_CARD = 104;
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "Evade skin loader");
        t.setDaemon(true);
        return t;
    });

    private List<SkinLibrary.Skin> skins = List.of();
    private SkinLibrary.Profile profile;
    private boolean profileLoaded;
    /** The skin or cape id being put on, or "+" while adding one. */
    private String busy;
    private String note, error;
    private String confirmDelete;
    private long confirmAt;
    private int seq;

    private record Tex(Identifier id, int w, int h) {}
    private final Map<String, Tex> textures = new HashMap<>();
    private final Map<String, Boolean> loading = new HashMap<>();

    public SkinLibraryScreen(Screen parent) {
        super("Skins", parent);
    }

    public static void openFromCurrent() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new SkinLibraryScreen(mc.screen));
    }

    public static void open(Screen parent) {
        Minecraft.getInstance().setScreen(new SkinLibraryScreen(parent));
    }

    @Override protected int prefWidth() { return 760; }
    @Override protected int prefHeight() { return 470; }
    @Override protected boolean shrinkToContent() { return false; }
    @Override protected boolean hasSearch() { return true; }
    @Override protected String searchHint() { return "Search, or type a player's name to take their skin"; }
    @Override protected String headerIcon() { return "wardrobe"; }

    @Override
    protected String subtitle() {
        return skins.isEmpty() ? "Change your skin without restarting the game"
                : skins.size() + (skins.size() == 1 ? " skin" : " skins") + "  ·  Click one to wear it, no restart";
    }

    @Override
    protected void init() {
        super.init();
        skins = SkinLibrary.all();
        if (!profileLoaded) {
            profileLoaded = true;
            // Keep what you wear now, so trying others never loses it; and learn your capes.
            SkinLibrary.saveCurrent().whenComplete((s, e) -> Minecraft.getInstance().execute(() -> skins = SkinLibrary.all()));
            SkinLibrary.profile().whenComplete((p, e) -> Minecraft.getInstance().execute(() -> {
                if (p != null) profile = p;
                else if (e != null) error = SkinLibrary.message(e);
            }));
        }
    }

    // ------------------------------------------------------------------ actions

    private void wear(SkinLibrary.Skin s) {
        if (busy != null) return;
        busy = s.id();
        error = null;
        note = null;
        SkinLibrary.wear(s).whenComplete((p, e) -> Minecraft.getInstance().execute(() -> {
            busy = null;
            if (e != null) {
                error = SkinLibrary.message(e);
                return;
            }
            if (p != null && !p.capes().isEmpty()) profile = p;
            skins = SkinLibrary.all();
            note = "You're wearing " + s.name() + ". Other players see it the next time you join a server.";
            Notifications.push("Skin changed", "You're wearing " + s.name(), true);
        }));
    }

    private void cape(SkinLibrary.Cape c) {
        if (busy != null) return;
        busy = c == null ? "cape:none" : "cape:" + c.id();
        error = null;
        SkinLibrary.cape(c == null ? null : c.id()).whenComplete((p, e) -> Minecraft.getInstance().execute(() -> {
            busy = null;
            if (e != null) { error = SkinLibrary.message(e); return; }
            if (p != null) profile = p;
            note = c == null ? "Cape hidden. Rejoin a server for others to see it." : "Wearing the " + c.alias() + " cape. Rejoin a server for others to see it.";
        }));
    }

    private void addPlayer(String name) {
        if (busy != null) return;
        busy = "+";
        error = null;
        note = null;
        SkinLibrary.importPlayer(name).whenComplete((s, e) -> Minecraft.getInstance().execute(() -> {
            busy = null;
            if (e != null) { error = SkinLibrary.message(e); return; }
            skins = SkinLibrary.all();
            setSearch("");
            note = "Added " + s.name() + "'s skin. Click it to wear it.";
        }));
    }

    /** Imports PNG files (dropped on the window, or new in the folder) off the render thread. */
    private void importFiles(List<Path> files) {
        List<Path> pngs = new ArrayList<>();
        for (Path p : files) if (p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")) pngs.add(p);
        if (pngs.isEmpty()) { error = "Drop PNG skin files here"; return; }
        error = null;
        LOADER.execute(() -> {
            int ok = 0;
            String last = null;
            for (Path p : pngs) {
                try {
                    SkinLibrary.importFile(p);
                    ok++;
                } catch (RuntimeException e) {
                    last = p.getFileName() + ": " + SkinLibrary.message(e);
                }
            }
            int added = ok;
            String fail = last;
            Minecraft.getInstance().execute(() -> {
                skins = SkinLibrary.all();
                if (fail != null) error = fail;
                if (added > 0) note = "Added " + added + (added == 1 ? " skin" : " skins") + ". Click one to wear it.";
            });
        });
    }

    /** Picks up PNGs put in the folder by hand. */
    private void rescan() {
        LOADER.execute(() -> {
            List<Path> fresh = new ArrayList<>();
            try (var st = Files.list(SkinLibrary.dir())) {
                st.filter(p -> {
                    String n = p.getFileName().toString();
                    return n.toLowerCase(Locale.ROOT).endsWith(".png") && !n.matches("[0-9a-f]{40}\\.png");
                }).forEach(fresh::add);
            } catch (Exception ignored) {}
            Minecraft.getInstance().execute(() -> {
                if (fresh.isEmpty()) { skins = SkinLibrary.all(); note = "No new PNG files in the folder"; }
                else importFiles(fresh);
            });
        });
    }

    private void openFolder() {
        Path dir = SkinLibrary.dir();
        try { Files.createDirectories(dir); } catch (Exception ignored) {}
        Util.getPlatform().openPath(dir);
    }

    /** Test hooks. */
    public void searchForTests(String q) { setSearch(q); }
    public void wearForTests(SkinLibrary.Skin s) { wear(s); }

    @Override
    public void onFilesDrop(List<Path> files) {
        importFiles(files);
    }

    // ------------------------------------------------------------------ textures

    /** The skin's texture (64 x 64), loading it the first time. */
    private Tex tex(String key, Path file) {
        Tex t = textures.get(key);
        if (t != null || loading.containsKey(key)) return t;
        loading.put(key, true);
        int id = ++seq;
        LOADER.execute(() -> {
            NativeImage img = null;
            try {
                img = SkinLibrary.legacyToModern(NativeImage.read(Files.readAllBytes(file)));
            } catch (Throwable e) {
                if (img != null) img.close();
                img = null;
            }
            NativeImage done = img;
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (done == null) return;
                if (mc.screen != this) { done.close(); return; }
                Identifier tid = Identifier.fromNamespaceAndPath("evade", "skin_library/" + id);
                mc.getTextureManager().register(tid, new DynamicTexture(() -> "Evade skin card", done));
                textures.put(key, new Tex(tid, done.getWidth(), done.getHeight()));
            });
        });
        return null;
    }

    /** A cape's texture, downloaded from Mojang once per screen. */
    private Tex capeTex(SkinLibrary.Cape c) {
        Tex t = textures.get("cape:" + c.id());
        if (t != null || loading.containsKey("cape:" + c.id()) || c.url() == null) return t;
        loading.put("cape:" + c.id(), true);
        int id = ++seq;
        SkinLibrary.download(c.url()).whenComplete((png, e) -> {
            if (png == null) return;
            NativeImage img;
            try { img = NativeImage.read(png); } catch (Throwable x) { return; }
            Minecraft mc = Minecraft.getInstance();
            mc.execute(() -> {
                if (mc.screen != this) { img.close(); return; }
                Identifier tid = Identifier.fromNamespaceAndPath("evade", "skin_library/cape_" + id);
                mc.getTextureManager().register(tid, new DynamicTexture(() -> "Evade cape card", img));
                textures.put("cape:" + c.id(), new Tex(tid, img.getWidth(), img.getHeight()));
            });
        });
        return null;
    }

    @Override
    public void removed() {
        Minecraft mc = Minecraft.getInstance();
        for (Tex t : textures.values()) mc.getTextureManager().release(t.id());
        textures.clear();
        loading.clear();
        super.removed();
    }

    /** One face of a 64 x 64 skin, {@code w} x {@code h} skin pixels at scale {@code p}. */
    private static void face(GuiGraphics ctx, Tex t, float x, float y, float p, int u, int v, int w, int h, int color) {
        ctx.blit(RenderPipelines.GUI_TEXTURED, t.id(), Math.round(x), Math.round(y), u, v,
                Math.round(x + w * p) - Math.round(x), Math.round(y + h * p) - Math.round(y), w, h, t.w(), t.h(), color);
    }

    /**
     * The whole player, front or back, 16 x 32 skin pixels at scale {@code p} with (x, y) its top-left: the base layer,
     * then the outer layer (hat, jacket, sleeves, trousers) drawn half a pixel bigger, as in game.
     */
    static void drawBody(GuiGraphics ctx, Tex t, float x, float y, float p, boolean slim, boolean back, int color) {
        int aw = slim ? 3 : 4;
        float lx = x + (4 - aw) * p, rx = x + 12 * p;
        if (!back) {
            // viewer's left = the player's right
            face(ctx, t, x + 4 * p, y, p, 8, 8, 8, 8, color);
            face(ctx, t, x + 4 * p, y + 8 * p, p, 20, 20, 8, 12, color);
            face(ctx, t, lx, y + 8 * p, p, 44, 20, aw, 12, color);
            face(ctx, t, rx, y + 8 * p, p, 36, 52, aw, 12, color);
            face(ctx, t, x + 4 * p, y + 20 * p, p, 4, 20, 4, 12, color);
            face(ctx, t, x + 8 * p, y + 20 * p, p, 20, 52, 4, 12, color);
            float o = p * 0.5f;
            outer(ctx, t, x + 4 * p, y, p, o, 40, 8, 8, 8, color);
            outer(ctx, t, x + 4 * p, y + 8 * p, p, o * 0.5f, 20, 36, 8, 12, color);
            outer(ctx, t, lx, y + 8 * p, p, o * 0.5f, 44, 36, aw, 12, color);
            outer(ctx, t, rx, y + 8 * p, p, o * 0.5f, 52, 52, aw, 12, color);
            outer(ctx, t, x + 4 * p, y + 20 * p, p, o * 0.5f, 4, 36, 4, 12, color);
            outer(ctx, t, x + 8 * p, y + 20 * p, p, o * 0.5f, 4, 52, 4, 12, color);
        } else {
            // from behind, the player's left is on the viewer's left
            face(ctx, t, x + 4 * p, y, p, 24, 8, 8, 8, color);
            face(ctx, t, x + 4 * p, y + 8 * p, p, 32, 20, 8, 12, color);
            face(ctx, t, lx, y + 8 * p, p, 36 + 2 * aw, 52, aw, 12, color);
            face(ctx, t, rx, y + 8 * p, p, 44 + 2 * aw, 20, aw, 12, color);
            face(ctx, t, x + 4 * p, y + 20 * p, p, 28, 52, 4, 12, color);
            face(ctx, t, x + 8 * p, y + 20 * p, p, 12, 20, 4, 12, color);
            float o = p * 0.5f;
            outer(ctx, t, x + 4 * p, y, p, o, 56, 8, 8, 8, color);
            outer(ctx, t, x + 4 * p, y + 8 * p, p, o * 0.5f, 32, 36, 8, 12, color);
            outer(ctx, t, lx, y + 8 * p, p, o * 0.5f, 52 + 2 * aw, 52, aw, 12, color);
            outer(ctx, t, rx, y + 8 * p, p, o * 0.5f, 44 + 2 * aw, 36, aw, 12, color);
            outer(ctx, t, x + 4 * p, y + 20 * p, p, o * 0.5f, 12, 52, 4, 12, color);
            outer(ctx, t, x + 8 * p, y + 20 * p, p, o * 0.5f, 12, 36, 4, 12, color);
        }
    }

    private static void outer(GuiGraphics ctx, Tex t, float x, float y, float p, float grow, int u, int v, int w, int h, int color) {
        float k = (w * p + 2 * grow) / (w * p);
        face(ctx, t, x - grow, y - grow * (h / (float) w) / (h / (float) w), p * k, u, v, w, h, color);
    }

    // ------------------------------------------------------------------ layout

    @Override
    protected void renderHeaderRight(GuiGraphics ctx, int right, int y, int mx, int my) {
        int x = headerAction("folder", "Open folder", "folder", right, y, false, b -> openFolder()) - Tokens.S1;
        button("refresh", "Refresh", "reset", x, y, GHOST, b -> rescan());
    }

    private static boolean isName(String s) { return s != null && s.strip().matches("[A-Za-z0-9_]{3,16}"); }

    @Override
    protected void renderToolbar(GuiGraphics ctx, int x, int y, int right, int mx, int my) {
        String q = search.strip();
        if (!isName(q)) return;
        String label = "+".equals(busy) ? "Getting " + q + "'s skin…" : "Add " + q + "'s skin";
        int w = net.evadeclient.gui.kit.Button.width(kit, label, net.evadeclient.gui.kit.Button.Size.SM, "plus", false);
        drawButton("addplayer", label, "plus", right - w, y + 2, w, net.evadeclient.gui.kit.Button.Size.SM, PRIMARY, busy == null, b -> addPlayer(q));
    }

    private List<SkinLibrary.Skin> filtered() {
        String q = search.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return skins;
        List<SkinLibrary.Skin> out = new ArrayList<>();
        for (SkinLibrary.Skin s : skins) if (s.name().toLowerCase(Locale.ROOT).contains(q)) out.add(s);
        return out;
    }

    @Override
    protected int renderContent(GuiGraphics ctx, int top, int mx, int my) {
        int y = top;
        // Capes Mojang gave this account.
        if (profile != null && !profile.capes().isEmpty() && search.isBlank()) {
            y = section("Your capes", String.valueOf(profile.capes().size()), cx, y);
            int tile = 54, x = cx;
            SkinLibrary.Cape active = profile.activeCape();
            x = capeTile(ctx, null, x, y, tile, active == null);
            for (SkinLibrary.Cape c : profile.capes()) {
                if (x + tile > cx + cw) { x = cx; y += tile + 22; }
                x = capeTile(ctx, c, x, y, tile, c.active());
            }
            y += tile + 26;
        }
        List<SkinLibrary.Skin> list = filtered();
        y = section("Your skins", list.isEmpty() ? null : String.valueOf(list.size()), cx, y);
        if (list.isEmpty()) {
            boolean none = skins.isEmpty();
            String q = search.strip();
            return y - top + EmptyState.draw(kit, "empty", cx + cw / 2, y + 10, none ? "wardrobe" : "search",
                    none ? "No skins yet" : "No skin called “" + q + "”",
                    none ? "Drop skin PNG files on this window, or type a player's name above."
                            : isName(q) ? "Press Add to take " + q + "'s skin from Mojang." : "Try another name.",
                    none ? "Open folder" : null, this::openFolder) + 30;
        }
        int cols = Math.max(1, (cw + GAP) / (MIN_CARD + GAP));
        int cardW = (cw - GAP * (cols - 1)) / cols;
        int stageH = Math.min(150, cardW * 5 / 4);
        int cardH = stageH + 40;
        String worn = SkinLibrary.wornIdForTests();
        for (int i = 0; i < list.size(); i++) {
            int col = i % cols, row = i / cols;
            int x = cx + col * (cardW + GAP), yy = y + row * (cardH + GAP);
            if (!inView(yy, cardH)) continue;
            SkinLibrary.Skin s = list.get(i);
            float a = enter(i), f = Theme.fade;
            Theme.fade = f * a;
            yy += Math.round((1 - a) * 8);
            boolean wearing = s.id().equals(worn);
            try {
                Surface.card(kit, "skin:" + s.id(), x, yy, x + cardW, yy + cardH, wearing, Motion.decorative(), () -> wear(s));
                boolean over = mouseIn(mx, my, x, yy, x + cardW, yy + cardH);
                float turn = hover("turn:" + s.id(), over);
                Paint.rect(ctx, x + 4, yy + 4, x + cardW - 4, yy + 4 + stageH, Tokens.R_SM, Theme.alpha(0xFF000000, 0.25f));
                Tex t = tex(s.id(), SkinLibrary.png(s));
                if (t != null) {
                    float p = Math.min((cardW - 24) / 16f, (stageH - 16) / 32f);
                    // Turns round on hover: squash to nothing, swap to the back, open out again.
                    float phase = Math.abs(turn * 2 - 1);
                    float sx = Motion.decorative() ? Math.max(0.04f, phase) : 1f;
                    boolean back = Motion.decorative() ? turn > 0.5f : over;
                    var m = ctx.pose();
                    m.pushMatrix();
                    float bx = x + cardW / 2f, by = yy + 4 + (stageH - 32 * p) / 2f;
                    m.translate(bx, by);
                    m.scale(sx, 1f);
                    drawBody(ctx, t, -8 * p, 0, p, s.slim(), back, Theme.fa(0xFFFFFFFF));
                    m.popMatrix();
                } else {
                    Progress.circle(kit, x + cardW / 2f, yy + 4 + stageH / 2f, 7, Float.NaN);
                }
                if (s.id().equals(busy)) {
                    Paint.rect(ctx, x + 4, yy + 4, x + cardW - 4, yy + 4 + stageH, Tokens.R_SM, Theme.alpha(0xFF000000, 0.45f));
                    Progress.circle(kit, x + cardW / 2f, yy + 4 + stageH / 2f, 9, Float.NaN);
                }
                kit.textCentredY(ellipsize(s.name(), Role.STRONG, cardW - 16), x + 8, yy + stageH + 16, Tokens.N950, Role.STRONG);
                // Arms: a chip that switches Classic / Slim (Mojang needs to know which arms the image has).
                String arms = s.slim() ? "Slim arms" : "Classic arms";
                int ax = x + 8, ay = yy + stageH + 24;
                int aw2 = Badge.width(kit, arms);
                Badge.draw(kit, ax, ay, arms, Badge.Tone.NEUTRAL);
                contentHit("arms:" + s.id(), ax, ay, ax + aw2, ay + Badge.H, b -> {
                    SkinLibrary.setSlim(s.id(), !s.slim());
                    skins = SkinLibrary.all();
                });
                if (wearing) {
                    int ww = Badge.width(kit, "Wearing");
                    Badge.draw(kit, x + cardW - 8 - ww, ay, "Wearing", Badge.Tone.OK);
                } else if (over || s.id().equals(confirmDelete)) {
                    boolean armed = s.id().equals(confirmDelete) && System.currentTimeMillis() - confirmAt < 4000;
                    glyphButton("del:" + s.id(), x + cardW - 30, yy + 8, 24, "trash", armed ? "Click again to delete" : "Delete", busy == null, armed, b -> {
                        if (s.id().equals(confirmDelete) && System.currentTimeMillis() - confirmAt < 4000) {
                            SkinLibrary.delete(s.id());
                            confirmDelete = null;
                            skins = SkinLibrary.all();
                            note = "Deleted " + s.name();
                        } else {
                            confirmDelete = s.id();
                            confirmAt = System.currentTimeMillis();
                        }
                    });
                }
            } finally {
                Surface.endCard(kit);
                Theme.fade = f;
            }
        }
        int rows = (list.size() + cols - 1) / cols;
        return y - top + rows * (cardH + GAP);
    }

    /** A cape tile (or "No cape" when {@code c} is null); returns the next x. */
    private int capeTile(GuiGraphics ctx, SkinLibrary.Cape c, int x, int y, int tile, boolean on) {
        String key = c == null ? "cape:none" : "cape:" + c.id();
        Surface.card(kit, key, x, y, x + tile, y + tile, on, false, () -> { if (!on) cape(c); });
        try {
            if (c == null) {
                Icons.draw(kit.ctx, "close", x + tile / 2 - 9, y + tile / 2 - 9, 18, Tokens.N600);
            } else {
                Tex t = capeTex(c);
                if (t != null) {
                    // The cape's outside: 10 x 16 pixels at (1, 1) of its 64 x 32 image.
                    int p = Math.max(1, (tile - 10) / 16), w = 10 * p, h = 16 * p;
                    int sx = Math.max(1, t.w() / 64);
                    ctx.blit(RenderPipelines.GUI_TEXTURED, t.id(), x + (tile - w) / 2, y + (tile - h) / 2, sx, sx, w, h, 10 * sx, 16 * sx, t.w(), t.h(), Theme.fa(0xFFFFFFFF));
                } else Progress.circle(kit, x + tile / 2f, y + tile / 2f, 6, Float.NaN);
            }
            if (key.equals(busy)) Progress.circle(kit, x + tile / 2f, y + tile / 2f, 9, Float.NaN);
        } finally {
            Surface.endCard(kit);
        }
        String label = c == null ? "No cape" : c.alias();
        kit.textCentredY(ellipsize(label, Role.SMALL, tile + 6), x + (tile - Math.min(tile + 6, width(label, Role.SMALL))) / 2, y + tile + 9, on ? Tokens.N950 : Tokens.N700, Role.SMALL);
        return x + tile + GAP + 6;
    }

    @Override protected int footerHeight() { return 34; }

    @Override
    protected void renderFooter(GuiGraphics ctx, int x1, int y, int x2, int mx, int my) {
        String icon, text;
        int color;
        if (error != null) { icon = "warn"; color = Tokens.WARN; text = error; }
        else if (note != null) { icon = "check"; color = Tokens.OK; text = note; }
        else { icon = "info"; color = Tokens.N600; text = "Drop PNG skins on this window to add them. Your sign-in only goes to Mojang, never to Evade."; }
        Icons.draw(ctx, icon, x1, y + 11, 12, color);
        kit.textCentredY(ellipsize(text, Role.SMALL, x2 - x1 - 20), x1 + 18, y + 17, Tokens.N800, Role.SMALL);
    }
}

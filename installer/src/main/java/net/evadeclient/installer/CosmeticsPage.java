package net.evadeclient.installer;

import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static net.evadeclient.installer.LauncherView.DIM;
import static net.evadeclient.installer.LauncherView.FAINT;
import static net.evadeclient.installer.LauncherView.H;
import static net.evadeclient.installer.LauncherView.HAIRLINE;
import static net.evadeclient.installer.LauncherView.OK;
import static net.evadeclient.installer.LauncherView.RED_HI;
import static net.evadeclient.installer.LauncherView.TEXT;
import static net.evadeclient.installer.LauncherView.center;
import static net.evadeclient.installer.LauncherView.ellipsizeEnd;
import static net.evadeclient.installer.LauncherView.icon;
import static net.evadeclient.installer.LauncherView.mix;

/**
 * The launcher's Cosmetics page: a store front for Evade's cosmetics (every one free). Featured (a rotating banner of
 * collections, categories, bundles, collections and the newest items), all Bundles, all Collections, all Categories,
 * what you're Wearing, search, a page per category / collection / bundle / item, and Equip, which queues the look for
 * your Evade instances (see {@link CosmeticsStore}). Animated items play where it helps (the banner, the item or bundle
 * you're looking at, a card under the cursor); the grids show their first frame so the page stays light. Every click
 * id starts with "cos-" and comes back to {@link #click}.
 */
final class CosmeticsPage {
    private final LauncherView v;
    CosmeticsStore store;
    private boolean loading;
    private String error;
    final JTextField searchField;
    private Rectangle searchRect;
    /** Where you are: "featured", "bundles", "collections", "categories", "wearing", "cat:SLOT", "col:id", "search",
     * "bundle:id" or "item:id"; the last is shown, Back goes one down. */
    final List<String> stack = new ArrayList<>(List.of("featured"));
    private int feat, featFrom = -1, bundlePage;
    private long featAt = System.currentTimeMillis();
    private Map<String, String> worn = Map.of();
    /** Bundle page: the pieces ticked to equip. */
    private final Set<String> picked = new LinkedHashSet<>();
    private String pickedFor;
    /** Screenshots: a fixed clock so frames don't change between runs. */
    Long clock;

    private static final String[] TABS = {"featured", "Featured", "bundles", "Bundles", "collections", "Collections",
            "categories", "Categories", "wearing", "Wearing"};
    private static final Map<String, Color[]> SLOT_TINT = new HashMap<>();
    static {
        String[][] t = {{"OUTFIT", "#ff7a3a"}, {"WINGS", "#5cc8ff"}, {"CAPE", "#ff5a6e"}, {"HAT", "#ffc23d"}, {"MASK", "#ff3df2"}, {"BACK", "#ff9a3d"},
                {"PET", "#7dff8a"}, {"AURA", "#9b7bff"}, {"TRAIL", "#2fd3c9"}, {"EMOTE", "#ff8fc2"}, {"KILL_EFFECT", "#ff4d4d"},
                {"WIN_EFFECT", "#ffd84a"}, {"ITEM_SKIN", "#8fb8ff"}};
        for (String[] s : t) {
            Color a = CosmeticsStore.color(s[1]);
            SLOT_TINT.put(s[0], new Color[]{a, mix(new Color(0x14161C), a, .22f), new Color(0x0C0D11)});
        }
    }

    CosmeticsPage(LauncherView v) {
        this.v = v;
        searchField = new JTextField();
        searchField.setOpaque(false);
        searchField.setBorder(new EmptyBorder(0, 0, 0, 0));
        searchField.setForeground(TEXT);
        searchField.setCaretColor(RED_HI);
        searchField.setSelectionColor(new Color(225, 29, 46, 110));
        searchField.setSelectedTextColor(Color.WHITE);
        searchField.setFont(v.inter.deriveFont(13f));
        searchField.setVisible(false);
        v.add(searchField);
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { searched(); }
            @Override public void removeUpdate(DocumentEvent e) { searched(); }
            @Override public void changedUpdate(DocumentEvent e) { searched(); }
        });
    }

    private void searched() {
        boolean q = !searchField.getText().isBlank();
        String top = top();
        if (q && !top.equals("search")) stack.add("search");
        if (!q && top.equals("search")) stack.remove(stack.size() - 1);
        v.resetScroll("cos");
        v.repaint();
    }

    private String top() { return stack.get(stack.size() - 1); }

    private long now() { return clock != null ? clock : System.currentTimeMillis(); }

    private boolean motion() { return !LauncherTheme.reduceMotion(); }

    /** The page was opened: load the store the first time, and re-read what the instance wears. */
    void shown() {
        refreshWorn();
        if (store == null && !loading) load();
    }

    void load() {
        loading = true;
        error = null;
        Thread t = new Thread(() -> {
            try {
                CosmeticsStore s = CosmeticsStore.load();
                SwingUtilities.invokeLater(() -> { store = s; s.onArt = v::repaint; loading = false; v.repaint(); });
            } catch (Exception e) {
                String msg = EvadeInstaller.friendly(e);
                SwingUtilities.invokeLater(() -> { error = msg; loading = false; v.repaint(); });
            }
        }, "cosmetics-load");
        t.setDaemon(true);
        t.start();
    }

    /** Uses an already-loaded store (tests and screenshots). */
    void use(CosmeticsStore s) {
        store = s;
        s.onArt = v::repaint;
        loading = false;
    }

    private void refreshWorn() {
        Launcher.Instance sel = v.selected();
        worn = sel != null ? CosmeticsStore.worn(sel.dir) : Map.of();
    }

    private boolean wearing(String id) { return worn.containsValue(id); }

    // ------------------------------------------------------------------ fields

    void placeFields(boolean blocked, Rectangle covered) {
        float size = 13f * v.uiScale;
        if (searchField.getFont().getSize2D() != size) searchField.setFont(v.inter.deriveFont(size));
        v.place(searchField, !blocked && v.page == LauncherView.Page.COSMETICS ? searchRect : null, covered);
        searchRect = null;
    }

    // ------------------------------------------------------------------ paint

    void paint(Graphics2D g) {
        int CX = v.CX, CW = v.CW;
        v.pageTitle(g, "Cosmetics", "Every item is free. Pick a look here and you'll wear it the next time you play Evade.");
        // search, top right (where Mods has its instance picker)
        int sw = 280, sx = CX + CW - sw;
        v.box(g, sx, 96, sw, 40);
        icon(g, "search", sx + 20, 116, 13, DIM);
        searchRect = new Rectangle(sx + 38, 102, sw - 50, 28);
        if (searchField.getText().isEmpty()) {
            g.setFont(v.inter.deriveFont(13f));
            g.setColor(FAINT);
            g.drawString(store != null ? "Search " + store.items.size() + " cosmetics" : "Search cosmetics", sx + 39, 121);
        }
        String root = stack.get(0);
        int tx = CX;
        for (int i = 0; i < TABS.length; i += 2) {
            int count = TABS[i].equals("wearing") ? worn.size() : -1;
            v.tab(g, "cos-tab:" + TABS[i], tx, 100, TABS[i + 1], count, root.equals(TABS[i]) && stack.size() == 1);
            g.setFont(v.semi(13.5f, TABS[i + 1]));
            tx += g.getFontMetrics().stringWidth(TABS[i + 1]) + (count >= 0 ? 40 : 0) + 36;
        }
        g.setColor(HAIRLINE);
        g.fillRect(CX, 138, CW, 1);
        int y = 152, h = H - y - 16;
        if (store == null) { paintLoading(g, CX, y, CW, h); return; }
        v.animating |= motion();
        Rectangle area = new Rectangle(CX - 6, y, CW + 12, h);
        float off = v.scrollOf("cos");
        Shape was = g.getClip();
        g.clip(area);
        v.clip = area;
        int top = y - Math.round(off);
        String view = top();
        int end;
        if (view.equals("featured")) end = paintFeatured(g, CX, top, CW);
        else if (view.equals("bundles")) end = paintBundleGrid(g, CX, top, CW, store.bundles, 3);
        else if (view.equals("collections")) end = paintCollectionGrid(g, CX, top, CW, store.collections, 2, 210);
        else if (view.equals("categories")) end = paintCategoryGrid(g, CX, top, CW);
        else if (view.equals("wearing")) end = paintWearing(g, CX, top, CW);
        else if (view.equals("search")) end = paintItems(g, CX, crumbs(g, CX, top, "Search: “" + searchField.getText().strip() + "”"), CW,
                store.search(searchField.getText()), "Nothing matches. Try wings, crown, pet or fire.");
        else if (view.startsWith("cat:")) end = paintCategory(g, CX, top, CW, view.substring(4));
        else if (view.startsWith("col:")) end = paintCollection(g, CX, top, CW, view.substring(4));
        else if (view.startsWith("bundle:")) end = paintBundle(g, CX, top, CW, h, view.substring(7));
        else if (view.startsWith("item:")) end = paintItem(g, CX, top, CW, h, view.substring(5));
        else end = top;
        g.setClip(was);
        v.clip = null;
        v.scrollArea(g, "cos", area, end + 12 - top);
    }

    private void paintLoading(Graphics2D g, int x, int y, int w, int h) {
        v.card(g, x, y, w, h, false);
        g.setFont(v.interBold.deriveFont(15f));
        g.setColor(TEXT);
        center(g, error != null ? "Couldn't load the cosmetics" : "Loading cosmetics…", x, y + h / 2 - 40, w, 20);
        g.setFont(v.inter.deriveFont(12.5f));
        g.setColor(DIM);
        center(g, error != null ? error : "Fetching the catalogue from evadeclient.com", x, y + h / 2 - 12, w, 18);
        if (error != null) v.ghostButton(g, "cos-retry", x + w / 2 - 70, y + h / 2 + 16, 140, 36, "Try again", false);
        else v.animating = true;
    }

    /** "‹ Back  ·  Cosmetics / … / title" over a sub-page; returns where the page's own content starts. */
    private int crumbs(Graphics2D g, int x, int y, String title) {
        String id = "cos-back";
        float t = v.anim(id, id.equals(v.hovered));
        g.setFont(v.semi(12.5f, "Back"));
        int bw = g.getFontMetrics().stringWidth("Back") + 34;
        g.setColor(Obsidian.white(.05f + .05f * t));
        g.fill(Obsidian.rr(x, y + 2, bw, 30, 15));
        icon(g, "arrow-left", x + 16, y + 17, 11, mix(DIM, TEXT, t));
        g.setColor(mix(DIM, TEXT, t));
        g.drawString("Back", x + 26, y + 22);
        v.hit(id, new Rectangle(x, y + 2, bw, 30));
        g.setFont(v.inter.deriveFont(12.5f));
        String path = "Cosmetics  /  " + rootName() + "  /  ";
        g.setColor(FAINT);
        g.drawString(path, x + bw + 14, y + 22);
        g.setFont(v.semi(12.5f, title));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, title, 520), x + bw + 14 + g.getFontMetrics(v.inter.deriveFont(12.5f)).stringWidth(path), y + 22);
        return y + 48;
    }

    private String rootName() {
        for (int i = 0; i < TABS.length; i += 2) if (TABS[i].equals(stack.get(0))) return TABS[i + 1];
        return "Featured";
    }

    // ------------------------------------------------------------------ featured

    private int paintFeatured(Graphics2D g, int x, int y, int w) {
        if (!store.featured.isEmpty()) {
            long now = now();
            if (motion() && clock == null && featFrom < 0 && now - featAt > 7000 && !"cos-banner".equals(v.hovered) && !String.valueOf(v.hovered).startsWith("cos-feat")) {
                featFrom = feat;
                feat = (feat + 1) % store.featured.size();
                featAt = now;
            }
            float a = motion() && clock == null ? Math.max(0f, Math.min(1f, (now - featAt) / 450f)) : 1f;
            if (a >= 1f) featFrom = -1;
            int bh = 236;
            if (featFrom >= 0) banner(g, store.collection(store.featured.get(featFrom)), x, y, w, bh, 1f, false);
            banner(g, store.collection(store.featured.get(feat)), x, y, w, bh, a, true);
            // progress dashes
            int dx = x + 28;
            for (int i = 0; i < store.featured.size(); i++) {
                boolean on = i == feat;
                int dw = on ? 34 : 20;
                float p = on && motion() && clock == null ? Math.min(1f, (now - featAt) / 7000f) : on ? 1f : 0f;
                g.setColor(Obsidian.white(.25f));
                g.fill(Obsidian.rr(dx, y + 18, dw, 4, 2));
                if (p > 0) { g.setColor(Color.WHITE); g.fill(Obsidian.rr(dx, y + 18, dw * p, 4, 2)); }
                v.hit("cos-feat:" + i, new Rectangle(dx - 2, y + 10, dw + 4, 20));
                dx += dw + 6;
            }
            v.iconButton(g, "cos-feat-prev", x + w - 98, y + bh - 54, 36, "arrow-left", false);
            v.iconButton(g, "cos-feat-next", x + w - 54, y + bh - 54, 36, "arrow-right", false);
            y += bh + 26;
        }
        // categories
        y = section(g, x, y, w, "Categories", "cos-tab:categories", "All categories");
        int n = store.categories.size(), gap = 8, cw = (w - gap * (n - 1)) / n, ch = 104;
        for (int i = 0; i < n; i++) {
            CosmeticsStore.Category c = store.categories.get(i);
            int cx = x + i * (cw + gap);
            String id = "cos-cat:" + c.slot();
            float t = v.anim(id, id.equals(v.hovered));
            tileBack(g, cx, y, cw, ch, tint(c.slot(), null), t);
            art(g, c.icon(), cx + cw / 2, y + 38, 54, t > .5f, t);
            g.setFont(v.semi(12f, c.name()));
            g.setColor(TEXT);
            center(g, ellipsizeEnd(g, c.name(), cw - 8), cx, y + 68, cw, 18);
            g.setFont(v.inter.deriveFont(11f));
            g.setColor(FAINT);
            center(g, String.valueOf(c.count()), cx, y + 84, cw, 14);
            v.hit(id, new Rectangle(cx, y, cw, ch));
        }
        y += ch + 26;
        // bundles: a row of four, paged with the arrows
        y = section(g, x, y, w, "Bundles", "cos-tab:bundles", "All bundles");
        int per = 4, pages = Math.max(1, (store.bundles.size() + per - 1) / per);
        bundlePage = Math.min(bundlePage, pages - 1);
        List<CosmeticsStore.Bundle> row = store.bundles.subList(bundlePage * per, Math.min(store.bundles.size(), bundlePage * per + per));
        int bw = (w - 3 * 14) / 4;
        for (int i = 0; i < row.size(); i++) bundleCard(g, row.get(i), x + i * (bw + 14), y, bw, 150);
        if (pages > 1) {
            v.iconButton(g, "cos-bpage-prev", x + w - 250, y - 44, 30, "arrow-left", false);
            v.iconButton(g, "cos-bpage-next", x + w - 214, y - 44, 30, "arrow-right", false);
        }
        y += 150 + 64;
        // collections
        y = section(g, x, y, w, "Collections", "cos-tab:collections", "All collections");
        y = paintCollectionGrid(g, x, y, w, store.collections.subList(0, Math.min(10, store.collections.size())), 5, 118);
        y += 10;
        // newest
        y = section(g, x, y, w, "New", "cos-tab:categories", null);
        List<CosmeticsStore.Item> nw = store.resolve(store.newest.subList(0, Math.min(8, store.newest.size())));
        return itemGrid(g, x, y, w, nw, 8);
    }

    private int section(Graphics2D g, int x, int y, int w, String title, String moreId, String more) {
        g.setFont(v.display(17f));
        g.setColor(TEXT);
        g.drawString(title, x, y + 18);
        if (title.equals("Bundles")) {
            int tw = g.getFontMetrics().stringWidth(title);
            chip(g, "FREE", x + tw + 10, y + 3, OK, new Color(52, 211, 153, 30));
        }
        if (more != null) v.textLink(g, moreId, more + "  ›", x + w, y + 18, 1);
        return y + 32;
    }

    /** The banner: the collection's backdrop, its hero items lit on the right, name and buttons on the left. */
    private void banner(Graphics2D g, CosmeticsStore.Collection c, int x, int y, int w, int h, float alpha, boolean live) {
        if (c == null) return;
        Graphics2D b = (Graphics2D) g.create();
        b.setComposite(java.awt.AlphaComposite.SrcOver.derive(Math.max(0f, Math.min(1f, alpha))));
        BufferedImage key = store.collectionArt(c, true);
        if (key != null) {
            // the bundle's key art: the player wearing the whole set on its stage, kept to the right of the text
            // the banner is far wider than the art: the art at full height on the right (the player at about two
            // thirds across), fading into the collection's own backdrop on the left
            backdrop(b, x, y, w, h, Obsidian.R_LG, c.accent(), c.top(), c.bottom(), .62, .58);
            Obsidian.layer(b, java.util.Arrays.asList("key", key), x, y, w, h, 2, l -> {
            BufferedImage faded = fadedLeft(key);
            double k = h * 1.12 / key.getHeight(), dw = key.getWidth() * k, dh = key.getHeight() * k;
            double ix = x + w - dw, iy = y + (h - dh) * .45;
            Graphics2D q = (Graphics2D) l.create();
            q.clip(Obsidian.rr(x, y, w, h, Obsidian.R_LG));
            q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            q.drawImage(faded, (int) ix, (int) iy, (int) dw, (int) dh, null);
            q.dispose();
            l.setColor(Obsidian.white(.08f));
            l.draw(Obsidian.rr(x + .5, y + .5, w - 1, h - 1, Obsidian.R_LG));
            });
        } else backdrop(b, x, y, w, h, Obsidian.R_LG, c.accent(), c.top(), c.bottom(), .62, .58);
        // without key art: the hero items, big, with their animation playing
        int[][] spots = {{44, 58, 172}, {62, 46, 196}, {80, 60, 160}, {93, 48, 150}};
        for (int i = 0; key == null && i < c.hero().size() && i < spots.length; i++) {
            int[] s = spots[i];
            float bob = live && motion() && clock == null ? (float) Math.sin(now() / 700.0 + i * 1.7) * 4f : 0f;
            art(b, c.hero().get(i), x + w * s[0] / 100, (int) (y + h * s[1] / 100 + bob), s[2], live, 0f);
        }
        Obsidian.layer(b, java.util.Arrays.asList("shade", c.bottom()), x, y, w * .55, h, 2, l -> {
            l.setPaint(Obsidian.linear(x, 0, x + w * .55, 0, Obsidian.alpha(c.bottom(), .92f), Obsidian.alpha(c.bottom(), 0f)));
            l.fill(Obsidian.rr(x, y, w * .55, h, Obsidian.R_LG));
        });
        int tx = x + 30;
        b.setFont(v.semi(11f, "COLLECTION"));
        b.setColor(c.accent());
        v.spaced(b, "COLLECTION  ·  " + c.items().size() + " ITEMS", tx, y + 70, 1.6f);
        b.setFont(v.display(38f));
        b.setColor(Color.WHITE);
        b.drawString(c.name(), tx, y + 112);
        b.setFont(v.inter.deriveFont(13.5f));
        b.setColor(new Color(255, 255, 255, 200));
        int ly = y + 140;
        for (String line : LauncherView.wrapLines(b, c.tagline(), 340, 2)) { b.drawString(line, tx, ly); ly += 20; }
        b.dispose();
        if (live) {
            CosmeticsStore.Bundle set = setFor(c.id());
            if (set != null) v.smallPrimary(g, "cos-equip-bundle:" + set.id(), tx, y + h - 62, 150, 40, "Equip the set", null);
            v.ghostButton(g, "cos-col:" + c.id(), tx + (set != null ? 162 : 0), y + h - 62, 150, 40, "View collection", false);
            v.hit("cos-banner", new Rectangle(x, y, w, h));
            // the buttons over the banner stay clickable
            Rectangle eq = set != null ? new Rectangle(tx, y + h - 62, 150, 40) : null;
            if (eq != null) v.hit("cos-equip-bundle:" + set.id(), eq);
            v.hit("cos-col:" + c.id(), new Rectangle(tx + (set != null ? 162 : 0), y + h - 62, 150, 40));
        }
    }

    private CosmeticsStore.Bundle setFor(String collection) {
        for (CosmeticsStore.Bundle b : store.bundles) if (b.collection().equals(collection)) return b;
        return null;
    }

    // ------------------------------------------------------------------ cards and grids

    private void bundleCard(Graphics2D g, CosmeticsStore.Bundle b, int x, int y, int w, int ah) {
        CosmeticsStore.Collection c = store.collection(b.collection());
        String id = "cos-bundle:" + b.id();
        float t = v.anim(id, id.equals(v.hovered) || ("cos-equip-bundle:" + b.id()).equals(v.hovered));
        Color acc = c != null ? c.accent() : RED_HI;
        double lift = -3 * t;
        BufferedImage key = store.bundleArt(b, false);
        if (key != null) {
            cover(g, key, x, (int) (y + lift), w, ah, Obsidian.R_MD + 2, .5, .5, 1.0 + .05 * t);
            // the set's colour along the bottom edge, and a brighter rim on hover
            g.setPaint(Obsidian.linear(0, y + lift + ah * .6, 0, y + lift + ah, Obsidian.alpha(acc, 0f), Obsidian.alpha(acc, .22f)));
            g.fill(Obsidian.rr(x, y + lift, w, ah, Obsidian.R_MD + 2));
            g.setColor(Obsidian.alpha(acc, .25f + .5f * t));
            g.draw(Obsidian.rr(x + .5, y + lift + .5, w - 1, ah - 1, Obsidian.R_MD + 2));
        } else backdrop(g, x, (int) (y + lift), w, ah, Obsidian.R_MD + 2, acc, c != null ? c.top() : new Color(0x1B1D24), c != null ? c.bottom() : new Color(0x0C0D11), .5, .62);
        List<String> ids = b.items();
        int[][] spots = {{24, 56, 92}, {50, 44, 104}, {76, 56, 88}, {64, 80, 64}};
        for (int i = key != null ? -1 : Math.min(ids.size(), spots.length) - 1; i >= 0; i--) {
            int[] s = spots[i];
            art(g, ids.get(i), x + w * s[0] / 100, (int) (y + lift + ah * s[1] / 100), s[2] * w / 240, t > .5f, 0f);
        }
        chip(g, "ANIMATED", x + 10, (int) (y + lift + 10), new Color(0xD79BFF), new Color(120, 50, 170, 120));
        v.hit(id, new Rectangle(x, y, w, ah + 46));
        g.setFont(v.semi(14f, b.name()));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, b.name(), w - 100), x, y + ah + 24);
        g.setFont(v.inter.deriveFont(11.5f));
        g.setColor(FAINT);
        g.drawString(b.items().size() + " items", x, y + ah + 42);
        v.ghostButton(g, "cos-equip-bundle:" + b.id(), x + w - 92, y + ah + 12, 92, 32, "Equip all", false);
    }

    private int paintBundleGrid(Graphics2D g, int x, int y, int w, List<CosmeticsStore.Bundle> list, int cols) {
        int gap = 18, cw = (w - gap * (cols - 1)) / cols, ah = 190;
        for (int i = 0; i < list.size(); i++) {
            int cx = x + (i % cols) * (cw + gap), cy = y + (i / cols) * (ah + 72);
            bundleCard(g, list.get(i), cx, cy, cw, ah);
        }
        return y + (list.size() + cols - 1) / cols * (ah + 72);
    }

    private int paintCollectionGrid(Graphics2D g, int x, int y, int w, List<CosmeticsStore.Collection> list, int cols, int ah) {
        int gap = 14, cw = (w - gap * (cols - 1)) / cols;
        boolean big = ah > 150;
        for (int i = 0; i < list.size(); i++) {
            CosmeticsStore.Collection c = list.get(i);
            int cx = x + (i % cols) * (cw + gap), cy = y + (i / cols) * (ah + (big ? 74 : 44));
            String id = "cos-col:" + c.id();
            float t = v.anim(id, id.equals(v.hovered));
            double lift = -3 * t;
            backdrop(g, cx, (int) (cy + lift), cw, ah, Obsidian.R_MD + 2, c.accent(), c.top(), c.bottom(), .5, .6);
            int[][] spots = {{24, 56, 34}, {50, 46, 40}, {76, 56, 32}};
            for (int k = Math.min(3, c.hero().size()) - 1; k >= 0; k--)
                art(g, c.hero().get(k), cx + cw * spots[k][0] / 100, (int) (cy + lift + ah * spots[k][1] / 100), ah * spots[k][2] / 50, t > .5f, 0f);
            g.setFont(v.semi(big ? 15f : 13f, c.name()));
            g.setColor(TEXT);
            g.drawString(c.name(), cx, cy + ah + (big ? 26 : 22));
            int nw = g.getFontMetrics().stringWidth(c.name());
            g.setFont(v.inter.deriveFont(11.5f));
            g.setColor(FAINT);
            g.drawString("  ·  " + c.items().size() + " items", cx + nw, cy + ah + (big ? 26 : 22));
            if (big) {
                g.setColor(DIM);
                g.drawString(ellipsizeEnd(g, c.tagline(), cw - 150), cx, cy + ah + 46);
                CosmeticsStore.Bundle set = setFor(c.id());
                if (set != null) v.ghostButton(g, "cos-equip-bundle:" + set.id(), cx + cw - 132, cy + ah + 12, 132, 34, "Equip the set", false);
            }
            v.hit(id, new Rectangle(cx, cy, big ? cw - 140 : cw, ah + (big ? 50 : 30)));
        }
        return y + (list.size() + cols - 1) / cols * (ah + (big ? 74 : 44));
    }

    private int paintCategoryGrid(Graphics2D g, int x, int y, int w) {
        int cols = 4, gap = 14, cw = (w - gap * (cols - 1)) / cols, ch = 112;
        for (int i = 0; i < store.categories.size(); i++) {
            CosmeticsStore.Category c = store.categories.get(i);
            int cx = x + (i % cols) * (cw + gap), cy = y + (i / cols) * (ch + gap);
            String id = "cos-cat:" + c.slot();
            float t = v.anim(id, id.equals(v.hovered));
            tileBack(g, cx, cy, cw, ch, tint(c.slot(), null), t);
            art(g, c.icon(), cx + 52, cy + ch / 2, 78, t > .5f, t);
            g.setFont(v.semi(15f, c.name()));
            g.setColor(TEXT);
            g.drawString(c.name(), cx + 104, cy + 40);
            g.setFont(v.inter.deriveFont(11.5f));
            g.setColor(DIM);
            int ly = cy + 60;
            for (String line : LauncherView.wrapLines(g, c.description(), cw - 118, 2)) { g.drawString(line, cx + 104, ly); ly += 16; }
            g.setColor(FAINT);
            g.drawString(c.count() + " items", cx + 104, cy + ch - 14);
            v.hit(id, new Rectangle(cx, cy, cw, ch));
        }
        return y + (store.categories.size() + cols - 1) / cols * (ch + gap);
    }

    private int paintCategory(Graphics2D g, int x, int y, int w, String slot) {
        CosmeticsStore.Category c = store.category(slot);
        y = crumbs(g, x, y, c != null ? c.name() : slot);
        if (c != null) {
            g.setFont(v.display(24f));
            g.setColor(TEXT);
            g.drawString(c.name(), x, y + 22);
            g.setFont(v.inter.deriveFont(13f));
            g.setColor(DIM);
            g.drawString(c.description() + "  ·  " + c.count() + " items, all free", x, y + 46);
            y += 66;
        }
        List<CosmeticsStore.Item> list = store.inSlot(slot);
        list.sort((a, b) -> Boolean.compare(b.animated(), a.animated()));
        return paintItems(g, x, y, w, list, "Nothing here yet.");
    }

    private int paintCollection(Graphics2D g, int x, int y, int w, String id) {
        CosmeticsStore.Collection c = store.collection(id);
        if (c == null) return crumbs(g, x, y, "Collection");
        y = crumbs(g, x, y, c.name() + " Collection");
        int bh = 170;
        backdrop(g, x, y, w, bh, Obsidian.R_LG, c.accent(), c.top(), c.bottom(), .7, .58);
        for (int i = 0; i < c.hero().size(); i++) art(g, c.hero().get(i), x + w * (54 + i * 13) / 100, y + bh / 2 + 6, 136, true, 0f);
        g.setPaint(Obsidian.linear(x, 0, x + w * .55, 0, Obsidian.alpha(c.bottom(), .9f), Obsidian.alpha(c.bottom(), 0f)));
        g.fill(Obsidian.rr(x, y, w * .55, bh, Obsidian.R_LG));
        g.setFont(v.display(30f));
        g.setColor(Color.WHITE);
        g.drawString(c.name() + " Collection", x + 28, y + 58);
        g.setFont(v.inter.deriveFont(13f));
        g.setColor(new Color(255, 255, 255, 200));
        g.drawString(c.tagline(), x + 28, y + 84);
        CosmeticsStore.Bundle set = setFor(c.id());
        if (set != null) v.smallPrimary(g, "cos-equip-bundle:" + set.id(), x + 28, y + bh - 58, 150, 38, "Equip the set", null);
        if (set != null) v.ghostButton(g, "cos-bundle:" + set.id(), x + 190, y + bh - 58, 150, 38, "See the bundle", false);
        y += bh + 22;
        return paintItems(g, x, y, w, store.resolve(c.items()), "Nothing here yet.");
    }

    private int paintItems(Graphics2D g, int x, int y, int w, List<CosmeticsStore.Item> list, String empty) {
        if (list.isEmpty()) {
            g.setFont(v.inter.deriveFont(13f));
            g.setColor(DIM);
            g.drawString(empty, x, y + 24);
            return y + 40;
        }
        return itemGrid(g, x, y, w, list, 7);
    }

    /** Item tiles: the item on its backdrop, name, category; a Wearing tick when your instance wears it. */
    private int itemGrid(Graphics2D g, int x, int y, int w, List<CosmeticsStore.Item> list, int cols) {
        int gap = 12, cw = (w - gap * (cols - 1)) / cols, ah = cw;
        Rectangle vis = v.clip;
        for (int i = 0; i < list.size(); i++) {
            CosmeticsStore.Item it = list.get(i);
            int cx = x + (i % cols) * (cw + gap), cy = y + (i / cols) * (ah + 50);
            if (vis != null && (cy > vis.y + vis.height || cy + ah + 50 < vis.y)) continue;
            String id = "cos-item:" + it.id();
            float t = v.anim(id, id.equals(v.hovered));
            CosmeticsStore.Collection c = store.collectionOf(it.id());
            tileBack(g, cx, cy, cw, ah, tint(it.slot(), c), t);
            art(g, it.id(), cx + cw / 2, cy + ah / 2, (int) (ah * .78), t > .5f, t);
            if (it.animated()) chip(g, "ANIMATED", cx + 8, cy + 8, new Color(0xD79BFF), new Color(120, 50, 170, 110));
            if (wearing(it.id())) {
                g.setColor(new Color(0x1F8F5A));
                g.fill(new Ellipse2D.Double(cx + cw - 30, cy + 8, 22, 22));
                icon(g, "check", cx + cw - 19, cy + 19, 11, Color.WHITE);
            }
            g.setFont(v.semi(12.5f, it.name()));
            g.setColor(TEXT);
            g.drawString(ellipsizeEnd(g, it.name(), cw - 4), cx + 2, cy + ah + 20);
            g.setFont(v.inter.deriveFont(11f));
            g.setColor(FAINT);
            CosmeticsStore.Category cat = store.category(it.slot());
            g.drawString(cat != null ? cat.name() : it.slot(), cx + 2, cy + ah + 37);
            v.hit(id, new Rectangle(cx, cy, cw, ah + 44));
        }
        return y + (list.size() + cols - 1) / cols * (ah + 50);
    }

    // ------------------------------------------------------------------ wearing

    private int paintWearing(Graphics2D g, int x, int y, int w) {
        Launcher.Instance sel = v.selected();
        g.setFont(v.inter.deriveFont(13f));
        g.setColor(DIM);
        g.drawString("What " + (sel != null ? sel.name : "your instance") + " wears. Looks you pick here are saved to your account when you next play.", x, y + 18);
        y += 36;
        if (worn.isEmpty()) {
            g.setFont(v.interBold.deriveFont(15f));
            g.setColor(TEXT);
            g.drawString("Nothing on yet", x, y + 30);
            g.setFont(v.inter.deriveFont(12.5f));
            g.setColor(DIM);
            g.drawString("Pick a bundle on Featured, or open an item and press Equip.", x, y + 54);
            v.ghostButton(g, "cos-tab:featured", x, y + 72, 170, 36, "Browse cosmetics", false);
            return y + 120;
        }
        int cols = 4, gap = 14, cw = (w - gap * (cols - 1)) / cols, ch = 96, i = 0;
        for (CosmeticsStore.Category c : store.categories) {
            String wid = worn.get(c.slot());
            if (wid == null) continue;
            CosmeticsStore.Item it = store.items.get(wid);
            int cx = x + (i % cols) * (cw + gap), cy = y + (i / cols) * (ch + gap);
            String id = "cos-item:" + wid;
            float t = v.anim(id, id.equals(v.hovered));
            tileBack(g, cx, cy, cw, ch, tint(c.slot(), store.collectionOf(wid)), t);
            art(g, wid, cx + 46, cy + ch / 2, 72, t > .5f, t);
            v.label(g, c.name().toUpperCase(java.util.Locale.ROOT), cx + 92, cy + 30);
            g.setFont(v.semi(13.5f, it != null ? it.name() : wid));
            g.setColor(TEXT);
            g.drawString(ellipsizeEnd(g, it != null ? it.name() : wid, cw - 104), cx + 92, cy + 52);
            v.hit(id, new Rectangle(cx, cy, cw - 90, ch));
            v.textLink(g, "cos-off:" + c.slot(), "Take off", cx + 92 + g.getFontMetrics(v.inter.deriveFont(12f)).stringWidth("Take off"), cy + 76, 1);
            i++;
        }
        return y + (i + cols - 1) / cols * (ch + gap);
    }

    // ------------------------------------------------------------------ bundle and item pages

    private int paintBundle(Graphics2D g, int x, int y, int w, int viewH, String id) {
        CosmeticsStore.Bundle b = store.bundle(id);
        if (b == null) return crumbs(g, x, y, "Bundle");
        if (!id.equals(pickedFor)) { pickedFor = id; picked.clear(); picked.addAll(b.items()); }
        y = crumbs(g, x, y, b.name());
        CosmeticsStore.Collection c = store.collection(b.collection());
        int pw = (int) (w * .56), ph = Math.max(420, viewH - 60);
        BufferedImage key = store.bundleArt(b, true);
        if (key != null) {
            cover(g, key, x, y, pw, ph, Obsidian.R_LG, .62, .5, 1.0);
            g.setColor(Obsidian.white(.08f));
            g.draw(Obsidian.rr(x + .5, y + .5, pw - 1, ph - 1, Obsidian.R_LG));
            g.setPaint(Obsidian.linear(0, y + ph - 70, 0, y + ph, new Color(0, 0, 0, 0), new Color(0, 0, 0, 150)));
            g.fill(Obsidian.rr(x, y + ph - 70, pw, 70, Obsidian.R_LG));
        } else backdrop(g, x, y, pw, ph, Obsidian.R_LG, c != null ? c.accent() : RED_HI, c != null ? c.top() : new Color(0x1B1D24),
                c != null ? c.bottom() : new Color(0x0C0D11), .5, .5);
        // without key art: the pieces laid out over the stage, the wings big in the middle
        List<String> ids = b.items();
        int n = ids.size(), drawn = key != null ? 0 : n;
        int[][] spots = {{50, 40, 230}, {20, 22, 120}, {80, 22, 120}, {18, 62, 120}, {82, 62, 120}, {34, 84, 100}, {66, 84, 100},
                {50, 86, 90}, {8, 42, 80}, {92, 42, 80}};
        for (int i = Math.min(drawn, spots.length) - 1; i >= 0; i--)
            art(g, ids.get(i), x + pw * spots[i][0] / 100, y + ph * spots[i][1] / 100, spots[i][2] * pw / 560, true, 0f);
        g.setFont(v.inter.deriveFont(11.5f));
        g.setColor(new Color(255, 255, 255, 170));
        g.drawString(key != null ? "The whole set, worn together. Every piece animates in game." : "Every piece animates in game, exactly as shown", x + 18, y + ph - 18);
        // right: title, chips, text, the pieces with ticks, Equip
        int rx = x + pw + 24, rw = w - pw - 24, ry = y + 4;
        g.setFont(v.display(28f));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, b.name(), rw), rx, ry + 28);
        ry += 44;
        int cxp = chip(g, "FREE", rx, ry, OK, new Color(52, 211, 153, 30));
        cxp = chip(g, "ANIMATED", cxp + 6, ry, new Color(0xD79BFF), new Color(120, 50, 170, 90));
        if (c != null) {
            g.setFont(v.inter.deriveFont(12f));
            g.setColor(FAINT);
            g.drawString(c.name() + " Collection  ·  " + n + " items", cxp + 10, ry + 14);
        }
        ry += 34;
        g.setFont(v.inter.deriveFont(13f));
        g.setColor(DIM);
        for (String line : LauncherView.wrapLines(g, b.description() + " Equip the whole look in one click, or untick the pieces you don't want.", rw, 3)) {
            g.drawString(line, rx, ry + 12);
            ry += 19;
        }
        ry += 12;
        int rowH = 50, listH = ph - (ry - y) - 64, shown = Math.max(1, Math.min(n, listH / (rowH + 6)));
        for (int i = 0; i < shown; i++) {
            String iid = ids.get(i);
            CosmeticsStore.Item it = store.items.get(iid);
            if (it == null) continue;
            String hid = "cos-pick:" + iid;
            float t = v.anim(hid, hid.equals(v.hovered));
            g.setColor(Obsidian.white(.035f + .03f * t));
            g.fill(Obsidian.rr(rx, ry, rw, rowH, Obsidian.R_MD));
            art(g, iid, rx + 28, ry + rowH / 2, 40, t > .5f, 0f);
            g.setFont(v.semi(13f, it.name()));
            g.setColor(TEXT);
            g.drawString(ellipsizeEnd(g, it.name(), rw - 130), rx + 56, ry + 22);
            g.setFont(v.inter.deriveFont(11f));
            g.setColor(FAINT);
            CosmeticsStore.Category cat = store.category(it.slot());
            g.drawString((cat != null ? cat.name() : it.slot()) + (wearing(iid) ? "  ·  wearing" : ""), rx + 56, ry + 38);
            boolean on = picked.contains(iid);
            int bx = rx + rw - 34, by = ry + rowH / 2 - 10;
            g.setColor(on ? Obsidian.RED600 : Obsidian.white(.08f));
            g.fill(Obsidian.rr(bx, by, 20, 20, 6));
            if (on) icon(g, "check", bx + 10, by + 10, 11, Color.WHITE);
            v.hit(hid, new Rectangle(rx, ry, rw, rowH));
            ry += rowH + 6;
        }
        if (shown < n) {
            g.setFont(v.inter.deriveFont(11.5f));
            g.setColor(FAINT);
            g.drawString("+ " + (n - shown) + " more in this bundle", rx + 4, ry + 12);
        }
        int by = y + ph - 46;
        String lbl = picked.isEmpty() ? "Tick a piece to equip" : "Equip " + picked.size() + (picked.size() == 1 ? " item" : " items");
        v.smallPrimary(g, "cos-equip-picked:" + id, rx, by, rw - 150, 46, lbl, null);
        if (c != null) v.ghostButton(g, "cos-col:" + c.id(), rx + rw - 138, by, 138, 46, "Collection", false);
        return y + ph;
    }

    private int paintItem(Graphics2D g, int x, int y, int w, int viewH, String id) {
        CosmeticsStore.Item it = store.items.get(id);
        if (it == null) return crumbs(g, x, y, "Item");
        y = crumbs(g, x, y, it.name());
        CosmeticsStore.Collection c = store.collectionOf(id);
        Color[] tc = tint(it.slot(), c);
        int pw = (int) (w * .56), ph = Math.max(420, viewH - 60);
        backdrop(g, x, y, pw, ph, Obsidian.R_LG, tc[0], tc[1], tc[2], .5, .5);
        art(g, id, x + pw / 2, y + ph / 2 - 6, Math.min(pw, ph) - 70, true, 0f);
        int rx = x + pw + 24, rw = w - pw - 24, ry = y + 4;
        g.setFont(v.display(28f));
        g.setColor(TEXT);
        g.drawString(ellipsizeEnd(g, it.name(), rw), rx, ry + 28);
        ry += 44;
        int cxp = chip(g, "FREE", rx, ry, OK, new Color(52, 211, 153, 30));
        if (it.animated()) cxp = chip(g, "ANIMATED", cxp + 6, ry, new Color(0xD79BFF), new Color(120, 50, 170, 90));
        CosmeticsStore.Category cat = store.category(it.slot());
        chip(g, (cat != null ? cat.name() : it.slot()).toUpperCase(java.util.Locale.ROOT), cxp + 6, ry, DIM, Obsidian.white(.07f));
        ry += 38;
        g.setFont(v.inter.deriveFont(13f));
        g.setColor(DIM);
        for (String line : LauncherView.wrapLines(g, it.description(), rw, 5)) { g.drawString(line, rx, ry + 12); ry += 19; }
        ry += 18;
        if (c != null) {
            v.label(g, "PART OF", rx, ry + 8);
            ry += 18;
            collectionRow(g, c, rx, ry, rw);
            ry += 62;
        }
        List<CosmeticsStore.Bundle> in = store.bundlesWith(id);
        if (!in.isEmpty()) {
            v.label(g, "IN THE BUNDLE", rx, ry + 8);
            ry += 18;
            CosmeticsStore.Bundle b = in.get(0);
            String bid = "cos-bundle:" + b.id();
            float t = v.anim(bid, bid.equals(v.hovered));
            g.setColor(Obsidian.white(.035f + .03f * t));
            g.fill(Obsidian.rr(rx, ry, rw, 52, Obsidian.R_MD));
            for (int i = 0; i < Math.min(4, b.items().size()); i++) art(g, b.items().get(i), rx + 26 + i * 30, ry + 26, 40, false, 0f);
            g.setFont(v.semi(13f, b.name()));
            g.setColor(TEXT);
            g.drawString(b.name(), rx + 148, ry + 24);
            g.setFont(v.inter.deriveFont(11f));
            g.setColor(FAINT);
            g.drawString(b.items().size() + " items", rx + 148, ry + 40);
            v.hit(bid, new Rectangle(rx, ry, rw, 52));
        }
        int by = y + ph - 46;
        if (wearing(id)) {
            g.setColor(new Color(31, 143, 90, 60));
            g.fill(Obsidian.rr(rx, by, rw - 150, 46, Obsidian.R_SM));
            icon(g, "check", rx + 24, by + 23, 13, OK);
            g.setFont(v.semi(13.5f, "Wearing"));
            g.setColor(TEXT);
            g.drawString("Wearing", rx + 40, by + 28);
            v.ghostButton(g, "cos-off:" + it.slot(), rx + rw - 138, by, 138, 46, "Take off", false);
        } else {
            v.smallPrimary(g, "cos-equip:" + id, rx, by, rw, 46, "Equip", null);
        }
        return y + ph;
    }

    private void collectionRow(Graphics2D g, CosmeticsStore.Collection c, int x, int y, int w) {
        String id = "cos-col:" + c.id();
        float t = v.anim(id, id.equals(v.hovered));
        backdrop(g, x, y, w, 52, Obsidian.R_MD, c.accent(), c.top(), c.bottom(), .8, .5);
        for (int i = 0; i < Math.min(3, c.hero().size()); i++) art(g, c.hero().get(i), x + w - 110 + i * 38, y + 26, 46, false, 0f);
        g.setFont(v.semi(13.5f, c.name()));
        g.setColor(Color.WHITE);
        g.drawString(c.name() + " Collection", x + 16, y + 24);
        g.setFont(v.inter.deriveFont(11f));
        g.setColor(new Color(255, 255, 255, (int) (170 + 60 * t)));
        g.drawString(c.items().size() + " items  ›", x + 16, y + 40);
        v.hit(id, new Rectangle(x, y, w, 52));
    }

    // ------------------------------------------------------------------ drawing helpers

    private Color[] tint(String slot, CosmeticsStore.Collection c) {
        if (c != null) return new Color[]{c.accent(), mix(new Color(0x14161C), c.top(), .55f), mix(new Color(0x0C0D11), c.bottom(), .6f)};
        Color[] t = SLOT_TINT.get(slot);
        return t != null ? t : new Color[]{RED_HI, new Color(0x1B1D24), new Color(0x0C0D11)};
    }

    /** A lit stage: the two backdrop colours, the accent glowing behind the item, a soft vignette and a fine rim. */
    private final Map<BufferedImage, BufferedImage> faded = new java.util.WeakHashMap<>();

    /** The key art with its left 40% fading out, so it melts into the banner's own backdrop. */
    private BufferedImage fadedLeft(BufferedImage im) {
        return faded.computeIfAbsent(im, src -> {
            int w = src.getWidth(), h = src.getHeight(), fw = (int) (w * .4);
            BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D q = out.createGraphics();
            q.drawImage(src, 0, 0, null);
            q.setComposite(java.awt.AlphaComposite.DstIn);
            q.setPaint(new java.awt.GradientPaint(0, 0, new Color(0, 0, 0, 0), fw, 0, Color.BLACK));
            q.fillRect(0, 0, fw, h);
            q.dispose();
            return out;
        });
    }

    /**
     * Draws {@code im} to fill the rounded box (cropping what doesn't fit), keeping the point (fx, fy) of the picture
     * (fractions of its size) as near the box's centre as the crop allows; {@code zoom} above 1 pushes in.
     */
    private static void cover(Graphics2D g, BufferedImage im, double x, double y, double w, double h, int r, double fx, double fy, double zoom) {
        if (zoom == 1) Obsidian.layer(g, java.util.Arrays.asList("cover", im, r, fx, fy), x, y, w, h, 2, b -> paintCover(b, im, x, y, w, h, r, fx, fy, zoom));
        else paintCover(g, im, x, y, w, h, r, fx, fy, zoom);
    }

    private static void paintCover(Graphics2D g, BufferedImage im, double x, double y, double w, double h, int r, double fx, double fy, double zoom) {
        double k = Math.max(w / im.getWidth(), h / im.getHeight()) * zoom;
        double dw = im.getWidth() * k, dh = im.getHeight() * k;
        double ox = Math.max(w - dw, Math.min(0, w / 2 - fx * dw)), oy = Math.max(h - dh, Math.min(0, h / 2 - fy * dh));
        Graphics2D q = (Graphics2D) g.create();
        q.clip(Obsidian.rr(x, y, w, h, r));
        q.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        q.drawImage(im, (int) Math.round(x + ox), (int) Math.round(y + oy), (int) Math.round(dw), (int) Math.round(dh), null);
        q.dispose();
    }

    private void backdrop(Graphics2D g, int x, int y, int w, int h, int r, Color accent, Color top, Color bottom, double gx, double gy) {
        Obsidian.layer(g, java.util.Arrays.asList("backdrop", r, accent, top, bottom, gx, gy), x, y, w, h, 40, b -> paintBackdrop(b, x, y, w, h, r, accent, top, bottom, gx, gy));
    }

    private static void paintBackdrop(Graphics2D g, int x, int y, int w, int h, int r, Color accent, Color top, Color bottom, double gx, double gy) {
        Shape box = Obsidian.rr(x, y, w, h, r);
        Obsidian.shadow(g, x, y, w, h, r, 4, 10, .45f);
        g.setPaint(Obsidian.linear(x, y, x + w * .3, y + h, top, bottom));
        g.fill(box);
        Shape was = g.getClip();
        g.clip(box);
        g.setPaint(Obsidian.glowPaint(x + w * gx, y + h * gy, Math.max(w, h) * .55, h * .8, accent, .34f));
        g.fillRect(x, y, w, h);
        // floor light under the items
        g.setPaint(Obsidian.glowPaint(x + w * gx, y + h * .92, w * .5, h * .18, Color.WHITE, .06f));
        g.fillRect(x, y, w, h);
        g.setPaint(Obsidian.linear(0, y + h * .55, 0, y + h, new Color(0, 0, 0, 0), new Color(0, 0, 0, 90)));
        g.fillRect(x, y, w, h);
        g.setClip(was);
        Obsidian.rim(g, box, .12f);
        Obsidian.border(g, x, y, w, h, r, Obsidian.white(.07f));
    }

    private void tileBack(Graphics2D g, int x, int y, int w, int h, Color[] c, float hover) {
        if (hover == 0 || hover == 1) Obsidian.layer(g, java.util.Arrays.asList("tile", c[0], c[1], c[2], hover), x, y, w, h, 2, b -> paintTileBack(b, x, y, w, h, c, hover));
        else paintTileBack(g, x, y, w, h, c, hover);
    }

    private static void paintTileBack(Graphics2D g, int x, int y, int w, int h, Color[] c, float hover) {
        Shape box = Obsidian.rr(x, y, w, h, Obsidian.R_MD);
        g.setPaint(Obsidian.linear(x, y, x, y + h, mix(c[1], c[0], .08f * hover), c[2]));
        g.fill(box);
        Shape was = g.getClip();
        g.clip(box);
        g.setPaint(Obsidian.glowPaint(x + w / 2.0, y + h * .55, w * .6, h * .6, c[0], .16f + .14f * hover));
        g.fillRect(x, y, w, h);
        g.setClip(was);
        Obsidian.rim(g, box, .08f + .06f * hover);
        Obsidian.border(g, x, y, w, h, Obsidian.R_MD, Obsidian.alpha(c[0], .10f + .30f * hover));
    }

    /** One item's picture centred at (cx, cy) in a square of {@code size}, with a contact shadow; animated when asked. */
    private void art(Graphics2D g, String id, int cx, int cy, int size, boolean animate, float hover) {
        // big previews (the item page) use the full-size pictures; the grid's small frames looked soft blown up
        CosmeticsStore.Blend bl = size > CosmeticsStore.FRAME * 1.5 && animate
                ? (motion() ? store.blendBig(id, now()) : stillOf(store.blendBig(id, 0)))
                : store.blend(id, animate && motion(), now());
        BufferedImage img = bl == null ? null : bl.a();
        int s = (int) (size * (1 + .05f * hover));
        if (img == null) {
            g.setColor(Obsidian.white(.05f));
            g.fill(Obsidian.rr(cx - s / 4.0, cy - s / 4.0, s / 2.0, s / 2.0, 8));
            return;
        }
        Obsidian.layer(g, "contact", cx - s * .4, cy + s * .3, s * .8, s * .24, 1, b -> {
            b.setPaint(Obsidian.glowPaint(cx, cy + s * .42, s * .34, s * .07, Color.BLACK, .55f));
            b.fill(new Ellipse2D.Double(cx - s * .4, cy + s * .3, s * .8, s * .24));
        });
        double k = s / (double) Math.max(img.getWidth(), img.getHeight());
        int dw = (int) Math.round(img.getWidth() * k), dh = (int) Math.round(img.getHeight() * k);
        Object interp = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(img, cx - dw / 2, cy - dh / 2, dw, dh, null);
        if (bl.b() != null && bl.f() > .02f) {
            // the next frame faded in over this one: animations move smoothly at any frame rate
            java.awt.Composite was = g.getComposite();
            g.setComposite(java.awt.AlphaComposite.SrcOver.derive(Math.min(1f, bl.f())));
            g.drawImage(bl.b(), cx - dw / 2, cy - dh / 2, dw, dh, null);
            g.setComposite(was);
        }
        if (interp != null) g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interp);
    }

    private static CosmeticsStore.Blend stillOf(CosmeticsStore.Blend b) {
        return b == null ? null : new CosmeticsStore.Blend(b.a(), null, 0f);
    }

    /** A small pill; returns its right edge. */
    private int chip(Graphics2D g, String text, int x, int y, Color fg, Color bg) {
        g.setFont(v.interBold.deriveFont(10f));
        int w = g.getFontMetrics().stringWidth(text) + 14;
        g.setColor(bg);
        g.fill(Obsidian.rr(x, y, w, 20, 6));
        g.setColor(fg);
        center(g, text, x, y, w, 20);
        return x + w;
    }

    // ------------------------------------------------------------------ input

    /** Handles a click on this page; false when it isn't one of ours. */
    boolean click(String id) {
        if (!id.startsWith("cos-")) return false;
        if (id.equals("cos-retry")) { load(); return true; }
        if (store == null) return true;
        String arg = id.contains(":") ? id.substring(id.indexOf(':') + 1) : "";
        String kind = id.contains(":") ? id.substring(0, id.indexOf(':')) : id;
        switch (kind) {
            case "cos-tab" -> { stack.clear(); stack.add(arg); clearSearch(); go(null); }
            case "cos-back" -> {
                if (top().equals("search")) clearSearch();
                else if (stack.size() > 1) stack.remove(stack.size() - 1);
                v.resetScroll("cos");
            }
            case "cos-cat" -> go("cat:" + arg);
            case "cos-col" -> go("col:" + arg);
            case "cos-bundle" -> go("bundle:" + arg);
            case "cos-item" -> go("item:" + arg);
            case "cos-feat" -> { setFeat(Integer.parseInt(arg)); }
            case "cos-feat-prev" -> setFeat((feat - 1 + store.featured.size()) % store.featured.size());
            case "cos-feat-next" -> setFeat((feat + 1) % store.featured.size());
            case "cos-bpage-prev", "cos-bpage-next" -> {
                int pages = Math.max(1, (store.bundles.size() + 3) / 4);
                bundlePage = (bundlePage + (kind.endsWith("next") ? 1 : pages - 1)) % pages;
            }
            case "cos-pick" -> { if (!picked.remove(arg)) picked.add(arg); }
            case "cos-equip" -> equip(List.of(arg), store.items.containsKey(arg) ? store.items.get(arg).name() : arg);
            case "cos-equip-bundle" -> {
                CosmeticsStore.Bundle b = store.bundle(arg);
                if (b != null) equip(b.items(), b.name());
            }
            case "cos-equip-picked" -> {
                CosmeticsStore.Bundle b = store.bundle(arg);
                if (b != null && !picked.isEmpty()) equip(new ArrayList<>(picked), picked.size() == b.items().size() ? b.name() : picked.size() + " items from " + b.name());
            }
            case "cos-off" -> takeOff(arg);
            case "cos-banner" -> {
                if (!store.featured.isEmpty()) go("col:" + store.featured.get(feat));
            }
            default -> { }
        }
        v.repaint();
        return true;
    }

    private void go(String view) {
        if (view != null) stack.add(view);
        v.resetScroll("cos");
    }

    private void clearSearch() {
        if (!searchField.getText().isEmpty()) searchField.setText("");
        stack.removeIf(s -> s.equals("search"));
        if (stack.isEmpty()) stack.add("featured");
    }

    private void setFeat(int i) {
        if (i == feat || store.featured.isEmpty()) return;
        featFrom = feat;
        feat = i;
        featAt = now();
    }

    /** The Evade instances a look goes to: every one with Evade installed (the selected one at least). */
    private List<Path> targets() {
        List<Path> out = new ArrayList<>();
        for (Launcher.Instance i : v.instances) if (i.installed != null) out.add(i.dir);
        Launcher.Instance sel = v.selected();
        if (sel != null && !out.contains(sel.dir)) out.add(sel.dir);
        return out;
    }

    private void equip(List<String> ids, String what) {
        Map<String, String> wear = new LinkedHashMap<>();
        for (String id : ids) {
            CosmeticsStore.Item it = store.items.get(id);
            if (it != null) wear.put(it.slot(), id);
        }
        if (wear.isEmpty()) return;
        int n = CosmeticsStore.queue(targets(), wear, Set.of());
        refreshWorn();
        v.toast(n == 0 ? "Couldn't save the look: no Evade instance to put it in yet. Press Play once first."
                : "Equipped " + what + ". You'll wear it the next time you play Evade.");
    }

    private void takeOff(String slot) {
        int n = CosmeticsStore.queue(targets(), Map.of(), Set.of(slot));
        refreshWorn();
        CosmeticsStore.Category c = store.category(slot);
        if (n > 0) v.toast((c != null ? c.name() : "Item") + " taken off. It's gone the next time you play.");
    }

    /** Opens a view directly (screenshots). */
    void open(String... views) {
        stack.clear();
        stack.addAll(List.of(views));
    }

    static void unused(BasicStroke s) { }
}

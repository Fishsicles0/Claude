package net.evadeclient.cosmetics;

import com.mojang.blaze3d.platform.InputConstants;
import net.evadeclient.gui.ColorPicker;
import net.evadeclient.gui.Motion;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.SearchField;
import net.evadeclient.gui.kit.Surface;
import net.evadeclient.gui.kit.Tabs;
import net.evadeclient.gui.menu.MenuScroll;
import net.evadeclient.module.misc.Cosmetics;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * The Wardrobe (spec 7.6): a stage on the left with your 3D model on a lit floor (the floor glows in the rarity of
 * what you wear in the open slot; drag to turn it, it sways gently on its own), six outfit chips under it; on the
 * right the slot tabs and a scrolling grid of item cards (the model large on a rarity floor glow, a rarity gem, the
 * name and a status chip; cards tilt toward the cursor), and a detail bar with the full description, Colour and the
 * one primary action (Wear, Take off, Get it in the shop, Play). Locked items are tried on in the stage.
 */
public final class WardrobeScreen extends Screen {
    public static final String SHOP_URL = "https://evadeclient.com/shop";
    private static Slot lastSlot = Slot.CAPE;
    private static final int DESIGN_W = 820, DESIGN_H = 500;

    private final Screen parent;
    private final Kit kit = new Kit();
    private final MenuScroll scroll = new MenuScroll();
    /** One row of cards plus its gap (the grid scrolls a whole row at a time); the wheel's unspent part. */
    private int rowPitch;
    private double wheelRest;
    private Slot slot = lastSlot;
    private CosmeticItem trying, focus;
    private Emotes.Playing previewEmote;
    private float yawBase = 200, yawDrag, pitch = -6;
    private boolean dragging;
    private int sx1, sy1, sx2, sy2, gx1, gy1, gx2, gy2;
    private final ColorPicker picker = new ColorPicker();
    private ColorSetting colorTarget;
    private Slot colorSlot;
    private String linkText;
    private final long opened = System.nanoTime();
    private long lastNanos = System.nanoTime();
    private float vs = 1f;
    private double menuPx = 2;
    private double swapAt = -1;

    public WardrobeScreen(Screen parent) {
        super(Component.literal("Wardrobe"));
        this.parent = parent;
    }

    /** Opens over whatever is showing (the Evade menu comes back after). */
    public static void openFromCurrent() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new WardrobeScreen(mc.screen));
    }

    @Override
    protected void init() {
        CosmeticAssets.preloadBundled();
        Wardrobe.refresh(false);
        if (CosmeticsCatalog.remoteVersion() == null) CosmeticsEngine.refreshCatalog();
    }

    @Override public boolean isPauseScreen() { return false; }

    private String subtitle() {
        Cosmetics m = Cosmetics.get();
        if (m != null && !m.isEnabled()) return "Cosmetics are off (or switched off by this server): turn the Cosmetics mod on to see them in game";
        return Wardrobe.status();
    }

    // ------------------------------------------------------------------ render

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        Tokens.refresh();
        super.renderBackground(ctx, mouseX, mouseY, delta);
        Paint.scrim(ctx, width, height, 1f);
    }

    private void updateScale() {
        if (minecraft == null) return;
        var win = minecraft.getWindow();
        double gs = Math.max(1, win.getGuiScale());
        double fit = Math.min(win.getWidth() / (double) DESIGN_W, win.getHeight() / (double) DESIGN_H);
        double k = fit >= 1 ? Math.min(gs, Math.floor(fit)) : fit;
        vs = (float) (k / gs);
        menuPx = k;
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        super.render(ctx, mouseX, mouseY, delta);
        updateScale();
        int realW = width, realH = height;
        width = Math.round(realW / vs);
        height = Math.round(realH / vs);
        var m = ctx.pose();
        m.pushMatrix();
        m.scale(vs, vs);
        UiFont.designG = Math.max(UiFont.MIN_G, Math.min(UiFont.MAX_G, (int) Math.ceil(menuPx - 0.01)));
        try {
            int mx = picker.isOpen() ? -10000 : (int) Math.floor(mouseX / vs), my = picker.isOpen() ? -10000 : (int) Math.floor(mouseY / vs);
            kit.begin(ctx, mx, my);
            float a = Motion.standard(Motion.clamp01((System.nanoTime() - opened) / 1e6f / Math.max(1, Motion.duration(Motion.DUR_SLOW))));
            if (Motion.level() == Motion.Level.OFF) a = 1f;
            float base = Theme.fade;
            Theme.fade = base * a;
            m.pushMatrix();
            if (Motion.decorative()) m.translate(0, Theme.snap(ctx, (1 - a) * 10));
            try {
                draw(ctx);
                kit.end();
                if (picker.isOpen()) {
                    picker.setScale(vs);
                    picker.render(ctx, (int) Math.floor(mouseX / vs), (int) Math.floor(mouseY / vs), width, height);
                }
            } finally {
                m.popMatrix();
                Theme.fade = base;
            }
        } finally {
            UiFont.designG = 0;
            m.popMatrix();
            width = realW;
            height = realH;
        }

    }

    private void draw(GuiGraphics ctx) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        scroll.frame(dt);
        float time = (now - opened) / 1e9f;
        int ww = Math.min(width - 20, 800), wh = Math.min(height - 16, 480);
        int wx = (width - ww) / 2, wy = (height - wh) / 2;
        Surface.window(kit, wx, wy, wx + ww, wy + wh);
        // Toasts start below the header (never on Link the shop / Shop / ×).
        net.evadeclient.util.Notifications.screenTopInset = Math.round((wy + Surface.HEADER_H + 8) * vs);
        net.evadeclient.util.Notifications.screenRightInset = Math.round((wx + ww) * vs);
        net.evadeclient.util.Notifications.screenBottomInset = Math.round((wy + wh) * vs);
        int right = Surface.header(kit, "wd", wx, wy, wx + ww, "wardrobe", "Wardrobe", subtitle(), parent != null ? this::onClose : null, this::onClose);
        // Header actions: the shop link code and the shop (secondary: the view's one primary is in the detail bar).
        // Both buttons: the same size, each with its glyph, both Secondary (one button dialect in the header).
        int sw = Button.width(kit, "Shop", Button.Size.MD, "wardrobe", false);
        Button.draw(kit, "shop", right - sw, wy + 8, sw, Button.Size.MD, Button.Variant.SECONDARY, "Shop", "wardrobe", true, this::openShop);
        int hx = right - sw;
        // Skins: your Minecraft skin itself, changed without a restart.
        int skw = Button.width(kit, "Skins", Button.Size.MD, "hub:person", false);
        hx -= 6 + skw;
        Button.draw(kit, "skins", hx, wy + 8, skw, Button.Size.MD, Button.Variant.SECONDARY, "Skins", "hub:person", true,
                () -> { if (minecraft != null) minecraft.setScreen(new net.evadeclient.skins.SkinLibraryScreen(this)); });
        kit.tooltip("skins", "Skin Library", "Change your Minecraft skin and cape without restarting", hx, wy + 8, hx + skw, wy + 32);
        // Every cosmetic free (3.2): nothing to buy, so no link code. It comes back if any item is ever priced.
        if (!allFree()) {
            int lw = Button.width(kit, "Link the shop", Button.Size.MD, "hub:link", false);
            hx -= 6 + lw;
            Button.draw(kit, "link", hx, wy + 8, lw, Button.Size.MD, Button.Variant.SECONDARY, "Link the shop", "hub:link", true, this::link);
            kit.tooltip("link", "Link this account to the shop", "Gets a code to enter on evadeclient.com/shop", hx, wy + 8, hx + lw, wy + 32);
        }
        // Take off all: every cosmetic off in one press; right after, the same button puts them all back.
        boolean back = Wardrobe.takenOff() != null;
        String offLabel = back ? "Put all back" : "Take off all";
        String offIcon = back ? "reset" : "hub:eye_off";
        int ow = Button.width(kit, offLabel, Button.Size.MD, offIcon, false);
        hx -= 6 + ow;
        Button.draw(kit, "offall", hx, wy + 8, ow, Button.Size.MD, Button.Variant.SECONDARY, offLabel, offIcon,
                back || !Wardrobe.equipped().isEmpty(), this::takeOffAll);
        kit.tooltip("offall", back ? "Wear everything again" : "Take off every cosmetic",
                back ? "Puts back what you just took off" : "Your outfits are kept: press again to put it all back",
                hx, wy + 8, hx + ow, wy + 32);
        // Surprise me: a random look from what you own, undoable from its toast.
        int rw = Button.width(kit, "Surprise me", Button.Size.MD, "hub:sparkles", false);
        hx -= 6 + rw;
        Button.draw(kit, "surprise", hx, wy + 8, rw, Button.Size.MD, Button.Variant.SECONDARY, "Surprise me", "hub:sparkles", true, this::surprise);
        kit.tooltip("surprise", "Try a random look", "A cape or wings, a hat and more from what you own. Undo from the toast.",
                hx, wy + 8, hx + rw, wy + 32);

        int pad = 16, top = wy + Surface.HEADER_H + 12, bottom = wy + wh - pad;
        int stageW = Math.min(250, Math.max(180, ww * 30 / 100));
        stage(ctx, wx + pad, top, wx + pad + stageW, bottom - 56, time);
        outfits(wx + pad, bottom - 44, stageW);

        int gx = wx + pad + stageW + 18, gw = wx + ww - pad - gx;
        grid(ctx, gx, top, gw, bottom - 62);
        detail(gx, bottom - 52, gw);
    }

    /** The stage: an r.xl plate, a lit floor in the worn item's rarity, the turning model and its shadow. */
    private void stage(GuiGraphics ctx, int x1, int y1, int x2, int y2, float time) {
        sx1 = x1; sy1 = y1; sx2 = x2; sy2 = y2;
        { // a solid stage, as in 2.9 (Evade Glass only on the showpieces)
            Paint.surface(ctx, x1, y1, x2, y2, Tokens.R_XL, Tokens.E2.noAmbient(), 0, kit.mx - x1);
            Paint.vgradient(ctx, x1 + 0.5f, y1 + 0.5f, x2 - 0.5f, y2 - 0.5f, Tokens.R_XL - 0.5f, Theme.alpha(Tokens.N150, 0.7f), Theme.alpha(Tokens.N25, 0.9f));
        }
        Loadout shown = previewLoadout();
        CosmeticItem subject = previewing();
        CosmeticItem lit = subject != null ? subject : wornIn(slot);
        int floor = lit != null ? lit.rarity.color : Tokens.A600;
        // The lit floor: an elliptical light pool and a thin ring, then a soft contact shadow under the feet.
        float fw = (x2 - x1) * 0.42f;
        // The ring keeps 12 clear of the stage's bottom edge on a wide stage too (CRITIQUE6: they met).
        float cx = (x1 + x2) / 2f, fy = Math.min(y2 - 34, y2 - 12 - fw * 0.26f);
        var m = ctx.pose();
        m.pushMatrix();
        try {
            m.translate(cx, fy);
            m.scale(1f, 0.26f);
            Paint.radial(ctx, -fw * 1.4f, -fw * 1.4f, fw * 1.4f, fw * 1.4f, fw * 1.4f, Theme.alpha(floor, 0.26f), floor & 0xFFFFFF, 0, 0, fw * 1.4f);
            if (Paint.gpu()) UiShape.shape(-fw, -fw, fw, fw).radius(fw).border(Theme.alpha(floor, 0.45f), 1.2f).draw(ctx);
            Paint.radial(ctx, -fw * 0.55f, -fw * 0.55f, fw * 0.55f, fw * 0.55f, fw * 0.55f, Theme.alpha(0xFF000000, 0.55f), 0, 0, 0, fw * 0.55f);
        } finally {
            m.popMatrix();
        }
        // Idle: a slow sway of ±12 degrees while nobody drags (none with reduced motion).
        float sway = Motion.decorative() && !dragging ? (float) Math.sin(time * 0.6) * 12f : 0f;
        // An equip pops the model in (0.9 → 1, playful).
        float pop = kit.anim("pop", swapAt >= 0 && (System.nanoTime() / 1e6 - swapAt) < 60 ? 0.9f : 1f, Motion.PLAYFUL);
        int px1 = x1 + 10, px2 = x2 - 10, py1 = y1 + 36, py2 = (int) fy + 6; // under the top chip, so it never covers a hat
        // The 3D element is placed in screen GUI px (it doesn't follow the matrix): map the design rect, popping
        // about the feet.
        float ph = (py2 - py1) * pop, pw = (px2 - px1) * pop;
        WardrobePreview.draw(ctx, shown, previewEmote, yawBase + yawDrag + sway, pitch, time,
                Math.round((cx - pw / 2) * vs), Math.round((py2 - ph) * vs), Math.round((cx + pw / 2) * vs), Math.round(py2 * vs));
        Paint.ignite(kit, "ig:stage");
        // While something is previewed, the chip owns the top centre (12 from the top) and the rarity drops below
        // it if the two would touch; "Drag to turn" gives way.
        int rarityY = y1 + 12;
        int chipX1 = Integer.MAX_VALUE;
        if (subject != null) {
            boolean own = Wardrobe.owns(subject.id);
            String chip = own ? "Previewing · Esc to revert" : "Trying on · not yours yet · Esc";
            int cw = Badge.width(kit, chip);
            chipX1 = Math.round(cx - cw / 2f);
            Badge.draw(kit, chipX1, y1 + 12, chip, own ? Badge.Tone.NEUTRAL : Badge.Tone.WARN);
        } else {
            // The same chip in the same place as "Previewing" (CRITIQUE6: two hint styles in two places).
            String hint = "Drag to turn";
            int cw = Badge.width(kit, hint);
            chipX1 = Math.round(cx - cw / 2f);
            Badge.draw(kit, chipX1, y1 + 12, hint, Badge.Tone.NEUTRAL);
        }
        if (lit != null) {
            String r = lit.partner != null ? lit.partner : lit.rarity.label;
            if (x1 + 12 + Badge.width(kit, r) + 6 > chipX1) rarityY += 22;
            Badge.draw(kit, x1 + 12, rarityY, r, lit.rarity == Rarity.REGULAR ? Badge.Tone.NEUTRAL : Badge.Tone.WARN);
        }
    }

    private CosmeticItem wornIn(Slot s) {
        Loadout.Worn w = Wardrobe.equipped().get(s);
        return w == null ? null : CosmeticsCatalog.get(w.id());
    }

    private void outfits(int x, int y, int w) {
        UiFont.caps(kit.ctx, kit.tr, "OUTFITS", x + 2, y + 2, Tokens.N700, Role.CAPS, 0.9f, kit.smooth);
        int n = Wardrobe.OUTFITS, gap = 6, cw = (w - gap * (n - 1)) / n, cy = y + 14;
        boolean none = true;
        for (int i = 0; i < n; i++) none &= Wardrobe.outfit(i) == null;
        if (none) {
            // Nothing saved yet: one row that says what outfits are, with the + that saves the first.
            String id = "outfit0";
            int st = kit.state(id, x, cy, x + w, cy + 26, true);
            float hov = kit.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
            Paint.rect(kit.ctx, x, cy, x + w, cy + 26, Tokens.R_SM, Theme.alpha(Tokens.N200, 0.6f + 0.4f * hov));
            Paint.rect(kit.ctx, x + 4, cy + 4, x + 22, cy + 22, Tokens.R_XS, Theme.lerpColor(Tokens.N250, Tokens.N300, hov));
            net.evadeclient.util.Icons.draw(kit.ctx, "plus", x + 8, cy + 8, 10, Theme.lerpColor(Tokens.N800, Tokens.N950, hov));
            kit.textCentredY("Save this look as an outfit", x + 30, cy + 13, Theme.lerpColor(Tokens.N800, Tokens.N950, hov), Role.LABEL);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, x, cy, x + w, cy + 26, Tokens.R_SM, Tokens.FOCUS_RING);
            kit.hit(id, x, cy, x + w, cy + 26, (b, mx, my) -> clickOutfit(0, 0), true);
            return;
        }
        for (int i = 0; i < n; i++) {
            int cx = x + i * (cw + gap);
            Wardrobe.Outfit o = Wardrobe.outfit(i);
            String id = "outfit" + i;
            int st = kit.state(id, cx, cy, cx + cw, cy + 26, true);
            float hov = kit.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
            if (o != null) Paint.surface(kit.ctx, cx, cy, cx + cw, cy + 26, Tokens.R_SM, Tokens.E3.noAmbient().withFill(Theme.lerpColor(Tokens.N250, Tokens.N300, hov)), hov, kit.mx - cx);
            else {
                if (hov > 0.01f) Paint.rect(kit.ctx, cx, cy, cx + cw, cy + 26, Tokens.R_SM, Theme.alpha(Tokens.N200, hov));
                Paint.dashed(kit.ctx, cx, cy, cx + cw, cy + 26, Tokens.N500);
            }
            String label = String.valueOf(i + 1);
            kit.textCentredY(label, cx + (cw - kit.width(label, Role.STRONG)) / 2, cy + 13, o != null ? Tokens.N950 : Tokens.N600, Role.STRONG);
            if (o != null) Paint.circle(kit.ctx, cx + cw - 6, cy + 6, 4, Tokens.A500);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, cx, cy, cx + cw, cy + 26, Tokens.R_SM, Tokens.FOCUS_RING);
            final int idx = i;
            kit.hit(id, cx, cy, cx + cw, cy + 26, (b, mx, my) -> clickOutfit(idx, b), true);
            kit.tooltip(id, o != null ? net.evadeclient.util.Lang.fmt("Wear outfit {0}", i + 1) : net.evadeclient.util.Lang.fmt("Save what you wear as outfit {0}", i + 1),
                    o != null ? "Right-click saves over it" : null, cx, cy, cx + cw, cy + 26);
        }
    }

    /**
     * The slot tabs: LABEL text with the slanted accent underline under the open slot. They start at the left edge and
     * only scroll (with an edge fade) when the open slot would be cut off, so the first tab is never clipped at rest.
     */
    private void slotTabs(int x, int y, int w, boolean searching) {
        // Every tab in full first: a smaller size and tighter gaps before any scrolling (at 1389x868 the last tabs
        // sat under the edge fade as "Item...").
        Role role = Role.STRONG;
        int gap = 14, total = tabsWidth(role, gap);
        if (total > w) { role = Role.LABEL; gap = 10; total = tabsWidth(role, gap); }
        if (total > w) { role = Role.SMALL; gap = 8; total = tabsWidth(role, gap); }
        int selX = 0, selW = 0, acc = 0;
        for (Slot s : Slot.values()) {
            int tw = kit.width(s.label, role);
            if (s == slot) { selX = acc; selW = tw; }
            acc += tw + gap;
        }
        float target = total <= w ? 0 : Math.max(0, Math.min(total - w, Math.max(0, selX + selW + 24 - w)));
        float off = kit.anim("slotScroll", target, Motion.SMOOTH);
        kit.ctx.enableScissor(x, y - 2, x + w, y + Tabs.H + 2);
        try {
            float tx = x - off;
            for (Slot s : Slot.values()) {
                int tw = kit.width(s.label, role);
                String id = "slot:" + s.name();
                boolean hot = kit.hovered(id);
                kit.textCentredY(s.label, Math.round(tx), y + (Tabs.H - 4) / 2f, s == slot ? Tokens.N950 : hot ? Tokens.N900 : Tokens.N700, role);
                int ix = Math.round(tx);
                kit.hit(id, ix - gap / 2, y, ix + tw + gap / 2, y + Tabs.H, () -> selectSlot(s));
                tx += tw + gap;
            }
            float ux = kit.anim("slotUx", x - off + selX, Motion.SMOOTH), uw = kit.anim("slotUw", selW, Motion.SMOOTH);
            Paint.fadeLine(kit.ctx, x, y + Tabs.H - 1, x + Math.min(w, total), Theme.alpha(0xFFFFFFFF, 0.08f));
            // While searching, results come from every slot: the open slot's underline steps back.
            Paint.slant(kit.ctx, ux, y + Tabs.H - 3, ux + uw, y + Tabs.H - 1, searching ? Theme.alpha(Tokens.A500, 0.3f) : Tokens.A500);
        } finally {
            kit.ctx.disableScissor();
        }
        if (off > 1) Paint.hgradient(kit.ctx, x, y, x + 20, y + Tabs.H, 0, Tokens.N100, Tokens.N100 & 0xFFFFFF);
        if (off < total - w - 1 && total > w) Paint.hgradient(kit.ctx, x + w - 20, y, x + w, y + Tabs.H, 0, Tokens.N100 & 0xFFFFFF, Tokens.N100);
    }

    private int tabsWidth(Role role, int gap) {
        int total = -gap;
        for (Slot s : Slot.values()) total += kit.width(s.label, role) + gap;
        return total;
    }

    /** Slot tabs and the item grid (scrolls; no paging). */
    /** The search field's kit id; typing anywhere on the Wardrobe starts a search. */
    public static final String SEARCH = "wsearch";
    private String lastQuery = "";

    private void grid(GuiGraphics ctx, int x, int y, int w, int bottom) {
        // Search across every slot, at the right end of the tab row (the tabs scroll in the space left).
        int sw = Math.max(120, Math.min(190, w * 30 / 100));
        String query = SearchField.draw(kit, SEARCH, x + w - sw, y + Math.round((Tabs.H - 2 - SearchField.H) / 2f), sw, "Search all items", "Ctrl F", true).strip();
        boolean searching = !query.isEmpty();
        if (!query.equals(lastQuery)) { lastQuery = query; scroll.reset(); wheelRest = 0; }
        slotTabs(x, y, w - sw - 14, searching);
        int top = y + Tabs.H + 10;
        gx1 = x; gy1 = top; gx2 = x + w; gy2 = bottom;
        List<CosmeticItem> items = searching ? search(query) : CosmeticsCatalog.forSlot(slot);
        items.removeIf(i -> !listed(i));
        lastResults = searching ? items.size() : -1;
        int gap = 10, cols = Math.max(2, (w + gap) / (132 + gap));
        int cw = (w - gap * (cols - 1)) / cols, ch = Math.round(cw * 1.2f);
        int rows = (items.size() + cols - 1) / cols;
        // Whole rows: every stop puts a row's top at the grid's top, so a card is never left cut in half (the
        // camera frames a hat at the top of its card, so a half row hid the very thing it shows). The end is
        // rounded up to a row too: the last stop leaves a little room under the last row instead.
        rowPitch = ch + gap;
        int contentH = rows * (ch + gap) - gap + 12, viewH = bottom - top;
        if (contentH > viewH) contentH = viewH + (int) Math.ceil((contentH - viewH) / (double) rowPitch) * rowPitch;
        scroll.clamp(contentH, viewH);
        if (items.isEmpty()) {
            if (searching) {
                kit.text("Nothing matches “" + query + "”", x, top + 8, Tokens.N900, Role.BODY);
                kit.text("Try a colour, a slot (cape, hat) or a rarity (legendary)", x, top + 26, Tokens.N700, Role.SMALL);
            } else {
                kit.text("Nothing here yet: new items arrive with the shop.", x, top + 8, Tokens.N700, Role.BODY);
            }
            return;
        }
        int si = scroll.px();
        ctx.enableScissor(x - 8, top, x + w + 8, bottom);
        scroll.push(ctx);
        try {
            for (int i = 0; i < items.size(); i++) {
                int cx = x + (i % cols) * (cw + gap), cy = top + 4 + (i / cols) * (ch + gap) - si;
                if (cy + ch < top || cy > bottom) continue;
                card(ctx, items.get(i), cx, cy, cw, ch, searching);
            }
        } finally {
            scroll.pop(ctx);
            ctx.disableScissor();
        }
        scroll.chrome(kit, "wgrid", x - 8, top, x + w, bottom);
        kit.barrier("grid#top", x - 8, y + Tabs.H, x + w + 8, top, null);
        kit.barrier("grid#bottom", x - 8, bottom, x + w + 8, bottom + 60, null);
    }

    /** The camera for a card of {@code s}: zoom, lift (blocks), yaw. Null: the slot shows its thumbnail. */
    private static float[] camera(Slot s) {
        return switch (s) {
            case HAT -> new float[]{1.75f, 1.3f, 28};
            case MASK -> new float[]{2.2f, 1.15f, 20};
            // Pets: the pet's own portrait (a bust with the pet beside it left the pet 8% of the card).
            case CAPE, BACK -> new float[]{0.9f, 0f, 160};
            case WINGS -> new float[]{0.88f, 0f, 160};
            case AURA, EMOTE -> new float[]{1.0f, 0f, 24};
            default -> null;
        };
    }

    private final java.util.Map<CosmeticItem, Emotes.Playing> cardEmotes = new java.util.HashMap<>();

    /** Test hook: how many items the last frame's search showed, or -1 when not searching. */
    public int lastResults = -1;

    /**
     * Every item whose name, slot, rarity, partner or description holds all the words typed, best first: names that
     * start with the query, then names that hold it, then the rest (each in catalog order).
     */
    static List<CosmeticItem> search(String query) {
        String q = query.toLowerCase(java.util.Locale.ROOT);
        String[] words = q.split("\\s+");
        List<CosmeticItem> a = new java.util.ArrayList<>(), b = new java.util.ArrayList<>(), c = new java.util.ArrayList<>();
        for (CosmeticItem it : CosmeticsCatalog.all()) {
            String name = it.name.toLowerCase(java.util.Locale.ROOT);
            String hay = name + " " + it.slot.label.toLowerCase(java.util.Locale.ROOT) + " " + it.rarity.label.toLowerCase(java.util.Locale.ROOT)
                    + " " + (it.partner == null ? "" : it.partner.toLowerCase(java.util.Locale.ROOT)) + " " + it.description.toLowerCase(java.util.Locale.ROOT);
            boolean all = true;
            for (String wd : words) if (!wd.isEmpty() && !hay.contains(wd)) { all = false; break; }
            if (!all) continue;
            if (name.startsWith(q)) a.add(it);
            else if (name.contains(q)) b.add(it);
            else c.add(it);
        }
        a.addAll(b);
        a.addAll(c);
        return a;
    }

    private void card(GuiGraphics ctx, CosmeticItem it, int x, int y, int w, int h, boolean searching) {
        boolean owned = Wardrobe.owns(it.id);
        Loadout.Worn worn = Wardrobe.equipped().get(it.slot);
        boolean wearing = worn != null && worn.id().equals(it.id) && owned;
        boolean tryingThis = trying == it || (previewEmote != null && previewEmote.item() == it);
        String id = "card:" + it.id;
        Surface.card(kit, id, x, y, x + w, y + h, false, true, null);
        try {
            kit.hit(id, x, y, x + w, y + h, (b, mx, my) -> {
                if (b != com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT) return;
                // A search result from another slot: that slot becomes the open one, so the detail bar and the
                // stage follow it (the search stays, so you can carry on looking).
                if (it.slot != slot) { slot = it.slot; lastSlot = it.slot; trying = null; }
                preview(it);
            }, true);
            float hov = kit.anim(id + "#h", kit.hovered(id) ? 1f : 0f);
            if (kit.hovered(id)) focus = it;
            float sel = kit.anim(id + "#s", wearing || tryingThis ? 1f : 0f);
            if (sel > 0.01f) {
                // Selected: one step lighter (neutral) and a straight 2-unit red edge on the card's left side, 10 in
                // from top and bottom: one quiet red cue (a slanted bar read as a rendering glitch).
                Paint.rect(ctx, x, y, x + w, y + h, Tokens.R_MD, Theme.alpha(Tokens.N300, 0.6f * sel));
                Paint.rect(ctx, x, y + 10, x + 2, y + h - 10, 1, Theme.alpha(Tokens.A500, sel));
            }
            // Rarity floor glow under the model, brighter on hover.
            int rc = it.rarity.color;
            float tcx = x + w / 2f, mh = h - 44;
            float fy = y + 6 + mh * 0.93f;
            var m = ctx.pose();
            m.pushMatrix();
            try {
                m.translate(tcx, fy);
                m.scale(1f, 0.28f);
                float r = w * 0.36f;
                Paint.radial(ctx, -r, -r, r, r, r, Theme.alpha(rc, 0.20f + 0.20f * hov), rc & 0xFFFFFF, 0, 0, r);
            } finally {
                m.popMatrix();
            }
            float[] cam = camera(it.slot);
            if (cam != null && minecraft != null && (minecraft.player != null || it.slot != Slot.EMOTE)) {
                // Live: your own skin wearing this one item, framed for its slot.
                Loadout l = Loadout.EMPTY.with(it.slot, new Loadout.Worn(it.id, worn != null && worn.id().equals(it.id) ? worn.color() : it.defaultColor));
                Emotes.Playing em = it.slot == Slot.EMOTE ? cardEmotes.computeIfAbsent(it, e -> Emotes.preview(e, Emotes.clock())) : null;
                int pad = 6;
                float t = (System.nanoTime() - opened) / 1e9f;
                float yaw = cam[2] + (Motion.decorative() ? 10 * hov * (float) Math.sin(t * 1.2) : 0);
                net.minecraft.client.gui.navigation.ScreenRectangle clip = new net.minecraft.client.gui.navigation.ScreenRectangle(Math.round(gx1 * vs), Math.round(gy1 * vs),
                        Math.round((gx2 - gx1) * vs), Math.round((gy2 - gy1) * vs));
                float scrollFrac = (float) (scroll.pos - scroll.px());
                WardrobePreview.draw(ctx, l, em, yaw, -4, t, Math.round((x + pad) * vs), Math.round((y + pad - scrollFrac) * vs),
                        Math.round((x + w - pad) * vs), Math.round((y + 6 + mh - scrollFrac) * vs), cam[0], cam[1], clip);
            } else {
                Identifier thumb = CosmeticAssets.thumb(it);
                if (thumb != null) {
                    float ts = Math.min(w - 16, mh);
                    int color = owned ? Theme.fa(0xFFFFFFFF) : Theme.fa(0xB8FFFFFF);
                    float[] fr = CosmeticAssets.thumbFrame(it);
                    int frames = fr == null ? 1 : (int) fr[3], fa = fr == null ? 0 : (int) fr[0];
                    int sz = Math.round(ts * (1f + 0.04f * hov)), tx = Math.round(tcx - sz / 2f), ty = y + 8 - Math.round(2 * hov);
                    ctx.blit(RenderPipelines.GUI_TEXTURED, thumb, tx, ty, 0, fa * 128, sz, sz, 128, 128, 128, 128 * frames, color);
                    if (fr != null && fr[2] > 0.02f && fr[1] != fr[0]) {
                        int a2 = Math.round(((color >>> 24) & 255) * fr[2]);
                        ctx.blit(RenderPipelines.GUI_TEXTURED, thumb, tx, ty, 0, (int) fr[1] * 128, sz, sz, 128, 128, 128, 128 * frames, a2 << 24 | (color & 0xFFFFFF));
                    }
                }
            }
            // Name on the card's one left edge, then its rarity gem after it (names line up across cards).
            int nx = x + 10;
            boolean gem = it.rarity != Rarity.REGULAR || it.partner != null;
            String name = kit.ellipsize(it.name, Role.STRONG, x + w - 8 - nx - (gem ? 13 : 0));
            kit.textCentredY(name, nx, y + h - 28, Tokens.N950, Role.STRONG);
            if (gem) {
                var mm = ctx.pose();
                mm.pushMatrix();
                mm.translate(nx + kit.width(name, Role.STRONG) + 8, y + h - 28);
                mm.rotate((float) Math.toRadians(45));
                Paint.rect(ctx, -3.5f, -3.5f, 3.5f, 3.5f, 1, rc);
                mm.popMatrix();
            }
            // Status only when it says something: owned is the norm, so it has no chip.
            String chip = wearing ? "Wearing" : tryingThis ? (owned ? "Previewing" : "Trying on") : it.free() && !owned ? "Free" : owned ? null : "Locked";
            Badge.Tone tone = wearing ? Badge.Tone.ACCENT : tryingThis ? (owned ? Badge.Tone.NEUTRAL : Badge.Tone.WARN) : it.free() && !owned ? Badge.Tone.OK : Badge.Tone.NEUTRAL;
            int cx2 = x + 10;
            if (chip != null) cx2 += Badge.draw(kit, x + 10, y + h - 18, chip, tone) + 6;
            // Search results mix slots: say which one each item is for.
            if (searching) kit.textCentredY(it.slot.label, cx2, y + h - 18 + Badge.H / 2f, Tokens.N700, Role.SMALL);
        } finally {
            Surface.endCard(kit);
        }
    }

    /** A card was clicked: show it on the stage (Wear in the detail bar commits; Esc reverts). */
    public void preview(CosmeticItem it) {
        CosmeticAssets.request(it);
        focus = it;
        if (it.slot == Slot.EMOTE) {
            previewEmote = Emotes.preview(it, Emotes.clock());
            trying = Wardrobe.owns(it.id) ? null : it;
            return;
        }
        Loadout.Worn worn = Wardrobe.equipped().get(it.slot);
        boolean wearing = worn != null && worn.id().equals(it.id) && Wardrobe.owns(it.id);
        trying = trying == it || wearing ? null : it;
        swapAt = System.nanoTime() / 1e6;
    }

    /** The detail bar: the selected item's full description, Colour, and the one primary action. */
    /** An exclusive item (granted by hand to single accounts) is listed only for a player who owns it. */
    public static boolean listed(CosmeticItem i) { return !i.exclusive || Wardrobe.owns(i.id); }

    /** True when no item in the catalog is sold (partner rewards and exclusive items aside): then the shop link code has no use. */
    private static boolean allFree() {
        for (CosmeticItem i : CosmeticsCatalog.all()) if (!i.free() && i.rarity != Rarity.PARTNER && !i.exclusive) return false;
        return true;
    }

    private void detail(int x, int y, int w) {
        Paint.fadeLine(kit.ctx, x, y - 6, x + w, Theme.alpha(0xFFFFFFFF, 0.06f));
        CosmeticItem cur = wornIn(slot);
        Loadout.Worn worn = Wardrobe.equipped().get(slot);
        CosmeticItem it = trying != null ? trying : focus != null && focus.slot == slot ? focus : cur;
        int right = x + w;
        // The action, right-aligned, primary.
        String action = null;
        Runnable act = null;
        if (it != null) {
            boolean owned = Wardrobe.owns(it.id);
            boolean wearing = worn != null && worn.id().equals(it.id) && owned;
            if (it.slot == Slot.EMOTE) {
                if (owned) { action = net.evadeclient.util.Lang.fmt("Play {0}", it.name); act = () -> { onClose(); Emotes.play(it); }; }
                else { action = "Get it in the shop"; act = this::openShop; }
            } else if (!owned) { action = "Get it in the shop"; act = this::openShop; }
            else {
                action = wearing ? "Take off" : "Wear";
                act = () -> {
                    clickItem(it);
                    // Wearing it ignites the stage: a slanted light sweep and embers from the floor.
                    if (!wearing) Paint.igniteStart(kit, "ig:stage", new int[]{sx1, sy1, sx2, sy2}, (sx1 + sx2) / 2f, sy2 - 34);
                };
            }
        }
        if (action != null) {
            int aw = Button.width(kit, action, Button.Size.LG, null, action.startsWith("Get"));
            // Wear / Get / Play are the view's primary; taking an item off is a secondary step (CRITIQUE3).
            Button.draw(kit, "act", right - aw, y + 10, aw, Button.Size.LG, "Take off".equals(action) ? Button.Variant.SECONDARY : Button.Variant.PRIMARY, action, null, action.startsWith("Get"), true, act);
            right -= aw + 8;
        }
        if (cur != null && cur.colourable && trying == null && it == cur) {
            int c = cur.colorFor(worn);
            int cw = Button.width(kit, "Colour", Button.Size.LG, null, false) + 18;
            final int ax = right;
            Button.draw(kit, "colour", right - cw, y + 10, cw, Button.Size.LG, Button.Variant.SECONDARY, "      Colour", null, true, () -> openColour(cur, worn, ax));
            Paint.rect(kit.ctx, right - cw + 10, y + 18, right - cw + 22, y + 30, Tokens.R_XS, 0xFF000000 | (c < 0 ? 0xFFFFFF : c));
            Paint.ring(kit.ctx, right - cw + 10, y + 18, right - cw + 22, y + 30, Tokens.R_XS, Theme.alpha(0xFFFFFFFF, 0.2f), 1);
            right -= cw + 8;
        }
        int tw = right - x - 8;
        if (slot == Slot.EMOTE && it == null) {
            kit.text(kit.ellipsize("Emote wheel: " + KeySetting.keyName(emoteKey()) + " (change it in the Cosmetics mod). Moving ends an emote.", Role.BODY, tw), x, y + 18, Tokens.N800, Role.BODY);
        } else if (it == null) {
            kit.text("Nothing in this slot. Click an item to wear it.", x, y + 18, Tokens.N800, Role.BODY);
        } else {
            String tag = it.partner != null ? it.partner : it.rarity.label;
            kit.text(kit.ellipsize(it.name, Role.STRONG, tw - 80), x, y + 8, Tokens.N950, Role.STRONG);
            kit.text(tag, x + kit.width(kit.ellipsize(it.name, Role.STRONG, tw - 80), Role.STRONG) + 8, y + 9, it.rarity == Rarity.REGULAR ? Tokens.N700 : it.rarity.color, Role.LABEL);
            List<String> lines = kit.wrap(it.description, Role.SMALL, tw, 2);
            int ly = y + 22;
            for (String l : lines) { kit.text(l, x, ly, Tokens.N800, Role.SMALL); ly += 10; }
        }
        if (linkText != null) kit.text(kit.ellipsize(linkText, Role.SMALL, w), x, y + 44, Tokens.OK, Role.SMALL);
    }

    private int emoteKey() {
        Cosmetics m = Cosmetics.get();
        return m == null ? -1 : m.emoteKey.get();
    }

    /**
     * What the stage previews instead of what you wear: the item you are trying on, else the card the detail bar is
     * about (the one you pointed at or clicked) when it isn't the worn one. Null: the stage shows your loadout.
     */
    private CosmeticItem previewing() {
        if (trying != null) return trying;
        if (focus == null || focus.slot != slot || focus.slot == Slot.EMOTE) return null;
        CosmeticItem worn = wornIn(slot);
        return worn != null && worn.id.equals(focus.id) ? null : focus;
    }

    private Loadout previewLoadout() {
        Loadout l = Wardrobe.renderLoadout();
        CosmeticItem p = previewing();
        if (p != null) l = l.with(p.slot, new Loadout.Worn(p.id, -1));
        return l;
    }

    // ------------------------------------------------------------------ actions (also used by the tests)

    public void selectSlot(Slot s) {
        if (s != slot) { scroll.reset(); wheelRest = 0; }
        slot = s;
        lastSlot = s;
        trying = null;
        focus = null;
        if (s != Slot.EMOTE) previewEmote = null;
        yawBase = switch (s) { case CAPE, WINGS, BACK -> 200; case HAT, MASK, PET -> 20; default -> yawBase; };
        yawDrag = 0;
    }

    public Slot slot() { return slot; }
    public CosmeticItem trying() { return trying; }

    /** A card was clicked: wear or take off an owned item, try on a locked one, preview an emote. */
    public void clickItem(CosmeticItem it) {
        CosmeticAssets.request(it);
        focus = it;
        swapAt = System.nanoTime() / 1e6;
        if (it.slot == Slot.EMOTE) {
            previewEmote = Emotes.preview(it, Emotes.clock());
            trying = null;
            if (!Wardrobe.owns(it.id)) trying = it;
            return;
        }
        if (!Wardrobe.owns(it.id)) {
            trying = trying == it ? null : it;
            return;
        }
        trying = null;
        Loadout.Worn worn = Wardrobe.equipped().get(it.slot);
        if (worn != null && worn.id().equals(it.id)) Wardrobe.equip(it.slot, null, -1);
        else Wardrobe.equip(it.slot, it.id, worn != null && worn.color() >= 0 ? worn.color() : it.defaultColor);
    }

    /** Outfit chip: left-click wears a saved outfit (or saves into an empty one), right-click saves over it. */
    public void clickOutfit(int i, int button) {
        Wardrobe.Outfit o = Wardrobe.outfit(i);
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_RIGHT || o == null) {
            Wardrobe.saveOutfit(i, null);
            Notifications.push("Wardrobe", net.evadeclient.util.Lang.fmt(o == null ? "Saved outfit {0}" : "Saved outfit {0} (right-click saves over it)", i + 1), true);
        } else {
            Wardrobe.wear(o.loadout());
            trying = null;
            swapAt = System.nanoTime() / 1e6;
            Notifications.push("Wardrobe", net.evadeclient.util.Lang.fmt("Wearing outfit {0}", i + 1), true);
        }
    }

    private void openShop() {
        if (minecraft != null) ConfirmLinkScreen.confirmLinkNow(this, SHOP_URL);
    }

    /** The header's Take off all / Put all back button. */
    public void takeOffAll() {
        trying = null;
        focus = null;
        previewEmote = null;
        if (Wardrobe.putBack()) {
            net.evadeclient.util.Notifications.push("Wardrobe", "Put your cosmetics back on", true);
            return;
        }
        int n = Wardrobe.takeOffAll();
        if (n > 0) net.evadeclient.util.Notifications.push("Wardrobe", net.evadeclient.util.Lang.fmt(n == 1 ? "Took off {0} cosmetic" : "Took off {0} cosmetics", n), true);
    }

    private static final java.util.Random SURPRISE = new java.util.Random();
    /** Colours a random look picks for colourable items: the accent family and a few that suit most skins. */
    private static final int[] SURPRISE_COLOURS = {0xE11D2E, 0x29D3F0, 0xF5B82E, 0x8B5CF6, 0x22C55E, 0xF472B6, 0xF8FAFC, 0x111827};

    /** The header's Surprise me: a random look from owned items (model and trail slots), with Undo on its toast. */
    public void surprise() {
        trying = null;
        focus = null;
        previewEmote = null;
        Loadout before = Wardrobe.equipped();
        Loadout l = surpriseLook(SURPRISE);
        if (l.isEmpty()) {
            net.evadeclient.util.Notifications.push("Wardrobe", "Nothing to mix yet: get a few cosmetics first", false);
            return;
        }
        // Keep what isn't part of a look (emote, kill and win effects, item skins) as it is.
        for (Slot sl : new Slot[]{Slot.EMOTE, Slot.KILL_EFFECT, Slot.WIN_EFFECT, Slot.ITEM_SKIN}) l = l.with(sl, before.get(sl));
        Wardrobe.wear(l);
        int n = 0;
        for (Slot sl : SURPRISE_SLOTS) if (l.get(sl) != null) n++;
        net.evadeclient.util.Notifications.push("Surprise look", n + (n == 1 ? " item" : " items") + ". Press again for another, or save it as an outfit.",
                net.evadeclient.util.Notifications.Level.INFO, 6000,
                List.of(new net.evadeclient.util.Notifications.Action("Undo", () -> Wardrobe.wear(before))));
    }

    /** The slots a random look fills, and how likely each is to get something (a look isn't everything at once). */
    static final Slot[] SURPRISE_SLOTS = {Slot.OUTFIT, Slot.CAPE, Slot.WINGS, Slot.HAT, Slot.MASK, Slot.BACK, Slot.AURA, Slot.TRAIL, Slot.PET};
    private static final float[] SURPRISE_ODDS = {0.25f, 1f, 1f, 0.8f, 0.35f, 0.45f, 0.3f, 0.4f, 0.4f};

    /** A random look from owned items. Cape or wings (one of them, never both: they sit on the same back). */
    static Loadout surpriseLook(java.util.Random rnd) {
        Loadout l = Loadout.EMPTY;
        boolean wings = rnd.nextFloat() < 0.4f;
        for (int i = 0; i < SURPRISE_SLOTS.length; i++) {
            Slot sl = SURPRISE_SLOTS[i];
            if (sl == Slot.CAPE && wings || sl == Slot.WINGS && !wings) continue;
            if (sl == Slot.BACK && wings) continue;
            if (rnd.nextFloat() >= SURPRISE_ODDS[i]) continue;
            List<CosmeticItem> pool = new ArrayList<>();
            for (CosmeticItem it : CosmeticsCatalog.forSlot(sl)) if (Wardrobe.owns(it.id)) pool.add(it);
            if (pool.isEmpty()) continue;
            CosmeticItem it = pool.get(rnd.nextInt(pool.size()));
            int colour = it.colourable ? SURPRISE_COLOURS[rnd.nextInt(SURPRISE_COLOURS.length)] : -1;
            l = l.with(sl, new Loadout.Worn(it.id, colour));
        }
        return l;
    }

    /** Test hook: a seeded random look. */
    public static Loadout surpriseLookForTest(long seed) { return surpriseLook(new java.util.Random(seed)); }

    private void link() {
        linkText = "Getting a code…";
        CosmeticsApi.linkCode().whenComplete((r, err) -> Minecraft.getInstance().execute(() -> {
            if (err != null || r == null || !r.has("code")) { linkText = "Couldn't get a code: " + (err == null ? "no code" : CosmeticsApi.reason(err)); return; }
            String code = r.get("code").getAsString();
            long mins = r.has("expiresAt") ? Math.max(1, (r.get("expiresAt").getAsLong() - System.currentTimeMillis()) / 60_000) : 10;
            if (minecraft != null) minecraft.keyboardHandler.setClipboard(code);
            linkText = net.evadeclient.util.Lang.fmt("Link code {0} (copied) · enter it on evadeclient.com/shop within {1} min", code, mins);
        }));
    }

    private void openColour(CosmeticItem item, Loadout.Worn worn, int anchorX) {
        int c = item.colorFor(worn);
        colorTarget = new ColorSetting("Colour", 0xFF000000 | (c < 0 ? 0xFFFFFF : c)).opaque();
        colorSlot = item.slot;
        picker.open(colorTarget, anchorX - 26, gy2 + 36); // the Colour button: right edge anchorX, centre gy2 + 36
    }

    /** Applies a colour to what you wear in {@code s} (also what the picker does when it closes). */
    public void applyColour(Slot s, int rgb) {
        Loadout.Worn w = Wardrobe.equipped().get(s);
        if (w != null) Wardrobe.equip(s, w.id(), rgb & 0xFFFFFF);
    }

    private void closePicker() {
        if (!picker.isOpen()) return;
        picker.close();
        if (colorTarget != null && colorSlot != null) applyColour(colorSlot, colorTarget.get());
        colorTarget = null;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(MouseButtonEvent click, boolean doubled) {
        if (picker.isOpen()) {
            if (picker.mouseClicked(click.x() / vs, click.y() / vs, click.button())) {
                if (!picker.isOpen() && colorTarget != null && colorSlot != null) { applyColour(colorSlot, colorTarget.get()); colorTarget = null; }
                return true;
            }
            closePicker();
            return true;
        }
        double mx = click.x() / vs, my = click.y() / vs;
        if (kit.mouseClicked(mx, my, click.button())) return true;
        if (mx >= sx1 && mx < sx2 && my >= sy1 && my < sy2) {
            dragging = true;
            return true;
        }
        return super.mouseClicked(click, doubled);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent click, double dx, double dy) {
        if (picker.isOpen()) return picker.mouseDragged(click.x() / vs, click.y() / vs);
        if (dragging) {
            yawDrag += (float) dx / vs * 2.5f;
            pitch = Math.max(-40, Math.min(40, pitch - (float) dy / vs * 2.5f));
            return true;
        }
        return kit.mouseDragged(click.x() / vs, click.y() / vs, click.button()) || super.mouseDragged(click, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent click) {
        dragging = false;
        picker.mouseReleased();
        kit.mouseReleased(click.x() / vs, click.y() / vs, click.button());
        return super.mouseReleased(click);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double h, double v) {
        if (picker.isOpen()) return true;
        if (rowPitch <= 0) { scroll.wheel(v); return true; }
        // A row per wheel notch; a touchpad's small steps add up to a notch first (and start over on a turn).
        if (wheelRest != 0 && Math.signum(wheelRest) != Math.signum(v)) wheelRest = 0;
        wheelRest += v;
        int rows = (int) wheelRest;
        if (rows == 0) return true;
        wheelRest -= rows;
        double at = scroll.target / rowPitch;
        int row = rows < 0 ? (int) Math.floor(at + 1e-3) - rows : (int) Math.ceil(at - 1e-3) - rows;
        scroll.to(row * (double) rowPitch);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent input) {
        if (picker.isOpen()) {
            if (input.key() == InputConstants.KEY_ESCAPE) { picker.cancel(); colorTarget = null; return true; }
            boolean was = picker.isOpen();
            boolean r = picker.keyPressed(input);
            if (was && !picker.isOpen() && colorTarget != null && colorSlot != null) { applyColour(colorSlot, colorTarget.get()); colorTarget = null; }
            return r;
        }
        if (input.key() == InputConstants.KEY_F && (input.hasControlDownWithQuirk() || (minecraft != null && minecraft.hasControlDown()))) {
            kit.focus(SEARCH, false);
            return true;
        }
        if (input.key() == InputConstants.KEY_ESCAPE && kit.isFocused(SEARCH)) {
            if (!SearchField.text(kit, SEARCH).isEmpty()) SearchField.set(kit, SEARCH, "");
            else kit.focus(null, false);
            return true;
        }
        if (kit.keyPressed(input.key(), input.modifiers())) return true;
        if (input.key() == InputConstants.KEY_ESCAPE && !SearchField.text(kit, SEARCH).isEmpty()) {
            SearchField.set(kit, SEARCH, "");
            return true;
        }
        if (input.key() == InputConstants.KEY_ESCAPE) {
            if (previewing() != null || previewEmote != null && slot == Slot.EMOTE) { trying = null; focus = null; previewEmote = null; return true; }
            onClose();
            return true;
        }
        return super.keyPressed(input);
    }

    @Override
    public boolean charTyped(CharacterEvent input) {
        if (picker.isOpen()) return picker.charTyped(input);
        // Typing anywhere starts a search (as in the Evade menu); a space alone does not.
        if (input.isAllowedChatCharacter() && (kit.isFocused(SEARCH) || input.codepoint() != ' ')) {
            if (!kit.isFocused(SEARCH)) kit.focus(SEARCH, false);
            kit.charTyped(input.codepoint());
            return true;
        }
        return super.charTyped(input);
    }

    @Override
    public void removed() {
        closePicker();
        net.evadeclient.util.Notifications.screenTopInset = -1;
        net.evadeclient.util.Notifications.screenRightInset = -1;
        net.evadeclient.util.Notifications.screenBottomInset = -1;
        super.removed();
    }
}

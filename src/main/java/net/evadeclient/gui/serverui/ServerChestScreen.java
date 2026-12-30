package net.evadeclient.gui.serverui;

import net.evadeclient.gui.EvadePanelScreen;
import net.evadeclient.gui.kit.EmptyState;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.Toggle;
import net.evadeclient.serverui.ServerUi;
import net.evadeclient.serverui.UiData;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Any other chest menu of a server that announced it ({@link ServerUi}), drawn as cards instead of slots. It sits on the
 * real container: every click is the same click on the same slot a chest would send, so the server can't tell the
 * difference and nothing has to be rebuilt for it. Frame panes are left out, page and close buttons go to the footer,
 * and a menu with many items keeps its grid.
 */
public final class ServerChestScreen extends EvadePanelScreen implements MenuAccess<ChestMenu> {
    private static final int GAP = 8, CARDS_UP_TO = 28, TILE = 34;
    /** A click empties the slot here until the server puts the item back; keep showing it for that moment. */
    private static final long KEEP_MS = 700;

    private final ChestMenu menu;
    private final String sub;
    private final ItemStack[] seen;
    private final long[] clicked;

    /** One slot's words, worked out once per item. */
    private record Entry(int slot, ItemStack stack, String name, List<String> lines, String hint, float bar, Boolean on) {}

    private final Entry[] cache;
    private int focus = -1;

    public ServerChestScreen(ChestMenu menu, Component title) {
        super(head(title.getString(), true), null);
        this.sub = head(title.getString(), false);
        this.menu = menu;
        int n = menu.getRowCount() * 9;
        seen = new ItemStack[n];
        java.util.Arrays.fill(seen, ItemStack.EMPTY);
        clicked = new long[n];
        cache = new Entry[n];
    }

    /** "Merchant » 120 shards": the name, and what comes after it as the subtitle. */
    private static String head(String t, boolean first) {
        int i = t.indexOf('»');
        String s = UiData.clean(i < 0 ? first ? t : "" : first ? t.substring(0, i) : t.substring(i + 1), 80);
        return s.isEmpty() || first && !Character.isLetter(s.charAt(0)) ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    @Override public ChestMenu getMenu() { return menu; }
    @Override protected String subtitle() { return sub; }
    @Override protected int prefWidth() { return 660; }
    @Override protected int prefHeight() { return 440; }
    @Override protected int footerHeight() { return 40; }

    // ------------------------------------------------------------------ the container underneath

    @Override
    public void tick() {
        super.tick();
        if (minecraft == null || minecraft.player == null) return;
        if (!minecraft.player.isAlive() || minecraft.player.isRemoved()) minecraft.player.closeContainer();
    }

    @Override
    public void onClose() {
        if (minecraft != null && minecraft.player != null) minecraft.player.closeContainer(); // tells the server, then closes this
        else super.onClose();
    }

    @Override
    public void removed() {
        super.removed();
        if (minecraft != null && minecraft.player != null) menu.removed(minecraft.player);
    }

    private void click(int slot, int button) {
        if (minecraft == null || minecraft.player == null || minecraft.gameMode == null || button > 1) return;
        clicked[slot] = System.currentTimeMillis();
        //#if MC26
        //$$ minecraft.gameMode.handleContainerInput(menu.containerId, slot, button, minecraft.hasShiftDown() ? net.minecraft.world.inventory.ContainerInput.QUICK_MOVE : net.minecraft.world.inventory.ContainerInput.PICKUP, minecraft.player);
        //#else
        minecraft.gameMode.handleInventoryMouseClick(menu.containerId, slot, button, minecraft.hasShiftDown() ? net.minecraft.world.inventory.ClickType.QUICK_MOVE : net.minecraft.world.inventory.ClickType.PICKUP, minecraft.player);
        //#endif
        ServerScreen.click(1f);
    }

    private ItemStack at(int slot) {
        ItemStack s = menu.getSlot(slot).getItem();
        if (s.isEmpty() && System.currentTimeMillis() - clicked[slot] < KEEP_MS) return seen[slot];
        return seen[slot] = s;
    }

    /** A pane with no name: the frame of a chest menu. */
    private static boolean filler(ItemStack s) {
        return s.isEmpty() || s.getHoverName().getString().isBlank()
                || BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().endsWith("glass_pane") && UiData.clean(s.getHoverName().getString(), 60).isEmpty();
    }

    private Entry entry(int slot) {
        ItemStack s = at(slot);
        Entry e = cache[slot];
        if (e != null && e.stack == s) return e;
        List<String> lines = new ArrayList<>();
        String hint = "";
        float bar = -1;
        ItemLore lore = s.get(DataComponents.LORE);
        if (lore != null) for (Component c : lore.lines()) {
            float b = textBar(c);
            if (b >= 0 && bar < 0) bar = b;
            String l = UiData.clean(b < 0 ? c.getString() : c.getString().replaceAll(BAR, " ").replaceAll("  +", " "), 200);
            if (l.isEmpty()) continue;
            // "» Click to buy": what a click does, shown apart from the description
            if (l.startsWith("»") && l.toLowerCase(Locale.ROOT).contains("click") && hint.isEmpty()) hint = l.substring(1).strip();
            // "Left: Unranked", "Right-click: Ranked": two buttons, both have to be seen
            else if (l.matches("(?i)(left|right)([ -]click)?( |:).*")) hint = hint.isEmpty() ? l : hint + ", " + l.substring(0, 1).toLowerCase(Locale.ROOT) + l.substring(1);
            // a sentence broken over two lines to fit a chest tooltip is one sentence here
            else if (!lines.isEmpty() && Character.isLowerCase(l.charAt(0)) && ".:!?".indexOf(lines.getLast().charAt(lines.getLast().length() - 1)) < 0) lines.set(lines.size() - 1, lines.getLast() + " " + l);
            else lines.add(l);
        }
        String name = UiData.clean(s.getHoverName().getString(), 80);
        Boolean on = name.matches(".*[: ](ON|On)") ? Boolean.TRUE : name.matches(".*[: ](OFF|Off)") ? Boolean.FALSE : null;
        if (on != null) name = name.replaceAll(":? *(ON|On|OFF|Off)$", "");
        return cache[slot] = new Entry(slot, s, name, lines, hint, bar, on);
    }

    private static final String BAR = "[|■▌▮█▍▎]{8,}";

    /** How full a bar made of characters ("||||||||||" in two colours) is, 0..1; -1 when the line has none. */
    private static float textBar(Component line) {
        if (!java.util.regex.Pattern.compile(BAR).matcher(line.getString()).find()) return -1;
        int[] n = new int[2];
        Object[] first = new Object[1];
        line.visit((style, text) -> {
            for (int i = 0; i < text.length(); i++) {
                char ch = text.charAt(i);
                if (ch == '§') { i++; continue; }
                if ("|■▌▮█▍▎".indexOf(ch) < 0) continue;
                Object c = style.getColor() == null ? "" : style.getColor();
                if (first[0] == null) first[0] = c;
                n[first[0].equals(c) ? 0 : 1]++;
            }
            return java.util.Optional.empty();
        }, net.minecraft.network.chat.Style.EMPTY);
        // one colour all along: empty when it is the grey the rest of a bar has, full otherwise
        if (n[1] == 0) return first[0] instanceof net.minecraft.network.chat.TextColor c && grey(c.getValue()) ? 0 : 1;
        return n[0] / (float) (n[0] + n[1]);
    }

    private static boolean grey(int c) { return Math.abs((c >> 16 & 255) - (c >> 8 & 255)) < 24 && Math.abs((c >> 8 & 255) - (c & 255)) < 24; }

    private static boolean nav(Entry e) {
        String n = e.name.toLowerCase(Locale.ROOT);
        return e.lines.size() <= 1 && (n.equals("close") || n.equals("back") || n.startsWith("back to") || n.matches("(previous|next)( page| »| ›)?") || n.matches("page \\d+ .*"));
    }

    private List<Entry> entries(boolean nav) {
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < seen.length; i++) {
            if (filler(at(i))) continue;
            Entry e = entry(i);
            if (nav(e) == nav) out.add(e);
        }
        return out;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected int renderContent(GuiGraphics ctx, int top, int mx, int my) {
        List<Entry> l = entries(false);
        if (l.isEmpty()) {
            // Items arrive a moment after the menu: only say so if they never do.
            if (enter(12) >= 1 && frames++ > 40) EmptyState.draw(kit, "none", cx + cw / 2, cy + 30, "list", "Nothing here yet", "The server sent an empty menu.", null, null);
            return ch;
        }
        return l.size() <= CARDS_UP_TO ? cards(l, top + 2) : tiles(ctx, l, top + 2);
    }

    private int frames;

    private int cards(List<Entry> l, int top) {
        int c = Math.max(1, Math.min(Math.min(3, l.size()), (cw + GAP) / (190 + GAP))), w = (cw - (c - 1) * GAP) / c, y = top;
        for (int i = 0; i < l.size(); i += c) {
            int h = 0;
            for (int j = i; j < Math.min(l.size(), i + c); j++) h = Math.max(h, 24 + textHeight(l.get(j), w - 60));
            h = Math.max(46, h);
            for (int j = i; j < Math.min(l.size(), i + c); j++) if (inView(y, h)) card(l.get(j), j, cx + (j - i) * (w + GAP), y, w, h);
            y += h + GAP;
        }
        return y - GAP - top + 4;
    }

    private static final int LINES = 6;

    private List<String> wrapped(Entry e, int w) {
        List<String> out = new ArrayList<>();
        for (String s : e.lines) {
            if (out.size() >= LINES) break;
            out.addAll(kit.wrap(s, Role.SMALL, w, Math.min(2, LINES - out.size())));
        }
        return out;
    }

    private int textHeight(Entry e, int w) { return 12 + wrapped(e, w).size() * 11 + (e.bar < 0 ? 0 : 9) + (e.hint.isEmpty() ? 0 : 2 + 11 * kit.wrap(e.hint, Role.SMALL, w, 2).size()); }

    private void card(Entry e, int i, int x, int y, int w, int h) {
        String key = "s#" + e.slot;
        int st = kit.state(key, x, y, x + w, y + h, true);
        float in = enter(i), f = Theme.fade, hov = kit.anim(key + "#h", (st & Kit.HOVER) != 0 ? 1 : 0);
        Theme.fade = f * in;
        y += Math.round((1 - in) * 6);
        rowSurface(x, y, x + w, y + h, hov, false);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(kit, x, y, x + w, y + h, Tokens.R_SM, Tokens.FOCUS_RING);
        Paint.rect(kit.ctx, x + 10, y + 10, x + 42, y + 42, Tokens.R_SM, Tokens.N150);
        item(kit.ctx, e.stack, x + 14, y + 14, 24);
        int tx = x + 51, tw = w - 60, ty = y + 17, nw = tw;
        if (e.on != null) { // "Kill messages ON": show the switch it is
            nw -= Toggle.MD_W + 6;
            int sx = x + w - 9 - Toggle.MD_W, sy = ty - Toggle.MD_H / 2;
            Paint.rect(kit.ctx, sx, sy, sx + Toggle.MD_W, sy + Toggle.MD_H, Toggle.MD_H / 2f, e.on ? Tokens.A500 : Tokens.N400);
            Paint.circle(kit.ctx, e.on ? sx + Toggle.MD_W - Toggle.MD_H / 2f : sx + Toggle.MD_H / 2f, ty, Toggle.MD_H - 4, Tokens.WHITE);
        }
        kit.textCentredY(kit.ellipsize(e.name, Role.STRONG, nw), tx, ty, Tokens.N950, Role.STRONG);
        ty += 13;
        for (String s : wrapped(e, tw)) {
            kit.textCentredY(s, tx, ty, Tokens.N800, Role.SMALL);
            ty += 11;
        }
        if (e.bar >= 0) {
            Paint.sunken(kit.ctx, tx, ty - 2, tx + tw, ty + 1, 1.5f);
            if (e.bar > 0) Paint.rect(kit.ctx, tx, ty - 2, tx + Math.max(3, tw * e.bar), ty + 1, 1.5f, Tokens.N900);
            ty += 9;
        }
        if (!e.hint.isEmpty()) for (String s : kit.wrap(e.hint, Role.SMALL, tw, 2)) {
            kit.textCentredY(s, tx, ty + 1, Theme.lerpColor(Tokens.N700, Tokens.N950, hov), Role.SMALL);
            ty += 11;
        }
        Theme.fade = f;
        contentHit(key, x, y, x + w, y + h, b -> click(e.slot, b));
        if (e.lines.size() > LINES) kit.tooltip(key, e.name, String.join("\n", e.lines), x, Math.max(y, cy), x + w, Math.min(y + h, cy + ch));
    }

    /** Many items: the chest's own grid, with the one under the mouse written out beside it. */
    private int tiles(GuiGraphics ctx, List<Entry> l, int top) {
        int first = l.stream().mapToInt(e -> e.slot / 9).min().orElse(0), last = l.stream().mapToInt(e -> e.slot / 9).max().orElse(0);
        int size = Math.min(TILE, (cw - 180 - 8 * 4) / 9), step = size + 4;
        Entry show = null;
        for (Entry e : l) {
            int x = cx + e.slot % 9 * step, y = top + (e.slot / 9 - first) * step;
            String key = "s#" + e.slot;
            int st = kit.state(key, x, y, x + size, y + size, true);
            float h = kit.anim(key + "#h", (st & Kit.HOVER) != 0 ? 1 : 0);
            if ((st & (Kit.HOVER | Kit.FOCUSED)) != 0) focus = e.slot;
            if (e.slot == focus) show = e;
            Paint.surface(ctx, x, y, x + size, y + size, Tokens.R_SM, Tokens.E2.noAmbient().withFill(Theme.lerpColor(Tokens.N200, Tokens.N300, h)), h, kit.mx - x);
            if (e.slot == focus) Paint.ring(ctx, x, y, x + size, y + size, Tokens.R_SM, Theme.alpha(Tokens.LINE, 0.22f), 1);
            float s = size - 12;
            item(ctx, e.stack, x + 6, y + 6, s);
            contentHit(key, x, y, x + size, y + size, b -> click(e.slot, b));
        }
        if (show == null) show = l.get(0);
        int px = cx + 9 * step + 8, pw = cx + cw - px, ty = cy + 14;
        Paint.surface(ctx, px, cy, px + pw, cy + ch - 2, Tokens.R_MD, Tokens.E2.noAmbient(), 0, Float.NaN);
        item(ctx, show.stack, px + 12, ty, 28);
        ty += 40;
        for (String s : kit.wrap(show.name, Role.STRONG, pw - 24, 2)) {
            kit.textCentredY(s, px + 12, ty, Tokens.N950, Role.STRONG);
            ty += 13;
        }
        ty += 3;
        int end = cy + ch - 24;
        for (String s : show.lines) for (String t : kit.wrap(s, Role.SMALL, pw - 24, 3)) {
            if (ty > end) break;
            kit.textCentredY(t, px + 12, ty, Tokens.N800, Role.SMALL);
            ty += 11;
        }
        if (!show.hint.isEmpty() && ty <= end + 6) kit.textCentredY(kit.ellipsize(show.hint, Role.SMALL, pw - 24), px + 12, ty + 5, Tokens.N950, Role.SMALL);
        return (last - first + 1) * step;
    }

    private void item(GuiGraphics ctx, ItemStack s, float x, float y, float size) {
        var m = ctx.pose();
        m.pushMatrix();
        m.translate(x, y);
        m.scale(size / 16f, size / 16f);
        ctx.renderItem(s, 0, 0);
        m.popMatrix();
        if (s.getCount() < 2) return;
        String n = String.valueOf(s.getCount());
        int w = UiFont.tabularWidth(font, n, Role.TINY, smooth);
        float nx = x + size - w + 3, ny = y + size - 2;
        Paint.rect(ctx, nx - 2, ny - 4, nx + w + 2, ny + 5, 2, Theme.alpha(Tokens.N0, 0.72f));
        UiFont.drawTabular(ctx, font, n, Math.round(nx), Math.round(UiFont.centredY(Role.TINY, ny + 0.5f, smooth)), Tokens.N950, Role.TINY, smooth);
    }

    @Override
    protected void renderFooter(GuiGraphics ctx, int x1, int y, int x2, int mx, int my) {
        int mid = y + footerHeight() / 2, right = x2;
        List<Entry> l = entries(true);
        for (int i = l.size() - 1; i >= 0; i--) {
            Entry e = l.get(i);
            if (e.name.toLowerCase(Locale.ROOT).startsWith("page")) {
                kit.textCentredY(e.name, right - kit.width(e.name, Role.SMALL), mid, Tokens.N800, Role.SMALL);
                right -= kit.width(e.name, Role.SMALL) + Tokens.S5;
            } else right = button("n#" + e.slot, e.name, null, right, mid - 10, SECONDARY, b -> click(e.slot, 0)) - Tokens.S3;
        }
        String from = "Menu from " + ServerUi.where();
        if (right - x1 > kit.width(from, Role.TINY) + 10) kit.textCentredY(from, x1, mid, Tokens.N600, Role.TINY);
    }

    public int entriesForTest() { return entries(false).size(); }
}

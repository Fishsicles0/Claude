package net.evadeclient.chat;

import net.evadeclient.module.misc.ChatEmoji;
import net.evadeclient.module.misc.ChatTabs;
import net.evadeclient.util.Theme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import java.util.ArrayList;
import java.util.List;

/**
 * What Evade adds to the open chat box: the Chat Tabs bar just above it, and the Emoji button at its right end with
 * the emoji grid it opens. Drawn and clicked from ChatScreenV25Mixin. Nothing here sends anything: a picked emoji is
 * only typed into the box.
 */
public final class ChatScreenExtras {
    private ChatScreenExtras() {}

    private static final int CELL = 13, COLS = 11, PAD = 4, HEADER = 11;
    private static final String BUTTON = "☺";

    /** One clickable rectangle and what it stands for (a tab index, -1 for All). */
    private record Chip(int x1, int y1, int x2, int y2, int tab, String label, int unread) {
        boolean has(double x, double y) { return x >= x1 && x < x2 && y >= y1 && y < y2; }
    }

    private static boolean pickerOpen;

    /** The open chat box (set by ChatScreenV25Mixin on init): its text drives the emoji search. */
    public static net.minecraft.client.gui.components.EditBox input;
    /** A search the player closed with Esc: it stays closed until they type something else. */
    private static String dismissed;
    private static final java.util.regex.Pattern QUERY = java.util.regex.Pattern.compile("(?:^|\\s):([a-z][a-z0-9_+-]*)$");

    /** From the chat screen's init: a freshly opened chat box starts with the grid closed. */
    public static void onOpen() { pickerOpen = false; dismissed = null; }

    public static boolean pickerOpen() { return pickerOpen || searching(); }

    /** The emoji search being typed: the word ending at the cursor after a colon (":fi" gives "fi"), or null. */
    public static String query() {
        var f = input;
        if (f == null || ChatSearch.active()) return null;
        String v = f.getValue();
        int cur = Math.max(0, Math.min(v.length(), f.getCursorPosition()));
        if (!ChatEmoji.isMessage(v)) return null;
        var m = QUERY.matcher(v.substring(0, cur).toLowerCase(java.util.Locale.ROOT));
        return m.find() ? m.group(1) : null;
    }

    /** Whether the grid shows only for the search being typed (Suggest While Typing, two letters or more). */
    private static boolean searching() {
        ChatEmoji e = ChatEmoji.active();
        String q = query();
        if (e == null || !e.showsPicker() || !e.suggests() || q == null || q.length() < 2 || q.equals(dismissed)) return false;
        return !matches(q).isEmpty();
    }

    /** The emoji whose code holds {@code q}, those starting with it first. */
    public static List<String> matches(String q) {
        List<String> first = new ArrayList<>(), rest = new ArrayList<>();
        for (Emoji.Entry en : Emoji.ALL) {
            if (en.code().startsWith(q)) { if (!first.contains(en.emoji())) first.add(en.emoji()); }
            else if (en.code().contains(q) && !rest.contains(en.emoji())) rest.add(en.emoji());
        }
        // Then by meaning (":sad" finds the crying faces), then codes with it in the middle.
        for (String em : Emoji.byWord(q)) if (!first.contains(em)) first.add(em);
        for (String em : rest) if (!first.contains(em)) first.add(em);
        return first;
    }

    /** The top row: favourites first, then recent ones, one row at most (none while searching). */
    private static List<String> topRow(ChatEmoji e, String q) {
        if (q != null) return List.of();
        List<String> out = new ArrayList<>(e.favourites());
        for (String r : e.recents()) if (!out.contains(r)) out.add(r);
        return out.size() > COLS ? out.subList(0, COLS) : out;
    }

    /** The search the grid is showing now, or null for the whole grid. */
    private static String activeQuery() {
        return searching() ? query() : null;
    }

    // ------------------------------------------------------------------ chat tabs bar

    private static List<Chip> chips(Font tr, int height) {
        ChatTabs tabs = ChatTabs.active();
        if (tabs == null) return List.of();
        List<ChatTabs.Tab> list = tabs.tabs();
        if (list.isEmpty()) return List.of();
        List<Chip> out = new ArrayList<>(list.size() + 1);
        int x = 2, y1 = height - 27, y2 = height - 16;
        for (int i = -1; i < list.size(); i++) {
            String label = i < 0 ? "All" : list.get(i).name();
            int unread = i < 0 ? 0 : tabs.unread(i);
            int w = tr.width(label) + 8 + (unread > 0 ? tr.width(" " + count(unread)) : 0);
            out.add(new Chip(x, y1, x + w, y2, i, label, unread));
            x += w + 2;
        }
        return out;
    }

    private static String count(int n) { return n > 99 ? "99+" : String.valueOf(n); }

    /** Draws the tab bar above the chat box (before the command suggestions, which stay on top). */
    public static void renderTabs(GuiGraphics ctx, Font tr, int height, int mx, int my) {
        ChatTabs tabs = ChatTabs.active();
        if (tabs == null) return;
        for (Chip c : chips(tr, height)) {
            boolean on = tabs.selected() == c.tab();
            boolean hover = c.has(mx, my);
            int fill = on ? Theme.RED : hover ? 0xC0303038 : 0x90000000;
            ctx.fill(c.x1(), c.y1(), c.x2(), c.y2(), fill);
            int tx = c.x1() + 4;
            ctx.drawString(tr, c.label(), tx, c.y1() + 2, on ? 0xFFFFFFFF : hover ? 0xFFF0F0F0 : 0xFFB8B8C0, false);
            if (c.unread() > 0) {
                ctx.drawString(tr, " " + count(c.unread()), tx + tr.width(c.label()), c.y1() + 2, on ? 0xFFFFE08A : 0xFFFFD21F, false);
            }
        }
    }

    // ------------------------------------------------------------------ emoji button and grid

    private static boolean pickerShown() {
        ChatEmoji e = ChatEmoji.active();
        return e != null && e.showsPicker();
    }

    private static int[] button(int width, int height) { return new int[]{width - 14, height - 14, width - 2, height - 2}; }

    private static List<String> gridEmoji(ChatEmoji e) {
        String q = activeQuery();
        if (q != null) return matches(q);
        List<String> out = new ArrayList<>();
        for (Emoji.Entry en : Emoji.ALL) if (!out.contains(en.emoji())) out.add(en.emoji());
        return out;
    }

    /** {x1, y1, x2, y2} of the grid panel, its first row holding your recent emoji. */
    private static int[] panel(int width, int height, int recentRows) {
        ChatEmoji e = ChatEmoji.active();
        int count = e == null ? Emoji.ALL.size() : gridEmoji(e).size();
        int rows = Math.max(1, (count + COLS - 1) / COLS) + recentRows;
        int w = COLS * CELL + PAD * 2, h = HEADER + rows * CELL + PAD * 2 + (recentRows > 0 ? 3 : 0);
        int x2 = width - 2, y2 = height - 16;
        return new int[]{x2 - w, Math.max(2, y2 - h), x2, y2};
    }

    /** Draws the emoji button and, when open, the grid with the hovered emoji's code in its header. */
    public static void renderEmoji(GuiGraphics ctx, Font tr, int width, int height, int mx, int my) {
        if (!pickerShown()) {
            pickerOpen = false;
            return;
        }
        int[] b = button(width, height);
        boolean hb = mx >= b[0] && mx < b[2] && my >= b[1] && my < b[3];
        ctx.fill(b[0], b[1], b[2], b[3], pickerOpen ? Theme.RED : hb ? 0xC0303038 : 0x60000000);
        ctx.drawString(tr, BUTTON, b[0] + (b[2] - b[0] - tr.width(BUTTON)) / 2 + 1, b[1] + 2, 0xFFFFFFFF, false);
        if (!pickerOpen()) return;

        ChatEmoji e = ChatEmoji.active();
        String q = activeQuery();
        List<String> recents = topRow(e, q);
        List<String> favs = e.favourites();
        int[] p = panel(width, height, recents.isEmpty() ? 0 : 1);
        ctx.fill(p[0], p[1], p[2], p[3], 0xF00E0E11);
        ctx.fill(p[0], p[1], p[2], p[1] + 1, Theme.RED);
        String hovered = null;
        int y = p[1] + PAD + HEADER;
        if (!recents.isEmpty()) {
            hovered = drawRow(ctx, tr, recents, p[0] + PAD, y, mx, my, hovered);
            y += CELL + 3;
            ctx.fill(p[0] + PAD, y - 2, p[2] - PAD, y - 1, 0x40FFFFFF);
        }
        List<String> all = gridEmoji(e);
        for (int i = 0; i < all.size(); i += COLS) {
            hovered = drawRow(ctx, tr, all.subList(i, Math.min(all.size(), i + COLS)), p[0] + PAD, y, mx, my, hovered);
            y += CELL;
        }
        String head = hovered != null ? ":" + Emoji.codeOf(hovered) + ":" + (favs.contains(hovered) ? "  ★" : "")
                : q != null ? "Matching :" + q + "  · click to use"
                : recents.isEmpty() ? "Emoji  · right-click to favourite" : (favs.isEmpty() ? "Recent" : "Favourites, recent") + ", then all";
        ctx.drawString(tr, head, p[0] + PAD, p[1] + PAD, hovered == null ? 0xFF9B9BA6 : 0xFFFFFFFF, false);
    }

    private static String drawRow(GuiGraphics ctx, Font tr, List<String> row, int x, int y, int mx, int my, String hovered) {
        for (int i = 0; i < row.size(); i++) {
            int cx = x + i * CELL;
            boolean h = mx >= cx && mx < cx + CELL && my >= y && my < y + CELL;
            if (h) {
                ctx.fill(cx, y, cx + CELL, y + CELL, 0x60FFFFFF);
                hovered = row.get(i);
            }
            String s = row.get(i);
            ctx.drawString(tr, s, cx + (CELL - tr.width(s)) / 2, y + 2, 0xFFFFFFFF, false);
        }
        return hovered;
    }

    /** The emoji under the mouse in the open grid, or null. */
    private static String emojiAt(int width, int height, double mx, double my) {
        ChatEmoji e = ChatEmoji.active();
        if (e == null) return null;
        List<String> recents = topRow(e, activeQuery());
        int[] p = panel(width, height, recents.isEmpty() ? 0 : 1);
        int x = p[0] + PAD, y = p[1] + PAD + HEADER;
        if (mx < x || mx >= x + COLS * CELL) return null;
        int col = (int) ((mx - x) / CELL);
        if (!recents.isEmpty()) {
            if (my >= y && my < y + CELL) return col < recents.size() ? recents.get(col) : null;
            y += CELL + 3;
        }
        if (my < y) return null;
        int index = (int) ((my - y) / CELL) * COLS + col;
        List<String> all = gridEmoji(e);
        return index >= 0 && index < all.size() ? all.get(index) : null;
    }

    // ------------------------------------------------------------------ clicks

    /**
     * A left click in the chat screen: true when Evade's tabs, emoji button or grid took it. A picked emoji is
     * written into {@code field} at the cursor.
     */
    public static boolean click(Font tr, EditBox field, int width, int height, double mx, double my) {
        if (pickerShown()) {
            int[] b = button(width, height);
            if (mx >= b[0] && mx < b[2] && my >= b[1] && my < b[3]) {
                pickerOpen = !pickerOpen;
                return true;
            }
            if (pickerOpen()) {
                ChatEmoji e = ChatEmoji.active();
                String q = activeQuery();
                int[] p = panel(width, height, topRow(e, q).isEmpty() ? 0 : 1);
                if (mx >= p[0] && mx < p[2] && my >= p[1] && my < p[3]) {
                    String picked = emojiAt(width, height, mx, my);
                    if (picked != null && field != null && field.getValue().length() + picked.length() <= 256) {
                        if (q != null) {
                            // The typed ":fi" makes way for the emoji.
                            String v = field.getValue();
                            int cur = Math.min(v.length(), field.getCursorPosition()), from = Math.max(0, cur - q.length() - 1);
                            field.setValue(v.substring(0, from) + picked + v.substring(cur));
                            field.moveCursorTo(from + picked.length(), false);
                        } else {
                            field.insertText(picked);
                        }
                        e.used(picked);
                    }
                    return true;
                }
                pickerOpen = false;
                if (q != null) dismissed = q;
            }
        }
        ChatTabs tabs = ChatTabs.active();
        if (tabs != null) {
            for (Chip c : chips(tr, height)) {
                if (c.has(mx, my)) {
                    tabs.select(c.tab());
                    Minecraft.getInstance().getSoundManager().play(
                            net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0f));
                    return true;
                }
            }
        }
        return false;
    }

    /** Escape with the grid open closes just the grid. */
    public static boolean escape() {
        if (searching()) { dismissed = query(); pickerOpen = false; return true; }
        if (!pickerOpen) return false;
        pickerOpen = false;
        return true;
    }

    /** Tests: the middle of the grid's first cell below the top row, in screen px. */
    public static int[] firstCellForTest(int width, int height) {
        ChatEmoji e = ChatEmoji.active();
        List<String> top = topRow(e, activeQuery());
        int[] p = panel(width, height, top.isEmpty() ? 0 : 1);
        int y = p[1] + PAD + HEADER + (top.isEmpty() ? 0 : CELL + 3);
        return new int[]{p[0] + PAD + CELL / 2, y + CELL / 2};
    }

    /** A right click in the open grid adds the emoji under it to the favourites (or takes it out). */
    public static boolean rightClick(int width, int height, double mx, double my) {
        if (!pickerShown() || !pickerOpen()) return false;
        String at = emojiAt(width, height, mx, my);
        if (at == null) return false;
        ChatEmoji.active().toggleFavourite(at);
        return true;
    }
}

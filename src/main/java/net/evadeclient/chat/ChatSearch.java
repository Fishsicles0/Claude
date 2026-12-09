package net.evadeclient.chat;

import net.evadeclient.util.Theme;
import net.minecraft.client.GuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import java.util.Locale;

/**
 * Chat search: Ctrl+F in the open chat box turns the box into a search field. Chat then shows only the lines that
 * contain what you type (any case, with the selected chat tab still applied); Ctrl+F or Esc goes back to your message
 * as you left it, with every line shown again. Local only: nothing is sent, and Enter never sends while searching.
 */
public final class ChatSearch {
    private ChatSearch() {}

    private static boolean active;
    private static String query = "";
    private static String draft = "";
    /** Lines shown by the last re-wrap (counted while the filter runs). */
    private static int shown;

    public static boolean active() { return active; }
    public static String query() { return query; }
    public static int shown() { return shown; }

    /** Whether a search hides some lines (so a deleted message re-wraps the whole chat, like a chat tab). */
    public static boolean filtering() { return active && !query.isEmpty(); }

    /** Ctrl+F: start searching (the box empties, your message is kept) or stop (the message comes back). */
    public static void toggle(EditBox input) {
        if (active) { stop(input); return; }
        active = true;
        query = "";
        draft = input == null ? "" : input.getValue();
        if (input != null) input.setValue("");
        refresh();
    }

    /** Back to the message you were typing, every line shown. */
    public static void stop(EditBox input) {
        if (!active) return;
        active = false;
        query = "";
        if (input != null) { input.setValue(draft); input.moveCursorToEnd(false); }
        draft = "";
        refresh();
    }

    /** The chat box closed: searching ends (the half-typed message goes, as vanilla does on close). */
    public static void reset() {
        if (!active) return;
        active = false;
        query = "";
        draft = "";
        refresh();
    }

    /** From the chat box as its text changes. */
    public static void onEdited(String text) {
        if (!active) return;
        String q = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        if (q.equals(query)) return;
        query = q;
        refresh();
    }

    /** Whether a stored line contains the search (always, when not searching). Counts the lines shown. */
    public static boolean matches(GuiMessage line) {
        if (!filtering()) return true;
        boolean ok = line != null && ChatLines.plain(line).toLowerCase(Locale.ROOT).contains(query);
        if (ok) shown++;
        return ok;
    }

    private static void refresh() {
        shown = 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui != null) mc.gui.getChat().rescaleChat();
    }

    /** The search chip above the right end of the chat box: what's searched and how many lines match. */
    public static void render(GuiGraphics ctx, Font tr, int width, int height) {
        if (!active) return;
        String text = query.isEmpty() ? "Search chat: type to filter · Esc to go back"
                : (shown == 0 ? "No messages match" : shown == 1 ? "1 message matches" : shown + " messages match") + " · Esc to go back";
        int w = tr.width(text) + 8, x2 = width - 2, x1 = x2 - w, y1 = height - 27, y2 = height - 16;
        ctx.fill(x1, y1, x2, y2, query.isEmpty() || shown > 0 ? Theme.RED : 0xE0303038);
        ctx.drawString(tr, text, x1 + 4, y1 + 2, 0xFFFFFFFF, false);
    }
}

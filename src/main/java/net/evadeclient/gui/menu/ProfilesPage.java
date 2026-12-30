package net.evadeclient.gui.menu;

import net.evadeclient.EvadeClient;
import net.evadeclient.gui.kit.Badge;
import net.evadeclient.gui.kit.Button;
import net.evadeclient.gui.kit.Kit;
import net.evadeclient.gui.kit.Paint;
import net.evadeclient.gui.kit.SearchField;
import net.evadeclient.util.Icons;
import net.evadeclient.util.Notifications;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.minecraft.client.Minecraft;
import java.util.List;

/**
 * Profiles: each one remembers its mods, settings, keybinds and HUD layout. A name field with Import and Create
 * (the page's one primary action) in the header, then a card per profile with a thumbnail of its HUD layout and a
 * one-line summary of what it holds: the active one is raised and
 * an ACTIVE badge; the others get Use. Copy code shares a profile, the server button links it to the server you are
 * on (it loads there by itself), and delete asks twice.
 */
public final class ProfilesPage {
    public static final String FIELD = "profileName";
    private static final int ROW_H = 60, GAP = 6, THUMB_W = 64, THUMB_H = 36;

    private final MenuHost host;
    private String pendingDelete;
    private double pendingAt;

    public ProfilesPage(MenuHost host) { this.host = host; }

    /** Showing the settings history of the active profile instead of the list of profiles. */
    private boolean history;
    /** Comparing the active profile with this one (null: not comparing). */
    private String compareWith;
    private List<net.evadeclient.config.SettingsHistory.Change> compared = List.of();
    private long comparedAt;
    private static final int HROW_H = 40;

    public void reset() {
        SearchField.set(host.kit(), FIELD, "");
        pendingDelete = null;
        history = false;
        compareWith = null;
    }

    /** Compare the active profile with {@code name} (null: back to the list); for the menu and tests. */
    public void compare(String name) {
        if (name != null && EvadeClient.config != null) EvadeClient.config.save();
        compareWith = name;
        comparedAt = 0;
        host.scroll().clamp(0, 1);
    }
    /** Tests: the next Profiles page drawn opens comparing with this profile. */
    public static String compareNext;

    /** The name field never gets narrower than this. */
    private static final int FIELD_MIN = 96;

    /** Open (or close) the settings history; for the menu and tests. */
    public void showHistory(boolean on) {
        // Most changes are saved when the menu closes: save now so the ones made since it opened are listed too.
        if (on && !history && EvadeClient.config != null) EvadeClient.config.save();
        history = on;
        host.scroll().clamp(0, 1);
    }
    public boolean showingHistory() { return history; }
    /** Tests: the next Profiles page drawn opens on the settings history. */
    public static boolean openHistoryNext;

    public void render(Kit k) {
        var profiles = EvadeClient.profiles;
        if (profiles == null) return;
        if (openHistoryNext) { openHistoryNext = false; showHistory(true); }
        if (compareNext != null) { compare(compareNext); compareNext = null; }
        if (compareWith != null) { renderCompare(k); return; }
        if (history) { renderHistory(k); return; }
        if (pendingDelete != null && host.now() - pendingAt > 3000) pendingDelete = null;
        int cx = host.cx(), cw = host.cw(), top = host.top(), cy = host.cy() - 30, ch = host.ch() + 30 - 18;
        List<String> list = profiles.list();
        String active = profiles.active();
        MenuScroll scroll = host.scroll();
        scroll.clamp((list.size() + 1) * (ROW_H + GAP) + 18 + starterHeight(list), ch);
        int si = scroll.px();
        k.ctx.enableScissor(cx - 12, cy, cx + cw + 12, cy + ch);
        scroll.push(k.ctx);
        try {
            for (int i = 0; i < list.size(); i++) {
                int y = cy + i * (ROW_H + GAP) - si;
                if (y + ROW_H < cy || y > cy + ch) continue;
                row(k, list.get(i), list.get(i).equals(active), list.size(), cx, y, cw);
            }
            int dy = cy + list.size() * (ROW_H + GAP) - si;
            dropZone(k, cx, dy, cw);
            starters(k, cx, dy + ROW_H + 18 + 16, cw, list);
        } finally {
            scroll.pop(k.ctx);
            k.ctx.disableScissor();
        }
        scroll.chrome(k, "profbar", cx - 12, cy, cx + cw, cy + ch);
        k.barrier("prof#top", cx - 12, top, cx + cw + 20, cy, null);
        k.text(host.fit("Each profile remembers its mods, settings, keybinds and HUD layout. Copy a code to share one; Import adds a copied code.",
                Role.SMALL, cw), cx, cy + ch + 6, Tokens.N700, Role.SMALL);

        // Header: title and count, then the name field, Import and Create.
        int right = host.headerRight();
        int cwid = Button.width(k, "Create", Button.Size.MD, "plus", false);
        Button.draw(k, "create", right - cwid, top + 4, cwid, Button.Size.MD, Button.Variant.PRIMARY, "Create", "plus", true, this::create);
        int iw = Button.width(k, "Import", Button.Size.MD, null, false);
        Button.draw(k, "import", right - cwid - 6 - iw, top + 4, iw, Button.Size.MD, Button.Variant.SECONDARY, "Import", null, true, () -> {
            profiles.importAny(Minecraft.getInstance().keyboardHandler.getClipboard());
        });
        k.tooltip("import", "Import a loadout code", "Copy a code someone shared, then click Import", right - cwid - 6 - iw, top + 4, right - cwid - 6, top + 28);
        // On a small window the name field shrinks first, then History keeps only its clock, then the title shortens.
        int hw = Button.width(k, "History", Button.Size.MD, "hub:clock", false), titleW = k.width("Loadout Profiles", Role.HEADLINE);
        int room = right - cwid - 6 - iw - 6 - 6 - (cx + titleW + 10 + Badge.width(k, String.valueOf(list.size())) + 14);
        boolean clockOnly = room - hw < FIELD_MIN;
        if (clockOnly) hw = 24;
        int fw = Math.max(FIELD_MIN, Math.min(200, room - hw)), hx = right - cwid - 6 - iw - 6 - hw, fx = hx - 6 - fw;
        if (clockOnly) Button.icon(k, "prof#history", hx, top + 4, hw, "hub:clock", null, true, () -> showHistory(true));
        else Button.draw(k, "prof#history", hx, top + 4, hw, Button.Size.MD, Button.Variant.GHOST, "History", "hub:clock", true, () -> showHistory(true));
        k.tooltip("prof#history", "Settings history", "Every change you made, with Undo, and how this profile was at the start of each day",
                hx, top + 4, hx + hw, top + 28);
        SearchField.draw(k, FIELD, fx, top + 4, fw, "New profile name…", null, false);
        String title = k.ellipsize("Loadout Profiles", Role.HEADLINE, Math.max(40, fx - 14 - Badge.width(k, String.valueOf(list.size())) - 10 - cx));
        k.textCentredY(title, cx, top + 16, Tokens.N950, Role.HEADLINE);
        Badge.draw(k, cx + k.width(title, Role.HEADLINE) + 10, top + 10, String.valueOf(list.size()), Badge.Tone.NEUTRAL);
        Paint.fadeLine(k.ctx, cx - 8, cy - 7, cx + cw + 8, Theme.alpha(Tokens.LINE, 0.06f));
    }

    /**
     * The card after the profiles: a dashed drop zone that says what to do next. Clicking it imports a code from the
     * clipboard (or, with nothing copied, focuses the name field).
     */
    private void dropZone(Kit k, int x, int y, int w) {
        String id = "prof#drop";
        int h = ROW_H + 18;
        int st = k.state(id, x, y, x + w, y + h, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        if (hov > 0.01f) Paint.rect(k.ctx, x, y, x + w, y + h, Tokens.R_MD, Theme.alpha(Tokens.N200, 0.6f * hov));
        Paint.dashed(k.ctx, x, y, x + w, y + h, Theme.lerpColor(Tokens.N500, Tokens.N700, hov));
        float cy = y + h / 2f;
        Paint.circle(k.ctx, x + 30, cy, 28, Tokens.N200);
        Icons.draw(k.ctx, "plus", x + 22, Math.round(cy - 8), 16, Theme.lerpColor(Tokens.N700, Tokens.N950, hov));
        k.textCentredY("Paste a loadout code or create a profile", x + 56, cy - 6, Tokens.N900, Role.STRONG);
        k.textCentredY("A profile per way you play: PvP, building, a server. Codes come from Copy code.", x + 56, cy + 8, Tokens.N700, Role.SMALL);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_MD, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, () -> {
            var profiles = EvadeClient.profiles;
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (clip != null && !clip.isBlank()) {
                profiles.importAny(clip);
                return;
            }
            k.focus(FIELD, true);
        });
        k.tooltip(id, "Click to import a copied code", "With nothing copied, type a name above and press Create", x, y, x + w, y + h);
    }

    private static final int STARTER_H = 74;

    /** The ready-made section: its gap, its label and one row of cards. */
    private static int starterHeight(List<String> made) { return starters(made).isEmpty() ? 22 : 16 + 18 + STARTER_H + 8; }

    /** The ready-made profiles you don't have yet: once made they're in the list like any other. */
    private static List<net.evadeclient.gui.FirstRun.Starter> starters(List<String> made) {
        return net.evadeclient.gui.FirstRun.STARTERS.stream().filter(s -> !made.contains(s.profile())).toList();
    }

    /** One card for each ready-made profile you don't have yet: a click makes it and switches to it. */
    private void starters(Kit k, int x, int y, int w, List<String> made) {
        var all = starters(made);
        if (all.isEmpty()) return;
        k.textCentredY("Ready-made", x, y + 6, Tokens.N700, Role.LABEL);
        y += 18;
        int gap = 8, of = net.evadeclient.gui.FirstRun.STARTERS.size(), cw = (w - gap * (of - 1)) / of;
        for (int i = 0; i < all.size(); i++) {
            var s = all.get(i);
            int x1 = x + i * (cw + gap), x2 = x1 + cw, y2 = y + STARTER_H;
            String id = "prof#starter" + i;
            int st = k.state(id, x1, y, x2, y2, true);
            float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
            Paint.surface(k.ctx, x1, y, x2, y2, Tokens.R_MD, Tokens.E2.withFill(Theme.lerpColor(Tokens.N200, Tokens.N250, hov)), 0, Float.NaN);
            k.textCentredY(host.fit(s.label(), Role.STRONG, cw - 24), x1 + 12, y + 15, Tokens.N950, Role.STRONG);
            var lines = k.wrap(s.blurb(), Role.SMALL, cw - 24, 2);
            for (int l = 0; l < Math.min(2, lines.size()); l++) k.textCentredY(lines.get(l), x1 + 12, y + 30 + l * 11, Tokens.N700, Role.SMALL);
            k.textCentredY("Use it", x1 + 12, y + 61, Theme.lerpColor(Tokens.N800, Tokens.N950, hov), Role.LABEL);
            if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x1, y, x2, y2, Tokens.R_MD, Tokens.FOCUS_RING);
            k.hit(id, x1, y, x2, y2, () -> {
                if (net.evadeclient.gui.FirstRun.use(s))
                    net.evadeclient.util.Notifications.push("Loadout profile", net.evadeclient.util.Lang.fmt("{0} is on. Your other profiles are unchanged.", s.label()), true);
            });
        }
    }

    /** Create a profile from the field (or "Profile N" when it is blank) and switch to it. */
    public void create() {
        var profiles = EvadeClient.profiles;
        if (profiles == null) return;
        String typed = SearchField.text(host.kit(), FIELD);
        String clean = net.evadeclient.config.ProfileManager.sanitize(typed);
        String name = clean;
        if (name.isEmpty()) {
            int n = profiles.list().size() + 1;
            while (profiles.exists("Profile " + n)) n++;
            name = "Profile " + n;
        }
        if (profiles.create(name)) {
            SearchField.set(host.kit(), FIELD, "");
            host.kit().focus(null, false);
            Notifications.push("Profile created", net.evadeclient.util.Lang.fmt("{0} is now active", name), true);
        } else if (!clean.isEmpty()) {
            Notifications.push("Name taken", "There’s already a profile called " + name, false);
        }
    }

    private static String currentServer() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isLocalServer() || mc.getCurrentServer() == null) return null;
        return mc.getCurrentServer().ip;
    }

    private void row(Kit k, String name, boolean active, int total, int x, int y, int w) {
        var profiles = EvadeClient.profiles;
        String id = "prof:" + name;
        int st = k.state(id, x, y, x + w, y + ROW_H, true);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        float act = k.anim(id + "#a", active ? 1f : 0f);
        Paint.surface(k.ctx, x, y, x + w, y + ROW_H, Tokens.R_MD, Tokens.E2.noAmbient().withFill(Theme.lerpColor(Tokens.N200, Tokens.N250, hov)), hov, k.mx - x);
        if (act > 0.01f) {
            // The active one is the raised plate, like the selected tab in the sidebar.
            Paint.rect(k.ctx, x, y, x + w, y + ROW_H, Tokens.R_MD, Theme.alpha(Tokens.N300, act));
            Paint.ring(k.ctx, x, y, x + w, y + ROW_H, Tokens.R_MD, Theme.alpha(Tokens.LINE, 0.16f * act), 1);
        }
        k.hit(id, x, y, x + w, y + ROW_H, (b, mx, my) -> { }, false);
        float cy = y + ROW_H / 2f;
        ProfileSummary.Info info = ProfileSummary.of(name);
        thumbnail(k, info, x + 14, Math.round(cy - THUMB_H / 2f), active);
        int right = x + w - 12;
        // Right to left: Use (or the ACTIVE badge), delete, copy code, the server link.
        if (active) {
            int bw = Badge.width(k, "In use");
            Badge.draw(k, right - bw, Math.round(cy - Badge.H / 2f), "In use", Badge.Tone.NEUTRAL);
            right -= bw + 8;
        } else {
            int uw = Button.draw(k, id + "#use", right - 52, Math.round(cy - 12), 52, Button.Size.MD, Button.Variant.SECONDARY, "Use", null, true,
                    () -> profiles.switchTo(name));
            right -= uw + 6;
        }
        if (!active && total > 1) {
            boolean confirm = name.equals(pendingDelete);
            if (confirm) {
                int dw = Button.width(k, "Delete?", Button.Size.MD, null, false);
                Button.draw(k, id + "#del", right - dw, Math.round(cy - 12), dw, Button.Size.MD, Button.Variant.DANGER, "Delete?", null, true, () -> {
                    if (profiles.delete(name)) Notifications.push("Profile deleted", name, true);
                    pendingDelete = null;
                });
                k.tooltip(id + "#del", "Click again to delete " + name, null, right - dw, Math.round(cy - 12), right, Math.round(cy + 12));
                right -= dw + 6;
            } else {
                Button.icon(k, id + "#del", right - 24, Math.round(cy - 12), 24, "close", "Delete " + name, true, () -> {
                    pendingDelete = name;
                    pendingAt = host.now();
                });
                right -= 30;
            }
        }
        if (!active) {
            int cmw = Button.width(k, "Compare", Button.Size.MD, null, false);
            Button.draw(k, id + "#cmp", right - cmw, Math.round(cy - 12), cmw, Button.Size.MD, Button.Variant.GHOST, "Compare", null, true, () -> compare(name));
            k.tooltip(id + "#cmp", net.evadeclient.util.Lang.fmt("What {0} does differently", name), "Take any of its settings into the profile you're using",
                    right - cmw, Math.round(cy - 12), right, Math.round(cy + 12));
            right -= cmw + 6;
        }
        int cpw = Button.width(k, "Copy code", Button.Size.MD, null, false);
        Button.draw(k, id + "#copy", right - cpw, Math.round(cy - 12), cpw, Button.Size.MD, Button.Variant.GHOST, "Copy code", null, true, () -> {
            String code = profiles.loadoutCode(name);
            if (code != null) {
                Minecraft.getInstance().keyboardHandler.setClipboard(code);
                Notifications.push("Loadout code copied", "HUD, mod settings and your look. Anyone can paste it into Import.", true);
            }
        });
        right -= cpw + 6;
        String srv = currentServer();
        if (srv != null) {
            boolean linked = profiles.isLinked(name, srv);
            String label = linked ? "Linked here" : "Use on this server";
            int lw = Button.width(k, label, Button.Size.MD, linked ? "check" : "server", false);
            Button.draw(k, id + "#srv", right - lw, Math.round(cy - 12), lw, Button.Size.MD, Button.Variant.GHOST, label, linked ? "check" : "server", true, () -> {
                boolean on = profiles.toggleServer(name, srv);
                Notifications.push("Profile", on ? net.evadeclient.util.Lang.fmt("{0} will load on this server", name) : "Unlinked from this server", true);
            });
            right -= lw + 6;
        }
        int tx = x + 14 + THUMB_W + 12, tw = right - tx - 8;
        List<String> servers = profiles.serversFor(name);
        // The name, then a one-line summary of what the profile holds, then (if linked) where it loads by itself.
        String summary = info == null ? null : info.line();
        String where = null;
        if (!servers.isEmpty()) {
            // Streamer Mode's Hide Server Address: a count, not the addresses.
            String at = net.evadeclient.module.misc.StreamerMode.hidesServerAddress()
                    ? servers.size() + (servers.size() == 1 ? " server" : " servers") : String.join(", ", servers);
            where = net.evadeclient.util.Lang.fmt("Loads on {0}", at);
        }
        int lines = 1 + (summary != null ? 1 : 0) + (where != null ? 1 : 0);
        float ly = cy - (lines - 1) * 6.5f;
        k.textCentredY(host.fit(name, Role.STRONG, tw), tx, ly, Tokens.N950, Role.STRONG);
        if (summary != null) { ly += 13; k.textCentredY(host.fit(summary, Role.SMALL, tw), tx, ly, Tokens.N700, Role.SMALL); }
        if (where != null) { ly += 13; k.textCentredY(host.fit(where, Role.SMALL, tw), tx, ly, Tokens.N700, Role.SMALL); }
    }

    // ------------------------------------------------------------------ compare

    /** Everything that differs between the active profile and {@link #compareWith}, re-read once a second. */
    private List<net.evadeclient.config.SettingsHistory.Change> compared() {
        long now = System.currentTimeMillis();
        if (comparedAt != 0 && now - comparedAt < 1000) return compared;
        comparedAt = now;
        try {
            String theirs = java.nio.file.Files.readString(EvadeClient.profiles.file(compareWith), java.nio.charset.StandardCharsets.UTF_8);
            compared = net.evadeclient.config.SettingsHistory.compare(EvadeClient.config.current(), theirs);
        } catch (Exception e) {
            compared = List.of();
        }
        return compared;
    }

    /**
     * The active profile beside another: every setting, keybind, switch and widget spot that differs, yours on the
     * left and theirs on the right, each with Take (copies theirs into yours; Settings history can undo it).
     */
    private void renderCompare(Kit k) {
        var profiles = EvadeClient.profiles;
        String mine = profiles.active();
        if (!profiles.exists(compareWith) || compareWith.equals(mine)) { compareWith = null; return; }
        int cx = host.cx(), cw = host.cw(), top = host.top(), cy = host.cy() - 30, ch = host.ch() + 30 - 18;
        var diffs = compared();
        int colA = cx + cw / 2 - 40, colB = cx + cw / 2 + 60;
        k.textCentredY(host.fit(mine, Role.LABEL, 90), colA, cy + 10, Tokens.N800, Role.LABEL);
        k.textCentredY(host.fit(compareWith, Role.LABEL, 90), colB, cy + 10, Tokens.N800, Role.LABEL);
        k.textCentredY(diffs.isEmpty() ? "No differences" : diffs.size() == 1 ? "1 difference" : net.evadeclient.util.Lang.fmt("{0} differences", diffs.size()), cx, cy + 10, Tokens.N800, Role.LABEL);
        int ly = cy + 24, lh = ch - 24;
        MenuScroll scroll = host.scroll();
        scroll.clamp(Math.max(1, diffs.size()) * (HROW_H + 4) + 20, lh);
        int si = scroll.px();
        k.ctx.enableScissor(cx - 12, ly, cx + cw + 12, ly + lh);
        scroll.push(k.ctx);
        try {
            if (diffs.isEmpty()) k.textCentredY("These two profiles are set up the same.", cx + 4, ly + 20 - si, Tokens.N700, Role.BODY);
            for (int i = 0; i < diffs.size(); i++) {
                int y = ly + i * (HROW_H + 4) - si;
                if (y + HROW_H < ly || y > ly + lh) continue;
                compareRow(k, diffs.get(i), i, cx, y, cw, colA, colB);
            }
        } finally {
            scroll.pop(k.ctx);
            k.ctx.disableScissor();
        }
        scroll.chrome(k, "cmpbar", cx - 12, ly, cx + cw, ly + lh);
        k.barrier("cmp#top", cx - 12, top, cx + cw + 20, cy, null);
        k.text(host.fit("Take copies that one setting into the profile you're using. Profiles > History can undo it.", Role.SMALL, cw), cx, cy + ch + 6, Tokens.N700, Role.SMALL);
        k.textCentredY("Compare profiles", cx, top + 16, Tokens.N950, Role.HEADLINE);
        int right = host.headerRight();
        int bw = Button.width(k, "Profiles", Button.Size.MD, "chevron_l", false);
        Button.draw(k, "cmp#back", right - bw, top + 4, bw, Button.Size.MD, Button.Variant.SECONDARY, "Profiles", "chevron_l", true, () -> compare(null));
        Paint.fadeLine(k.ctx, cx - 8, cy - 7, cx + cw + 8, Theme.alpha(Tokens.LINE, 0.06f));
    }

    private void compareRow(Kit k, net.evadeclient.config.SettingsHistory.Change c, int index, int x, int y, int w, int colA, int colB) {
        String id = "cmp:" + index + ":" + c.module() + ":" + c.field();
        int st = k.state(id, x, y, x + w, y + HROW_H, false);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        Paint.rect(k.ctx, x, y, x + w, y + HROW_H, Tokens.R_MD, Theme.lerpColor(Tokens.N200, Tokens.N250, hov));
        float cy = y + HROW_H / 2f;
        int tw = Button.width(k, "Take", Button.Size.SM, null, false);
        Button.draw(k, id + "#take", x + w - 10 - tw, Math.round(cy - 10), tw, Button.Size.SM, Button.Variant.SECONDARY, "Take", null, true, () -> {
            if (EvadeClient.config.take(c)) {
                comparedAt = 0;
                Notifications.push("Setting taken", c.module() + " · " + net.evadeclient.util.Lang.tr(c.label()) + ": " + c.afterText(), true);
            } else Notifications.push("Compare", "That setting no longer exists", false);
        });
        k.textCentredY(host.fit(net.evadeclient.util.Lang.tr(c.module()), Role.STRONG, colA - x - 20), x + 12, cy - 6.5f, Tokens.N950, Role.STRONG);
        k.textCentredY(host.fit(net.evadeclient.util.Lang.tr(c.label()), Role.SMALL, colA - x - 20), x + 12, cy + 6.5f, Tokens.N700, Role.SMALL);
        k.textCentredY(host.fit(c.beforeText(), Role.BODY, colB - colA - 12), colA, cy, Tokens.N900, Role.BODY);
        k.textCentredY(host.fit(c.afterText(), Role.BODY, x + w - 20 - tw - colB), colB, cy, Tokens.A300, Role.BODY);
    }

    // ------------------------------------------------------------------ settings history

    /**
     * The active profile's settings history: a strip of start-of-day copies to go back to, then every change, newest
     * first, each with what it was before and Undo. Only the newest change to a setting can be undone on its own (an
     * older one would also undo the newer one), so older rows say so instead.
     */
    private void renderHistory(Kit k) {
        var cfg = EvadeClient.config;
        var profiles = EvadeClient.profiles;
        String profile = profiles.active();
        int cx = host.cx(), cw = host.cw(), top = host.top(), cy = host.cy() - 30, ch = host.ch() + 30 - 18;
        var changes = cfg.history.changes(profile);
        var days = cfg.history.snapshots(profile);

        // Restore strip: "Go back to" and a chip per copy.
        int sy = cy;
        k.textCentredY("Go back to", cx, sy + 12, Tokens.N800, Role.LABEL);
        int bx = cx + k.width("Go back to", Role.LABEL) + 10;
        if (days.isEmpty()) {
            k.textCentredY("A copy is kept at the start of each day you change something.", bx, sy + 12, Tokens.N700, Role.SMALL);
        }
        for (int i = 0; i < days.size() && i < 6; i++) {
            var d = days.get(i);
            String label = net.evadeclient.config.SettingsHistory.label(d);
            int w = Button.width(k, label, Button.Size.SM, d.beforeRestore() ? "reset" : null, false);
            if (bx + w > cx + cw) break;
            Button.draw(k, "hist#day:" + d.id(), bx, sy + 2, w, Button.Size.SM, d.beforeRestore() ? Button.Variant.GHOST : Button.Variant.SECONDARY,
                    label, d.beforeRestore() ? "reset" : null, true, () -> {
                        if (cfg.restore(d)) Notifications.push("Settings restored",
                                net.evadeclient.util.Lang.fmt("{0} is back to: {1}. Before last restore undoes it.", profile, net.evadeclient.util.Lang.tr(label)), true);
                        else Notifications.push("Settings history", "Couldn't read that copy", false);
                    });
            k.tooltip("hist#day:" + d.id(), d.beforeRestore() ? "Undo the last restore" : "Put every setting back to how it was then",
                    net.evadeclient.util.Lang.fmt("Mods, settings, keybinds and HUD layout of {0}", profile), bx, sy + 2, bx + w, sy + 22);
            bx += w + 6;
        }

        int ly = cy + 32, lh = ch - 32;
        Paint.fadeLine(k.ctx, cx - 8, ly - 5, cx + cw + 8, Theme.alpha(Tokens.LINE, 0.06f));
        MenuScroll scroll = host.scroll();
        scroll.clamp(Math.max(1, changes.size()) * (HROW_H + 4) + 20, lh);
        int si = scroll.px();
        k.ctx.enableScissor(cx - 12, ly, cx + cw + 12, ly + lh);
        scroll.push(k.ctx);
        try {
            if (changes.isEmpty()) {
                k.textCentredY("No changes yet. Anything you change from now on is listed here, with Undo.", cx + 4, ly + 20 - si, Tokens.N700, Role.BODY);
            }
            for (int i = 0; i < changes.size(); i++) {
                int y = ly + i * (HROW_H + 4) - si;
                if (y + HROW_H < ly || y > ly + lh) continue;
                historyRow(k, changes.get(i), i, cx, y, cw);
            }
        } finally {
            scroll.pop(k.ctx);
            k.ctx.disableScissor();
        }
        scroll.chrome(k, "histbar", cx - 12, ly, cx + cw, ly + lh);
        k.barrier("hist#top", cx - 12, top, cx + cw + 20, cy, null);
        k.text(host.fit("Kept on this PC: the last 300 changes and 14 days. Switching profiles or importing isn't listed as a change.",
                Role.SMALL, cw), cx, cy + ch + 6, Tokens.N700, Role.SMALL);

        k.textCentredY("Settings history", cx, top + 16, Tokens.N950, Role.HEADLINE);
        Badge.draw(k, cx + k.width("Settings history", Role.HEADLINE) + 10, top + 10, profile, Badge.Tone.NEUTRAL);
        int right = host.headerRight();
        int bw = Button.width(k, "Profiles", Button.Size.MD, "chevron_l", false);
        Button.draw(k, "hist#back", right - bw, top + 4, bw, Button.Size.MD, Button.Variant.SECONDARY, "Profiles", "chevron_l", true, () -> showHistory(false));
        Paint.fadeLine(k.ctx, cx - 8, cy - 7, cx + cw + 8, Theme.alpha(Tokens.LINE, 0.06f));
    }

    private void historyRow(Kit k, net.evadeclient.config.SettingsHistory.Change c, int index, int x, int y, int w) {
        var cfg = EvadeClient.config;
        String id = "hist:" + index + ":" + c.at();
        int st = k.state(id, x, y, x + w, y + HROW_H, false);
        float hov = k.anim(id + "#h", (st & Kit.HOVER) != 0 ? 1f : 0f);
        Paint.rect(k.ctx, x, y, x + w, y + HROW_H, Tokens.R_MD, Theme.lerpColor(Tokens.N200, Tokens.N250, hov));
        float cy = y + HROW_H / 2f;
        int right = x + w - 10;
        boolean latest = cfg.history.latest(c);
        if (latest) {
            int uw = Button.width(k, "Undo", Button.Size.SM, "reset", false);
            Button.draw(k, id + "#undo", right - uw, Math.round(cy - 10), uw, Button.Size.SM, Button.Variant.SECONDARY, "Undo", "reset", true, () -> {
                if (cfg.undo(c)) Notifications.push("Change undone", c.module() + " · " + c.label() + ": " + c.beforeText(), true);
                else Notifications.push("Settings history", "That setting no longer exists", false);
            });
            right -= uw + 10;
        } else {
            String later = "Changed again later";
            k.textCentredY(later, right - k.width(later, Role.SMALL), cy, Tokens.N700, Role.SMALL);
            right -= k.width(later, Role.SMALL) + 10;
        }
        String when = net.evadeclient.config.SettingsHistory.ago(c.at());
        k.textCentredY(when, right - k.width(when, Role.SMALL), cy, Tokens.N700, Role.SMALL);
        right -= k.width(when, Role.SMALL) + 12;
        int tx = x + 12, tw = right - tx;
        k.textCentredY(host.fit(net.evadeclient.util.Lang.tr(c.module()) + "  ·  " + net.evadeclient.util.Lang.tr(c.label()), Role.STRONG, tw), tx, cy - 6.5f, Tokens.N950, Role.STRONG);
        String from = c.beforeText(), to = c.afterText();
        int fx = tx;
        String a = host.fit(from, Role.SMALL, tw / 2 - 12);
        k.textCentredY(a, fx, cy + 6.5f, Tokens.N700, Role.SMALL);
        fx += k.width(a, Role.SMALL) + 6;
        k.textCentredY("→", fx, cy + 6.5f, Tokens.N700, Role.SMALL);
        fx += k.width("→", Role.SMALL) + 6;
        k.textCentredY(host.fit(to, Role.SMALL, Math.max(10, tx + tw - fx)), fx, cy + 6.5f, Tokens.A300, Role.SMALL);
    }

    /**
     * The profile's thumbnail: a little screen (16:9) with its HUD widgets where the profile puts them, so two
     * profiles tell apart at a glance. A profile with no HUD shows the profile glyph instead.
     */
    private static void thumbnail(Kit k, ProfileSummary.Info info, int x, int y, boolean active) {
        Paint.rect(k.ctx, x, y, x + THUMB_W, y + THUMB_H, Tokens.R_XS + 1, Tokens.N150);
        // A faint horizon so it reads as a game screen, not an empty box.
        Paint.rect(k.ctx, x + 1, y + THUMB_H * 0.58f, x + THUMB_W - 1, y + THUMB_H - 1, Tokens.R_XS, Theme.alpha(Tokens.LINE, 0.035f));
        Paint.ring(k.ctx, x, y, x + THUMB_W, y + THUMB_H, Tokens.R_XS + 1, active ? Theme.alpha(Tokens.LINE, 0.30f) : Theme.alpha(Tokens.LINE, 0.10f), 1);
        if (info == null || info.boxes().isEmpty()) {
            Icons.draw(k.ctx, "profiles", x + (THUMB_W - 14) / 2, y + (THUMB_H - 14) / 2, 14, active ? Tokens.N950 : Tokens.N700);
            return;
        }
        int ix = x + 2, iy = y + 2, iw = THUMB_W - 4, ih = THUMB_H - 4;
        for (ProfileSummary.Box b : info.boxes()) {
            float x1 = ix + b.x1() * iw, y1 = iy + b.y1() * ih;
            float x2 = Math.max(x1 + 2, ix + b.x2() * iw), y2 = Math.max(y1 + 1.5f, iy + b.y2() * ih);
            Paint.rect(k.ctx, x1, y1, x2, y2, 0.75f, active ? Theme.alpha(Tokens.N900, 0.85f) : Theme.alpha(Tokens.N800, 0.7f));
        }
    }
}

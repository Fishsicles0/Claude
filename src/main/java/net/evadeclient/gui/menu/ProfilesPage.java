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
 * one-line summary of what it holds: the active one carries an accent edge and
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

    public void reset() {
        SearchField.set(host.kit(), FIELD, "");
        pendingDelete = null;
    }

    public void render(Kit k) {
        var profiles = EvadeClient.profiles;
        if (profiles == null) return;
        if (pendingDelete != null && host.now() - pendingAt > 3000) pendingDelete = null;
        int cx = host.cx(), cw = host.cw(), top = host.top(), cy = host.cy() - 30, ch = host.ch() + 30 - 18;
        List<String> list = profiles.list();
        String active = profiles.active();
        MenuScroll scroll = host.scroll();
        scroll.clamp((list.size() + 1) * (ROW_H + GAP) + 40, ch);
        int si = scroll.px();
        k.ctx.enableScissor(cx - 12, cy, cx + cw + 12, cy + ch);
        scroll.push(k.ctx);
        try {
            for (int i = 0; i < list.size(); i++) {
                int y = cy + i * (ROW_H + GAP) - si;
                if (y + ROW_H < cy || y > cy + ch) continue;
                row(k, list.get(i), list.get(i).equals(active), list.size(), cx, y, cw);
            }
            dropZone(k, cx, cy + list.size() * (ROW_H + GAP) - si, cw);
        } finally {
            scroll.pop(k.ctx);
            k.ctx.disableScissor();
        }
        scroll.chrome(k, "profbar", cx - 12, cy, cx + cw, cy + ch);
        k.barrier("prof#top", cx - 12, top, cx + cw + 20, cy, null);
        k.text(host.fit("Each profile remembers its mods, settings, keybinds and HUD layout. Copy a code to share one; Import adds a copied code.",
                Role.SMALL, cw), cx, cy + ch + 6, Tokens.N700, Role.SMALL);

        // Header: title and count, then the name field, Import and Create.
        k.textCentredY("Profiles", cx, top + 16, Tokens.N950, Role.HEADLINE);
        Badge.draw(k, cx + k.width("Profiles", Role.HEADLINE) + 10, top + 10, String.valueOf(list.size()), Badge.Tone.NEUTRAL);
        int right = host.headerRight();
        int cwid = Button.width(k, "Create", Button.Size.MD, "plus", false);
        Button.draw(k, "create", right - cwid, top + 4, cwid, Button.Size.MD, Button.Variant.PRIMARY, "Create", "plus", true, this::create);
        int iw = Button.width(k, "Import", Button.Size.MD, null, false);
        Button.draw(k, "import", right - cwid - 6 - iw, top + 4, iw, Button.Size.MD, Button.Variant.SECONDARY, "Import", null, true, () -> {
            var r = profiles.importProfile(Minecraft.getInstance().keyboardHandler.getClipboard());
            if (r.ok()) Notifications.push("Profile imported", net.evadeclient.util.Lang.fmt("{0} is ready to use", r.name()), true);
            else Notifications.push(r.error().title, r.error().detail, false);
        });
        k.tooltip("import", "Import a profile code", "Copy a code someone shared, then click Import", right - cwid - 6 - iw, top + 4, right - cwid - 6, top + 28);
        int fw = 220;
        SearchField.draw(k, FIELD, right - cwid - iw - 12 - fw, top + 4, fw, "New profile name…", null, false);
        Paint.fadeLine(k.ctx, cx - 8, cy - 7, cx + cw + 8, Theme.alpha(0xFFFFFFFF, 0.06f));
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
        k.textCentredY("Paste a profile code or create one", x + 56, cy - 6, Tokens.N900, Role.STRONG);
        k.textCentredY("A profile per way you play: PvP, building, a server. Codes come from Copy code.", x + 56, cy + 8, Tokens.N700, Role.SMALL);
        if ((st & Kit.FOCUSED) != 0) Paint.focusRing(k, x, y, x + w, y + h, Tokens.R_MD, Tokens.FOCUS_RING);
        k.hit(id, x, y, x + w, y + h, () -> {
            var profiles = EvadeClient.profiles;
            String clip = Minecraft.getInstance().keyboardHandler.getClipboard();
            if (clip != null && !clip.isBlank()) {
                var r = profiles.importProfile(clip);
                if (r.ok()) { Notifications.push("Profile imported", net.evadeclient.util.Lang.fmt("{0} is ready to use", r.name()), true); return; }
            }
            k.focus(FIELD, true);
        });
        k.tooltip(id, "Click to import a copied code", "With nothing copied, type a name above and press Create", x, y, x + w, y + h);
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
            Paint.hgradient(k.ctx, x, y, x + w, y + ROW_H, Tokens.R_MD, Theme.alpha(Tokens.ACCENT_SURFACE, 0.55f * act), Theme.alpha(Tokens.ACCENT_SURFACE, 0f));
            Paint.slant(k.ctx, x + 5, y + 12, x + 7, y + ROW_H - 12, Theme.alpha(Tokens.A500, act));
        }
        k.hit(id, x, y, x + w, y + ROW_H, (b, mx, my) -> { }, false);
        float cy = y + ROW_H / 2f;
        ProfileSummary.Info info = ProfileSummary.of(name);
        thumbnail(k, info, x + 14, Math.round(cy - THUMB_H / 2f), active);
        int right = x + w - 12;
        // Right to left: Use (or the ACTIVE badge), delete, copy code, the server link.
        if (active) {
            int bw = Badge.width(k, "ACTIVE");
            Badge.draw(k, right - bw, Math.round(cy - Badge.H / 2f), "ACTIVE", Badge.Tone.NEUTRAL);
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
        int cpw = Button.width(k, "Copy code", Button.Size.MD, null, false);
        Button.draw(k, id + "#copy", right - cpw, Math.round(cy - 12), cpw, Button.Size.MD, Button.Variant.GHOST, "Copy code", null, true, () -> {
            String code = profiles.shareCode(name);
            if (code != null) {
                Minecraft.getInstance().keyboardHandler.setClipboard(code);
                Notifications.push("Code copied", "Share it; anyone can paste it into Import", true);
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

    /**
     * The profile's thumbnail: a little screen (16:9) with its HUD widgets where the profile puts them, so two
     * profiles tell apart at a glance. A profile with no HUD shows the profile glyph instead.
     */
    private static void thumbnail(Kit k, ProfileSummary.Info info, int x, int y, boolean active) {
        Paint.rect(k.ctx, x, y, x + THUMB_W, y + THUMB_H, Tokens.R_XS + 1, Tokens.N150);
        // A faint horizon so it reads as a game screen, not an empty box.
        Paint.rect(k.ctx, x + 1, y + THUMB_H * 0.58f, x + THUMB_W - 1, y + THUMB_H - 1, Tokens.R_XS, Theme.alpha(0xFFFFFFFF, 0.035f));
        Paint.ring(k.ctx, x, y, x + THUMB_W, y + THUMB_H, Tokens.R_XS + 1, active ? Theme.alpha(Tokens.A500, 0.8f) : Theme.alpha(0xFFFFFFFF, 0.10f), 1);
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

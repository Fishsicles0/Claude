package net.evadeclient.gametest;

import net.evadeclient.EvadeClient;
import net.evadeclient.util.Tokens;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/**
 * The "best client in every category" rounds (Dec 2026): contrast floor, mod list filters, Basics / Advanced
 * settings, live slider preview, toasts at the bottom, profile cards. -Devade.bestonly=true runs only these.
 */
final class BestTest {
    private BestTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) { if (SoftChecks.recordFailure(what)) return; throw new AssertionError("FAILED: " + what); }
        EvadeClient.LOG.info("[gametest] PASS: {}", what);
    }

    static void run(ClientGameTestContext ctx, TestSingleplayerContext sp) {
        contrastFloor(ctx);
        listFilters(ctx);
    }



    /** The mod list's All / On / Off / Pinned filter shows exactly those mods. */
    private static void listFilters(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var menu = new net.evadeclient.gui.EvadeMenu();
            net.evadeclient.gui.EvadeMenu.openAllForTest();
            var zoom = EvadeClient.modules.get(net.evadeclient.module.mods.Zoom.class);
            boolean wasPinned = net.evadeclient.config.MenuState.isPinned(zoom);
            net.evadeclient.config.MenuState.setPinned(zoom, true);
            try {
                int all = menu.visibleModules().size();
                menu.filter("On");
                var on = menu.visibleModules();
                menu.filter("Off");
                var off = menu.visibleModules();
                menu.filter("Pinned");
                var pinned = menu.visibleModules();
                menu.filter("All");
                boolean ok = !on.isEmpty() && !off.isEmpty() && on.size() + off.size() == all
                        && on.stream().allMatch(net.evadeclient.module.Module::isEnabled)
                        && off.stream().noneMatch(net.evadeclient.module.Module::isEnabled)
                        && pinned.contains(zoom) && pinned.stream().allMatch(net.evadeclient.config.MenuState::isPinned);
                return ok + " all=" + all + " on=" + on.size() + " off=" + off.size() + " pinned=" + pinned.size();
            } finally {
                net.evadeclient.config.MenuState.setPinned(zoom, wasPinned);
            }
        });
        check(r.startsWith("true"), "Mod list filter: All = On + Off, Pinned shows starred mods only (" + r + ")");
    }

    /** Every status and accent colour drawn as menu text reaches 4.5:1 on n300 in each dark theme (7:1 with High Contrast). */
    private static void contrastFloor(ClientGameTestContext ctx) {
        String r = ctx.computeOnClient(c -> {
            var cs = EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
            String theme = cs.theme.get();
            boolean hc = cs.highContrast.get();
            StringBuilder bad = new StringBuilder();
            try {
                for (String t : new String[]{"Modern", "Midnight", "OLED"}) for (boolean h : new boolean[]{false, true}) {
                    cs.theme.set(t);
                    cs.highContrast.set(h);
                    Tokens.refresh();
                    float need = h ? Tokens.TEXT_CONTRAST_HIGH : Tokens.TEXT_CONTRAST;
                    int[] cols = {Tokens.DANGER, Tokens.WARN, Tokens.OK, Tokens.INFO, Tokens.A400, Tokens.A500, Tokens.A600,
                            Tokens.N600, Tokens.N700, Tokens.N800, Tokens.N900};
                    for (int col : cols) {
                        float cr = Tokens.contrast(Tokens.readable(col), Tokens.N300);
                        if (cr < need - 0.01f) bad.append(t).append(h ? "+HC " : " ").append(Integer.toHexString(col)).append('=').append(cr).append(' ');
                    }
                }
                // Before the floor the red label (danger on n300) was 4.28:1; now it is lifted but stays red.
                cs.theme.set("Modern"); cs.highContrast.set(false); Tokens.refresh();
                int d = Tokens.readable(Tokens.DANGER);
                boolean red = (d >> 16 & 255) > (d >> 8 & 255) + 60;
                if (!red) bad.append("danger lost its hue ").append(Integer.toHexString(d));
                // Dark text on a light fill is left alone.
                if (Tokens.readable(0xFF141418) != 0xFF141418) bad.append("dark text changed");
            } finally {
                cs.theme.set(theme); cs.highContrast.set(hc); Tokens.refresh();
            }
            return bad.toString();
        });
        check(r.isEmpty(), "Menu text reaches 4.5:1 (7:1 High Contrast) in every dark theme, red stays red (" + r + ")");
    }
}

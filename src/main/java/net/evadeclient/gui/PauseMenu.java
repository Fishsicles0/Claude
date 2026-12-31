package net.evadeclient.gui;

import net.evadeclient.EvadeClient;
import net.evadeclient.cosmetics.WardrobeScreen;
import net.evadeclient.gui.kit.PingBars;
import net.evadeclient.gui.title.TitleArt;
import net.evadeclient.gui.title.TitleButton;
import net.evadeclient.gui.title.TitleButton.Style;
import net.evadeclient.mixin.TooltipMessageAccessor;
import net.evadeclient.mixin.WidgetTooltipAccessor;
import net.evadeclient.module.client.ClientSettings;
import net.evadeclient.module.misc.StreamerMode;
import net.evadeclient.module.misc.TitleScreenModule;
import net.evadeclient.render.ui.UiShape;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.util.Theme;
import net.evadeclient.util.Tokens;
import net.evadeclient.util.UiFont.Role;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * The pause menu, in Evade's look: one column down the left with the world or server you're on at its head, so the game
 * stays in view beside it. It is still the game's own pause screen: every button the game or another mod put there is
 * kept, with its action, its greyed-out state and its tooltip, and only drawn and placed by Evade ({@link
 * TitleButton#standIn}). Added to them: Evade Menu, HUD Editor, Wardrobe and,
 * on a server, Switch Server.
 *
 * <p>With Title Screen off, or its Evade Pause Menu setting off, the game's own layout stays and only gets an Evade Menu
 * button in the top-left corner.
 */
public final class PauseMenu {
    private PauseMenu() {}

    /** Runs after every other mod's (and Evade's own) buttons have been added. */
    private static final Identifier LAST = Identifier.fromNamespaceAndPath("evade", "pause_layout");
    private static boolean registered;

    public static synchronized void init() {
        if (registered) return;
        registered = true;
        ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
            if (!(screen instanceof PauseScreen p) || !p.showsPauseMenu() || EvadeClient.modules == null) return;
            if (net.evadeclient.replay.ReplayPlayer.active()) return;
            var buttons = Screens.getButtons(screen);
            buttons.add(button("Evade Menu", 6, top(screen), "Mods, HUD and settings. Shortcut: " + keyName(),
                    () -> client.setScreen(EvadeMenu.open(null, screen))));
            if (!styled()) return;
            buttons.add(button("HUD Editor", 6, 6, "Move and resize what's on your screen", () -> client.setScreen(new HudEditorScreen(screen))));
            if (net.evadeclient.gui.title.WardrobeTeaser.available())
                buttons.add(button("Wardrobe", 6, 6, "Capes, wings, hats, bandanas and emotes", () -> client.setScreen(new WardrobeScreen(screen))));
            if (client.getSingleplayerServer() == null || remoteForTest)
                buttons.add(button("Switch Server", 6, 6, "Your servers, with live ping. You stay here until you join one.", () -> client.setScreen(new ServerBrowserScreen(screen))));
        });
        ScreenEvents.AFTER_INIT.addPhaseOrdering(Event.DEFAULT_PHASE, LAST);
        ScreenEvents.AFTER_INIT.register(LAST, (client, screen, w, h) -> {
            if (!(screen instanceof PauseScreen p) || !p.showsPauseMenu() || EvadeClient.modules == null || !styled()) return;
            arrange(client, screen, w, h);
        });
    }

    /** Tests: show the menu as it is on a server (Switch Server). */
    public static boolean remoteForTest;

    private static Button button(String label, int x, int y, String tip, Runnable action) {
        return Button.builder(Component.literal(label), b -> action.run()).bounds(x, y, 110, 20)
                .tooltip(Tooltip.create(Component.literal(tip))).build();
    }

    /** Whether the pause menu wears Evade's look. */
    public static boolean styled() {
        TitleScreenModule m = TitleScreenModule.active();
        return m != null && m.pauseMenu.get();
    }

    // ------------------------------------------------------------------ what goes where

    /** The game's buttons and Evade's, by translation key or label: their place in the column and their icon. */
    private static final Map<String, String[]> KNOWN = Map.ofEntries(
            Map.entry("menu.returnToGame", new String[]{"0", "play"}),
            Map.entry("Evade Menu", new String[]{"10", "evade"}), Map.entry("menu.options", new String[]{"11", "settings"}),
            Map.entry("HUD Editor", new String[]{"12", "hud"}), Map.entry("Wardrobe", new String[]{"13", "wardrobe"}), Map.entry("Switch Server", new String[]{"14", "server"}),
            Map.entry("gui.advancements", new String[]{"15", "hub:trophy"}), Map.entry("gui.stats", new String[]{"15", "hub:bars"}),
            Map.entry("menu.shareToLan", new String[]{"16", "hub:broadcast"}), Map.entry("menu.playerReporting", new String[]{"16", "hub:shield"}),
            // The game's small picture buttons on Minecraft 26 get a name and a place in the column too.
            Map.entry("gui.friends.open", new String[]{"17", "friends"}), Map.entry("menu.other_players", new String[]{"17", "hub:person"}),
            Map.entry("options.worldOptions.button", new String[]{"39", "hub:cube"}),
            Map.entry("menu.server_links", new String[]{"18", "hub:link"}), Map.entry("menu.feedback", new String[]{"18", "hub:chat"}),
            Map.entry("menu.returnToMenu", new String[]{"90", "power"}), Map.entry("menu.disconnect", new String[]{"90", "power"}),
            Map.entry("menu.sendFeedback", new String[]{"95", ""}), Map.entry("menu.reportBugs", new String[]{"96", ""}));

    private record Item(AbstractButton button, int order, String icon) {}

    private static String key(AbstractWidget b) {
        return b.getMessage().getContents() instanceof TranslatableContents t ? t.getKey() : b.getMessage().getString();
    }

    private static Item classify(AbstractButton b) {
        String[] known = KNOWN.get(key(b));
        if (known != null) return new Item(b, Integer.parseInt(known[0]), known[1]);
        String label = b.getMessage().getString();
        if (label.contains("riend")) return new Item(b, 17, "friends");
        if (label.contains("replay") || label.contains("recording") || label.contains("Replay")) return new Item(b, 30, "hub:clapper");
        if (label.startsWith("Mods")) return new Item(b, 19, "mods");
        return new Item(b, 40, null);
    }

    private static void arrange(Minecraft mc, Screen screen, int w, int h) {
        Tokens.scene = true;
        ScreenEvents.remove(screen).register(s -> Tokens.scene = false);
        TitleArt.zoom(1);
        List<AbstractWidget> widgets = Screens.getButtons(screen);
        List<Item> items = new ArrayList<>();
        List<AbstractWidget> others = new ArrayList<>();
        for (AbstractWidget b : List.copyOf(widgets)) {
            // Picture buttons and anything that isn't a plain labelled button stay as their mod made them.
            if (b instanceof AbstractButton a && !(b instanceof TitleButton) && !b.getMessage().getString().isBlank() && (b.getWidth() >= 40 || KNOWN.containsKey(key(b)))) items.add(classify(a));
            else if (!(b instanceof StringWidget)) others.add(b);
        }
        items.sort(Comparator.comparingInt(Item::order));
        widgets.clear();

        List<Item> grid = new ArrayList<>(), links = new ArrayList<>();
        Item back = null, leave = null;
        for (Item i : items) {
            if (i.order == 0) back = i;
            else if (i.order == 90) leave = i;
            else if (i.order > 90) links.add(i);
            else grid.add(i);
        }

        // Sizes: roomy when there's room, down to 16 px rows on the smallest windows.
        int rows = (grid.size() + 1) / 2, head = 0, prim = 0, row = 0, gap = 0, section = 0;
        for (int[] s : new int[][]{{56, 32, 26, 6, 12}, {46, 26, 22, 5, 9}, {34, 22, 19, 4, 6}, {26, 20, 17, 3, 4}, {0, 18, 16, 2, 3}}) {
            head = s[0]; prim = s[1]; row = s[2]; gap = s[3]; section = s[4];
            if (head + prim + section + rows * (row + gap) - gap + section + row + section + 10 <= h - 24) break;
        }
        int total = head + prim + section + rows * (row + gap) - gap + section + row + (links.isEmpty() ? 0 : section + 10);
        int colW = Math.min(248, w - 24), x = Math.max(12, Math.min(96, Math.round(w * 0.07f)));
        if (w - colW < 2 * x) x = (w - colW) / 2;
        int y = Math.max(6, (h - total) / 2);
        widgets.add(new Backdrop(mc, x, y, colW, head, w, h));

        y += head;
        if (back != null) { put(widgets, back, Style.PRIMARY, x, y, colW, prim); }
        y += prim + section;
        int half = (colW - gap) / 2;
        for (int i = 0; i < grid.size(); i++) {
            boolean wide = i == grid.size() - 1 && i % 2 == 0;
            put(widgets, grid.get(i), Style.SECONDARY, i % 2 == 0 ? x : x + colW - half, y + i / 2 * (row + gap), wide ? colW : half, row);
        }
        y += rows * (row + gap) - gap + section;
        if (leave != null) put(widgets, leave, Style.SECONDARY, x, y, colW, row).danger();
        y += row + section;
        int lx = x;
        for (Item i : links) {
            int lw = TitleArt.width(i.button.getMessage().getString(), Role.SMALL) + 12;
            if (y + 10 > h || lx + lw > x + colW) break;
            put(widgets, i, Style.LINK, lx, y, lw, 10);
            lx += lw + 14;
        }
        clear(others, x, Math.max(6, (h - total) / 2), x + colW, Math.max(6, (h - total) / 2) + total, w);
        widgets.addAll(others);
        widgets.add(new Tip(List.copyOf(widgets), w, h)); // last, so it draws over the buttons
    }

    /** Another mod's picture buttons that would lie on the column move beside it, together, so their own layout stays. */
    private static void clear(List<AbstractWidget> others, int left, int top, int right, int bottom, int w) {
        List<AbstractWidget> hit = new ArrayList<>();
        int min = Integer.MAX_VALUE, max = 0;
        for (AbstractWidget o : others) {
            if (o.getX() >= right + 4 || o.getX() + o.getWidth() <= left - 4 || o.getY() >= bottom + 4 || o.getY() + o.getHeight() <= top - 4) continue;
            hit.add(o);
        }
        // Whatever stands in the same row goes with them.
        for (AbstractWidget o : others) if (!hit.contains(o) && hit.stream().anyMatch(i -> i.getY() == o.getY() && Math.abs(i.getX() - o.getX()) < 120)) hit.add(o);
        for (AbstractWidget o : hit) {
            min = Math.min(min, o.getX());
            max = Math.max(max, o.getX() + o.getWidth());
        }
        int to = right + 10;
        if (hit.isEmpty() || to + max - min > w - 4) return; // no room beside it: they stay where their mod put them
        for (AbstractWidget o : hit) o.setX(o.getX() - min + to);
    }

    /** Friend requests waiting for an answer, which the game shows on its own Friends button (Minecraft 26 and later). */
    private static int friendRequests() {
        //#if MC26
        //$$ var social = Minecraft.getInstance().getPlayerSocialManager();
        //$$ return social.isFriendListEnabled() ? social.getIncomingRequests().size() : 0;
        //#else
        return 0;
        //#endif
    }

    private static TitleButton put(List<AbstractWidget> widgets, Item i, Style style, int x, int y, int w, int h) {
        TitleButton b = TitleButton.standIn(i.button, style, style == Style.LINK ? "external" : i.icon);
        b.setX(x);
        b.setY(y);
        b.setWidth(w);
        b.setHeight(h);
        if (h < 22) b.role(Role.LABEL);
        if (key(i.button).equals("gui.friends.open")) b.count(PauseMenu::friendRequests);
        Tooltip t = ((WidgetTooltipAccessor) i.button).evade$tooltip().get();
        if (t != null) b.tip(((TooltipMessageAccessor) t).evade$message());
        widgets.add(b);
        return b;
    }

    /** What sits behind the buttons: a soft shade down the left side, and where you are at its head. */
    private static final class Backdrop extends AbstractWidget {
        private final Minecraft mc;
        private final int head, sw, sh;
        private final String title;

        Backdrop(Minecraft mc, int x, int y, int w, int head, int sw, int sh) {
            super(x, y, w, Math.max(1, head), Component.empty());
            this.mc = mc;
            this.head = head;
            this.sw = sw;
            this.sh = sh;
            this.active = false;
            this.title = TitleArt.ellipsize(place(mc), w, role());
        }

        private Role role() { return head >= 46 ? Role.HEADLINE : Role.TITLE; }

        /** The world's name, or the server's (never a raw address while Streamer Mode hides it). */
        private static String place(Minecraft mc) {
            if (net.evadeclient.replay.ReplayPlayer.active()) return "Replay";
            var local = mc.getSingleplayerServer();
            if (local != null) return local.getWorldData().getLevelName();
            ServerData s = mc.getCurrentServer();
            if (s == null) return "Multiplayer";
            return StreamerMode.serverName(s, "Server");
        }

        @Override
        protected void renderWidget(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
            Tokens.refresh();
            // One Gaussian edge: solid behind the column, then a falloff with no visible start or end.
            float edge = getX() + getWidth() * 0.72f, soft = Math.max(40f, sw * 0.13f);
            if (UiShape.available()) UiShape.shape(-3 * soft, -3 * soft, edge, sh + 3 * soft).fill(Theme.alpha(Tokens.N0, 0.86f)).asShadow(soft, 0, false).draw(ctx);
            else Theme.fill(ctx, 0, 0, getX() * 2 + getWidth(), sh, Theme.alpha(Tokens.N0, 0.6f));
            if (head == 0) return;
            int x = getX(), y = getY();
            Role r = role();
            float first = y + r.capHeight(true) / 2f + 1;
            TitleArt.textMid(ctx, title, x, first, TitleArt.onDark(Tokens.N950), r);
            float second = first + r.capHeight(true) / 2f + (head >= 46 ? 13 : 9);
            var me = mc.getConnection() == null || mc.player == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
            if (mc.getSingleplayerServer() != null || me == null) {
                TitleArt.textMid(ctx, mc.isPaused() ? "Singleplayer, paused" : mc.getSingleplayerServer() != null ? "Singleplayer, still running" : "Not paused",
                        x, second, TitleArt.onDark(Tokens.N800), Role.SMALL);
                return;
            }
            // On a server: your ping (live), then who's online.
            int ping = me.getLatency();
            if (ping != pingFor) { pingFor = ping; pingText = ping + " ms"; }
            int online = mc.getConnection().getOnlinePlayers().size();
            if (online != onlineFor) { onlineFor = online; onlineText = online == 1 ? "1 player" : online + " players"; }
            PingBars.draw(ctx, x, second, ServerData.State.SUCCESSFUL, ping);
            int tx = x + PingBars.WIDTH + 6;
            TitleArt.monoMid(ctx, pingText, tx, second, TitleArt.onDark(Tokens.N800), Role.SMALL);
            TitleArt.textMid(ctx, onlineText, tx + TitleArt.monoWidth(pingText, Role.SMALL) + 12, second, TitleArt.onDark(Tokens.N800), Role.SMALL);
        }

        private int pingFor = -1, onlineFor = -1;
        private String pingText = "", onlineText = "";

        @Override public boolean isMouseOver(double mouseX, double mouseY) { return false; }
        @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) { return null; }
        @Override protected void updateWidgetNarration(NarrationElementOutput builder) {}
    }

    /** The tooltip of the button under the mouse, after a short rest on it; takes no clicks and no focus. */
    private static final class Tip extends AbstractWidget {
        private static final int DELAY = 450;
        private final List<AbstractWidget> widgets;
        private final int sw, sh;
        private AbstractWidget over;
        private double since;

        Tip(List<AbstractWidget> widgets, int sw, int sh) {
            super(0, 0, 1, 1, Component.empty());
            this.widgets = widgets;
            this.sw = sw;
            this.sh = sh;
            this.active = false;
        }

        @Override
        protected void renderWidget(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
            AbstractWidget now = null;
            for (AbstractWidget w : widgets)
                if (w instanceof TitleButton b && b.tip() != null && !b.inlineTip() && b.visible && (b.isHovered() || b.isFocused() && Minecraft.getInstance().getLastInputType().isKeyboard())) now = w;
            double t = System.nanoTime() / 1e6;
            if (now != over) { over = now; since = t; }
            if (over == null) return;
            float a = Motion.level() == Motion.Level.OFF ? t - since >= DELAY ? 1f : 0f
                    : Motion.standard((float) ((t - since - DELAY) / Math.max(1, Motion.duration(Motion.DUR_QUICK))));
            if (a <= 0.01f) return;
            List<int[]> avoid = new ArrayList<>();
            for (AbstractWidget w : widgets) if (w != over && w instanceof TitleButton && w.visible) avoid.add(new int[]{w.getX(), w.getY(), w.getX() + w.getWidth(), w.getY() + w.getHeight(), 2});
            TitleArt.tooltip(ctx, ((TitleButton) over).tip(), over.getX(), over.getY(), over.getX() + over.getWidth(), over.getY() + over.getHeight(), sw, sh, a, avoid);
        }

        @Override public boolean isMouseOver(double mouseX, double mouseY) { return false; }
        @Override public ComponentPath nextFocusPath(FocusNavigationEvent event) { return null; }
        @Override protected void updateWidgetNarration(NarrationElementOutput builder) {}
    }

    // ------------------------------------------------------------------ the game's own layout

    /** Under the replay buttons (Start recording / Save replay) when they're there, else the top row. */
    private static int top(Screen screen) {
        int y = 6;
        for (var b : Screens.getButtons(screen))
            if (b.getX() < 200 && b.getY() < 40 && b.getY() + b.getHeight() + 4 > y) y = b.getY() + b.getHeight() + 4;
        return y;
    }

    private static String keyName() {
        try {
            ClientSettings cs = EvadeClient.modules.get(ClientSettings.class);
            return KeySetting.keyName(cs.menuKey.get());
        } catch (RuntimeException e) {
            return "Right Shift";
        }
    }
}

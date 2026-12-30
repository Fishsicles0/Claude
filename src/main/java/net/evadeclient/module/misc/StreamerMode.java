package net.evadeclient.module.misc;

import net.evadeclient.util.GameUi;
import net.evadeclient.EvadeClient;
import net.evadeclient.hud.Hud;
import net.evadeclient.module.Category;
import net.evadeclient.module.HudElementModule;
import net.evadeclient.module.Module;
import net.evadeclient.module.visuals.NickHider;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.util.Theme;
import net.evadeclient.util.UiFont;
import net.minecraft.client.gui.GuiGraphics;

/**
 * One switch for streaming and recording: Evade's own widgets stop showing your coordinates and the server address,
 * Nick Hider turns on, friends' servers and message previews are hidden, and waypoint coordinates stay out of chat
 * shares and labels. With Hide F3 Coordinates the game's F3 screen also leaves out its position lines (without
 * touching your saved F3 setup). A small "Streamer" tag in the corner shows it is on.
 */
public class StreamerMode extends Module {
    public final BooleanSetting hideCoords = add(new BooleanSetting("Hide Coordinates", true)
            .describe("Evade’s Coordinates widget, waypoint labels and shares leave out your coordinates."));
    public final BooleanSetting hideServer = add(new BooleanSetting("Hide Server Address", true)
            .describe("The Server widget shows the server’s name from your list instead of its address."));
    public final BooleanSetting nickHider = add(new BooleanSetting("Turn On Nick Hider", true)
            .describe("Switch Nick Hider on with Streamer Mode (and off again after, if it was off before)."));
    public final BooleanSetting hideFriends = add(new BooleanSetting("Hide Friend Servers", true)
            .describe("Friends' servers and message previews are hidden in Evade’s friends list and toasts."));
    public final BooleanSetting hideF3 = add(new BooleanSetting("Hide F3 Coordinates", true)
            .describe("The F3 screen leaves out your position, chunk and the block you look at. Your F3 setup comes back after."));
    public final BooleanSetting indicator = add(new BooleanSetting("Indicator", true)
            .describe("A small Streamer tag in the top-right corner while this is on."));

    private static StreamerMode instance;
    /** Whether Streamer Mode switched Nick Hider on (so it switches it off again). */
    private boolean turnedNickOn;

    public StreamerMode() {
        super("Streamer Mode", "Hides your coordinates (Evade’s HUD and F3), server address and friends' servers, and turns on Nick Hider.", Category.MISC);
        instance = this;
    }

    @Override protected boolean alwaysRunHooks() { return true; }

    private static StreamerMode on() {
        StreamerMode s = instance;
        return s != null && s.isEnabled() ? s : null;
    }

    public static boolean active() { return on() != null; }
    public static boolean hidesCoordinates() { StreamerMode s = on(); return s != null && s.hideCoords.get(); }
    public static boolean hidesServerAddress() { StreamerMode s = on(); return s != null && s.hideServer.get(); }
    /**
     * A server's name to show: its name in your list, or its address where it has none. While the address is hidden,
     * {@code hidden} stands in for it, also when the name in your list is that address.
     */
    public static String serverName(net.minecraft.client.multiplayer.ServerData info, String hidden) {
        String name = info.name == null ? "" : info.name.strip(), ip = info.ip == null ? "" : info.ip.strip();
        if (!hidesServerAddress()) return name.isEmpty() ? ip : name;
        String plain = net.minecraft.ChatFormatting.stripFormatting(name);
        return plain.isBlank() || bare(plain).equalsIgnoreCase(bare(ip)) ? hidden : name;
    }

    private static String bare(String address) {
        String a = address.strip();
        return a.endsWith(":25565") ? a.substring(0, a.length() - 6) : a;
    }

    public static boolean hidesFriendServers() { StreamerMode s = on(); return s != null && s.hideFriends.get(); }
    public static boolean hidesF3Coordinates() { StreamerMode s = on(); return s != null && s.hideF3.get(); }

    /** The F3 lines that give away where you are. */
    private static final java.util.Set<net.minecraft.resources.Identifier> LOCATION_LINES = java.util.Set.of(
            net.minecraft.client.gui.components.debug.DebugScreenEntries.PLAYER_POSITION,
            net.minecraft.client.gui.components.debug.DebugScreenEntries.PLAYER_SECTION_POSITION,
            //#if MC26
            //$$ net.minecraft.client.gui.components.debug.DebugScreenEntries.LOOKING_AT_BLOCK_STATE,
            //$$ net.minecraft.client.gui.components.debug.DebugScreenEntries.LOOKING_AT_FLUID_STATE,
            //#else
            net.minecraft.client.gui.components.debug.DebugScreenEntries.LOOKING_AT_BLOCK,
            net.minecraft.client.gui.components.debug.DebugScreenEntries.LOOKING_AT_FLUID,
            //#endif
            net.minecraft.client.gui.components.debug.DebugScreenEntries.LOOKING_AT_ENTITY,
            net.minecraft.client.gui.components.debug.DebugScreenEntries.HEIGHTMAP,
            net.minecraft.client.gui.components.debug.DebugScreenEntries.CHUNK_GENERATION_STATS);

    /** Whether an F3 line shows coordinates (hidden while Hide F3 Coordinates is on). */
    public static boolean revealsLocation(net.minecraft.resources.Identifier id) { return LOCATION_LINES.contains(id); }

    /** Whether toasts and lists should leave out the text of friends' messages. */
    public static boolean hidesMessagePreviews() { return hidesFriendServers(); }

    /** A friend's server as Evade should show it: the address, or "a server" while it is hidden. */
    public static String friendServer(String server) {
        return server == null ? null : hidesFriendServers() ? "a server" : server;
    }

    @Override
    protected void onEnable() {
        turnedNickOn = false;
        if (nickHider.get() && EvadeClient.modules != null) {
            NickHider nh = EvadeClient.modules.get(NickHider.class);
            if (nh != null && !nh.isEnabled()) {
                nh.setEnabled(true);
                turnedNickOn = nh.isEnabled();
            }
        }
    }

    @Override
    protected void onDisable() {
        if (turnedNickOn && EvadeClient.modules != null) {
            NickHider nh = EvadeClient.modules.get(NickHider.class);
            if (nh != null) nh.setEnabled(false);
        }
        turnedNickOn = false;
    }

    @Override
    public void onHud(GuiGraphics ctx, float tickDelta) {
        if (!indicator.get() || GameUi.hudHidden()) return;
        String label = "STREAMER";
        boolean smooth = true;
        var cs = EvadeClient.modules.get(net.evadeclient.module.client.ClientSettings.class);
        if (cs != null) smooth = cs.smoothFont.get();
        int w = UiFont.width(mc.font, label, UiFont.Role.TINY, smooth) + 14;
        int y = 3, x = besideWidgets(ctx.guiWidth(), ctx.guiHeight(), ctx.guiWidth() - w - 3, y, w, 11);
        badge = new int[]{x, y, x + w, y + 11};
        Theme.pill(ctx, x, y, x + w, y + 11, Theme.alpha(0xFF000000, 0.55f));
        Theme.disc(ctx, x + 4, y + 3, 5, Theme.RED);
        UiFont.draw(ctx, mc.font, label, x + 11, y + 3, Theme.HUD_TEXT, UiFont.Role.TINY, smooth);
    }

    /** Where the tag was last drawn (left, top, right, bottom), for the tests. */
    public int[] badge;

    /** {@code x} moved left until the tag covers no widget (the Evade logo sits in this corner to begin with). */
    private static int besideWidgets(int screenW, int screenH, int x, int y, int w, int h) {
        float k = Hud.scale();
        int sw = Math.round(screenW / k), sh = Math.round(screenH / k);
        for (int pass = 0; pass < 4; pass++) {
            int free = x;
            for (var m : EvadeClient.modules.all()) {
                if (!(m instanceof HudElementModule el) || !el.isShowing()) continue;
                float left = (el.resolveX(sw) + el.layoutDx) * k, top = (el.resolveY(sh) + el.layoutDy) * k;
                if (left < x + w && left + el.scaledWidth() * k > x && top < y + h && top + el.scaledHeight() * k > y)
                    free = Math.min(free, (int) Math.floor(left) - w - 4);
            }
            if (free == x) return x;
            if (free < 3) break; // no room in this row: the corner is still where people look for it
            x = free;
        }
        return screenW - w - 3;
    }
}

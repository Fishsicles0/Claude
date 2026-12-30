package net.evadeclient.module.hud;

import net.evadeclient.module.TextHudModule;
import net.evadeclient.setting.BooleanSetting;
import net.evadeclient.setting.ColorSetting;
import net.evadeclient.setting.KeySetting;
import net.evadeclient.util.Keys;
import net.evadeclient.util.MediaSession;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;

/**
 * Now Playing: the song (or video) playing on your PC, from Spotify, a browser or any player that shows in Windows'
 * media overlay, with a progress bar, and keys for play/pause, next and previous. Windows only; read on the PC by
 * {@link MediaSession}, nothing is sent anywhere.
 */
public class NowPlayingHud extends TextHudModule {
    public final BooleanSetting showArtist = add(new BooleanSetting("Show Artist", true).describe("A second line with the artist."));
    public final BooleanSetting showApp = add(new BooleanSetting("Show Player", false).describe("Which app is playing (Spotify, Chrome...)."));
    public final BooleanSetting showBar = add(new BooleanSetting("Progress Bar", true).describe("A bar and the time under the title."));
    public final BooleanSetting hidePaused = add(new BooleanSetting("Hide When Paused", false).describe("Hide the widget while nothing is playing."));
    public final ColorSetting barColor = add(new ColorSetting("Bar Color", 0xFF1ED760).describe("Colour of the progress bar."));
    public final KeySetting playKey = add(new KeySetting("Play/Pause Key", Keys.NONE, true).describe("Pause or play the current track."));
    public final KeySetting nextKey = add(new KeySetting("Next Key", Keys.NONE, true).describe("Skip to the next track."));
    public final KeySetting prevKey = add(new KeySetting("Previous Key", Keys.NONE, true).describe("Go back a track."));

    private boolean playDown, nextDown, prevDown;

    /** Names and free text, not a reading: one plain style. */
    @Override
    protected boolean readout() { return false; }

    public NowPlayingHud() {
        super("Now Playing", "The song playing on your PC (Spotify, browsers, any player) with media keys. Windows.", 4, 160);
    }

    @Override
    protected void onEnable() { MediaSession.start(); }

    @Override
    protected void onDisable() { MediaSession.stop(); }

    @Override
    public void onTick() {
        if (!MediaSession.SUPPORTED) return;
        MediaSession.start();                                 // restarts the watcher if Windows ended it
        playDown = edge(playKey, playDown, "toggle");
        nextDown = edge(nextKey, nextDown, "next");
        prevDown = edge(prevKey, prevDown, "previous");
    }

    private static boolean edge(KeySetting k, boolean was, String action) {
        boolean down = k.isDown();
        if (down && !was) MediaSession.control(action);
        return down;
    }

    MediaSession.Track track(boolean preview) {
        MediaSession.Track t = MediaSession.current();
        if (t == null && preview) t = new MediaSession.Track("Midnight Run", "Evade Radio", "Spotify", true, 83_000, 214_000, System.currentTimeMillis());
        return t;
    }

    @Override
    protected List<String> lines(boolean preview) {
        MediaSession.Track t = track(preview);
        if (t == null) return preview ? List.of(MediaSession.SUPPORTED ? "Nothing playing" : "Now Playing needs Windows") : List.of();
        if (!t.playing() && hidePaused.get() && !preview) return List.of();
        List<String> out = new ArrayList<>();
        out.add(t.title());
        String second = showArtist.get() ? t.artist() : "";
        if (showApp.get() && !t.app().isEmpty()) second = second.isEmpty() ? t.app() : second + " · " + t.app();
        if (!second.isBlank()) out.add(second);
        String paused = t.playing() ? "" : "Paused";
        if (showBar.get() && t.durationMs() > 0)
            out.add(MediaSession.clock(t.positionNow()) + " / " + MediaSession.clock(t.durationMs()) + (paused.isEmpty() ? "" : "  " + paused));
        else if (!paused.isEmpty()) out.add(paused);
        return out;
    }

    @Override
    protected int lineColor(int index, int base) {
        return index == 0 ? base : 0xFFB8B8C0;
    }

    @Override
    protected int extraHeight() {
        MediaSession.Track t = track(true);
        return showBar.get() && t != null && t.durationMs() > 0 ? 4 : 0;
    }

    @Override
    protected int minWidth() { return 110; }

    @Override
    protected void drawExtra(GuiGraphics ctx, int left, int y, int width) {
        MediaSession.Track t = track(mc.screen instanceof net.evadeclient.gui.HudEditorScreen);
        if (!showBar.get() || t == null || t.durationMs() <= 0) return;
        int x0 = left + 4, x1 = left + width - 4;
        float f = Math.min(1f, t.positionNow() / (float) t.durationMs());
        ctx.fill(x0, y, x1, y + 2, 0x40FFFFFF);
        ctx.fill(x0, y, x0 + Math.round((x1 - x0) * f), y + 2, barColor.get());
    }
}

package net.evadeclient.gui.title;

import net.evadeclient.EvadeClient;
import net.evadeclient.module.misc.TitleScreenModule;
import net.evadeclient.util.GameUi;
import net.evadeclient.util.Notifications;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ReloadableTexture;
import net.minecraft.resources.Identifier;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Title Screen's "My Panorama": six pictures all around the spot you stand on, taken by the game's own panorama
 * function, kept in {@code config/evade/panorama} and shown behind every menu in place of the game's panorama.
 * OwnPanoramaMixin hands the pictures over wherever the game loads its panorama, so they turn just like it does.
 */
public final class OwnPanorama {
    private OwnPanorama() {}

    /** Side of each picture, in pixels (the game draws them four times as big and scales them down). */
    public static final int SIZE = 1024;
    private static final String GAME = "textures/gui/title/background/panorama_";
    //#if MC1215
    //$$ /** What the game keeps its panorama under: a texture for each side. */
    //$$ private static final String[] LOADED = {GAME + "0.png", GAME + "1.png", GAME + "2.png", GAME + "3.png", GAME + "4.png", GAME + "5.png"};
    //#else
    /** What the game keeps its panorama under: one texture with all six sides. */
    private static final String[] LOADED = {"textures/gui/title/background/panorama"};
    //#endif

    /** Ticks until the pictures are taken (the settings close first), or until saving them is given up. */
    private static int countdown, saving;
    private static boolean taking;
    /** What the panorama on the graphics card shows: null for the game's, else the time ours was taken. */
    private static Long shown;
    private static long takenAt = -1;

    private static Path dir() { return FabricLoader.getInstance().getConfigDir().resolve("evade").resolve("panorama"); }
    private static Path fresh() { return dir().resolve("screenshots"); }

    /** Whether the six pictures are being taken right now. */
    public static boolean taking() { return taking; }

    /** When your panorama was taken, or 0 when there is none. */
    public static long takenAt() {
        if (takenAt < 0) {
            takenAt = 0;
            try {
                for (int i = 0; i < 6; i++) takenAt = Math.max(takenAt, Files.getLastModifiedTime(dir().resolve("panorama_" + i + ".png")).toMillis());
            } catch (IOException e) {
                takenAt = 0;
            }
        }
        return takenAt;
    }

    /** Takes a panorama where you stand, once the menu is out of the way. */
    public static void take() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            Notifications.push("My Panorama", "Join a world, stand where you want it, then click this.", false);
            return;
        }
        if (countdown > 0 || saving > 0) return;
        mc.setScreen(null);
        countdown = 5;
    }

    public static void tick(Minecraft mc) {
        if (countdown > 0 && --countdown == 0 && mc.level != null && mc.player != null) capture(mc);
        else if (saving > 0) {
            saving--;
            if (complete()) keep();
            else if (saving == 0) failed(null);
        }
    }

    private static void capture(Minecraft mc) {
        boolean hud = GameUi.hudHidden();
        try {
            for (int i = 0; i < 6; i++) Files.deleteIfExists(fresh().resolve("panorama_" + i + ".png"));
            Files.createDirectories(fresh());
            taking = true;
            GameUi.setHudHidden(true); // no hand and no name tags
            //#if MC1215
            //$$ mc.grabPanoramixScreenshot(dir().toFile(), SIZE, SIZE);
            //#else
            mc.grabPanoramixScreenshot(dir().toFile());
            //#endif
            saving = 600;
        } catch (IOException | RuntimeException e) {
            failed(e);
        } finally {
            taking = false;
            GameUi.setHudHidden(hud);
        }
    }

    private static void failed(Exception e) {
        saving = 0;
        EvadeClient.LOG.warn("The panorama couldn’t be saved", e);
        Notifications.push("My Panorama", "The pictures couldn’t be saved.", false);
    }

    /** The game writes the pictures in the background: a PNG is whole once its last chunk is there. */
    private static boolean complete() {
        for (int i = 0; i < 6; i++) {
            Path p = fresh().resolve("panorama_" + i + ".png");
            if (!Files.exists(p)) return false;
            try (RandomAccessFile f = new RandomAccessFile(p.toFile(), "r")) {
                if (f.length() < 20) return false;
                f.seek(f.length() - 8);
                if (f.readInt() != 0x49454E44) return false; // "IEND"
            } catch (IOException e) {
                return false;
            }
        }
        return true;
    }

    private static void keep() {
        saving = 0;
        try {
            for (int i = 0; i < 6; i++) {
                String n = "panorama_" + i + ".png";
                Files.move(fresh().resolve(n), dir().resolve(n), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            failed(e);
            return;
        }
        takenAt = -1;
        TitleScreenModule.useOwnPanorama();
        Notifications.push("My Panorama", "This place is now behind your main menu.", true);
    }

    /** Loads the panorama the settings ask for, if another one is loaded. Render thread, from the menus. */
    public static void sync() {
        Long want = wanted();
        if (java.util.Objects.equals(want, shown)) return;
        shown = want;
        Minecraft mc = Minecraft.getInstance();
        //#if MC26
        //$$ mc.gameRenderer.registerPanoramaTextures(mc.getTextureManager());
        //#else
        mc.gameRenderer.getPanorama().registerTextures(mc.getTextureManager());
        //#endif
        for (String path : LOADED) { // registering alone would wait for the next resource reload
            Identifier id = Identifier.withDefaultNamespace(path);
            if (mc.getTextureManager().getTexture(id) instanceof ReloadableTexture t) mc.getTextureManager().registerAndLoad(id, t);
        }
    }

    private static Long wanted() {
        TitleScreenModule m = TitleScreenModule.active();
        return m != null && m.backgroundMode().equals("My Panorama") && takenAt() > 0 ? (Long) takenAt() : null;
    }

    /** Your picture in place of the game's at {@code path}, or null to load the game's. Any thread. */
    public static InputStream open(String path) {
        if (!path.startsWith(GAME) || shown == null) return null;
        try {
            return Files.newInputStream(dir().resolve(path.substring(path.lastIndexOf('/') + 1)));
        } catch (IOException e) {
            return null;
        }
    }
}

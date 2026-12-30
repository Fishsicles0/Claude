package net.evadeclient.util;

import net.evadeclient.EvadeClient;
import net.evadeclient.mixin.TextureManagerWarmupAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureContents;
import net.minecraft.client.renderer.texture.TextureProvider2d;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Start-up: Evade's menu icons and shapes (textures/gui) are read and decoded from PNG on a background thread once
 * the game has started, then handed to the graphics card a few per tick, so the first open of the Evade menu doesn't
 * stutter. The 26.4 copy: the decoded image waits inside the texture's provider, which reads the file itself on every
 * later load (resource reloads).
 */
public final class TextureWarmup {
    private TextureWarmup() {}

    private record Loaded(Identifier id, TextureContents contents) {}

    /** Hands out the image decoded in the background once, then loads like any other texture. */
    private static final class Warm extends TextureProvider2d {
        private TextureContents first;
        Warm(TextureContents first) { this.first = first; }

        @Override public TextureContents prepareState(ResourceManager rm, Identifier id) throws IOException {
            TextureContents c = first;
            first = null;
            return c != null ? c : super.prepareState(rm, id);
        }
    }

    private static final ConcurrentLinkedQueue<Loaded> ready = new ConcurrentLinkedQueue<>();
    private static volatile boolean started;
    private static volatile int found, uploaded, skipped;
    private static volatile long decodeNanos;
    /** Uploads per client tick: small textures, so this stays well under a millisecond. */
    private static final int PER_TICK = 12;

    /** Starts the background decode once (after the game has started and resources are loaded). */
    public static void start(Minecraft mc) {
        if (started) return;
        started = true;
        ResourceManager rm = mc.getResourceManager();
        Thread t = new Thread(() -> decode(rm), "Evade texture warm-up");
        t.setDaemon(true);
        t.setPriority(Thread.NORM_PRIORITY - 1);
        t.start();
    }

    private static void decode(ResourceManager rm) {
        long t0 = System.nanoTime();
        try {
            List<Identifier> ids = new ArrayList<>(rm.listResources("textures/gui",
                    id -> id.getNamespace().equals("evade") && id.getPath().endsWith(".png")).keySet());
            found = ids.size();
            for (Identifier id : ids) {
                try {
                    ready.add(new Loaded(id, TextureContents.load(rm, id)));
                } catch (Exception e) {
                    skipped++;
                }
            }
        } catch (Throwable e) {
            EvadeClient.LOG.warn("Texture warm-up: couldn't list Evade's textures", e);
        }
        decodeNanos = System.nanoTime() - t0;
    }

    /** Every client tick (render thread): upload a few decoded textures the game hasn't loaded yet. */
    public static void tick(Minecraft mc) {
        if (ready.isEmpty()) return;
        var tm = mc.getTextureManager();
        if (tm == null || mc.gui.overlay() != null) return; // not during a resource reload
        for (int i = 0; i < PER_TICK; i++) {
            Loaded l = ready.poll();
            if (l == null) return;
            try {
                if (tm instanceof TextureManagerWarmupAccessor acc && acc.evade$textures().containsKey(l.id())) {
                    l.contents().close();
                    skipped++;
                    continue;
                }
                tm.registerProvider(l.id(), new Warm(l.contents()));
                tm.getTexture(l.id()); // uploads it now
                uploaded++;
            } catch (Throwable e) {
                skipped++;
                EvadeClient.LOG.warn("Texture warm-up: couldn't upload {}", l.id(), e);
            }
        }
    }

    /** {found, uploaded, skipped (already loaded or unreadable)} for tests. */
    public static int[] counts() { return new int[]{found, uploaded, skipped}; }

    /** Time the background thread spent finding and decoding, ms. */
    public static long decodeMs() { return decodeNanos / 1_000_000; }

    public static boolean done() { return started && decodeNanos > 0 && ready.isEmpty(); }
}

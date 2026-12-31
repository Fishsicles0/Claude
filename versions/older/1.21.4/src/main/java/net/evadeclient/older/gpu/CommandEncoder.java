package net.evadeclient.older.gpu;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.NativeImage;
import java.util.ArrayDeque;
import net.evadeclient.EvadeClient;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

/** Copies and clears. */
public final class CommandEncoder {
    static final CommandEncoder INSTANCE = new CommandEncoder();

    private CommandEncoder() {}

    public void writeToTexture(GpuTexture t, NativeImage img) {
        int before = GpuTexture.bind(t.glId());
        img.upload(0, 0, 0, false);
        GlStateManager._bindTexture(before);
    }

    public void writeToTexture(GpuTexture t, NativeImage img, int level, int x, int y, int w, int h, int skipX, int skipY) {
        int before = GpuTexture.bind(t.glId());
        img.upload(level, x, y, skipX, skipY, w, h, false);
        GlStateManager._bindTexture(before);
    }

    private record Copy(long fence, Runnable done) {}
    private static final ArrayDeque<Copy> copies = new ArrayDeque<>();

    /** Copies the whole texture into {@code to}; {@code done} runs in a later frame, once it has arrived. */
    public void copyTextureToBuffer(GpuTexture t, GpuBuffer to, int offset, Runnable done, int level) {
        int before = GlStateManager.getBoundFramebuffer();
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, t.framebuffer());
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, to.id);
        GlStateManager._pixelStore(GL11.GL_PACK_ALIGNMENT, 1);
        GlStateManager._pixelStore(GL11.GL_PACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11.GL_PACK_SKIP_ROWS, 0);
        GL11.glReadPixels(0, 0, t.getWidth(level), t.getHeight(level), GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, offset);
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, before);
        copies.add(new Copy(GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0), done));
    }

    /** Once a frame: tells whoever waits for a copy that has arrived. */
    static void poll() {
        for (Copy c; (c = copies.peek()) != null; ) {
            int state = GL32.glClientWaitSync(c.fence(), GL32.GL_SYNC_FLUSH_COMMANDS_BIT, 0);
            if (state == GL32.GL_TIMEOUT_EXPIRED) return;
            copies.poll();
            GL32.glDeleteSync(c.fence());
            try {
                c.done().run();
            } catch (RuntimeException e) {
                EvadeClient.LOG.warn("Reading a picture back failed", e);
            }
        }
    }

    public GpuBuffer.ReadView readBuffer(GpuBuffer b) { return b.read(); }
}

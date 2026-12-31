package net.evadeclient.older.gpu;

import com.mojang.blaze3d.platform.GlStateManager;
import java.nio.ByteBuffer;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

/** A buffer the graphics card copies a picture into, to be read without making the frame wait. */
public final class GpuBuffer implements AutoCloseable {
    final int id, size;
    private boolean closed;

    GpuBuffer(int size) {
        this.size = size;
        id = GlStateManager._glGenBuffers();
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, id);
        GlStateManager._glBufferData(GL21.GL_PIXEL_PACK_BUFFER, (long) size, GL15.GL_STREAM_READ);
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
    }

    public int size() { return size; }
    public boolean isClosed() { return closed; }

    ReadView read() {
        if (closed) throw new IllegalStateException("closed");
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, id);
        ByteBuffer data = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY, size, null);
        GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        if (data == null) throw new IllegalStateException("couldn't read the buffer back");
        return new ReadView(id, data);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        GlStateManager._glDeleteBuffers(id);
    }

    public record ReadView(int id, ByteBuffer data) implements AutoCloseable {
        @Override public void close() {
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, id);
            GlStateManager._glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
            GlStateManager._glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
        }
    }
}

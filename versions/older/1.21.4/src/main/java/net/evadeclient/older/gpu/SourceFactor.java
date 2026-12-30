package net.evadeclient.older.gpu;

import org.lwjgl.opengl.GL11;

public enum SourceFactor {
    ONE(GL11.GL_ONE), ZERO(GL11.GL_ZERO), SRC_ALPHA(GL11.GL_SRC_ALPHA), ONE_MINUS_DST_COLOR(GL11.GL_ONE_MINUS_DST_COLOR);

    final int gl;

    SourceFactor(int gl) { this.gl = gl; }
}

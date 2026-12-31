package net.evadeclient.older.gpu;

import org.lwjgl.opengl.GL11;

public enum DestFactor {
    ONE(GL11.GL_ONE), ZERO(GL11.GL_ZERO), ONE_MINUS_SRC_ALPHA(GL11.GL_ONE_MINUS_SRC_ALPHA), ONE_MINUS_SRC_COLOR(GL11.GL_ONE_MINUS_SRC_COLOR);

    final int gl;

    DestFactor(int gl) { this.gl = gl; }
}

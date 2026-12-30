package net.evadeclient.older.gpu;

public enum TextureFormat {
    RGBA8, DEPTH32;

    public int pixelSize() { return 4; }
}

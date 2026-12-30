package net.evadeclient.older.gpu;

public record BlendFunction(SourceFactor color, DestFactor destColor, SourceFactor alpha, DestFactor destAlpha) {
    public static final BlendFunction TRANSLUCENT = new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE_MINUS_SRC_ALPHA, SourceFactor.ONE, DestFactor.ONE_MINUS_SRC_ALPHA);
    public static final BlendFunction LIGHTNING = new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE);
    public static final BlendFunction INVERT = new BlendFunction(SourceFactor.ONE_MINUS_DST_COLOR, DestFactor.ONE_MINUS_SRC_COLOR, SourceFactor.ONE, DestFactor.ZERO);

    public BlendFunction(SourceFactor source, DestFactor dest) { this(source, dest, source, dest); }
}

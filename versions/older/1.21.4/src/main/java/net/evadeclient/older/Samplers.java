package net.evadeclient.older;

import net.evadeclient.older.gpu.AddressMode;
import net.evadeclient.older.gpu.FilterMode;
import net.evadeclient.older.gpu.GpuTexture;

/** The sampler calls the shared code makes (1.21.11's sampler cache), for versions where a texture holds its own. */
public final class Samplers {
    private static final Samplers INSTANCE = new Samplers();

    private Samplers() {}

    public static Samplers get() { return INSTANCE; }

    public GpuSampler getClampToEdge(FilterMode filter) {
        return getSampler(AddressMode.CLAMP_TO_EDGE, AddressMode.CLAMP_TO_EDGE, filter, filter, false);
    }

    public GpuSampler getRepeat(FilterMode filter) {
        return getSampler(AddressMode.REPEAT, AddressMode.REPEAT, filter, filter, false);
    }

    public GpuSampler getSampler(AddressMode u, AddressMode v, FilterMode min, FilterMode mag, boolean mipmaps) {
        return new GpuSampler(u, v, min, mag, mipmaps);
    }

    private static GpuTexture bound;
    private static int[] before;

    /** From now on {@code view} is read with {@code sampler}; {@link #restore} puts its own settings back after the draw. */
    public static void bind(GpuTexture view, GpuSampler sampler) {
        bound = view;
        before = view.parameters();
        sampler.applyTo(view);
    }

    public static void restore() {
        if (bound != null) bound.setParameters(before);
        bound = null;
        before = null;
    }

    /** One of Evade's own textures for a GUI element, read with {@code sampler} from now on. */
    public static TextureSetup single(GpuTexture view, GpuSampler sampler) {
        sampler.applyTo(view);
        return TextureSetup.singleTexture(view);
    }

    public static TextureSetup pair(GpuTexture a, GpuSampler sa, GpuTexture b, GpuSampler sb) {
        sa.applyTo(a);
        sb.applyTo(b);
        return TextureSetup.doubleTexture(a, b);
    }
}

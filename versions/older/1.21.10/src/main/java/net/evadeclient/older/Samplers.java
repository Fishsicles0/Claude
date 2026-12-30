package net.evadeclient.older;

import com.mojang.blaze3d.systems.RenderPass;
import com.mojang.blaze3d.textures.AddressMode;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import net.evadeclient.mixin.TextureModesAccessor;
import net.minecraft.client.gui.render.TextureSetup;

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
    private static GpuSampler before;

    /** Binds {@code view} read with {@code sampler}; {@link #restore} puts the texture's own settings back after the draw. */
    public static void bind(RenderPass pass, String name, GpuTextureView view, GpuSampler sampler) {
        bound = view.texture();
        var modes = (TextureModesAccessor) (Object) bound;
        before = new GpuSampler(modes.evade$addressU(), modes.evade$addressV(), modes.evade$min(), modes.evade$mag(), modes.evade$mipmaps());
        sampler.applyTo(bound);
        pass.bindSampler(name, view);
    }

    public static void restore() {
        if (bound != null) before.applyTo(bound);
        bound = null;
        before = null;
    }

    /** One of Evade's own textures for a GUI element, read with {@code sampler} from now on. */
    public static TextureSetup single(GpuTextureView view, GpuSampler sampler) {
        sampler.applyTo(view.texture());
        return TextureSetup.singleTexture(view);
    }

    public static TextureSetup pair(GpuTextureView a, GpuSampler sa, GpuTextureView b, GpuSampler sb) {
        sa.applyTo(a.texture());
        sb.applyTo(b.texture());
        return TextureSetup.doubleTexture(a, b);
    }
}

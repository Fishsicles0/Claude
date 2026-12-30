package net.evadeclient.util;

import java.io.IOException;
import net.minecraft.client.renderer.texture.SimpleTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** A texture whose picture was decoded ahead of time ({@link TextureWarmup}); a later resource reload reads the file again. */
final class WarmTexture extends SimpleTexture {
    /** The decoded picture, to close when it isn't needed after all. */
    record Picture(TextureImage image) { void close() { image.close(); } }

    private volatile TextureImage ready;

    WarmTexture(ResourceLocation id) { super(id); }

    Picture read(ResourceManager resources) throws IOException {
        TextureImage image = super.getTextureImage(resources);
        image.throwIfError();
        ready = image;
        return new Picture(image);
    }

    @Override protected TextureImage getTextureImage(ResourceManager resources) {
        TextureImage image = ready;
        ready = null;
        return image != null ? image : super.getTextureImage(resources);
    }
}

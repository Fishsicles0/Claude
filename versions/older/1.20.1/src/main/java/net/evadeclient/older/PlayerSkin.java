package net.evadeclient.older;

import net.minecraft.resources.ResourceLocation;

/** A player's look as one object, as later versions have it. */
public record PlayerSkin(ResourceLocation texture, String textureUrl, ResourceLocation capeTexture, ResourceLocation elytraTexture, Model model, boolean secure) {
    public enum Model {
        SLIM("slim"), WIDE("default");

        private final String id;

        Model(String id) { this.id = id; }

        public String id() { return id; }

        public static Model byName(String name) { return "slim".equals(name) ? SLIM : WIDE; }
    }
}

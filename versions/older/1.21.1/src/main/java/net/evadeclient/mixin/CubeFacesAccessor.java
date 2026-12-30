package net.evadeclient.mixin;

import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A cube's faces, for cosmetics with a texture per face and for the 3D skin layers. */
@Mixin(ModelPart.Cube.class)
public interface CubeFacesAccessor {
    @Accessor("polygons") ModelPart.Polygon[] evade$faces();
}

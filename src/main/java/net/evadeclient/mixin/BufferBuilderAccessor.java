package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
//#if MC26
//$$ import org.spongepowered.asm.mixin.Mixin;
//$$ import org.spongepowered.asm.mixin.gen.Accessor;
//#else
import com.mojang.blaze3d.vertex.VertexFormatElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
//#endif

/**
 * Lets {@link net.evadeclient.render.ui.UiShape} write its own vertex attributes (the shape parameters of the
 * {@code evade:ui_shape} vertex format): {@code beginElement} returns the element's address in the current vertex,
 * or -1 when the format has no such element or it was already written.
 */
@Mixin(BufferBuilder.class)
public interface BufferBuilderAccessor {
//#if MC26
//$$     /** The address of the vertex being written, or -1 (26.x: custom attributes sit at fixed offsets from it). */
//$$     @Accessor("vertexPointer")
//$$     long evade$vertexPointer();
//#else
    @Invoker("beginElement")
    long evade$beginElement(VertexFormatElement element);
//#endif
}

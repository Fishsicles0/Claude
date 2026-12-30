package net.evadeclient.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import java.nio.ByteBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Lets {@link net.evadeclient.older.Formats} write Evade's own vertex attributes. */
@Mixin(BufferBuilder.class)
public interface BufferBuilderAccessor {
    @Accessor("buffer") ByteBuffer evade$buffer();
    @Accessor("nextElementByte") int evade$nextByte();
}

package io.zershyan.avernus.mixin.avernus.client;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import io.zershyan.avernus.util.mixin.avernus.client.IMixinByteBufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ByteBufferBuilder.class)
public interface MixinByteBufferBuilder extends IMixinByteBufferBuilder {
    @Override
    @Accessor("capacity")
    int avernus$capacity();
}

package io.zershyan.avernus.util.mixin.avernus.client;

import org.jetbrains.annotations.Nullable;

import java.nio.ByteBuffer;

public interface IMixinBufferBuilder {
    @Nullable ByteBuffer avernus$buffer();

    void avernus$setBuffer(@Nullable ByteBuffer buffer);
}

package io.zershyan.avernus.client.realm_render;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import io.zershyan.avernus.util.mixin.avernus.client.IMixinByteBufferBuilder;

/** 复用已收尾的 NeoForge 境面离堆缓冲。 */
final class RealmByteBufferPool {
    private static final RealmBufferCache<ByteBufferBuilder> POOL = new RealmBufferCache<>(bytes ->
            ((IMixinByteBufferBuilder) bytes).avernus$capacity());

    private RealmByteBufferPool() {
    }

    static ByteBufferBuilder acquire() {
        ByteBufferBuilder pooled = POOL.take();
        return pooled != null ? pooled : new ByteBufferBuilder(4096);
    }

    static void release(ByteBufferBuilder bytes) {
        bytes.discard();
        if (!POOL.offer(bytes)) bytes.close();
    }
}

package io.zershyan.avernus.client.realm_render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import io.zershyan.avernus.util.mixin.avernus.client.IMixinBufferBuilder;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.Objects;

/** 复用 Forge 境面网格的离堆缓冲；无法归还时用原分配器释放。 */
final class RealmBufferPool {
    private static final RealmBufferCache<BufferBuilder> POOL = new RealmBufferCache<>(builder ->
            Objects.requireNonNull(((IMixinBufferBuilder) builder).avernus$buffer()).capacity());

    private RealmBufferPool() {
    }

    static BufferBuilder acquire() {
        BufferBuilder pooled = POOL.take();
        return pooled != null ? pooled : new BufferBuilder(4096);
    }

    static void release(BufferBuilder builder) {
        IMixinBufferBuilder access = (IMixinBufferBuilder) builder;
        ByteBuffer buffer = access.avernus$buffer();
        if (buffer == null) return;
        if (!builder.building()) {
            builder.discard();
            if (POOL.offer(builder)) return;
        }
        // 先解除引用，避免 ModernFix 的终结器再次释放同一地址。
        access.avernus$setBuffer(null);
        MemoryUtil.getAllocator(false).free(MemoryUtil.memAddress0(buffer));
    }
}

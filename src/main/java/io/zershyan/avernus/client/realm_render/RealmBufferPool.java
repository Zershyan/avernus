package io.zershyan.avernus.client.realm_render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import io.zershyan.avernus.util.mixin.avernus.client.IMixinBufferBuilder;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 领域网格构建用的 BufferBuilder 复用池。1.20.1 的 BufferBuilder 离堆缓冲由 MemoryTracker 分配且不随对象回收，
 * 每次新建再以 2MB 台阶扩容会反复压 jemalloc；用完归还复用，只有过大或未收尾的才真正释放。
 */
final class RealmBufferPool {
    private static final int MAX_POOLED = 16;
    private static final int MAX_RETAINED_BYTES = 8 * 1024 * 1024;
    private static final ConcurrentLinkedQueue<BufferBuilder> POOL = new ConcurrentLinkedQueue<>();

    private RealmBufferPool() {
    }

    static BufferBuilder acquire() {
        BufferBuilder pooled = POOL.poll();
        return pooled != null ? pooled : new BufferBuilder(4096);
    }

    static void release(BufferBuilder builder) {
        ByteBuffer buffer = ((IMixinBufferBuilder) builder).avernus$buffer();
        if (builder.building() || buffer.capacity() > MAX_RETAINED_BYTES || POOL.size() >= MAX_POOLED) {
            MemoryUtil.memFree(buffer);
            return;
        }
        builder.discard();
        POOL.offer(builder);
    }
}

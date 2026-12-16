package io.zershyan.avernus.client.realm_render;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import io.zershyan.avernus.util.mixin.avernus.client.IMixinByteBufferBuilder;

import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * 领域网格构建用的 ByteBufferBuilder 复用池。1.21.1 的 ByteBufferBuilder 以 2MB 台阶 realloc 离堆缓冲，
 * 每个 section、每个渲染层反复新建与关闭会持续压 jemalloc；全部结果收尾后归还复用，过大或池满的才真正关闭。
 */
final class RealmByteBufferPool {
    private static final int MAX_POOLED = 16;
    private static final int MAX_RETAINED_BYTES = 8 * 1024 * 1024;
    private static final ConcurrentLinkedQueue<ByteBufferBuilder> POOL = new ConcurrentLinkedQueue<>();

    private RealmByteBufferPool() {
    }

    static ByteBufferBuilder acquire() {
        ByteBufferBuilder pooled = POOL.poll();
        return pooled != null ? pooled : new ByteBufferBuilder(4096);
    }

    static void release(ByteBufferBuilder bytes) {
        if (((IMixinByteBufferBuilder) bytes).avernus$capacity() > MAX_RETAINED_BYTES || POOL.size() >= MAX_POOLED) {
            bytes.close();
            return;
        }
        bytes.discard();
        POOL.offer(bytes);
    }
}

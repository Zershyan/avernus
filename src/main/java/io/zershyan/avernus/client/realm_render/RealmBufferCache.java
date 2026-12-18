package io.zershyan.avernus.client.realm_render;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.function.ToIntFunction;

final class RealmBufferCache<T> {
    private static final int MAX_BUFFERS = 16;
    private static final int MAX_BUFFER_BYTES = 8 * 1024 * 1024;
    private static final int MAX_IDLE_BYTES = 32 * 1024 * 1024;

    private final ArrayDeque<T> idle = new ArrayDeque<>();
    private final ToIntFunction<T> capacity;
    private int idleBytes;

    RealmBufferCache(ToIntFunction<T> capacity) {
        this.capacity = capacity;
    }

    synchronized @Nullable T take() {
        T buffer = idle.pollLast();
        if (buffer != null) idleBytes -= capacity.applyAsInt(buffer);
        return buffer;
    }

    synchronized boolean offer(T buffer) {
        int bytes = capacity.applyAsInt(buffer);
        if (bytes > MAX_BUFFER_BYTES || bytes > MAX_IDLE_BYTES - idleBytes || idle.size() >= MAX_BUFFERS) return false;
        idle.addLast(buffer);
        idleBytes += bytes;
        return true;
    }
}

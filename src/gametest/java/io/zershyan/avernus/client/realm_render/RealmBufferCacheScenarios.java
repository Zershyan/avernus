package io.zershyan.avernus.client.realm_render;

import io.zershyan.avernus.Avernus;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

@GameTestHolder(Avernus.MODID)
@PrefixGameTestTemplate(false)
public final class RealmBufferCacheScenarios {
    private static final int MIB = 1024 * 1024;

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "realm_buffer_budget")
    public static void concurrentReturnsRespectNativeMemoryBudget(GameTestHelper helper) {
        var cache = new RealmBufferCache<Integer>(Integer::intValue);
        helper.assertFalse(cache.offer(8 * MIB + 1), "单块超过 8 MiB 不应留在池中");
        var attempts = IntStream.range(0, 24)
                .mapToObj(i -> CompletableFuture.supplyAsync(() -> cache.offer(8 * MIB)))
                .toList();
        CompletableFuture.allOf(attempts.toArray(CompletableFuture<?>[]::new)).orTimeout(3, TimeUnit.SECONDS).join();
        long retained = attempts.stream().filter(CompletableFuture::join).count();
        helper.assertTrue(retained == 4, "并发归还时总量不得超过 32 MiB");
        helper.assertTrue(cache.take() != null && cache.offer(8 * MIB), "领取缓冲后必须返还容量额度");
        for (int i = 0; i < 4; i++) helper.assertTrue(cache.take() != null, "缓存不应丢失已归还的缓冲");
        helper.assertTrue(cache.take() == null, "缓存应已取空");
        for (int i = 0; i < 16; i++) helper.assertTrue(cache.offer(MIB), "小缓冲应能复用");
        helper.assertFalse(cache.offer(MIB), "闲置数量也应限制在 16 块");
        Avernus.LOGGER.info("REALM_BUFFER_BUDGET concurrentReturns=24 retainedMiB={} maxSmallBuffers=16", retained * 8);
        helper.succeed();
    }
}

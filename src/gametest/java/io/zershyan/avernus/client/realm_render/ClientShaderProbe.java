package io.zershyan.avernus.client.realm_render;

import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.registry.AvernusShaders;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.server.packs.PackType;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 仅在客户端回归的标题界面临时屏蔽一个地形图层，不写入玩家的资源包选项。 */
final class ClientShaderProbe {
    private static @Nullable Path filter;
    private static boolean restoring;

    static boolean ready(Minecraft mc) throws IOException {
        var packs = mc.getResourcePackRepository();
        Path file = filter;
        if (file == null) {
            verify(true);
            file = createFilter(mc.getResourcePackDirectory());
            filter = file;
            packs.reload();
            if (!packs.addPack("file/" + file.getFileName())) throw new AssertionError("未发现着色器测试包");
        } else if (!restoring) {
            if (!packs.removePack("file/" + file.getFileName())) throw new AssertionError("着色器缺失导致资源包被禁用");
            verify(false);
            restoring = true;
        } else {
            Files.delete(file);
            packs.reload();
            verify(true);
            Avernus.LOGGER.info("CLIENT_REGRESSION shader reload PASSED");
            return true;
        }
        mc.reloadResourcePacks();
        return false;
    }

    private static Path createFilter(Path directory) throws IOException {
        int format = SharedConstants.getCurrentVersion().getPackVersion(PackType.CLIENT_RESOURCES);
        String metadata = """
                {"pack":{"pack_format":%d,"description":"领域着色器回归"},
                 "filter":{"block":[{"namespace":"avernus","path":"shaders/core/rendertype_realm_translucent[.]json"}]}}
                """.formatted(format);
        Path file = Files.createTempFile(directory, "avernus-shader-", ".zip");
        file.toFile().deleteOnExit();
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            zip.putNextEntry(new ZipEntry("pack.mcmeta"));
            zip.write(metadata.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    private static void verify(boolean enabled) {
        if (AvernusShaders.terrainReady() != enabled) throw new AssertionError("地形着色器可用状态错误");
        for (var layer : RenderType.chunkBufferLayers()) {
            if ((AvernusShaders.realmChunk(layer) != null) != enabled) throw new AssertionError("地形图层状态错误：" + layer);
        }
        for (var effect : AvernusShaders.Effect.values()) {
            if (effect.get() == null) throw new AssertionError("独立特效未加载：" + effect);
        }
    }
}

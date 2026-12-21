package io.zershyan.avernus.registry;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.client.mirror.MirrorRenderer;
import io.zershyan.avernus.client.mirror.MirrorSolid;
import io.zershyan.avernus.client.realm_render.RealmEnvironment;
import io.zershyan.avernus.client.realm_render.RealmRenderState;
import io.zershyan.avernus.client.realm_render.RealmVisuals;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.client.event.RegisterShadersEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL20.GL_LINK_STATUS;

/** 领域地形、特效着色器与境相外观重载。 */
public final class AvernusShaders {
    private static final Map<String, RenderType> LAYERS = Map.of(
            "solid", RenderType.solid(),
            "cutout_mipped", RenderType.cutoutMipped(),
            "cutout", RenderType.cutout(),
            "translucent", RenderType.translucent());
    private static volatile Map<RenderType, ShaderInstance> realmChunks = Map.of();

    public enum Effect {
        POST_FOG("realm_post_fog", DefaultVertexFormat.POSITION),
        POST_FX("realm_post_fx", DefaultVertexFormat.POSITION),
        POST_SCENE("realm_post_scene", DefaultVertexFormat.POSITION),
        POST_BLOOM_DOWN("realm_post_bloom_down", DefaultVertexFormat.POSITION),
        POST_BLOOM_UP("realm_post_bloom_up", DefaultVertexFormat.POSITION),
        POST_COMPOSITE("realm_post_composite", DefaultVertexFormat.POSITION),
        MIRROR("rendertype_realm_mirror", MirrorRenderer.FORMAT),
        MIRROR_GHOST("rendertype_realm_mirror_ghost", MirrorRenderer.FORMAT);

        public final String path;
        private final VertexFormat format;
        private volatile @Nullable ShaderInstance shader;

        Effect(String path, VertexFormat format) {
            this.path = path;
            this.format = format;
        }

        public @Nullable ShaderInstance get() {
            return shader;
        }
    }

    private AvernusShaders() {
    }

    public static boolean terrainReady() {
        return !realmChunks.isEmpty();
    }

    public static @Nullable ShaderInstance realmChunk(RenderType layer) {
        return realmChunks.get(layer);
    }

    private static void register(RegisterShadersEvent event) {
        realmChunks = Map.of();
        Map<RenderType, ShaderInstance> loaded = new HashMap<>();
        for (var entry : LAYERS.entrySet()) {
            var shader = load(event, "rendertype_realm_" + entry.getKey(), DefaultVertexFormat.BLOCK);
            if (shader == null) break;
            event.registerShader(shader, instance -> {
                loaded.put(entry.getValue(), instance);
                // 裁剪和补绘必须成套启用，不能只替换部分地形图层。
                if (loaded.size() == LAYERS.size()) {
                    loaded.put(RenderType.tripwire(), loaded.get(RenderType.cutout()));
                    realmChunks = Map.copyOf(loaded);
                }
            });
        }
        for (Effect effect : Effect.values()) {
            effect.shader = null;
            var shader = load(event, effect.path, effect.format);
            if (shader != null) event.registerShader(shader, instance -> effect.shader = instance);
        }
    }

    private static @Nullable ShaderInstance load(RegisterShadersEvent event, String path, VertexFormat format) {
        ShaderInstance shader;
        try {
            shader = new ShaderInstance(event.getResourceProvider(), Avernus.id(path), format);
        } catch (IOException | RuntimeException e) {
            Avernus.LOGGER.warn("着色器 {} 加载失败，本次重载停用相关渲染", path, e);
            return null;
        }
        // 原版链接失败只记录日志，不能把未链接的程序交给绘制阶段。
        if (GlStateManager.glGetProgrami(shader.getId(), GL_LINK_STATUS) == 0) {
            shader.close();
            Avernus.LOGGER.warn("着色器 {} 链接失败，本次重载停用相关渲染", path);
            return null;
        }
        return shader;
    }

    private static void registerReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new RealmVisuals());
        event.registerReloadListener(RealmEnvironment.reloadListener());
        event.registerReloadListener((ResourceManagerReloadListener) manager -> {
            RealmRenderState.reset();
            MirrorSolid.clear();
        });
    }

    public static void doRegister(IEventBus modBus) {
        modBus.addListener(AvernusShaders::registerReloadListeners);
        modBus.addListener(AvernusShaders::register);
    }
}

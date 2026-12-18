package io.zershyan.avernus.client.realm_render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.client.mirror.MirrorRenderer;
import io.zershyan.avernus.realm.Realm;
import io.zershyan.avernus.realm.RealmSets;
import io.zershyan.avernus.registry.config.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL13.GL_TEXTURE0;
import static org.lwjgl.opengl.GL14.GL_DEPTH_COMPONENT24;
import static org.lwjgl.opengl.GL14.GL_FUNC_ADD;
import static org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM;
import static org.lwjgl.opengl.GL30.*;

/** 光影和领域合成后直接画到主颜色纹理，仅镜子之间共享深度，不读写世界深度。 */
public final class MirrorPass implements AutoCloseable {
    private int framebuffer;
    private int depth;
    private int width, height;
    private boolean direct;

    public void render(RenderLevelStageEvent event) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        if (level == null) return;
        var realms = RealmSets.of(level).all();
        if (realms.isEmpty() || realms.stream().noneMatch(RealmVisibility::permitsView)) {
            close();
            return;
        }
        // Forge 1.20.1 在 AFTER_LEVEL 给的是投影栈，逆视图旋转保留了镜头的滚转角。
        var view = new Matrix4f().set(RenderSystem.getInverseViewRotationMatrix()).transpose();
        var renderer = new MirrorRenderer(view, event.getProjectionMatrix(), event.getCamera().getPosition(),
                event.getPartialTick(), ClientConfig.quality());
        var state = State.capture();
        try (var stack = MemoryStack.stackPush()) {
            if (state.scissor) glDisable(GL_SCISSOR_TEST);
            glColorMaski(0, true, true, true, true);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            RenderSystem.blendEquation(GL_FUNC_ADD);
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(true);
            if (bind(mc.getMainRenderTarget())) {
                RenderSystem.enableDepthTest();
                RenderSystem.depthFunc(GL_LEQUAL);
                glClearBufferfv(GL_DEPTH, 0, stack.floats(1.0F));
            } else {
                mc.getMainRenderTarget().bindWrite(true);
                RenderSystem.disableDepthTest();
            }
            for (Realm realm : realms) {
                if (RealmVisibility.permitsView(realm)) renderer.render(level, realm);
            }
        } finally {
            state.restore();
        }
    }

    private record State(RealmPostChain.GlSnapshot scene, boolean cull, boolean scissor, int[] mask,
                         int depthFunc, int program, int unit, int texture) {
        static State capture() {
            int[] mask = new int[4];
            glGetIntegerv(GL_COLOR_WRITEMASK, mask);
            int unit = GlStateManager._getActiveTexture();
            RenderSystem.activeTexture(GL_TEXTURE0);
            return new State(RealmPostChain.GlSnapshot.capture(), glIsEnabled(GL_CULL_FACE), glIsEnabled(GL_SCISSOR_TEST),
                    mask, glGetInteger(GL_DEPTH_FUNC), glGetInteger(GL_CURRENT_PROGRAM), unit, glGetInteger(GL_TEXTURE_BINDING_2D));
        }

        void restore() {
            BufferUploader.reset();
            if (program != 0) GlStateManager._glUseProgram(program);
            RenderSystem.activeTexture(GL_TEXTURE0);
            RenderSystem.bindTexture(texture);
            RenderSystem.activeTexture(unit);
            RenderSystem.depthFunc(depthFunc);
            if (cull) RenderSystem.enableCull();
            if (scissor) glEnable(GL_SCISSOR_TEST);
            glColorMaski(0, mask[0] != 0, mask[1] != 0, mask[2] != 0, mask[3] != 0);
            scene.restore();
        }
    }

    private boolean bind(RenderTarget main) {
        if (width != main.width || height != main.height) {
            close();
            width = main.width;
            height = main.height;
            framebuffer = GlStateManager.glGenFramebuffers();
            depth = glGenRenderbuffers();
            int previous = glGetInteger(GL_RENDERBUFFER_BINDING);
            glBindRenderbuffer(GL_RENDERBUFFER, depth);
            glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, width, height);
            glBindRenderbuffer(GL_RENDERBUFFER, previous);
            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
            glFramebufferRenderbuffer(GL_DRAW_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, depth);
        }
        if (direct) return false;
        GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, framebuffer);
        glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, main.getColorTextureId(), 0);
        if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
            Avernus.LOGGER.warn("主颜色纹理无法共用，镜子改为无深度绘制");
            direct = true;
            return false;
        }
        RenderSystem.viewport(0, 0, width, height);
        return true;
    }

    @Override
    public void close() {
        if (framebuffer != 0) GlStateManager._glDeleteFramebuffers(framebuffer);
        if (depth != 0) glDeleteRenderbuffers(depth);
        framebuffer = depth = width = height = 0;
        direct = false;
    }
}

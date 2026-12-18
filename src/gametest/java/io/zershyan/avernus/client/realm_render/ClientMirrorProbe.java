package io.zershyan.avernus.client.realm_render;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import io.zershyan.avernus.Avernus;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Arrays;

import static org.lwjgl.opengl.GL11.*;
import static org.lwjgl.opengl.GL30.*;

/** 在镜子独立绘制前后对比同一帧，避免把粒子、闪光或上一帧误认为镜子。 */
@Mod.EventBusSubscriber(modid = Avernus.MODID, value = Dist.CLIENT)
public final class ClientMirrorProbe {
    private static final int SIZE = 192;
    private static boolean pending;
    private static int changed = -1;
    private static Sample before;
    private static int target, depthFunc;
    private static boolean depthWrite;
    private static boolean scissor;
    private static final int[] BOX = new int[4], MASK = new int[4];

    static boolean check(String stage, boolean visible) {
        if (changed < 0) {
            pending = true;
            return false;
        }
        if (visible ? changed < 100 : changed != 0) throw new AssertionError(stage + " 镜子像素变化异常：" + changed);
        Avernus.LOGGER.info("CLIENT_REGRESSION mirror {} PASSED pixels={}", stage, changed);
        changed = -1;
        return true;
    }

    @SubscribeEvent
    public static void before(RenderLevelStageEvent event) {
        if (!pending || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        before = Sample.read();
        target = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        depthWrite = glGetBoolean(GL_DEPTH_WRITEMASK);
        depthFunc = glGetInteger(GL_DEPTH_FUNC);
        scissor = glIsEnabled(GL_SCISSOR_TEST);
        glGetIntegerv(GL_SCISSOR_BOX, BOX);
        glGetIntegerv(GL_COLOR_WRITEMASK, MASK);
        // 模拟合成后残留的绘制目标、裁剪和写入限制。
        GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, 0);
        RenderSystem.depthMask(false);
        RenderSystem.depthFunc(GL_NEVER);
        glEnable(GL_SCISSOR_TEST);
        glScissor(0, 0, 0, 0);
        glColorMaski(0, false, false, false, false);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void after(RenderLevelStageEvent event) {
        if (!pending || event.getStage() != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        try {
            int[] mask = new int[4];
            glGetIntegerv(GL_COLOR_WRITEMASK, mask);
            if (!glIsEnabled(GL_SCISSOR_TEST) || !Arrays.equals(mask, new int[4])) throw new AssertionError("镜子未还原裁剪或颜色写入状态");
            if (glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING) != 0 || glGetBoolean(GL_DEPTH_WRITEMASK)
                    || glGetInteger(GL_DEPTH_FUNC) != GL_NEVER) throw new AssertionError("绘制镜子后未还原光影状态");
            Sample after = Sample.read();
            if (!Arrays.equals(before.depth, after.depth)) throw new AssertionError("镜子改写了世界深度");
            changed = 0;
            for (int i = 0; i < before.color.length; i++) {
                if (before.color[i] != after.color[i]) changed++;
            }
        } finally {
            glColorMaski(0, MASK[0] != 0, MASK[1] != 0, MASK[2] != 0, MASK[3] != 0);
            glScissor(BOX[0], BOX[1], BOX[2], BOX[3]);
            if (!scissor) glDisable(GL_SCISSOR_TEST);
            GlStateManager._glBindFramebuffer(GL_DRAW_FRAMEBUFFER, target);
            RenderSystem.depthMask(depthWrite);
            RenderSystem.depthFunc(depthFunc);
            pending = false;
            before = null;
        }
    }

    private record Sample(int[] color, float[] depth) {
        static Sample read() {
            var main = Minecraft.getInstance().getMainRenderTarget();
            int x = (main.width - SIZE) / 2, y = (main.height - SIZE) / 2;
            int previous = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
            GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, main.frameBufferId);
            try {
                var sample = new Sample(new int[SIZE * SIZE], new float[SIZE * SIZE]);
                glReadPixels(x, y, SIZE, SIZE, GL_RGBA, GL_UNSIGNED_BYTE, sample.color);
                glReadPixels(x, y, SIZE, SIZE, GL_DEPTH_COMPONENT, GL_FLOAT, sample.depth);
                return sample;
            } finally {
                GlStateManager._glBindFramebuffer(GL_READ_FRAMEBUFFER, previous);
            }
        }
    }
}

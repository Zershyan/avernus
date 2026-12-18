package io.zershyan.avernus.mixin.avernus.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.zershyan.avernus.client.realm_render.RealmEnclosure;
import io.zershyan.avernus.client.realm_render.RealmVisibility;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public abstract class MixinEntityRenderDispatcher {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void avernus$filter(Entity entity, Frustum frustum, double camX, double camY, double camZ,
                                CallbackInfoReturnable<Boolean> cir) {
        if (RealmVisibility.hidesEntity(entity) || !RealmEnclosure.keeps(entity)) cir.setReturnValue(false);
    }

    /** 乘客等不经过常规剔除的绘制路径也要遵守虚隐。 */
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void avernus$hideVeiled(Entity entity, double x, double y, double z, float yaw, float partialTick,
                                    PoseStack poseStack, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (RealmVisibility.hidesEntity(entity)) ci.cancel();
    }
}

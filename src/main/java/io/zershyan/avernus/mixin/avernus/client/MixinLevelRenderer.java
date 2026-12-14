package io.zershyan.avernus.mixin.avernus.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;
import io.zershyan.avernus.client.realm_render.EmbeddiumTerrain;
import io.zershyan.avernus.client.realm_render.RealmEnvironment;
import io.zershyan.avernus.client.realm_render.RealmLighting;
import io.zershyan.avernus.client.realm_render.RealmRenderState;
import io.zershyan.avernus.realm.RealmSets;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.LightLayer;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelRenderer.class)
public abstract class MixinLevelRenderer {
    @Shadow private @Nullable ClientLevel level;

    /** 粒子与方块实体读取的光照：境面以上天空光取满，区块网格线程传入的不是 ClientLevel，不受影响。 */
    @WrapOperation(method = "getLightColor(Lnet/minecraft/world/level/BlockAndTintGetter;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;)I",
            at = @At(value = "INVOKE", ordinal = 0,
                    target = "Lnet/minecraft/world/level/BlockAndTintGetter;getBrightness(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/BlockPos;)I"))
    private static int avernus$openSky(BlockAndTintGetter getter, LightLayer layer, BlockPos pos, Operation<Integer> original) {
        return RealmLighting.skyLight(getter, pos, original.call(getter, layer, pos));
    }

    @Inject(method = "allChanged", at = @At("HEAD"))
    private void avernus$resetOnRebuild(CallbackInfo ci) {
        RealmRenderState.reset();
    }

    @Inject(method = "setLevel", at = @At("HEAD"))
    private void avernus$resetOnWorldChange(@Nullable ClientLevel next, CallbackInfo ci) {
        ClientLevel previous = level;
        if (next == previous) return;
        if (previous != null) RealmSets.of(previous).endUpdates();
        RealmRenderState.reset();
    }

    @Inject(method = "renderClouds", at = @At("HEAD"), cancellable = true)
    private void avernus$hideRealmClouds(CallbackInfo ci) {
        if (RealmEnvironment.hidesClouds()) ci.cancel();
    }

    /** Forge 1.20.1 的 AFTER_LEVEL 事件传入投影矩阵栈，此处使用实际的世界视图矩阵。 */
    @Inject(method = "renderLevel", at = @At("TAIL"))
    private void avernus$renderRealmEffects(PoseStack view, float partialTick, long finishTimeNano, boolean renderBlockOutline,
                                           Camera camera, GameRenderer gameRenderer, LightTexture lightTexture, Matrix4f projection,
                                           CallbackInfo ci) {
        EmbeddiumTerrain.drawDeferred(view, projection, camera.getPosition());
        RealmEnvironment.render(camera, view.last().pose(), projection, partialTick, ((LevelRenderer) (Object) this).getTicks());
    }
}

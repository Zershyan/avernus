package io.zershyan.avernus.mixin.avernus.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.zershyan.avernus.client.realm_render.RealmEnvironment;
import io.zershyan.avernus.client.realm_render.RealmLighting;
import io.zershyan.avernus.client.realm_render.RealmRenderState;
import io.zershyan.avernus.realm.RealmSets;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.LightLayer;
import org.jetbrains.annotations.Nullable;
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
}

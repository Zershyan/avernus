package io.zershyan.avernus.mixin.embeddium.client;

import com.mojang.blaze3d.vertex.PoseStack;
import io.zershyan.avernus.client.realm_render.EmbeddiumTerrain;
import io.zershyan.avernus.client.realm_render.RealmEnclosure;
import io.zershyan.avernus.client.realm_render.RealmRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 只接管地形绘制，保留外层的 Forge 阶段事件与 Embeddium 设备管理。 */
@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.render.SodiumWorldRenderer", remap = false)
public abstract class MixinSodiumWorldRenderer {
    @Shadow private ClientLevel world;

    @Inject(method = "setupTerrain", at = @At("HEAD"))
    private void avernus$prepare(CallbackInfo ci) {
        if (world != null) RealmRenderState.prepareEmbeddium(world, Minecraft.getInstance().gameRenderer.getMainCamera());
    }

    @Inject(method = "scheduleRebuildForChunk", at = @At("HEAD"))
    private void avernus$invalidate(int x, int y, int z, boolean urgent, CallbackInfo ci) {
        EmbeddiumTerrain.invalidate(world, x, y, z);
    }

    @Inject(method = "drawChunkLayer", at = @At("HEAD"), cancellable = true)
    private void avernus$enclosed(RenderType layer, PoseStack view, double x, double y, double z, CallbackInfo ci) {
        if (RealmRenderState.active() && RealmEnclosure.active()) {
            EmbeddiumTerrain.draw(layer, view, x, y, z);
            ci.cancel();
        }
    }

    @Inject(method = "drawChunkLayer", at = @At("RETURN"))
    private void avernus$surface(RenderType layer, PoseStack view, double x, double y, double z, CallbackInfo ci) {
        if (RealmRenderState.active() && !RealmEnclosure.active()) EmbeddiumTerrain.draw(layer, view, x, y, z);
    }
}

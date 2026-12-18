package io.zershyan.avernus.mixin.sodium.client;

import io.zershyan.avernus.client.realm_render.RealmEnclosure;
import io.zershyan.avernus.client.realm_render.RealmRenderState;
import io.zershyan.avernus.client.realm_render.SodiumTerrain;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer", remap = false)
public abstract class MixinSodiumWorldRenderer {
    @Shadow private ClientLevel level;

    @Inject(method = "setupTerrain", at = @At("HEAD"))
    private void avernus$prepare(CallbackInfo ci) {
        if (level != null) RealmRenderState.prepareSodium(level, Minecraft.getInstance().gameRenderer.getMainCamera());
    }

    @Inject(method = "scheduleRebuildForChunk", at = @At("HEAD"))
    private void avernus$invalidate(int x, int y, int z, boolean urgent, CallbackInfo ci) {
        SodiumTerrain.invalidate(level, x, y, z);
    }

    @Inject(method = "drawChunkLayer", at = @At("HEAD"), cancellable = true)
    private void avernus$enclosed(CallbackInfo ci) {
        if (RealmRenderState.active() && RealmEnclosure.active()) ci.cancel();
    }
}

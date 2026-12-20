package io.zershyan.avernus.mixin.avernus.client;

import io.zershyan.avernus.realm.RealmPhysics;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 远程玩家的落地状态由数据包设置；领域几何改变后在本机补按有效地形校验。 */
@Mixin(RemotePlayer.class)
public abstract class MixinRemotePlayer {
    @Inject(method = "aiStep", at = @At("RETURN"))
    private void avernus$maintainGround(CallbackInfo ci) {
        RealmPhysics.maintainRemoteGround((Entity) (Object) this);
    }
}

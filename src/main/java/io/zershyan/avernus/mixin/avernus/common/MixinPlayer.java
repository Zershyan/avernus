package io.zershyan.avernus.mixin.avernus.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.zershyan.avernus.realm.RealmPhysics;
import io.zershyan.avernus.realm.RealmProtection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
public abstract class MixinPlayer {
    @WrapOperation(method = {"travel", "freeAt"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState avernus$movementBlock(Level level, BlockPos pos, Operation<BlockState> original) {
        return RealmPhysics.interior(level, (Player) (Object) this, pos, original.call(level, pos));
    }

    @Inject(method = "blockActionRestricted", at = @At("HEAD"), cancellable = true)
    private void avernus$restrictBreak(Level level, BlockPos pos, GameType gameMode, CallbackInfoReturnable<Boolean> cir) {
        if (RealmProtection.isProtected(level, (Player) (Object) this, pos)) cir.setReturnValue(true);
    }

    @Inject(method = "mayUseItemAt", at = @At("HEAD"), cancellable = true)
    private void avernus$restrictUse(BlockPos pos, Direction facing, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        Player player = (Player) (Object) this;
        if (RealmProtection.isProtected(player.level(), player, pos)) cir.setReturnValue(false);
    }
}

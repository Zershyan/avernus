package io.zershyan.avernus.mixin.avernus.common;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.zershyan.avernus.realm.RealmManager;
import io.zershyan.avernus.realm.RealmPhysics;
import io.zershyan.avernus.realm.RealmPresenceTracker;
import io.zershyan.avernus.realm.RealmSets;
import io.zershyan.avernus.realm.RealmTerrain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.RelativeMovement;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;
import java.util.function.Function;

/** 实体内部状态（窒息、方块内效果、脚下方块、速度/跳跃系数）与流体接触读取有效地形。 */
@Mixin(Entity.class)
public abstract class MixinEntity {
    @Shadow protected Vec3 stuckSpeedMultiplier;
    @Shadow protected abstract void waterSwimSound();

    @Inject(method = "walkingStepSound", at = @At("HEAD"), cancellable = true)
    private void avernus$quietMirrorSteps(BlockPos pos, BlockState state, CallbackInfo ci) {
        if (!((Object) this instanceof Player player)) return;
        var realm = RealmPhysics.realmAt(player.level(), player, pos);
        if (realm == null) return;
        // 原版涉水时会叠加水底方块的脚步声，弱水只保留水声。
        if (player.isInWater() && !RealmTerrain.fluidState(realm, player.getBlockY()).isEmpty()) waterSwimSound();
        ci.cancel();
    }

    @Inject(method = "move", at = @At("HEAD"))
    private void avernus$releaseHiddenBlock(CallbackInfo ci) {
        if (stuckSpeedMultiplier == Vec3.ZERO) return;
        Entity entity = (Entity) (Object) this;
        // 蛛网等方块的减速会留到下次移动，波纹未完全经过时保留境外接触。
        if (RealmPhysics.coverage(entity, entity.getBoundingBox()) == RealmPhysics.Coverage.FULL) {
            stuckSpeedMultiplier = Vec3.ZERO;
        }
    }

    @Inject(method = "teleportTo(DDD)V", at = @At("RETURN"))
    private void avernus$snapPosition(CallbackInfo ci) {
        RealmManager.ownerTeleported((Entity) (Object) this);
    }

    @Inject(method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FF)Z", at = @At("RETURN"))
    private void avernus$snapSameLevel(ServerLevel level, double x, double y, double z, Set<RelativeMovement> relative,
                                       float yaw, float pitch, CallbackInfoReturnable<Boolean> ci) {
        Entity entity = (Entity) (Object) this;
        if (ci.getReturnValueZ() && entity.level() == level) RealmManager.ownerTeleported(entity);
    }

    @Inject(method = "checkFallDamage", at = @At("HEAD"))
    private void avernus$beforeFallCheck(double dy, boolean onGround, BlockState state, BlockPos pos, CallbackInfo ci) {
        if ((Object) this instanceof LivingEntity living) RealmPresenceTracker.beforeFallCheck(living, onGround, dy, pos);
    }

    @Inject(method = "checkFallDamage", at = @At("RETURN"))
    private void avernus$afterFallCheck(double dy, boolean onGround, BlockState state, BlockPos pos, CallbackInfo ci) {
        if (onGround && (Object) this instanceof LivingEntity living && !living.level().isClientSide) {
            RealmPresenceTracker.consumeFallGuard(living);
        }
    }

    @Inject(method = "isInWall", at = @At("HEAD"), cancellable = true)
    private void avernus$checkSuffocation(CallbackInfoReturnable<Boolean> cir) {
        Entity entity = (Entity) (Object) this;
        if (entity.noPhysics || RealmPhysics.coverage(entity, entity.getBoundingBox()) == RealmPhysics.Coverage.NONE) return;
        float width = entity.getBbWidth() * 0.8F;
        AABB eyes = AABB.ofSize(entity.getEyePosition(), width, 1.0E-6, width);
        cir.setReturnValue(entity.level().collidesWithSuffocatingBlock(entity, eyes));
    }

    @ModifyArg(method = "checkFallDamage", at = @At(value = "INVOKE", remap = false,
            target = "Ljava/util/Optional;map(Ljava/util/function/Function;)Ljava/util/Optional;"))
    private Function<BlockPos, BlockState> avernus$landingBlock(Function<BlockPos, BlockState> read) {
        Entity entity = (Entity) (Object) this;
        Level level = entity.level();
        return RealmSets.of(level).isEmpty() ? read : pos -> RealmPhysics.interior(level, entity, pos, read.apply(pos));
    }

    @WrapOperation(method = {"checkInsideBlocks", "getBlockSpeedFactor", "getBlockJumpFactor",
            "getOnPos(F)Lnet/minecraft/core/BlockPos;", "getBlockStateOn", "getBlockStateOnLegacy", "isInBubbleColumn", "move"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState avernus$interior(Level level, BlockPos pos, Operation<BlockState> original) {
        return RealmPhysics.interior(level, (Entity) (Object) this, pos, original.call(level, pos));
    }

    @WrapOperation(method = "moveTowardsClosestSpace", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState avernus$pushOut(Level level, BlockPos pos, Operation<BlockState> original) {
        return RealmPhysics.collision(level, (Entity) (Object) this, pos, original.call(level, pos));
    }

    @WrapOperation(method = "updateFluidHeightAndDoFluidPushing(Ljava/util/function/Predicate;)V",
            at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;getHeight(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)F"))
    private float avernus$surface(FluidState fluid, BlockGetter level, BlockPos pos, Operation<Float> original) {
        float height = RealmPhysics.surfaceHeight(level, (Entity) (Object) this, pos, fluid);
        return height < 0.0F ? original.call(fluid, level, pos) : height;
    }

    @WrapOperation(method = "updateFluidHeightAndDoFluidPushing(Ljava/util/function/Predicate;)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;getFlow(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 avernus$stillWater(FluidState fluid, BlockGetter level, BlockPos pos, Operation<Vec3> original) {
        var realm = RealmPhysics.realmAt(RealmPhysics.levelOf(level), (Entity) (Object) this, pos);
        return realm != null && pos.getY() == realm.height() - 1 ? Vec3.ZERO : original.call(fluid, level, pos);
    }

    @WrapOperation(method = "updateFluidHeightAndDoFluidPushing(Ljava/util/function/Predicate;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"))
    private FluidState avernus$fluid(Level level, BlockPos pos, Operation<FluidState> original) {
        return RealmPhysics.fluid(level, (Entity) (Object) this, pos, original.call(level, pos));
    }

    @ModifyReturnValue(method = "getFeetBlockState", at = @At("RETURN"))
    private BlockState avernus$feet(BlockState real) {
        Entity entity = (Entity) (Object) this;
        return RealmPhysics.interior(entity.level(), entity, entity.blockPosition(), real);
    }

    @ModifyReturnValue(method = "getEyeInFluidType", at = @At("RETURN"), remap = false)
    private FluidType avernus$eyeFluid(FluidType real) {
        FluidState effective = RealmPhysics.eyeFluid((Entity) (Object) this);
        return effective == null ? real : effective.getFluidType();
    }

    @WrapOperation(method = "isFree(Lnet/minecraft/world/phys/AABB;)Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;containsAnyLiquid(Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean avernus$liquidObstacle(Level level, AABB box, Operation<Boolean> original) {
        Entity entity = (Entity) (Object) this;
        return RealmPhysics.coverage(entity, box) == RealmPhysics.Coverage.NONE
                ? original.call(level, box) : RealmPhysics.containsLiquid(level, entity, box);
    }
}

package io.zershyan.avernus.mixin.avernus.common;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.zershyan.avernus.realm.RealmPhysics;
import io.zershyan.avernus.util.mixin.avernus.common.IMixinPathNavigationRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** 每次寻路创建的区域视图绑定发起者，供有效地形按主体解析隔绝与重叠。 */
@Mixin(PathNavigation.class)
public abstract class MixinPathNavigation {
    @Shadow
    @Final
    protected Mob mob;

    @WrapOperation(method = {"getGroundY", "trimPath", "isStableDestination"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState avernus$pathBlock(Level level, BlockPos pos, Operation<BlockState> original) {
        return RealmPhysics.collision(level, mob, pos, original.call(level, pos));
    }

    @WrapOperation(method = "getGroundY", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/pathfinder/WalkNodeEvaluator;getFloorLevel(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)D"))
    private double avernus$floor(BlockGetter level, BlockPos pos, Operation<Double> original) {
        return RealmPhysics.floorLevel(mob, pos, () -> original.call(level, pos));
    }

    @Redirect(method = "createPath(Ljava/util/Set;IZIF)Lnet/minecraft/world/level/pathfinder/Path;",
            at = @At(value = "NEW", target = "(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/PathNavigationRegion;"))
    private PathNavigationRegion avernus$bindSubject(Level level, BlockPos from, BlockPos to) {
        PathNavigationRegion region = new PathNavigationRegion(level, from, to);
        ((IMixinPathNavigationRegion) region).avernus$setSubject(mob);
        return region;
    }
}

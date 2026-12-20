package io.zershyan.avernus.realm;

import io.zershyan.avernus.util.mixin.avernus.common.IMixinPathNavigationRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleSupplier;

/**
 * 有效世界查询：只在 Mixin 指定的调用路径上替换读到的方块/流体，绝不改写真实世界。
 * 碰撞视图让 H−2 及以下保底为实心；内部视图同样读取有效地形，不沿用被覆盖位置的原方块。
 */
public final class RealmPhysics {
    private static final FluidState EMPTY_FLUID = Fluids.EMPTY.defaultFluidState();
    private static final double GROUND_EPSILON = 1.0E-3;

    private RealmPhysics() {
    }

    public static @Nullable Level levelOf(BlockGetter getter) {
        if (getter instanceof Level level) return level;
        if (getter instanceof IMixinPathNavigationRegion region) return region.avernus$level();
        return null;
    }

    public static @Nullable Entity subjectOf(CollisionContext context) {
        return context instanceof EntityCollisionContext entityContext ? entityContext.getEntity() : null;
    }

    /** 该位置对主体生效的领域；无领域时快速返回。 */
    public static @Nullable Realm realmAt(@Nullable Level level, @Nullable Entity subject, BlockPos pos) {
        if (level == null) return null;
        RealmSet set = RealmSets.of(level);
        if (set.isEmpty()) return null;
        return set.geometryAt(subject, pos.getX(), pos.getZ(), level.getGameTime());
    }

    /** 波纹经过或实体移动时，眼部缓存可能仍是上一刻的真实流体。境面以下的实体按眼高独立判断。 */
    public static @Nullable FluidState eyeFluid(Entity subject) {
        Level level = subject.level();
        RealmSet realms = RealmSets.of(level);
        if (realms.isEmpty()) return null;
        double eyeY = subject.getEyeY();
        int y = Mth.floor(eyeY);
        for (Realm realm : realms.all()) {
            if (y < realm.height() - 1 && realm.belowSurface(subject)) continue;
            if (!realm.reaches(subject) || !realm.covers(subject.getBlockX(), subject.getBlockZ(), level.getGameTime())) continue;
            FluidState fluid = RealmTerrain.fluidState(realm, y);
            if (fluid.isEmpty() || eyeY >= (double) y + fluid.getOwnHeight()) return EMPTY_FLUID;
            if (subject.getVehicle() instanceof Boat boat && !boat.isUnderWater()
                    && boat.getBoundingBox().minY <= eyeY && eyeY <= boat.getBoundingBox().maxY) return EMPTY_FLUID;
            return fluid;
        }
        return null;
    }

    /** 碰撞、寻路与投射物入地使用的状态。 */
    public static BlockState collision(@Nullable Level level, @Nullable Entity subject, BlockPos pos, BlockState real) {
        return interior(level, subject, pos, real);
    }

    /** 路点落脚高度：领域内按有效地形计算，否则交回原实现。 */
    public static double floorLevel(Mob mob, BlockPos pos, DoubleSupplier original) {
        Level level = mob.level();
        BlockPos below = pos.below();
        Realm realm = realmAt(level, mob, below);
        if (realm == null) return original.getAsDouble();
        VoxelShape shape = interior(realm, below, level.getBlockState(below)).getCollisionShape(level, below);
        return below.getY() + (shape.isEmpty() ? 0.0 : shape.max(Direction.Axis.Y));
    }

    /** 领域内的路径类型改在绑定发起者的寻路视图上查询；领域外返回 null 沿用原实现。 */
    public static @Nullable BlockPathTypes pathType(NodeEvaluator evaluator, Mob mob, BlockPos pos) {
        Level level = mob.level();
        if (realmAt(level, mob, pos) == null) return null;
        PathNavigationRegion region = new PathNavigationRegion(level, pos.offset(-2, -2, -2), pos.offset(2, 2, 2));
        ((IMixinPathNavigationRegion) region).avernus$setSubject(mob);
        return evaluator.getBlockPathType(region, pos.getX(), pos.getY(), pos.getZ(), mob);
    }

    public static BlockState interior(@Nullable Level level, @Nullable Entity subject, BlockPos pos, BlockState real) {
        return interior(realmAt(level, subject, pos), pos, real);
    }

    public static BlockState interior(@Nullable Realm realm, BlockPos pos, BlockState real) {
        if (realm == null) return real;
        return RealmTerrain.physicsState(RealmTerrain.classify(realm, real, pos.getY()));
    }

    public static float surfaceHeight(BlockGetter getter, @Nullable Entity subject, BlockPos pos, FluidState state) {
        return surfaceHeight(realmAt(levelOf(getter), subject, pos), pos, state);
    }

    /** 弱水上方的原水不能抬高虚拟水面；负数表示沿用原实现。 */
    public static float surfaceHeight(@Nullable Realm realm, BlockPos pos, FluidState state) {
        return realm != null && pos.getY() == realm.height() - 1 && state.getType().isSame(Fluids.WATER)
                ? state.getOwnHeight() : -1.0F;
    }

    public static FluidState fluid(@Nullable Level level, @Nullable Entity subject, BlockPos pos, FluidState real) {
        return fluid(realmAt(level, subject, pos), pos, real);
    }

    public static FluidState fluid(@Nullable Realm realm, BlockPos pos, FluidState real) {
        return realm == null ? real : RealmTerrain.fluidState(realm, pos.getY());
    }

    public enum Coverage { NONE, PARTIAL, FULL }

    public static Coverage coverage(Entity subject, AABB box) {
        Level level = subject.level();
        RealmSet realms = RealmSets.of(level);
        if (realms.isEmpty()) return Coverage.NONE;
        long time = level.getGameTime();
        boolean covered = false, exposed = false;
        int maxX = Mth.floor(box.maxX - 1.0E-7), maxZ = Mth.floor(box.maxZ - 1.0E-7);
        for (int x = Mth.floor(box.minX + 1.0E-7); x <= maxX; x++) {
            for (int z = Mth.floor(box.minZ + 1.0E-7); z <= maxZ; z++) {
                if (realms.geometryAt(subject, x, z, time) == null) exposed = true;
                else covered = true;
                if (covered && exposed) return Coverage.PARTIAL;
            }
        }
        return covered ? Coverage.FULL : Coverage.NONE;
    }

    public static boolean containsLiquid(Level level, Entity subject, AABB box) {
        for (BlockPos pos : BlockPos.betweenClosed(Mth.floor(box.minX), Mth.floor(box.minY), Mth.floor(box.minZ),
                Mth.ceil(box.maxX) - 1, Mth.ceil(box.maxY) - 1, Mth.ceil(box.maxZ) - 1)) {
            if (!fluid(level, subject, pos, level.getFluidState(pos)).isEmpty()) return true;
        }
        return false;
    }

    /** 远程玩家的位置和速度独立插值，着地只看插值后的脚底支撑。 */
    public static void maintainRemoteGround(Player player) {
        Level level = player.level();
        AABB box = player.getBoundingBox();
        if (!level.isClientSide || player.isPassenger() || player.getAbilities().flying || player.isFallFlying()
                || coverage(player, box) == Coverage.NONE || player.isSpectator()) return;
        AABB feet = new AABB(box.minX, box.minY - GROUND_EPSILON, box.minZ, box.maxX, box.minY + GROUND_EPSILON, box.maxZ);
        boolean supported = false;
        for (VoxelShape shape : level.getCollisions(player, feet)) {
            if (!shape.isEmpty() && shape.max(Direction.Axis.Y) <= feet.maxY) {
                supported = true;
                break;
            }
        }
        if (player.onGround() != supported) player.setOnGround(supported);
    }
}

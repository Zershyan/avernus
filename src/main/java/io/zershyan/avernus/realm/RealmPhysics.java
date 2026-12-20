package io.zershyan.avernus.realm;

import io.zershyan.avernus.util.mixin.avernus.common.IMixinPathNavigationRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.BlockPathTypes;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.function.DoubleSupplier;

/**
 * 有效世界查询：只在 Mixin 指定的调用路径上替换读到的方块/流体，绝不改写真实世界。
 * 碰撞视图让 H−2 及以下保底为实心；内部视图同样读取有效地形，不沿用被覆盖位置的原方块。
 */
public final class RealmPhysics {
    private static final FluidState EMPTY_FLUID = Fluids.EMPTY.defaultFluidState();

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

    /** 眼部流体按眼睛所在层查询，不用脚底高度；境面下紧邻的一层也涉及水面高度。 */
    public static @Nullable Realm eyeFluidRealmAt(Entity subject, BlockPos pos) {
        Level level = subject.level();
        long time = level.getGameTime();
        for (Realm realm : RealmSets.of(level).all()) {
            if (pos.getY() >= realm.height() - 2 && realm.reaches(subject) && realm.covers(pos.getX(), pos.getZ(), time)) return realm;
        }
        return null;
    }

    private static RealmTerrain.Kind kind(Realm realm, BlockState real, BlockPos pos) {
        return RealmTerrain.classify(realm, real, pos.getY());
    }

    /** 碰撞、寻路与投射物入地使用的状态。 */
    public static BlockState collision(@Nullable Level level, @Nullable Entity subject, BlockPos pos, BlockState real) {
        Realm realm = realmAt(level, subject, pos);
        return realm == null ? real : RealmTerrain.physicsState(kind(realm, real, pos));
    }

    /** 路点落脚高度：领域内按有效地形计算，否则交回原实现。 */
    public static double floorLevel(Mob mob, BlockPos pos, DoubleSupplier original) {
        Level level = mob.level();
        BlockPos below = pos.below();
        if (realmAt(level, mob, below) == null) return original.getAsDouble();
        VoxelShape shape = collision(level, mob, below, level.getBlockState(below)).getCollisionShape(level, below);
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
        return RealmTerrain.physicsState(kind(realm, real, pos));
    }

    public static float surfaceHeight(BlockGetter getter, @Nullable Entity subject, BlockPos pos, FluidState state) {
        return surfaceHeight(realmAt(levelOf(getter), subject, pos), getter, pos, state);
    }

    /** 仅在虚拟层或紧邻其下的流体表面接管高度；负数表示沿用原实现。 */
    public static float surfaceHeight(@Nullable Realm realm, BlockGetter getter, BlockPos pos, FluidState state) {
        if (realm == null || state.isEmpty() || !(state.getType() instanceof FlowingFluid)) return -1.0F;
        int layer = realm.height() - 1;
        if (pos.getY() == layer) return state.getOwnHeight();
        if (pos.getY() != layer - 1) return -1.0F;
        BlockPos above = pos.above();
        return kind(realm, getter.getBlockState(above), above) == RealmTerrain.Kind.WATER && state.getType().isSame(Fluids.WATER)
                ? 1.0F : state.getOwnHeight();
    }

    public static FluidState fluid(@Nullable Level level, @Nullable Entity subject, BlockPos pos, FluidState real) {
        return level == null ? real : fluid(realmAt(level, subject, pos), level, pos, real);
    }

    public static FluidState fluid(@Nullable Realm realm, BlockGetter level, BlockPos pos, FluidState real) {
        if (realm == null || pos.getY() < realm.height() - 1) return real;
        if (pos.getY() >= realm.height()) return EMPTY_FLUID;
        return kind(realm, level.getBlockState(pos), pos) == RealmTerrain.Kind.WATER ? RealmTerrain.WATER_FLUID : EMPTY_FLUID;
    }

    /** 客户端远程玩家不能自行落地检测：领域地板存在时按本地碰撞补齐服务端未同步到的 onGround。 */
    public static void maintainRemoteGround(Entity entity) {
        Level level = entity.level();
        if (!level.isClientSide || entity.isPassenger() || entity.isSpectator() || entity.getDeltaMovement().y > 1.0E-4) return;
        if (!RealmSets.of(level).anyCovers(entity.getBlockX(), entity.getBlockZ(), level.getGameTime())) return;
        boolean supported = false;
        for (var shape : level.getBlockCollisions(entity, entity.getBoundingBox().move(0.0, -0.05, 0.0))) {
            if (!shape.isEmpty()) {
                supported = true;
                break;
            }
        }
        if (supported && !entity.onGround()) entity.setOnGround(true);
    }
}

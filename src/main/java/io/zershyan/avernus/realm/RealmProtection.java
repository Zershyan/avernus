package io.zershyan.avernus.realm;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** 普通领域保护真实方块；隔绝领域仅限制开镜者的操作。 */
public final class RealmProtection {
    private RealmProtection() {
    }

    public static boolean isProtected(@Nullable Level level, BlockPos pos) {
        return isProtected(level, null, pos);
    }

    public static boolean isProtected(@Nullable Level level, @Nullable Entity subject, BlockPos pos) {
        return level != null && RealmSets.of(level).ruleAt(subject, pos.getX(), pos.getZ(), level.getGameTime()) != null;
    }

    public static boolean isProtected(BlockGetter getter, BlockPos pos) {
        return isProtected(RealmPhysics.levelOf(getter), pos);
    }

    public static boolean forbidsUse(UseOnContext context) {
        BlockPos clicked = context.getClickedPos();
        var player = context.getPlayer();
        var level = context.getLevel();
        return isProtected(level, player, clicked) || isProtected(level, player, clicked.relative(context.getClickedFace()));
    }

    public static boolean blocksMutation(Level level, BlockPos pos, BlockState before, BlockState after) {
        return blocksMutation(level, null, pos, before, after);
    }

    /** 同类方块的属性更新不是破坏，空气与纯流体也允许替换。 */
    public static boolean blocksMutation(Level level, @Nullable Entity subject, BlockPos pos, BlockState before, BlockState after) {
        return before.getBlock() != after.getBlock() && protectsReplacement(level, subject, pos, before);
    }

    public static boolean protectsReplacement(Level level, BlockPos pos, BlockState replaced) {
        return protectsReplacement(level, null, pos, replaced);
    }

    private static boolean protectsReplacement(Level level, @Nullable Entity subject, BlockPos pos, BlockState replaced) {
        return !replaced.isAir() && !RealmTerrain.isPureFluid(replaced) && isProtected(level, subject, pos);
    }
}

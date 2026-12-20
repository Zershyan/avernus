package io.zershyan.avernus.gametest;

import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.api.realm.MirrorForm;
import io.zershyan.avernus.api.realm.RealmResult;
import io.zershyan.avernus.realm.Realm;
import io.zershyan.avernus.realm.RealmManager;
import io.zershyan.avernus.realm.RealmPhysics;
import io.zershyan.avernus.realm.RealmSets;
import io.zershyan.avernus.registry.AvernusRealmAspects;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** 玩家反馈的领域物理回归测试。 */
@PrefixGameTestTemplate(false)
@GameTestHolder(Avernus.MODID)
public final class PlayerFeedbackScenarios {
    private static final String TEMPLATE = "empty";
    private static final int TIMEOUT = 400;
    private static final int H = 2;

    private PlayerFeedbackScenarios() {
    }

    @GameTest(templateNamespace = "avernus", template = TEMPLATE, batch = "feedback_jump", timeoutTicks = TIMEOUT)
    public static void jumpIsNotBlockedByOriginalBlockAboveRealm(GameTestHelper helper) {
        floor(helper);
        helper.setBlock(6, H + 1, 8, Blocks.STONE);
        Realm realm = open(helper);
        helper.startSequence()
                .thenWaitUntil(() -> assertCovered(helper, realm, 6, 8, 6, 8))
                .thenExecute(() -> {
                    try {
                        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(6.5, H, 8.5));
                        pig.setOnGround(true);
                        double before = pig.getY();
                        pig.setDeltaMovement(0.0, 0.42, 0.0);
                        pig.move(MoverType.SELF, pig.getDeltaMovement());
                        helper.assertTrue(pig.getY() - before > 0.3,
                                "领域上方的原方块不应阻挡起跳，实际上升 " + (pig.getY() - before));
                    } finally {
                        close(helper, realm);
                    }
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = TEMPLATE, batch = "feedback_water", timeoutTicks = TIMEOUT)
    public static void originalWaterAboveRealmDoesNotDrown(GameTestHelper helper) {
        floor(helper);
        helper.setBlock(6, H, 8, Blocks.WATER);
        helper.setBlock(6, H + 1, 8, Blocks.WATER);
        Realm realm = open(helper);
        helper.startSequence()
                .thenWaitUntil(() -> assertCovered(helper, realm, 6, 8, 6, 8))
                .thenExecute(() -> {
                    try {
                        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(6.5, H, 8.5));
                        pig.setAirSupply(-19);
                        pig.baseTick();
                        helper.assertFalse(pig.isEyeInFluid(FluidTags.WATER),
                                "领域上方的原水应被消隐，不应让实体窒息");
                        helper.assertTrue(pig.getAirSupply() > -19, "露出虚拟水面后应恢复氧气");
                    } finally {
                        close(helper, realm);
                    }
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = TEMPLATE, batch = "feedback_water_surface", timeoutTicks = TIMEOUT)
    public static void originalWaterAtRealmSurfaceDoesNotDrown(GameTestHelper helper) {
        floor(helper);
        helper.setBlock(6, H - 1, 8, Blocks.WATER);
        Realm realm = open(helper);
        Pig[] pig = new Pig[1];
        helper.startSequence()
                .thenWaitUntil(() -> assertCovered(helper, realm, 6, 8, 6, 8))
                .thenExecute(() -> pig[0] = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(6.5, H, 8.5)))
                .thenIdle(10)
                .thenExecute(() -> {
                    try {
                        Pig p = pig[0];
                        helper.assertFalse(p.isEyeInFluid(FluidTags.WATER), "境面原水不应让实体窒息");
                        helper.assertFalse(p.isInWater(), "境面原水应化为实心方块");
                        double expectedY = helper.absoluteVec(new Vec3(0.0, H, 0.0)).y;
                        helper.assertTrue(p.getY() >= expectedY - 1.0E-3, "实体应站在强化后的境面上，实际 y=" + p.getY());
                    } finally {
                        close(helper, realm);
                    }
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = TEMPLATE, batch = "feedback_hidden_support", timeoutTicks = TIMEOUT)
    public static void hiddenSupportIgnoresOriginalBlockEffects(GameTestHelper helper) {
        floor(helper);
        helper.setBlock(6, H - 1, 8, Blocks.AIR);
        helper.setBlock(6, H - 2, 8, Blocks.HONEY_BLOCK);
        Realm realm = open(helper);
        helper.startSequence()
                .thenWaitUntil(() -> assertCovered(helper, realm, 6, 8, 6, 8))
                .thenExecute(() -> {
                    try {
                        BlockPos support = helper.absolutePos(new BlockPos(6, H - 2, 8));
                        helper.assertTrue(RealmPhysics.interior(realm, support, Blocks.HONEY_BLOCK.defaultBlockState()).is(Blocks.STONE),
                                "隐藏支撑层应读取领域石头，不沿用原方块的跳跃/速度系数");
                    } finally {
                        close(helper, realm);
                    }
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = TEMPLATE, batch = "feedback_other_collision", timeoutTicks = TIMEOUT)
    public static void otherMobIgnoresOriginalBlocksWithoutIsolation(GameTestHelper helper) {
        floor(helper);
        fill(helper, Blocks.STONE, 5, H, 7, 5, H + 2, 9);
        Realm realm = open(helper);
        helper.startSequence()
                .thenWaitUntil(() -> assertCovered(helper, realm, 5, 7, 5, 9))
                .thenExecute(() -> {
                    try {
                        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(4.5, H, 8.5));
                        BlockPos wall = helper.absolutePos(new BlockPos(5, H, 8));
                        helper.assertFalse(helper.getLevel()
                                        .getBlockCollisions(pig, new AABB(wall).deflate(0.01)).iterator().hasNext(),
                                "未打隔绝境印时，其他生物也应按领域规则无视原方块");
                        pig.move(MoverType.SELF, new Vec3(1.5, 0.0, 0.0));
                        double expectedX = helper.absoluteVec(new Vec3(5.5, 0.0, 0.0)).x;
                        helper.assertTrue(pig.getX() > expectedX, "其他生物应能穿过被抹平的墙体，实际 x=" + pig.getX());
                    } finally {
                        close(helper, realm);
                    }
                }).thenSucceed();
    }

    private static void floor(GameTestHelper helper) {
        fill(helper, Blocks.STONE, 0, H - 1, 0, 11, H - 1, 15);
    }

    private static void fill(GameTestHelper helper, Block block, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (BlockPos pos : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) helper.setBlock(pos, block);
    }

    private static Realm open(GameTestHelper helper) {
        for (Realm stale : List.copyOf(RealmSets.of(helper.getLevel()).all())) {
            RealmManager.emergencyClose(helper.getLevel(), stale);
        }
        ArmorStand owner = helper.spawn(EntityType.ARMOR_STAND, new Vec3(6.5, H, 2.5));
        MirrorForm form = new MirrorForm(AvernusRealmAspects.UMBRAL.getId(), List.of());
        helper.assertTrue(RealmManager.open(owner, form) == RealmResult.OPENED, "开境失败");
        return RealmManager.find(helper.getLevel().getServer(), owner.getUUID());
    }

    private static void close(GameTestHelper helper, Realm realm) {
        RealmManager.emergencyClose(helper.getLevel(), realm);
    }

    private static void assertCovered(GameTestHelper helper, Realm realm, int x0, int z0, int x1, int z1) {
        long time = helper.getLevel().getGameTime();
        for (BlockPos rel : BlockPos.betweenClosed(x0, 0, z0, x1, 0, z1)) {
            BlockPos pos = helper.absolutePos(rel);
            helper.assertTrue(realm.covers(pos.getX(), pos.getZ(), time), "波纹尚未覆盖 " + rel.toShortString());
        }
    }
}

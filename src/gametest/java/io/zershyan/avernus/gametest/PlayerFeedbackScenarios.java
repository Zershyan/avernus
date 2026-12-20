package io.zershyan.avernus.gametest;

import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.api.realm.MirrorForm;
import io.zershyan.avernus.api.realm.RealmResult;
import io.zershyan.avernus.realm.Realm;
import io.zershyan.avernus.realm.RealmManager;
import io.zershyan.avernus.realm.RealmSets;
import io.zershyan.avernus.registry.AvernusRealmAspects;
import io.zershyan.avernus.registry.AvernusRealmTraits;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.PlayLevelSoundEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** 玩家反馈的领域物理回归测试。 */
@PrefixGameTestTemplate(false)
@GameTestHolder(Avernus.MODID)
public final class PlayerFeedbackScenarios {
    private static final String TEMPLATE = "empty";
    private static final int TIMEOUT = 400;
    private static final int H = 2;

    private static Player player(GameTestHelper helper, int y) {
        Player player = helper.makeMockSurvivalPlayer();
        player.setPos(helper.absoluteVec(new Vec3(6.5, y, 8.5)));
        return player;
    }

    @GameTest(templateNamespace = "avernus", template = TEMPLATE, batch = "feedback_jump", timeoutTicks = TIMEOUT)
    public static void jumpIsNotBlockedByOriginalBlockAboveRealm(GameTestHelper helper) {
        floor(helper);
        fill(helper, Blocks.STONE, 6, H, 9, 6, H + 2, 9);
        helper.setBlock(6, H, 8, Blocks.LADDER);
        helper.setBlock(6, H + 1, 8, Blocks.COBWEB);
        helper.setBlock(6, H + 2, 8, Blocks.STONE);
        Player player = player(helper, H);
        player.move(MoverType.SELF, Vec3.ZERO);
        helper.assertTrue(player.onClimbable(), "开镜前应能攀爬原梯子");
        Realm realm = open(helper);
        helper.startSequence()
                .thenWaitUntil(() -> assertCovered(helper, realm, 6, 8, 6, 8))
                .thenExecute(() -> {
                    try {
                        helper.assertFalse(player.onClimbable(), "波纹覆盖后不应沿用开镜前缓存的梯子");
                        player.setOnGround(true);
                        player.setJumping(true);
                        player.jumpFromGround();
                        double start = player.getY();
                        double peak = start;
                        for (int tick = 0; tick < 16; tick++) {
                            player.travel(Vec3.ZERO);
                            helper.assertFalse(player.isInWall(), "跳过原顶板时不应判为卡墙");
                            peak = Math.max(peak, player.getY());
                        }
                        helper.assertTrue(peak - start > 1.2 && peak - start < 1.3, "原梯子、蛛网或顶板改变了跳高：" + (peak - start));
                        helper.assertTrue(player.onGround() && Math.abs(player.getY() - start) < 1.0E-5, "应落回境面");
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
        Player player = player(helper, H);
        player.setAirSupply(100);
        player.baseTick();
        helper.assertTrue(player.isEyeInFluid(FluidTags.WATER) && player.getAirSupply() < 100, "开镜前应在原水中耗氧");
        Realm realm = open(helper);
        helper.startSequence()
                .thenWaitUntil(() -> assertCovered(helper, realm, 6, 8, 6, 8))
                .thenExecute(() -> {
                    try {
                        helper.assertFalse(player.isEyeInFluid(FluidTags.WATER), "波纹覆盖后不应沿用开镜前眼部的积水状态");
                        float health = player.getHealth();
                        player.setAirSupply(-19);
                        for (int tick = 0; tick < 10; tick++) player.baseTick();
                        helper.assertTrue(player.getAirSupply() > 0 && player.getHealth() == health, "原水中应持续回氧且不受溺水伤害");
                        helper.assertTrue(!player.isInWater() && player.isFree(0, 0.4, 0), "原水不应再阻碍向上移动");
                        helper.assertBlockPresent(Blocks.WATER, 6, H + 1, 8);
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
                        Player player = player(helper, H - 1);
                        player.setOnGround(true);
                        player.jumpFromGround();
                        helper.assertTrue(player.getDeltaMovement().y > 0.35,
                                "隐藏支撑层的跳跃强度应取领域地形，实际 y 速度=" + player.getDeltaMovement().y);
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
                        helper.assertFalse(pig.getNavigation().isStableDestination(wall.above()), "消隐的石墙不能作为落脚点");
                        pig.move(MoverType.SELF, new Vec3(1.0, 0.0, 0.0));
                        helper.assertFalse(pig.isInWall(), "其他生物进入原墙体时不应窒息");
                        pig.move(MoverType.SELF, new Vec3(1.0, 0.0, 0.0));
                        double expectedX = helper.absoluteVec(new Vec3(5.5, 0.0, 0.0)).x;
                        helper.assertTrue(pig.getX() > expectedX, "其他生物应能穿过被抹平的墙体，实际 x=" + pig.getX());
                    } finally {
                        close(helper, realm);
                    }
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = TEMPLATE, batch = "feedback_path", timeoutTicks = TIMEOUT)
    public static void navigationIgnoresOriginalObstaclesAfterPlanning(GameTestHelper helper) {
        floor(helper);
        fill(helper, Blocks.CAULDRON, 3, H, 8, 9, H, 8);
        Pig pig = helper.spawnWithNoFreeWill(EntityType.PIG, new Vec3(6.5, H, 6.5));
        Realm realm = open(helper);
        helper.startSequence().thenWaitUntil(() -> assertCovered(helper, realm, 3, 6, 9, 11))
                .thenExecute(() -> {
                    try {
                        var navigation = pig.getNavigation();
                        BlockPos goal = helper.absolutePos(new BlockPos(6, H, 11));
                        var path = navigation.createPath(goal, 0);
                        if (path == null) throw new AssertionError("未找到穿过原障碍的路径");
                        helper.assertTrue(path.canReach() && navigation.moveTo(path, 1.0), "应能穿过消隐的障碍");
                        for (int i = 0; i < path.getNodeCount(); i++) {
                            helper.assertTrue(path.getNode(i).y == goal.getY(), "原炼药锅不应抬高已规划的路点");
                        }
                    } finally {
                        close(helper, realm);
                    }
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = TEMPLATE, batch = "feedback_steps", timeoutTicks = TIMEOUT)
    public static void mirrorSilencesOnlyPlayerFootsteps(GameTestHelper helper) {
        floor(helper);
        Realm realm = open(helper);
        helper.startSequence().thenWaitUntil(() -> assertCovered(helper, realm, 6, 8, 9, 8))
                .thenExecute(() -> {
                    try {
                        var sounds = walkSounds(helper, player(helper, H));
                        helper.assertTrue(sounds.isEmpty(), "镜内不应听到玩家脚步声：" + sounds.stream().map(SoundEvent::getLocation).toList());
                        Pig pig = helper.spawn(EntityType.PIG, new Vec3(6.5, H, 8.5));
                        helper.assertTrue(walkSounds(helper, pig).contains(SoundEvents.PIG_STEP), "镜内其他生物的脚步声应保留");
                    } finally {
                        close(helper, realm);
                    }
                    helper.assertTrue(walkSounds(helper, player(helper, H)).contains(SoundEvents.STONE_STEP), "关镜后应恢复石头脚步声");
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = TEMPLATE, batch = "feedback_weak_water_steps", timeoutTicks = TIMEOUT)
    public static void weakWaterKeepsWadingSoundWithoutFootsteps(GameTestHelper helper) {
        floor(helper);
        Realm realm = open(helper, AvernusRealmTraits.WEAK_WATER.getId());
        helper.startSequence().thenWaitUntil(() -> assertCovered(helper, realm, 6, 8, 9, 8))
                .thenExecute(() -> {
                    try {
                        Player player = player(helper, H - 1);
                        var sounds = walkSounds(helper, player);
                        helper.assertTrue(player.isInWater(), "玩家应站在弱水底部");
                        helper.assertTrue(sounds.equals(List.of(SoundEvents.PLAYER_SWIM)),
                                "弱水中应只有涉水声，不应有水底脚步声：" + sounds.stream().map(SoundEvent::getLocation).toList());
                    } finally {
                        close(helper, realm);
                    }
                }).thenSucceed();
    }

    private static List<SoundEvent> walkSounds(GameTestHelper helper, Entity walker) {
        walker.baseTick();
        List<SoundEvent> sounds = new ArrayList<>();
        Consumer<PlayLevelSoundEvent.AtPosition> listener = event -> {
            var sound = event.getSound();
            if (sound != null && event.getNewVolume() > 0 && event.getPosition().equals(walker.position())) {
                sounds.add(sound.value());
            }
        };
        MinecraftForge.EVENT_BUS.addListener(listener);
        try {
            Vec3 step = new Vec3(0.25, -0.08, 0);
            for (int i = 0; i < 8; i++) {
                walker.setDeltaMovement(step);
                walker.move(MoverType.SELF, step);
            }
            helper.assertTrue(walker.onGround() && walker.moveDist > 1.0F, "应在地面走过一次脚步声触发距离");
            return sounds;
        } finally {
            MinecraftForge.EVENT_BUS.unregister(listener);
        }
    }

    private static void floor(GameTestHelper helper) {
        fill(helper, Blocks.STONE, 0, H - 1, 0, 11, H - 1, 15);
    }

    private static void fill(GameTestHelper helper, Block block, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (BlockPos pos : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) helper.setBlock(pos, block);
    }

    private static Realm open(GameTestHelper helper, ResourceLocation... traits) {
        for (Realm stale : List.copyOf(RealmSets.of(helper.getLevel()).all())) {
            RealmManager.emergencyClose(helper.getLevel(), stale);
        }
        ArmorStand owner = helper.spawn(EntityType.ARMOR_STAND, new Vec3(6.5, H, 2.5));
        MirrorForm form = new MirrorForm(AvernusRealmAspects.UMBRAL.getId(), List.of(traits));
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

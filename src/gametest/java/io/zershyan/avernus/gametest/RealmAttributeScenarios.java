package io.zershyan.avernus.gametest;

import com.mojang.authlib.GameProfile;
import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.api.AvernusApi;
import io.zershyan.avernus.api.event.RealmAttributeEvent;
import io.zershyan.avernus.api.realm.MirrorForm;
import io.zershyan.avernus.api.realm.RealmResult;
import io.zershyan.avernus.realm.Realm;
import io.zershyan.avernus.realm.RealmAttributeEffects;
import io.zershyan.avernus.realm.RealmManager;
import io.zershyan.avernus.realm.RealmPhysics;
import io.zershyan.avernus.realm.RealmSets;
import io.zershyan.avernus.realm.RealmTerrain;
import io.zershyan.avernus.realm.RealmTraitEffects;
import io.zershyan.avernus.registry.AvernusAttachments;
import io.zershyan.avernus.registry.AvernusRealmAspects;
import io.zershyan.avernus.registry.AvernusRealmTraits;
import io.zershyan.avernus.registry.config.ServerConfig;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

/** 境相属性与两级事件的服务端回归；各场景独占批次，监听器和配置均在同一 tick 内还原。 */
@PrefixGameTestTemplate(false)
@GameTestHolder(Avernus.MODID)
public final class RealmAttributeScenarios {
    private static final UUID MODIFIER = UUID.nameUUIDFromBytes("avernus:realm_aspect".getBytes(StandardCharsets.UTF_8));

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_umbral", timeoutTicks = 260)
    public static void umbralUsesIndependentTransientMultipliers(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), scene -> {
            scene.update();
            assertAmount(helper, scene.owner(), Attributes.MOVEMENT_SPEED, 0.2);
            helper.assertTrue(Math.abs(RealmAttributeEffects.jumpBonus(scene.owner()) - 0.2) < 1.0E-9, "1.20.1 的跳跃比例必须记在起跳倍率上");
            float boostedJump = jumpPower(scene.owner());
            assertAmount(helper, scene.target(), Attributes.MOVEMENT_SPEED, -0.2);
            assertValue(helper, scene.owner(), Attributes.MOVEMENT_SPEED, 0.24);
            assertValue(helper, scene.target(), Attributes.MOVEMENT_SPEED, 0.16);
            helper.assertTrue(AvernusApi.realmAt(scene.target()) == scene.realm(), "应查询到其他生物开启的境");
            helper.assertTrue(AvernusRealmAspects.UMBRAL.getId().equals(AvernusApi.aspectAt(scene.target())), "应返回幽冥境相 ID");
            scene.update();
            assertValue(helper, scene.owner(), Attributes.MOVEMENT_SPEED, 0.24);
            helper.assertFalse(scene.owner().getAttributes().save().toString().contains(MODIFIER.toString()), "境相修饰不得写入存档");
            scene.close();
            assertValue(helper, scene.owner(), Attributes.MOVEMENT_SPEED, 0.2);
            helper.assertTrue(RealmAttributeEffects.jumpBonus(scene.owner()) == 0.0, "关境必须清除同步的跳跃倍率");
            helper.assertTrue(Math.abs(boostedJump - jumpPower(scene.owner()) * 1.2F) < 1.0E-5, "实际起跳速度必须获得 20% 加成");
            assertClear(helper, scene.target());
            helper.assertTrue(AvernusApi.realmAt(scene.target()) == null && AvernusApi.aspectAt(scene.target()) == null, "移除境后查询应返回 null");
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_infernal", timeoutTicks = 260)
    public static void infernalMultipliesAfterForeignModifiers(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.INFERNAL.getId(), scene -> {
            AttributeInstance attack = attribute(scene.owner(), Attributes.ATTACK_DAMAGE);
            var add = new AttributeModifier(UUID.nameUUIDFromBytes("test_add".getBytes(StandardCharsets.UTF_8)), "test_add", 2.0, AttributeModifier.Operation.ADDITION);
            var base = new AttributeModifier(UUID.nameUUIDFromBytes("test_base".getBytes(StandardCharsets.UTF_8)), "test_base", 0.5, AttributeModifier.Operation.MULTIPLY_BASE);
            var total = new AttributeModifier(UUID.nameUUIDFromBytes("test_total".getBytes(StandardCharsets.UTF_8)), "test_total", 0.5, AttributeModifier.Operation.MULTIPLY_TOTAL);
            attack.addTransientModifier(add);
            attack.addTransientModifier(base);
            attack.addTransientModifier(total);
            scene.update();
            assertAmount(helper, scene.owner(), Attributes.ATTACK_DAMAGE, 0.2);
            assertAmount(helper, scene.target(), Attributes.ATTACK_DAMAGE, -0.2);
            assertValue(helper, scene.owner(), Attributes.ATTACK_DAMAGE, 32.4);
            assertValue(helper, scene.target(), Attributes.ATTACK_DAMAGE, 8.0);
            scene.close();
            assertValue(helper, scene.owner(), Attributes.ATTACK_DAMAGE, 27.0);
            helper.assertTrue(attack.getModifier(add.getId()) != null && attack.getModifier(base.getId()) != null && attack.getModifier(total.getId()) != null, "不得删除其他来源修饰");
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_silent", timeoutTicks = 260)
    public static void silentScalesArmorAndToughness(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.SILENT.getId(), scene -> {
            scene.update();
            for (Attribute key : List.of(Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS)) {
                assertAmount(helper, scene.owner(), key, 0.25);
                assertAmount(helper, scene.target(), key, -0.25);
            }
            assertValue(helper, scene.owner(), Attributes.ARMOR, 10.0);
            assertValue(helper, scene.owner(), Attributes.ARMOR_TOUGHNESS, 5.0);
            assertValue(helper, scene.target(), Attributes.ARMOR, 6.0);
            assertValue(helper, scene.target(), Attributes.ARMOR_TOUGHNESS, 3.0);
            attribute(scene.owner(), Attributes.ARMOR).setBaseValue(0.0);
            scene.update();
            assertValue(helper, scene.owner(), Attributes.ARMOR, 0.0);
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_event_chain", timeoutTicks = 260)
    public static void configurationFlowsThroughBothEventsWithoutLeakingTargets(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), scene -> {
            double old = ServerConfig.UMBRAL_OWNER_SPEED_BONUS.get();
            AtomicInteger totals = new AtomicInteger();
            AtomicInteger units = new AtomicInteger();
            Consumer<RealmAttributeEvent.Configure> configure = event -> {
                if (!event.getRealm().id().equals(scene.realm().id())) return;
                totals.incrementAndGet();
                helper.assertTrue(event.getOwner() == scene.owner() && event.getAspectId().equals(AvernusRealmAspects.UMBRAL.getId()), "总事件须携带开境者和境相");
                helper.assertTrue(event.getTraitIds().equals(scene.realm().traitIds()), "总事件须携带境印");
                helper.assertTrue(event.getOwnerModifiers().originalValues().get(Attributes.MOVEMENT_SPEED) == 0.4, "总事件初值须来自配置");
                event.getOwnerModifiers().set(Attributes.MOVEMENT_SPEED, 0.5);
                event.getOtherModifiers().set(Attributes.MOVEMENT_SPEED, -0.3);
                event.getOtherModifiers().set(Attributes.MAX_HEALTH, 0.25);
                event.getOtherModifiers().set(Attributes.LUCK, 0.5);
            };
            Consumer<RealmAttributeEvent.Apply> apply = event -> {
                if (!event.getRealm().id().equals(scene.realm().id())) return;
                if (event.getEntity() == scene.owner() || event.getEntity() == scene.target() || event.getEntity() == scene.other()) units.incrementAndGet();
                if (event.isOwner()) {
                    helper.assertTrue(event.getModifiers().originalValues().get(Attributes.MOVEMENT_SPEED) == 0.5, "副事件须读取总事件最终值");
                    event.getModifiers().set(Attributes.MOVEMENT_SPEED, 0.6);
                } else if (event.getEntity() == scene.target()) {
                    event.getModifiers().set(Attributes.MOVEMENT_SPEED, -0.1);
                    event.getModifiers().remove(Attributes.MAX_HEALTH);
                }
            };
            MinecraftForge.EVENT_BUS.addListener(configure);
            MinecraftForge.EVENT_BUS.addListener(apply);
            try {
                ServerConfig.UMBRAL_OWNER_SPEED_BONUS.set(0.4);
                scene.update();
                helper.assertTrue(totals.get() == 1 && units.get() == 3, "总事件每境一次，副事件每目标独立发布");
                assertValue(helper, scene.owner(), Attributes.MOVEMENT_SPEED, 0.32);
                assertValue(helper, scene.target(), Attributes.MOVEMENT_SPEED, 0.18);
                assertValue(helper, scene.other(), Attributes.MOVEMENT_SPEED, 0.14);
                helper.assertFalse(attribute(scene.target(), Attributes.MAX_HEALTH).getModifier(MODIFIER) != null, "目标删除条目后不应施加");
                assertAmount(helper, scene.other(), Attributes.MAX_HEALTH, 0.25);
                helper.assertTrue(scene.other().getAttribute(Attributes.LUCK) == null, "缺少的属性不得强行创建");
            } finally {
                MinecraftForge.EVENT_BUS.unregister(configure);
                MinecraftForge.EVENT_BUS.unregister(apply);
                ServerConfig.UMBRAL_OWNER_SPEED_BONUS.set(old);
            }
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_cancel", timeoutTicks = 260)
    public static void cancelingEitherEventRevokesPreviousModifiers(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), scene -> {
            scene.update();
            Consumer<RealmAttributeEvent.Apply> apply = event -> {
                if (event.getEntity() == scene.target()) event.setCanceled(true);
            };
            MinecraftForge.EVENT_BUS.addListener(apply);
            try {
                scene.update();
                assertClear(helper, scene.target());
                assertAmount(helper, scene.other(), Attributes.MOVEMENT_SPEED, -0.2);
            } finally {
                MinecraftForge.EVENT_BUS.unregister(apply);
            }
            Consumer<RealmAttributeEvent.Configure> configure = event -> {
                if (event.getRealm().id().equals(scene.realm().id())) event.setCanceled(true);
            };
            MinecraftForge.EVENT_BUS.addListener(configure);
            try {
                scene.update();
                assertClear(helper, scene.owner());
                assertClear(helper, scene.target());
                assertClear(helper, scene.other());
            } finally {
                MinecraftForge.EVENT_BUS.unregister(configure);
            }
            scene.update();
            assertAmount(helper, scene.target(), Attributes.MOVEMENT_SPEED, -0.2);
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_friends", timeoutTicks = 260)
    public static void teamsAndPetsAreExcludedEvenWithFriendlyFire(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), scene -> {
            var scoreboard = helper.getLevel().getScoreboard();
            var team = scoreboard.addPlayerTeam("aspect_" + UUID.randomUUID().toString().substring(0, 8));
            team.setAllowFriendlyFire(true);
            var pet = helper.spawnWithNoFreeWill(EntityType.WOLF, new Vec3(6.5, 2.0, 8.5));
            pet.setNoGravity(true);
            pet.setTame(true);
            pet.setOwnerUUID(scene.owner().getUUID());
            try {
                scene.update();
                assertAmount(helper, scene.target(), Attributes.MOVEMENT_SPEED, -0.2);
                scoreboard.addPlayerToTeam(scene.owner().getScoreboardName(), team);
                scoreboard.addPlayerToTeam(scene.target().getScoreboardName(), team);
                scene.update();
                assertClear(helper, scene.target());
                assertClear(helper, pet);
                assertAmount(helper, scene.owner(), Attributes.MOVEMENT_SPEED, 0.2);
                assertAmount(helper, scene.other(), Attributes.MOVEMENT_SPEED, -0.2);
                helper.assertTrue(AvernusApi.realmAt(scene.target()) == scene.realm(), "友军免疫属性，但仍身处境中");
                scoreboard.removePlayerFromTeam(scene.target().getScoreboardName(), team);
                pet.setOwnerUUID(UUID.randomUUID());
                scene.update();
                assertAmount(helper, scene.target(), Attributes.MOVEMENT_SPEED, -0.2);
                assertAmount(helper, pet, Attributes.MOVEMENT_SPEED, -0.2);
            } finally {
                scoreboard.removePlayerTeam(team);
                pet.discard();
            }
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_pvp", timeoutTicks = 260)
    public static void disabledPvpProtectsPlayersButNotOrdinaryMobs(GameTestHelper helper) {
        var owner = player(helper, 5.5);
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), owner, List.of(), scene -> {
            var target = player(helper, 6.5);
            var protectedPlayer = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "no-pvp-test"));
            protectedPlayer.setPos(target.position());
            configure(protectedPlayer);
            helper.getLevel().addFreshEntity(protectedPlayer);
            var server = helper.getLevel().getServer();
            boolean old = server.isPvpAllowed();
            try {
                server.setPvpAllowed(true);
                scene.update();
                assertAmount(helper, target, Attributes.MOVEMENT_SPEED, -0.2);
                assertClear(helper, protectedPlayer);
                server.setPvpAllowed(false);
                scene.update();
                assertClear(helper, target);
                assertAmount(helper, owner, Attributes.MOVEMENT_SPEED, 0.2);
                assertAmount(helper, scene.target(), Attributes.MOVEMENT_SPEED, -0.2);
            } finally {
                server.setPvpAllowed(old);
                target.discard();
                protectedPlayer.discard();
            }
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_scope", timeoutTicks = 260)
    public static void effectsAndQueriesFollowActualEntityCoverage(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), scene -> {
            scene.update();
            Vec3 inside = scene.target().position();
            scene.target().setPos(inside.add(1000.0, 0.0, 0.0));
            scene.update();
            assertClear(helper, scene.target());
            helper.assertTrue(AvernusApi.aspectAt(scene.target()) == null, "境外不能查到境相");
            scene.target().setPos(inside.add(0.0, -3.0, 0.0));
            scene.update();
            assertClear(helper, scene.target());
            helper.assertTrue(AvernusApi.realmAt(scene.target()) == null, "境面以下不应视为境内");
            scene.target().setPos(inside);
            scene.update();
            assertAmount(helper, scene.target(), Attributes.MOVEMENT_SPEED, -0.2);
            scene.target().remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
            assertClear(helper, scene.target());
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_isolation", timeoutTicks = 260)
    public static void isolationDoesNotAffectOtherEntities(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), mob(helper, 5.5), List.of(AvernusRealmTraits.ISOLATION.getId()), scene -> {
            scene.update();
            assertAmount(helper, scene.owner(), Attributes.MOVEMENT_SPEED, 0.2);
            assertClear(helper, scene.target());
            helper.assertTrue(AvernusApi.realmAt(scene.target()) == null, "隔绝境印不得把其他生物纳入当前境");
            helper.assertTrue(AvernusApi.realmAt(helper.getLevel(), scene.target().getBlockX(), scene.target().getBlockZ()) == scene.realm(), "坐标查询仍应保留不区分主体的语义");
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "isolation_wall", timeoutTicks = 260)
    public static void isolationHidesWallsButOnlyOwnerCanPassAndAttack(GameTestHelper helper) {
        helper.setBlock(5, 2, 8, Blocks.STONE);
        helper.setBlock(5, 3, 8, Blocks.STONE);
        var owner = player(helper, 4.5);
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), owner, List.of(AvernusRealmTraits.ISOLATION.getId()), scene -> {
            var level = helper.getLevel();
            var wall = helper.absolutePos(new BlockPos(5, 3, 8));
            var box = new AABB(wall).deflate(0.01);
            var target = scene.target();
            var viewer = player(helper, 4.5);
            try {
                helper.assertTrue(RealmSets.visibleAt(level, owner, wall) == scene.realm(), "开镜者应看见领域");
                helper.assertTrue(RealmSets.visibleAt(level, viewer, wall) == scene.realm(), "其他玩家也应看见领域");
                Vec3 original = viewer.position();
                viewer.setPos(original.add(0, -3, 0));
                helper.assertTrue(scene.realm().belowSurface(viewer), "旁观者应低于境面");
                helper.assertTrue(RealmSets.visibleAt(level, viewer, wall) == scene.realm(), "低处旁观者也应看见隔绝领域");
                viewer.setPos(original);
                helper.assertTrue(level.noCollision(owner, box), "开镜者应能穿墙");
                helper.assertFalse(level.noCollision(viewer, box), "其他玩家仍应被看不见的墙挡住");
                helper.assertFalse(level.noCollision(target, box), "生物仍应被真实墙体挡住");
                helper.assertFalse(target.hasLineOfSight(owner), "生物的视线不能穿墙");

                owner.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
                viewer.lookAt(EntityAnchorArgument.Anchor.EYES, target.getEyePosition());
                var blocked = ProjectileUtil.getHitResultOnViewVector(viewer, target::equals, 3.0);
                helper.assertTrue(blocked instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && hit.getBlockPos().equals(wall), "其他玩家应选中墙而非墙后的生物");
                var aimed = ProjectileUtil.getHitResultOnViewVector(owner, target::equals, 3.0);
                helper.assertTrue(aimed instanceof EntityHitResult hit && hit.getEntity() == target, "开镜者应选中墙后的生物");
                target.setInvulnerable(false);
                float health = target.getHealth();
                owner.attack(target);
                helper.assertTrue(target.getHealth() < health, "开镜者应能伤害墙后的生物");
                helper.assertBlockPresent(Blocks.STONE, 5, 3, 8);
                helper.assertTrue(owner.blockActionRestricted(level, wall, GameType.SURVIVAL), "开镜者不能开始挖掘真实墙体");
                helper.assertFalse(viewer.blockActionRestricted(level, wall, GameType.SURVIVAL), "旁观者应能开始挖掘真实墙体");
                helper.assertFalse(level.destroyBlock(wall, false, owner), "开镜者不能破坏真实墙体");
                helper.assertTrue(level.destroyBlock(wall, false, viewer), "旁观者仍能正常破坏真实墙体");
                helper.assertTrue(level.isEmptyBlock(wall), "旁观者破坏后，真实墙体应消失");
            } finally {
                viewer.discard();
            }
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "isolation_rules", timeoutTicks = 260)
    public static void isolationLeavesOtherPlayersBreathingAndTraitRulesUnchanged(GameTestHelper helper) {
        var owner = player(helper, 4.5);
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), owner,
                List.of(AvernusRealmTraits.ISOLATION.getId(), AvernusRealmTraits.WEAK_WATER.getId(),
                        AvernusRealmTraits.ILLUSION.getId(), AvernusRealmTraits.ANNIHILATION.getId()), scene -> {
            var level = helper.getLevel();
            var viewer = player(helper, 5.5);
            try {
                var surface = viewer.blockPosition().atY(scene.realm().height() - 1);
                var real = level.getFluidState(surface);
                helper.assertTrue(real.isEmpty(), "测试列原本没有水");
                helper.assertTrue(RealmPhysics.fluid(level, owner, surface, real).is(FluidTags.WATER), "开镜者应受到虚拟弱水影响");
                helper.assertTrue(RealmPhysics.fluid(level, viewer, surface, real).isEmpty(), "旁观者不应触碰虚拟弱水");
                helper.assertTrue(RealmTraitEffects.forbidsTarget(scene.target(), owner), "幻化仍应保护开镜者");
                helper.assertFalse(RealmTraitEffects.forbidsTarget(scene.target(), viewer), "幻化不应保护旁观者");
                helper.assertFalse(RealmTraitEffects.annihilatesDrops(scene.target()), "隔绝不应吞掉其他生物的掉落");

                var water = Blocks.WATER.defaultBlockState();
                level.setBlockAndUpdate(BlockPos.containing(viewer.getEyePosition()), water);
                level.setBlockAndUpdate(BlockPos.containing(owner.getEyePosition()), water);
                viewer.setInvulnerable(false);
                viewer.setAirSupply(200);
                viewer.baseTick();
                owner.baseTick();
                helper.assertTrue(viewer.isEyeInFluid(FluidTags.WATER), "旁观者的眼部流体必须是真实水");
                helper.assertTrue(viewer.getAirSupply() < 200, "旁观者在真实水下仍应消耗氧气");
                helper.assertFalse(owner.isEyeInFluid(FluidTags.WATER), "开镜者的眼部仍按虚拟地形判定");
            } finally {
                viewer.discard();
            }
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "veil_interaction", timeoutTicks = 260)
    public static void veilDoesNotChangeInteraction(GameTestHelper helper) {
        helper.setBlock(5, 3, 8, Blocks.STONE);
        var owner = mob(helper, 4.5);
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), owner,
                List.of(AvernusRealmTraits.VEIL.getId(), AvernusRealmTraits.WEAK_WATER.getId()), scene -> {
            var level = helper.getLevel();
            var wall = helper.absolutePos(new BlockPos(5, 3, 8));
            var viewer = scene.target();
            var realm = scene.realm();
            helper.assertTrue(RealmSets.visibleAt(level, owner, wall) == realm, "开镜者应看到虚隐领域");
            helper.assertTrue(RealmSets.visibleAt(level, viewer, owner, wall) == null, "使用开镜者的视角不能获得观看权限");
            helper.assertFalse(realm.permitsView(null), "没有观者时不可显示虚隐演出");
            helper.assertTrue(Boolean.TRUE.equals(AvernusAttachments.getExisting(owner, AvernusAttachments.VEILED_REALM_OWNER))
                    && !owner.isInvisible(), "只应设置虚隐附件，不应触发原版隐身");
            helper.assertTrue(level.noCollision(viewer, new AABB(wall).deflate(0.01)), "旁观者仍应受到领域几何影响");
            var surface = viewer.blockPosition().atY(realm.height() - 1);
            helper.assertTrue(RealmPhysics.fluid(level, viewer, surface, level.getFluidState(surface)).is(FluidTags.WATER),
                    "虚隐不能取消旁观者的弱水判定");
            helper.assertFalse(level.destroyBlock(wall, false, viewer), "虚隐不能取消方块保护");
            helper.assertTrue(viewer.hasLineOfSight(owner), "虚隐不能修改生物的视线判定");

            viewer.lookAt(EntityAnchorArgument.Anchor.EYES, owner.getEyePosition());
            var hit = ProjectileUtil.getHitResultOnViewVector(viewer, owner::equals, 3.0);
            helper.assertTrue(hit instanceof EntityHitResult target && target.getEntity() == owner, "虚隐目标仍应可被射线选中");
            owner.setInvulnerable(false);
            float health = owner.getHealth();
            owner.hurt(level.damageSources().mobAttack(viewer), 8.0F);
            helper.assertTrue(owner.getHealth() < health, "开镜者仍应能受到伤害");
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "veil_isolation", timeoutTicks = 260)
    public static void veilAndIsolationStackIndependently(GameTestHelper helper) {
        var owner = mob(helper, 4.5);
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), owner,
                List.of(AvernusRealmTraits.VEIL.getId(), AvernusRealmTraits.ISOLATION.getId()), scene -> {
            var level = helper.getLevel();
            var target = scene.target();
            var realm = scene.realm();
            var realms = RealmSets.of(level);
            var pos = target.blockPosition();
            long time = level.getGameTime();
            helper.assertTrue(realm.visibleTo(owner) && !realm.visibleTo(target), "虚隐应独立决定观看权限");
            helper.assertTrue(realms.ruleAt(owner, pos.getX(), pos.getZ(), time) == realm
                    && realms.ruleAt(target, pos.getX(), pos.getZ(), time) == null, "隔绝应独立决定玩法规则的主体");
            helper.assertTrue(RealmManager.requestClose(level, realm), "应开始收境");
            helper.assertTrue(AvernusAttachments.has(owner, AvernusAttachments.VEILED_REALM_OWNER), "收束演出期间仍应隐藏开镜者");
            RealmManager.emergencyClose(level, realm);
            helper.assertFalse(AvernusAttachments.has(owner, AvernusAttachments.VEILED_REALM_OWNER), "紧急结束必须清除虚隐附件");
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "isolation_eye_fluid", timeoutTicks = 260)
    public static void openingUnderwaterUsesTheRealmAtEyeHeight(GameTestHelper helper) {
        var owner = player(helper, 4.5);
        var level = helper.getLevel();
        var column = owner.blockPosition();
        for (int dy = -2; dy <= 2; dy++) {
            level.setBlockAndUpdate(column.above(dy), Blocks.WATER.defaultBlockState());
        }
        owner.setInvulnerable(false);
        owner.setAirSupply(200);
        owner.baseTick();
        helper.assertTrue(owner.isEyeInFluid(FluidTags.WATER) && owner.getAirSupply() < 200, "开镜前应在真实水下耗氧");

        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), owner,
                List.of(AvernusRealmTraits.ISOLATION.getId(), AvernusRealmTraits.WEAK_WATER.getId()), scene -> {
            Realm realm = scene.realm();
            owner.setInvulnerable(false);
            owner.setPos(owner.getX(), realm.height() + 0.04 - owner.getEyeHeight(), owner.getZ());
            helper.assertTrue(realm.belowSurface(owner), "脚底必须低于原有碰撞切换线");
            helper.assertTrue(level.getFluidState(BlockPos.containing(owner.getEyePosition())).is(FluidTags.WATER), "眼部必须仍处在真实水里");
            owner.setAirSupply(-19);
            float health = owner.getHealth();
            owner.baseTick();
            helper.assertTrue(owner.getEyeInFluidType().isAir(), "头部已经进入领域空气，不应读取真实水");
            helper.assertTrue(owner.getAirSupply() > -19, "露出头后应恢复氧气");
            helper.assertTrue(owner.getHealth() == health, "露出头后不得受到溺水伤害");

            BlockPos surface = column.atY(realm.height() - 1);
            double waterY = surface.getY() + RealmTerrain.WATER_FLUID.getOwnHeight();
            owner.setPos(owner.getX(), waterY + 0.04 - owner.getEyeHeight(), owner.getZ());
            owner.setAirSupply(200);
            owner.baseTick();
            helper.assertTrue(owner.getEyeInFluidType().isAir() && owner.getAirSupply() > 200, "眼睛刚露出虚拟水面也应能呼吸");

            level.setBlockAndUpdate(surface, Blocks.AIR.defaultBlockState());
            owner.setPos(owner.getX(), waterY - 0.04 - owner.getEyeHeight(), owner.getZ());
            owner.setAirSupply(200);
            owner.baseTick();
            helper.assertTrue(owner.isEyeInFluid(FluidTags.WATER) && owner.getAirSupply() < 200, "真实水已移除，头部浸入虚拟弱水仍应耗氧");
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_config", timeoutTicks = 260)
    public static void liveConfigurationAndZeroValuesReplaceOldModifiers(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), scene -> {
            double speed = ServerConfig.UMBRAL_OWNER_SPEED_BONUS.get();
            double jump = ServerConfig.UMBRAL_OWNER_JUMP_BONUS.get();
            double penalty = ServerConfig.UMBRAL_OTHER_SPEED_PENALTY.get();
            try {
                scene.update();
                ServerConfig.UMBRAL_OWNER_SPEED_BONUS.set(0.5);
                ServerConfig.UMBRAL_OTHER_SPEED_PENALTY.set(1.0);
                scene.update();
                assertAmount(helper, scene.owner(), Attributes.MOVEMENT_SPEED, 0.5);
                assertValue(helper, scene.target(), Attributes.MOVEMENT_SPEED, 0.0);
                ServerConfig.UMBRAL_OWNER_SPEED_BONUS.set(0.0);
                ServerConfig.UMBRAL_OWNER_JUMP_BONUS.set(0.0);
                ServerConfig.UMBRAL_OTHER_SPEED_PENALTY.set(0.0);
                scene.update();
                assertClear(helper, scene.owner());
                assertClear(helper, scene.target());
            } finally {
                ServerConfig.UMBRAL_OWNER_SPEED_BONUS.set(speed);
                ServerConfig.UMBRAL_OWNER_JUMP_BONUS.set(jump);
                ServerConfig.UMBRAL_OTHER_SPEED_PENALTY.set(penalty);
            }
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_overlap", timeoutTicks = 400)
    public static void newestRealmReplacesRatherThanStacksAttributes(GameTestHelper helper) {
        reset(helper);
        LivingEntity owner = mob(helper, 5.5);
        LivingEntity target = mob(helper, 6.5);
        LivingEntity newerOwner = mob(helper, 7.5);
        Realm older = open(helper, owner, AvernusRealmAspects.UMBRAL.getId(), List.of());
        var newer = new Realm[1];
        helper.startSequence().thenWaitUntil(() -> covered(helper, older, target))
                .thenExecute(() -> newer[0] = open(helper, newerOwner, AvernusRealmAspects.INFERNAL.getId(), List.of()))
                .thenWaitUntil(() -> {
                    covered(helper, newer[0], owner);
                    covered(helper, newer[0], target);
                    covered(helper, newer[0], newerOwner);
                }).thenExecute(() -> {
                    try {
                        RealmAttributeEffects.tick(helper.getLevel());
                        helper.assertTrue(AvernusApi.realmAt(target) == newer[0], "重叠处须选择最新适用境");
                        helper.assertFalse(attribute(owner, Attributes.MOVEMENT_SPEED).getModifier(MODIFIER) != null, "旧境移速不得残留");
                        assertAmount(helper, owner, Attributes.ATTACK_DAMAGE, -0.2);
                        assertAmount(helper, newerOwner, Attributes.ATTACK_DAMAGE, 0.2);
                        RealmManager.emergencyClose(helper.getLevel(), newer[0]);
                        RealmAttributeEffects.tick(helper.getLevel());
                        helper.assertTrue(AvernusApi.realmAt(target) == older, "新境移除后应回到旧境");
                        assertAmount(helper, owner, Attributes.MOVEMENT_SPEED, 0.2);
                        helper.assertFalse(attribute(owner, Attributes.ATTACK_DAMAGE).getModifier(MODIFIER) != null, "新境攻击减益不得残留");
                    } finally {
                        RealmManager.emergencyClose(helper.getLevel(), newer[0]);
                        RealmManager.emergencyClose(helper.getLevel(), older);
                    }
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_closing", timeoutTicks = 400)
    public static void normalContractionClearsEffectsWhenCoverageRecedes(GameTestHelper helper) {
        reset(helper);
        LivingEntity owner = mob(helper, 5.5);
        Realm realm = open(helper, owner, AvernusRealmAspects.UMBRAL.getId(), List.of());
        helper.assertTrue(AvernusApi.realmAt(owner) == null, "演出未覆盖时不应处于境内");
        helper.startSequence().thenWaitUntil(() -> covered(helper, realm, owner))
                .thenExecute(() -> {
                    RealmAttributeEffects.tick(helper.getLevel());
                    assertAmount(helper, owner, Attributes.MOVEMENT_SPEED, 0.2);
                    helper.assertTrue(RealmManager.requestClose(helper.getLevel(), realm), "应接受正常收境");
                })
                .thenWaitUntil(() -> helper.assertTrue(AvernusApi.realmAt(owner) == null, "收缩波面须退离实体所在列"))
                .thenExecute(() -> {
                    RealmAttributeEffects.tick(helper.getLevel());
                    assertClear(helper, owner);
                    RealmManager.emergencyClose(helper.getLevel(), realm);
                }).thenSucceed();
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_event_mutation", timeoutTicks = 260)
    public static void listenersMayChangeTeamsOrCloseRealmsWithoutStaleEffects(GameTestHelper helper) {
        withRealm(helper, AvernusRealmAspects.UMBRAL.getId(), scene -> {
            scene.update();
            var scoreboard = helper.getLevel().getScoreboard();
            var team = scoreboard.addPlayerTeam("aspect_" + UUID.randomUUID().toString().substring(0, 8));
            scoreboard.addPlayerToTeam(scene.owner().getScoreboardName(), team);
            Consumer<RealmAttributeEvent.Apply> ally = event -> {
                if (event.getEntity() == scene.target()) scoreboard.addPlayerToTeam(scene.target().getScoreboardName(), team);
            };
            MinecraftForge.EVENT_BUS.addListener(ally);
            try {
                scene.update();
                assertClear(helper, scene.target());
            } finally {
                MinecraftForge.EVENT_BUS.unregister(ally);
                scoreboard.removePlayerTeam(team);
            }
            Consumer<RealmAttributeEvent.Apply> close = event -> {
                if (event.getEntity() == scene.target()) scene.close();
            };
            MinecraftForge.EVENT_BUS.addListener(close);
            try {
                scene.update();
                assertClear(helper, scene.owner());
                assertClear(helper, scene.target());
                assertClear(helper, scene.other());
                helper.assertTrue(AvernusApi.realmAt(scene.target()) == null, "事件中关闭境后不得重新施加旧属性");
            } finally {
                MinecraftForge.EVENT_BUS.unregister(close);
            }
        });
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "aspect_event_validation")
    public static void modifierTablesValidateAndDefensivelyCopyValues(GameTestHelper helper) {
        Map<Attribute, Double> initial = new HashMap<>();
        initial.put(Attributes.MOVEMENT_SPEED, 0.2);
        var table = new RealmAttributeEvent.Modifiers(initial);
        initial.clear();
        helper.assertTrue(table.values().get(Attributes.MOVEMENT_SPEED) == 0.2, "不得保留调用方的可变集合");
        table.set(Attributes.MOVEMENT_SPEED, 0.4);
        helper.assertTrue(table.originalValues().get(Attributes.MOVEMENT_SPEED) == 0.2, "修改最终表不得改变原始值");
        for (double value : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -1.01}) {
            boolean rejected = false;
            try {
                table.set(Attributes.MOVEMENT_SPEED, value);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            helper.assertTrue(rejected, "非法比例须立即拒绝：" + value);
        }
        boolean readOnly = false;
        try {
            table.values().clear();
        } catch (UnsupportedOperationException expected) {
            readOnly = true;
        }
        helper.assertTrue(readOnly, "结果集合不得允许绕过校验直接写入");
        table.clear();
        helper.assertTrue(table.values().isEmpty() && !table.originalValues().isEmpty(), "清空结果不得影响原始表");
        helper.succeed();
    }

    private static float jumpPower(LivingEntity entity) {
        try {
            return (float) ObfuscationReflectionHelper.findMethod(LivingEntity.class, "m_6118_").invoke(entity);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("无法读取实际起跳速度", e);
        }
    }

    private record Scene(GameTestHelper helper, LivingEntity owner, Zombie target, Zombie other, Realm realm) {
        void update() {
            RealmAttributeEffects.tick(helper.getLevel());
        }

        void close() {
            RealmManager.emergencyClose(helper.getLevel(), realm);
        }
    }

    private static void withRealm(GameTestHelper helper, ResourceLocation aspect, Consumer<Scene> action) {
        withRealm(helper, aspect, player(helper, 5.5), List.of(), action);
    }

    private static void withRealm(GameTestHelper helper, ResourceLocation aspect, LivingEntity owner,
                                  List<ResourceLocation> traits, Consumer<Scene> action) {
        reset(helper);
        configure(owner);
        var scene = new Scene(helper, owner, mob(helper, 6.5), mob(helper, 7.5), open(helper, owner, aspect, traits));
        helper.startSequence().thenWaitUntil(() -> {
                    covered(helper, scene.realm(), scene.owner());
                    covered(helper, scene.realm(), scene.target());
                    covered(helper, scene.realm(), scene.other());
                }).thenExecute(() -> {
                    try {
                        action.accept(scene);
                    } finally {
                        scene.close();
                        owner.discard();
                    }
                }).thenSucceed();
    }

    private static Realm open(GameTestHelper helper, LivingEntity owner, ResourceLocation aspect, List<ResourceLocation> traits) {
        helper.assertTrue(AvernusApi.open(owner, new MirrorForm(aspect, traits)) == RealmResult.OPENED, "测试领域应开启");
        return Objects.requireNonNull(RealmManager.find(helper.getLevel().getServer(), owner.getUUID()));
    }

    private static void reset(GameTestHelper helper) {
        for (Realm realm : RealmSets.of(helper.getLevel()).all()) RealmManager.emergencyClose(helper.getLevel(), realm);
    }

    private static Zombie mob(GameTestHelper helper, double x) {
        Zombie entity = helper.spawnWithNoFreeWill(EntityType.ZOMBIE, new Vec3(x, 2.0, 8.5));
        configure(entity);
        return entity;
    }

    private static FakePlayer player(GameTestHelper helper, double x) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "aspect-test")) {
            @Override
            public boolean canHarmPlayer(Player other) {
                return true;
            }
        };
        player.setPos(helper.absoluteVec(new Vec3(x, 2.0, 8.5)));
        configure(player);
        helper.getLevel().addFreshEntity(player);
        return player;
    }

    private static void configure(LivingEntity entity) {
        entity.setNoGravity(true);
        entity.setInvulnerable(true);
        setBase(entity, Attributes.MOVEMENT_SPEED, 0.2);
        setBase(entity, Attributes.JUMP_STRENGTH, 0.42);
        setBase(entity, Attributes.ATTACK_DAMAGE, 10.0);
        setBase(entity, Attributes.ARMOR, 8.0);
        setBase(entity, Attributes.ARMOR_TOUGHNESS, 4.0);
    }

    /** 部分生物没有跳跃或攻击属性，只调整实际存在的属性。 */
    private static void setBase(LivingEntity entity, Attribute key, double value) {
        AttributeInstance instance = entity.getAttribute(key);
        if (instance != null) instance.setBaseValue(value);
    }

    private static void covered(GameTestHelper helper, Realm realm, LivingEntity target) {
        helper.assertTrue(realm.covers(target.getBlockX(), target.getBlockZ(), helper.getLevel().getGameTime()), "波面尚未覆盖目标列");
    }

    private static AttributeInstance attribute(LivingEntity entity, Attribute key) {
        return Objects.requireNonNull(entity.getAttribute(key));
    }

    private static void assertAmount(GameTestHelper helper, LivingEntity entity, Attribute key, double amount) {
        AttributeModifier modifier = attribute(entity, key).getModifier(MODIFIER);
        helper.assertTrue(modifier != null && Math.abs(modifier.getAmount() - amount) < 1.0E-9
                && modifier.getOperation() == AttributeModifier.Operation.MULTIPLY_TOTAL, "属性须采用预期的独立总乘区：" + key);
    }

    private static void assertValue(GameTestHelper helper, LivingEntity entity, Attribute key, double expected) {
        helper.assertTrue(Math.abs(entity.getAttributeValue(key) - expected) < 1.0E-6,
                "属性值不符合预期：" + key + "，实际=" + entity.getAttributeValue(key) + "，预期=" + expected);
    }

    private static void assertClear(GameTestHelper helper, LivingEntity entity) {
        for (Attribute key : List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH, Attributes.ATTACK_DAMAGE,
                Attributes.ARMOR, Attributes.ARMOR_TOUGHNESS, Attributes.MAX_HEALTH)) {
            AttributeInstance value = entity.getAttribute(key);
            helper.assertTrue(value == null || value.getModifier(MODIFIER) == null, "不应残留境相修饰：" + key);
        }
        helper.assertFalse(AvernusAttachments.hasRealmAttributes(entity), "不应残留属性来源附件");
    }
}

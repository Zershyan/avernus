package io.zershyan.avernus.client.realm_render;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.vertex.PoseStack;
import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.api.realm.MirrorForm;
import io.zershyan.avernus.api.realm.RealmResult;
import io.zershyan.avernus.realm.Realm;
import io.zershyan.avernus.realm.RealmManager;
import io.zershyan.avernus.realm.RealmSets;
import io.zershyan.avernus.registry.AvernusAttachments;
import io.zershyan.avernus.registry.AvernusRealmAspects;
import io.zershyan.avernus.registry.AvernusRealmTraits;
import io.zershyan.avernus.registry.config.ClientConfig;
import io.zershyan.avernus.registry.config.RealmFxQuality;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

final class ClientVeilScenario {
    private enum Stage { START, OBSERVER, LAUNCH, OWNER, BASIC, RETURNING, RESTORED, BELOW, CLEANUP }

    private Stage stage = Stage.START;
    private int otherId;
    private RealmFxQuality quality;

    boolean advance(Minecraft mc, Consumer<Consumer<ServerPlayer>> onServer, Consumer<String> capture) {
        var level = mc.level;
        var player = mc.player;
        if (level == null || player == null) return false;
        var realms = RealmSets.of(level);
        var pos = player.blockPosition();
        long time = level.getGameTime();
        switch (stage) {
            case START -> {
                if (!realms.isEmpty() || RealmRenderState.active()) return false;
                onServer.accept(ClientVeilScenario::openOther);
                stage = Stage.OBSERVER;
            }
            case OBSERVER -> {
                if (realms.isEmpty()) return false;
                Realm realm = realms.all().get(0);
                Entity other = level.getEntity(realm.ownerEntityId());
                if (other == null || !realm.covers(pos.getX(), pos.getZ(), time)) return false;
                require(realm.veiled() && realm.isolated(), "应收到叠加虚隐和隔绝的领域快照");
                require(RealmVisibility.visibleAt(level, other, pos) == null && !RealmRenderState.active() && !RealmEnclosure.active(),
                        "旁观者即使借用开镜者视角也看不到境面");
                require(RealmMoments.collect(level, other, other.position(), 1.0F).isEmpty(), "虚隐领域不应参与旁观者后处理或粒子");
                require(other.isPickable() && !other.isInvisible(), "虚隐不应改变实体的拾取状态或原版隐身");
                require(mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == other, "旁观者的准星应能选中开镜者");
                assertSuppressed(mc, other);
                require(!BuiltInRegistries.ENTITY_TYPE.containsKey(Avernus.id("mirror")), "世界镜子不应依赖实体注册");
                if (!ClientMirrorProbe.check("veiled", false)) return false;
                otherId = other.getId();
                capture.accept("veil-observer");
                onServer.accept(owner -> {
                    AvernusAttachments.resetCooldown(owner);
                    wall(owner, true);
                    open(owner, false);
                });
                stage = Stage.LAUNCH;
            }
            case LAUNCH -> {
                Realm own = realms.ownedBy(player.getUUID());
                if (own == null || time - own.startTime() < own.timeline().flyTicks()) return false;
                require(time - own.startTime() < own.timeline().shatterDelay(), "必须在碎裂前检查遮挡");
                require(level.getBlockState(new BlockPos(9, 65, 11)).is(Blocks.BLACK_CONCRETE), "镜子与镜头之间应有墙");
                if (!ClientMirrorProbe.check("behind-wall", true)) return false;
                capture.accept("mirror-behind-wall");
                onServer.accept(owner -> wall(owner, false));
                stage = Stage.OWNER;
            }
            case OWNER -> {
                Realm own = realms.ownedBy(player.getUUID());
                if (own == null || !own.covers(pos.getX(), pos.getZ(), time) || !RealmRenderState.active()) return false;
                require(RealmVisibility.visibleAt(level, player, pos) == own && !RealmVisibility.hidesEntity(player),
                        "开镜者应看到自己的境面和模型");
                var moments = RealmMoments.collect(level, player, player.position(), 1.0F);
                require(moments.size() == 1 && moments.get(0).realm() == own, "重叠时只应显示本人的虚隐演出");
                if (!ClientMirrorProbe.check("shards", true)) return false;
                checkRemoteGround(level, pos, own.height());
                capture.accept("veil-owner");
                quality = ClientConfig.quality();
                ClientConfig.QUALITY.set(RealmFxQuality.OFF);
                stage = Stage.BASIC;
            }
            case BASIC -> {
                if (!ClientMirrorProbe.check("basic", true)) return false;
                capture.accept("mirror-basic");
                ClientConfig.QUALITY.set(quality);
                onServer.accept(owner -> {
                    var world = owner.serverLevel();
                    RealmSets.of(world).all().forEach(realm -> RealmManager.requestClose(world, realm));
                });
                stage = Stage.RETURNING;
            }
            case RETURNING -> {
                Realm own = realms.ownedBy(player.getUUID());
                if (own == null || !own.isClosing(time) || time < own.closeTime() + own.contractTicks()) return false;
                if (!ClientMirrorProbe.check("returning", true)) return false;
                stage = Stage.RESTORED;
            }
            case RESTORED -> {
                if (!realms.isEmpty() || RealmRenderState.active()) return false;
                Entity other = level.getEntity(otherId);
                require(other != null && !RealmVisibility.hidesEntity(other), "收境后已追踪的实体应恢复显示");
                if (!ClientMirrorProbe.check("removed", false)) return false;
                capture.accept("veil-restored");
                onServer.accept(observer -> {
                    var world = observer.serverLevel();
                    if (!(world.getEntity(otherId) instanceof LivingEntity owner)) throw new AssertionError("缺少普通镜子的开镜者");
                    observer.teleportTo(world, 9.5, 61, 9.5, Set.of(), 0, -24);
                    AvernusAttachments.resetCooldown(owner);
                    require(RealmManager.open(owner, new MirrorForm(AvernusRealmAspects.UMBRAL.getId(), List.of())) == RealmResult.OPENED,
                            "普通领域应当开启");
                });
                stage = Stage.BELOW;
            }
            case BELOW -> {
                if (realms.isEmpty()) return false;
                Realm above = realms.all().get(0);
                if (time < above.shatterTime() + 8) return false;
                require(above.ownerEntityId() == otherId && above.permitsView(player) && !above.visibleTo(player)
                        && !RealmRenderState.active(), "低处旁观者不应看到普通境面，但仍有权观看镜子");
                if (!ClientMirrorProbe.check("below-observer", true)) return false;
                capture.accept("mirror-below-observer");
                onServer.accept(observer -> {
                    var world = observer.serverLevel();
                    RealmSets.of(world).all().forEach(realm -> RealmManager.emergencyClose(world, realm));
                });
                stage = Stage.CLEANUP;
            }
            case CLEANUP -> {
                if (!realms.isEmpty()) return false;
                Avernus.LOGGER.info("CLIENT_REGRESSION veil PASSED");
                return true;
            }
        }
        return false;
    }

    private static void checkRemoteGround(ClientLevel level, BlockPos pos, int height) {
        var remote = new RemotePlayer(level, new GameProfile(UUID.randomUUID(), "ground-probe"));
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        remote.setPos(x, height, z);
        remote.setDeltaMovement(0.1, 0.2, 0);
        remote.setOnGround(false);
        remote.aiStep();
        require(remote.onGround() && remote.bob > 0, "远程玩家应在动画采样前落地，不受过期上升速度影响");
        remote.lerpTo(x, height + 1, z, 0, 0, 2, false);
        remote.aiStep();
        require(!remote.onGround(), "远程玩家插值离地后不得沿用着地状态");
        remote.lerpTo(x, height, z, 0, 0, 2, false);
        remote.aiStep();
        require(!remote.onGround(), "远程玩家尚在空中不得提前落地");
        remote.aiStep();
        require(remote.onGround(), "插值落回虚拟地板时应恢复着地");
        remote.setPos(x, height - 3, z);
        remote.setOnGround(false);
        remote.aiStep();
        require(!remote.onGround(), "境面以下不应覆盖原版落地状态");
        Avernus.LOGGER.info("CLIENT_REGRESSION remote_ground PASSED");
    }

    private static void wall(ServerPlayer player, boolean place) {
        var state = (place ? Blocks.BLACK_CONCRETE : Blocks.AIR).defaultBlockState();
        for (BlockPos pos : BlockPos.betweenClosed(8, 64, 11, 10, 67, 11)) player.serverLevel().setBlockAndUpdate(pos, state);
    }

    private static void openOther(ServerPlayer player) {
        var level = player.serverLevel();
        level.setBlockAndUpdate(new BlockPos(9, 65, 12), Blocks.AIR.defaultBlockState());
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(level, 9.5, 64, 9.5, Set.of(), 0, 0);
        var owner = EntityType.ARMOR_STAND.create(level);
        require(owner != null, "应能创建虚隐开镜者");
        owner.setNoGravity(true);
        owner.setGlowingTag(true);
        owner.setCustomName(Component.literal("虚隐回归"));
        owner.setCustomNameVisible(true);
        owner.moveTo(9.5, 64, 12.5, 0, 0);
        // 先开境再开始跟踪，验证旁观者能收到已开启的实体附件。
        open(owner, true);
        require(level.addFreshEntity(owner), "应能开始跟踪已开镜的实体");
    }

    private static void open(LivingEntity owner, boolean isolated) {
        var veil = AvernusRealmTraits.VEIL.getId();
        var traits = isolated ? List.of(veil, AvernusRealmTraits.ISOLATION.getId())
                : List.of(veil, AvernusRealmTraits.BOUNDLESS.getId());
        require(RealmManager.open(owner, new MirrorForm(AvernusRealmAspects.UMBRAL.getId(), traits)) == RealmResult.OPENED,
                "虚隐领域应当开启");
    }

    private static void assertSuppressed(Minecraft mc, Entity entity) {
        require(RealmVisibility.hidesEntity(entity), "客户端应隐藏实体：" + entity.getName().getString());
        mc.getEntityRenderDispatcher().render(entity, 0, 0, 0, 0, 1, new PoseStack(), layer -> {
            throw new AssertionError("直接绘制也须跳过虚隐实体：" + entity.getName().getString());
        }, LightTexture.FULL_BRIGHT);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

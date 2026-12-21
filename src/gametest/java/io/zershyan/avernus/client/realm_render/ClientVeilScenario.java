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
import net.minecraft.CrashReport;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

@EventBusSubscriber(modid = Avernus.MODID, value = Dist.CLIENT)
public final class ClientVeilScenario {
    private enum Stage { START, OBSERVER, LAUNCH, OWNER, BASIC, RETURNING, RESTORED, BELOW, OUTSIDE, CLEANUP, DONE }

    private static Stage stage = Stage.START;
    private static boolean created;
    private static int ticks;
    private static int otherId;
    private static RealmFxQuality quality;
    private static volatile @Nullable Throwable serverFailure;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("avernus.veilRegression") || stage == Stage.DONE) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (!created && mc.getOverlay() == null && (mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)) {
                if (!ClientShaderProbe.ready(mc)) return;
                created = true;
                mc.options.onboardAccessibility = false;
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(6);
                mc.createWorldOpenFlows().createFreshLevel("veil-regression-" + System.currentTimeMillis(),
                        new LevelSettings("虚隐回归", GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT), new WorldOptions(1487121L, false, false),
                        regs -> regs.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), mc.screen);
                return;
            }
            if (mc.getOverlay() != null || mc.getSingleplayerServer() == null || mc.level == null || mc.player == null) return;
            if (serverFailure != null) throw new IllegalStateException("服务端测试操作失败", serverFailure);
            if (++ticks > 500) throw new AssertionError("客户端阶段超时：" + stage);
            advance(mc);
        } catch (Throwable failure) {
            stage = Stage.DONE;
            mc.delayCrash(CrashReport.forThrowable(failure, "1.21.1 虚隐客户端回归"));
        }
    }

    private static void advance(Minecraft mc) {
        var level = mc.level;
        var player = mc.player;
        if (level == null || player == null) return;
        var realms = RealmSets.of(level);
        var pos = player.blockPosition();
        long time = level.getGameTime();
        switch (stage) {
            case START -> {
                onServer(mc, ClientVeilScenario::openOther);
                next(Stage.OBSERVER);
            }
            case OBSERVER -> {
                if (realms.isEmpty()) return;
                Realm realm = realms.all().getFirst();
                Entity other = level.getEntity(realm.ownerEntityId());
                if (other == null || !realm.covers(pos.getX(), pos.getZ(), time)) return;
                require(realm.veiled() && realm.isolated(), "应收到叠加虚隐和隔绝的领域快照");
                require(RealmVisibility.visibleAt(level, other, pos) == null && !RealmRenderState.active() && !RealmEnclosure.active(),
                        "旁观者即使借用开镜者视角也看不到境面");
                require(RealmMoments.collect(level, other, other.position(), 1.0F).isEmpty(), "虚隐领域不应参与旁观者后处理或粒子");
                require(other.isPickable() && !other.isInvisible(), "虚隐不应改变实体的拾取状态或原版隐身");
                require(mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == other, "旁观者的准星应能选中开镜者");
                assertSuppressed(mc, other);
                require(!BuiltInRegistries.ENTITY_TYPE.containsKey(Avernus.id("mirror")), "世界镜子不应依赖实体注册");
                if (!ClientMirrorProbe.check("veiled", false)) return;
                otherId = other.getId();
                capture(mc, "veil-observer");
                onServer(mc, owner -> {
                    owner.removeData(AvernusAttachments.REALM_COOLDOWN);
                    wall(owner, true);
                    open(owner, false);
                });
                next(Stage.LAUNCH);
            }
            case LAUNCH -> {
                Realm own = realms.ownedBy(player.getUUID());
                if (own == null || time - own.startTime() < own.timeline().flyTicks()) return;
                require(time - own.startTime() < own.timeline().shatterDelay(), "必须在碎裂前检查遮挡");
                require(level.getBlockState(new BlockPos(9, 65, 11)).is(Blocks.BLACK_CONCRETE), "镜子与镜头之间应有墙");
                if (!ClientMirrorProbe.check("behind-wall", true)) return;
                capture(mc, "mirror-behind-wall");
                onServer(mc, owner -> wall(owner, false));
                next(Stage.OWNER);
            }
            case OWNER -> {
                Realm own = realms.ownedBy(player.getUUID());
                if (own == null || !own.covers(pos.getX(), pos.getZ(), time) || !RealmRenderState.active()) return;
                require(RealmVisibility.visibleAt(level, player, pos) == own && !RealmVisibility.hidesEntity(player),
                        "开镜者应看到自己的境面和模型");
                var moments = RealmMoments.collect(level, player, player.position(), 1.0F);
                require(moments.size() == 1 && moments.getFirst().realm() == own, "重叠时只应显示本人的虚隐演出");
                if (!ClientMirrorProbe.check("shards", true)) return;
                checkRemoteGround(level, pos, own.height());
                capture(mc, "veil-owner");
                quality = ClientConfig.quality();
                ClientConfig.QUALITY.set(RealmFxQuality.OFF);
                next(Stage.BASIC);
            }
            case BASIC -> {
                if (!ClientMirrorProbe.check("basic", true)) return;
                capture(mc, "mirror-basic");
                ClientConfig.QUALITY.set(quality);
                onServer(mc, owner -> {
                    var world = owner.serverLevel();
                    RealmSets.of(world).all().forEach(realm -> RealmManager.requestClose(world, realm));
                });
                next(Stage.RETURNING);
            }
            case RETURNING -> {
                Realm own = realms.ownedBy(player.getUUID());
                if (own == null || !own.isClosing(time) || time < own.closeTime() + own.contractTicks()) return;
                if (!ClientMirrorProbe.check("returning", true)) return;
                next(Stage.RESTORED);
            }
            case RESTORED -> {
                if (!realms.isEmpty() || RealmRenderState.active()) return;
                Entity other = level.getEntity(otherId);
                require(other != null && !RealmVisibility.hidesEntity(other), "收境后已追踪的实体应恢复显示");
                if (!ClientMirrorProbe.check("removed", false)) return;
                capture(mc, "veil-restored");
                onServer(mc, observer -> {
                    var world = observer.serverLevel();
                    if (!(world.getEntity(otherId) instanceof LivingEntity owner)) throw new AssertionError("缺少普通镜子的开镜者");
                    observer.teleportTo(world, 9.5, 61, 9.5, Set.of(), 0, -24);
                    owner.removeData(AvernusAttachments.REALM_COOLDOWN);
                    require(RealmManager.open(owner, new MirrorForm(AvernusRealmAspects.UMBRAL.getId(), List.of())) == RealmResult.OPENED,
                            "普通领域应当开启");
                });
                next(Stage.BELOW);
            }
            case BELOW -> {
                if (realms.isEmpty()) return;
                Realm above = realms.all().getFirst();
                if (time < above.shatterTime() + 8) return;
                require(above.ownerEntityId() == otherId && above.permitsView(player) && !above.visibleTo(player)
                        && !RealmRenderState.active(), "低处旁观者不应看到普通境面，但仍有权观看镜子");
                if (!ClientMirrorProbe.check("below-observer", true)) return;
                capture(mc, "mirror-below-observer");
                onServer(mc, observer -> {
                    var world = observer.serverLevel();
                    world.setBlockAndUpdate(new BlockPos(10, 65, 12), Blocks.STONE.defaultBlockState());
                    observer.teleportTo(world, 9.5, 64, 84.5, Set.of(), 180, 0);
                });
                next(Stage.OUTSIDE);
            }
            case OUTSIDE -> {
                if (ticks < 4 || !RealmRenderState.active() || RealmEnclosure.active()) return;
                Realm above = realms.all().getFirst();
                var inside = new BlockPos(10, 65, 12);
                require(RealmRenderState.hides(inside) && !RealmRenderState.hides(pos), "波前只应裁剪境内地形");
                if (ModList.get().isLoaded("sodium")) {
                    var cuts = SodiumTerrain.cuts(level);
                    require(cuts.cutHeight(inside.getX(), inside.getZ()) == above.height() - 2
                            && cuts.cutHeight(pos.getX(), pos.getZ()) == Integer.MAX_VALUE, "Sodium 裁剪高度与境面不符");
                }
                onServer(mc, observer -> {
                    var world = observer.serverLevel();
                    RealmSets.of(world).all().forEach(realm -> RealmManager.emergencyClose(world, realm));
                });
                next(Stage.CLEANUP);
            }
            case CLEANUP -> {
                if (!realms.isEmpty() || RealmRenderState.active()) return;
                require(SodiumTerrain.cuts(level).isEmpty(), "移除领域后不应残留地形裁剪");
                Avernus.LOGGER.info("CLIENT_REGRESSION veil PASSED");
                next(Stage.DONE);
                mc.stop();
            }
            case DONE -> { }
        }
    }

    private static void checkRemoteGround(ClientLevel level, BlockPos pos, int height) {
        var remote = new RemotePlayer(level, new GameProfile(UUID.randomUUID(), "ground-probe"));
        double x = pos.getX() + 0.5, z = pos.getZ() + 0.5;
        remote.setPos(x, height, z);
        remote.setDeltaMovement(0.1, 0.2, 0);
        remote.setOnGround(false);
        remote.aiStep();
        require(remote.onGround() && remote.bob > 0, "远程玩家应在动画采样前落地，不受过期上升速度影响");
        remote.lerpTo(x, height + 1, z, 0, 0, 2);
        remote.aiStep();
        require(!remote.onGround(), "远程玩家插值离地后不得沿用着地状态");
        remote.lerpTo(x, height, z, 0, 0, 2);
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

    private static void onServer(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var player = mc.player;
        if (server == null || player == null) throw new IllegalStateException("本地测试世界未就绪");
        var id = player.getUUID();
        server.execute(() -> {
            try {
                var owner = server.getPlayerList().getPlayer(id);
                if (owner == null) throw new IllegalStateException("缺少服务端玩家");
                action.accept(owner);
            } catch (Throwable failure) {
                serverFailure = failure;
            }
        });
    }

    private static void next(Stage next) {
        stage = next;
        ticks = 0;
    }

    private static void capture(Minecraft mc, String label) {
        Screenshot.grab(mc.gameDirectory, label + ".png", mc.getMainRenderTarget(), message -> Avernus.LOGGER.info("{}", message.getString()));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}

package io.zershyan.avernus.realm;

import io.zershyan.avernus.registry.packet.RealmMotionPacket;
import io.zershyan.avernus.registry.packet.RealmRemovePacket;
import io.zershyan.avernus.registry.packet.RealmSnapshotPacket;
import io.zershyan.avernus.registry.packet.RealmUpdatePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/** 每位玩家独立订阅附近领域，按维度 tick 末的最终状态同步。 */
public final class RealmSync {
    private static final int OBSERVATION_MARGIN = 32;
    private static final int MAX_BUNDLE_MESSAGES = 64;
    private static final Map<UUID, Observer> OBSERVERS = new HashMap<>();
    private static long nextEpoch;

    private RealmSync() {
    }

    private static final class Observer implements Changes {
        final ServerPlayer player;
        final ResourceKey<Level> dimension;
        final long epoch;
        final Subscriptions subscriptions = new Subscriptions();
        final Batch<Packet<? super ClientGamePacketListener>> batch;
        private long order;

        Observer(ServerPlayer player) {
            this.player = player;
            this.dimension = player.level().dimension();
            this.epoch = ++nextEpoch;
            var connection = player.connection;
            this.batch = new Batch<>(connection::send, packets -> connection.send(new ClientboundBundlePacket(packets)));
        }

        void sync(List<Realm> realms) {
            if (!realms.isEmpty() || !subscriptions.isEmpty()) {
                subscriptions.reconcile(realms, viewOf(player), this);
            }
            batch.flush();
        }

        void queue(CustomPacketPayload message) {
            batch.add(new ClientboundCustomPayloadPacket(message));
        }

        @Override
        public void add(Realm realm) {
            queue(new RealmUpdatePacket(epoch, ++order, realm.snapshot()));
        }

        @Override
        public void move(UUID id, Realm.Motion motion) {
            queue(new RealmMotionPacket(dimension, epoch, ++order, id, motion));
        }

        @Override
        public void remove(UUID id) {
            queue(new RealmRemovePacket(dimension, epoch, ++order, id));
        }
    }

    interface Changes {
        void add(Realm realm);
        void move(UUID id, Realm.Motion motion);
        void remove(UUID id);
    }

    record View(UUID player, double x, double z, int chunks) {
        boolean observes(Realm realm) {
            return realm.ownerId().equals(player)
                    || intersectsView(realm.exactCenterX(), realm.exactCenterZ(), realm.radius(), x, z, chunks);
        }
    }

    private static final class Seen {
        long revision;
        int pass;

        Seen(long revision, int pass) {
            this.revision = revision;
            this.pass = pass;
        }
    }

    static final class Subscriptions {
        private final Map<UUID, Seen> known = new HashMap<>();
        private int pass;

        boolean isEmpty() {
            return known.isEmpty();
        }

        void reconcile(List<Realm> realms, View view, Changes changes) {
            int current = ++pass;
            for (Realm realm : realms) {
                if (!view.observes(realm)) continue;
                UUID id = realm.id();
                Realm.Motion motion = realm.motion();
                Seen seen = known.get(id);
                if (seen == null) {
                    known.put(id, new Seen(motion.revision(), current));
                    changes.add(realm);
                } else {
                    seen.pass = current;
                    if (seen.revision < motion.revision()) {
                        changes.move(id, motion);
                        seen.revision = motion.revision();
                    }
                }
            }
            var iterator = known.entrySet().iterator();
            while (iterator.hasNext()) {
                var entry = iterator.next();
                if (entry.getValue().pass == current) continue;
                changes.remove(entry.getKey());
                iterator.remove();
            }
        }
    }

    static final class Batch<T> {
        private final Consumer<T> sendSingle;
        private final Consumer<List<T>> sendBundle;
        private @Nullable T first;
        private @Nullable List<T> group;

        Batch(Consumer<T> sendSingle, Consumer<List<T>> sendBundle) {
            this.sendSingle = sendSingle;
            this.sendBundle = sendBundle;
        }

        void add(T message) {
            T pending = first;
            if (pending == null) {
                first = message;
                return;
            }
            var packets = group;
            if (packets == null) {
                group = packets = new ArrayList<>();
                packets.add(pending);
            }
            packets.add(message);
            if (packets.size() == MAX_BUNDLE_MESSAGES) flush();
        }

        void flush() {
            T message = first;
            if (message == null) return;
            var packets = group;
            // 网络线程可能还在读已发送的列表，不再复用它。
            first = null;
            group = null;
            if (packets == null) sendSingle.accept(message);
            else sendBundle.accept(packets);
        }
    }

    public static void reset(ServerPlayer player) {
        if (player.connection != null) begin(player).sync(RealmSets.of(player.serverLevel()).all());
    }

    public static void tick(ServerLevel level, RealmSet set) {
        List<Realm> realms = set.all();
        for (ServerPlayer player : level.players()) {
            if (player.connection == null) continue;
            Observer observer = OBSERVERS.get(player.getUUID());
            if (observer == null || observer.player != player || !observer.dimension.equals(level.dimension())) {
                observer = begin(player);
            }
            observer.sync(realms);
        }
    }

    private static Observer begin(ServerPlayer player) {
        Observer observer = new Observer(player);
        OBSERVERS.put(player.getUUID(), observer);
        observer.queue(new RealmSnapshotPacket(observer.dimension, observer.epoch));
        return observer;
    }

    private static View viewOf(ServerPlayer player) {
        if (player.getChunkTrackingView() instanceof ChunkTrackingView.Positioned view) {
            var center = view.center();
            return new View(player.getUUID(), center.getMiddleBlockX(), center.getMiddleBlockZ(), view.viewDistance());
        }
        return new View(player.getUUID(), player.getX(), player.getZ(), player.server.getPlayerList().getViewDistance());
    }

    static boolean intersectsView(double realmX, double realmZ, int radius, double viewX, double viewZ, int chunks) {
        double halfView = (chunks + 2) * 16.0;
        double dx = Math.max(0.0, Math.abs(realmX - viewX) - halfView);
        double dz = Math.max(0.0, Math.abs(realmZ - viewZ) - halfView);
        double reach = radius + OBSERVATION_MARGIN;
        return dx * dx + dz * dz <= reach * reach;
    }

    public static void forget(UUID player) {
        OBSERVERS.remove(player);
    }

    public static void clear() {
        OBSERVERS.clear();
    }
}

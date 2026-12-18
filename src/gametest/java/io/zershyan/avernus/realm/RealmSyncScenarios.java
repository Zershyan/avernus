package io.zershyan.avernus.realm;

import io.zershyan.avernus.Avernus;
import io.zershyan.avernus.api.realm.MirrorForm;
import io.zershyan.avernus.registry.AvernusRealmAspects;
import io.zershyan.avernus.registry.AvernusRealmTraits;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.IntStream;

@GameTestHolder(Avernus.MODID)
@PrefixGameTestTemplate(false)
public final class RealmSyncScenarios {
    @GameTest(templateNamespace = "avernus", template = "empty", batch = "realm_sync_burst")
    public static void mixedRealmUpdatesShareOneSendPerObserver(GameTestHelper helper) {
        var realms = IntStream.range(0, 8).mapToObj(i -> realm(helper, i)).toList();
        var observers = IntStream.range(0, 16).mapToObj(i -> new Replay()).toList();
        UUID viewer = new UUID(1, 1);
        var near = new RealmSync.View(viewer, 16.0, 16.0, 6);
        var far = new RealmSync.View(viewer, 2_000.0, 2_000.0, 6);
        observers.forEach(replay -> replay.sync(realms, near));
        helper.assertTrue(observers.stream().allMatch(replay -> replay.writes == 1 && replay.messages == 8 && replay.state.size() == 8),
                "同一 tick 的八个领域应一次发给每位玩家");
        int openWrites = observers.stream().mapToInt(replay -> replay.writes).sum();
        int openMessages = observers.stream().mapToInt(replay -> replay.messages).sum();

        for (int i = 0; i < realms.size(); i += 2) {
            Realm moving = realms.get(i);
            moving.moveAnchor(new Vec3(30 + i, 64, 16), 66, false);
            moving.moveAnchor(new Vec3(50 + i, 64, 16), 66, true);
        }
        realms.get(1).requestClose(helper.getLevel().getGameTime());
        observers.forEach(replay -> replay.sync(realms, near));
        helper.assertTrue(observers.stream().allMatch(replay -> replay.writes == 1 && replay.messages == 5
                && realms.stream().allMatch(realm -> realm.motion().equals(replay.state.get(realm.id())))),
                "混合运动、传送与收境应只发最新修订，静止领域不重发");
        int changeWrites = observers.stream().mapToInt(replay -> replay.writes).sum();
        int changeMessages = observers.stream().mapToInt(replay -> replay.messages).sum();

        var replay = observers.get(0);
        replay.sync(realms, near);
        helper.assertTrue(replay.writes == 0, "状态不变时无需发包");
        replay.sync(realms, far);
        helper.assertTrue(replay.writes == 1 && replay.messages == 8 && replay.state.isEmpty(), "离开视距应撤掉旧订阅");
        replay.sync(realms, far);
        helper.assertTrue(replay.writes == 0, "移除消息不应重复发送");
        replay.sync(realms, near);
        helper.assertTrue(replay.writes == 1 && replay.state.size() == 8, "回到视距应补发快照");
        replay.sync(List.of(), near);
        helper.assertTrue(replay.writes == 1 && replay.state.isEmpty(), "同 tick 移除多个领域应合发并清空状态");
        Avernus.LOGGER.info("REALM_SYNC_SAMPLE observers=16 realms=8 openMessages={} openWrites={} changeMessages={} changeWrites={}",
                openMessages, openWrites, changeMessages, changeWrites);
        helper.succeed();
    }

    @GameTest(templateNamespace = "avernus", template = "empty", batch = "realm_sync_bundle")
    public static void bundlesStayBoundedAndPreserveEpochOrder(GameTestHelper helper) {
        var writes = new ArrayList<List<Integer>>();
        var batch = new RealmSync.Batch<Integer>(value -> writes.add(List.of(value)), writes::add);
        for (int i = 0; i < 130; i++) batch.add(i);
        batch.flush();
        batch.add(130);
        batch.flush();
        helper.assertTrue(writes.stream().map(List::size).toList().equals(List.of(64, 64, 2, 1)), "超过上限应拆组，单条不封包");
        helper.assertTrue(writes.stream().flatMap(List::stream).toList().equals(IntStream.range(0, 131).boxed().toList()), "发出后的分组不可改写或乱序");

        var client = new RealmSet();
        var changes = new RealmSync.Batch<Runnable>(Runnable::run, group -> group.forEach(Runnable::run));
        changes.add(() -> client.beginUpdates(3));
        changes.add(() -> helper.assertTrue(client.acceptUpdate(3, 1), "重置应先于同组更新执行"));
        changes.add(() -> helper.assertFalse(client.acceptUpdate(2, 99), "跨维度前的旧代次不能污染新状态"));
        changes.add(() -> helper.assertFalse(client.acceptUpdate(3, 1), "同代次的重包应被忽略"));
        changes.flush();
        helper.succeed();
    }

    private static Realm realm(GameTestHelper helper, int index) {
        var aspect = switch (index % 3) {
            case 0 -> AvernusRealmAspects.UMBRAL.getId();
            case 1 -> AvernusRealmAspects.INFERNAL.getId();
            default -> AvernusRealmAspects.SILENT.getId();
        };
        var trait = (index % 2 == 0 ? AvernusRealmTraits.ETERNITY : AvernusRealmTraits.ISOLATION).getId();
        var origin = new Vec3(10 + index * 3, 64, 16);
        return Objects.requireNonNull(new Realm.Snapshot(new UUID(2, index), new UUID(3, index), index,
                helper.getLevel().dimension(), new MirrorForm(aspect, List.of(trait)), 64, 64, index,
                helper.getLevel().getGameTime(), index, RealmTimeline.fromConfig(), origin, 0, 0, 0,
                new Realm.Motion(0, -1, origin.x, origin.z, origin, 66, 0)).instantiate());
    }

    private static final class Replay implements RealmSync.Changes {
        final Map<UUID, Realm.Motion> state = new HashMap<>();
        final RealmSync.Subscriptions subscriptions = new RealmSync.Subscriptions();
        int writes;
        int messages;
        final RealmSync.Batch<Consumer<Map<UUID, Realm.Motion>>> batch = new RealmSync.Batch<>(
                change -> { writes++; apply(change); }, group -> { writes++; group.forEach(this::apply); });

        void sync(List<Realm> realms, RealmSync.View view) {
            writes = messages = 0;
            subscriptions.reconcile(realms, view, this);
            batch.flush();
        }

        private void apply(Consumer<Map<UUID, Realm.Motion>> change) {
            messages++;
            change.accept(state);
        }

        @Override
        public void add(Realm realm) {
            move(realm.id(), realm.motion());
        }

        @Override
        public void move(UUID id, Realm.Motion motion) {
            batch.add(state -> state.put(id, motion));
        }

        @Override
        public void remove(UUID id) {
            batch.add(state -> state.remove(id));
        }
    }
}

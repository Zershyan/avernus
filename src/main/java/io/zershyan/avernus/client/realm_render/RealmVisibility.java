package io.zershyan.avernus.client.realm_render;

import io.zershyan.avernus.realm.Realm;
import io.zershyan.avernus.realm.RealmSets;
import io.zershyan.avernus.registry.AvernusAttachments;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import org.jetbrains.annotations.Nullable;

/** 观看权限取本机玩家，境面高度仍按摄像机所跟随的实体判断。 */
public final class RealmVisibility {
    public static boolean permitsView(Realm realm) {
        return realm.permitsView(Minecraft.getInstance().player);
    }

    public static boolean visibleToCamera(Realm realm, @Nullable Entity camera) {
        return realm.visibleTo(Minecraft.getInstance().player, camera);
    }

    public static @Nullable Realm visibleAt(BlockGetter level, @Nullable Entity camera, BlockPos pos) {
        return RealmSets.visibleAt(level, Minecraft.getInstance().player, camera, pos);
    }

    public static boolean hidesEntity(Entity entity) {
        return entity instanceof LivingEntity && entity != Minecraft.getInstance().player
                && Boolean.TRUE.equals(AvernusAttachments.getExisting(entity, AvernusAttachments.VEILED_REALM_OWNER));
    }
}
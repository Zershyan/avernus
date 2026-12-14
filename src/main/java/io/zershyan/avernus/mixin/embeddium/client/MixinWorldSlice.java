package io.zershyan.avernus.mixin.embeddium.client;

import io.zershyan.avernus.client.realm_render.EmbeddiumTerrain;
import io.zershyan.avernus.realm.RealmTerrain;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "me.jellysquid.mods.sodium.client.world.WorldSlice", remap = false)
public abstract class MixinWorldSlice {
    @Shadow @Final public ClientLevel world;
    @Shadow @Final private BlockState[][] blockArrays;
    @Shadow private int originX;
    @Shadow private int originY;
    @Shadow private int originZ;
    @Shadow private BoundingBox volume;

    @Shadow public static int getLocalSectionIndex(int x, int y, int z) { throw new AssertionError(); }
    @Shadow public static int getLocalBlockIndex(int x, int y, int z) { throw new AssertionError(); }

    /** 境外视角只剪裁网格线程本次复制的区块及边缘，不修改缓存或真实世界。 */
    @Inject(method = "copyData", at = @At("TAIL"))
    private void avernus$clip(CallbackInfo ci) {
        var cuts = EmbeddiumTerrain.cuts(world);
        if (cuts.isEmpty()) return;
        for (int z = volume.minZ(); z <= volume.maxZ(); z++) {
            for (int x = volume.minX(); x <= volume.maxX(); x++) {
                int first = Math.max(volume.minY(), cuts.cutHeight(x, z));
                for (int y = first; y <= volume.maxY(); y++) {
                    int section = getLocalSectionIndex((x - originX) >> 4, (y - originY) >> 4, (z - originZ) >> 4);
                    blockArrays[section][getLocalBlockIndex(x & 15, y & 15, z & 15)] = RealmTerrain.AIR;
                }
            }
        }
    }
}

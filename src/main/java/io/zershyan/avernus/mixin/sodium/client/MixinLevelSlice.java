package io.zershyan.avernus.mixin.sodium.client;

import io.zershyan.avernus.client.realm_render.SodiumTerrain;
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
@Mixin(targets = "net.caffeinemc.mods.sodium.client.world.LevelSlice", remap = false)
public abstract class MixinLevelSlice {
    @Shadow @Final private ClientLevel level;
    @Shadow @Final private BlockState[][] blockArrays;
    @Shadow private int originBlockX;
    @Shadow private int originBlockY;
    @Shadow private int originBlockZ;
    @Shadow private BoundingBox volume;

    @Shadow public static int getLocalSectionIndex(int x, int y, int z) { throw new AssertionError(); }
    @Shadow public static int getLocalBlockIndex(int x, int y, int z) { throw new AssertionError(); }

    /** 境外视角只剪裁网格线程本次复制的区块及边缘，不修改缓存或真实世界。 */
    @Inject(method = "copyData", at = @At("TAIL"))
    private void avernus$clip(CallbackInfo ci) {
        var cuts = SodiumTerrain.cuts(level);
        if (cuts.isEmpty()) return;
        for (int z = volume.minZ(); z <= volume.maxZ(); z++) {
            for (int x = volume.minX(); x <= volume.maxX(); x++) {
                int first = Math.max(volume.minY(), cuts.cutHeight(x, z));
                for (int y = first; y <= volume.maxY(); y++) {
                    int section = getLocalSectionIndex((x - originBlockX) >> 4, (y - originBlockY) >> 4, (z - originBlockZ) >> 4);
                    blockArrays[section][getLocalBlockIndex(x & 15, y & 15, z & 15)] = RealmTerrain.AIR;
                }
            }
        }
    }
}

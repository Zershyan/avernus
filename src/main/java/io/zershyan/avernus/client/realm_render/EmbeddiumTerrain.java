package io.zershyan.avernus.client.realm_render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import io.zershyan.avernus.registry.AvernusShaders;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

/** Embeddium 不维护原版 ViewArea。沿用境面独立缓冲和着色器，按世界分区坐标绘制。 */
public final class EmbeddiumTerrain {
    private static final List<BlockPos> SURFACES = new ArrayList<>();
    private static final Mask EMPTY = new Mask(null, Long2ObjectMaps.emptyMap());
    private static volatile Mask mask = EMPTY;
    private static long revision = -1;
    private static boolean enclosed;
    private static boolean rebuilding;
    private static boolean deferred;

    /** 工作线程每次 copyData 只取一份快照，避免同一网格使用两个波面。 */
    public static final class Mask {
        private final ClientLevel level;
        private final Long2ObjectMap<int[]> columns;

        private Mask(ClientLevel level, Long2ObjectMap<int[]> columns) {
            this.level = level;
            this.columns = columns;
        }

        public boolean isEmpty() { return columns.isEmpty(); }

        public int cutHeight(int x, int z) {
            int[] tile = columns.get(ChunkPos.asLong(x >> 4, z >> 4));
            return tile == null ? Integer.MAX_VALUE : RealmColumns.cutHeight(tile, x, z);
        }
    }

    private EmbeddiumTerrain() {}

    static void reset() {
        SURFACES.clear();
        mask = EMPTY;
        revision = -1;
        deferred = false;
    }

    static void prepare(ClientLevel level, RealmColumns columns, RealmSectionMeshes meshes, Vec3 camera) {
        boolean inside = RealmEnclosure.active();
        if (columns.revision() != revision || enclosed != inside) {
            deferred = ModList.get().isLoaded("oculus");
            revision = columns.revision();
            enclosed = inside;
            // 境内只画境面，不需要随波面反复重编真实地形。
            updateMask(level, inside || !columns.active() ? Long2ObjectMaps.emptyMap() : columns.snapshot());
            collectSurfaces(level, columns);
        }
        if (!columns.active()) return;
        meshes.beginFrame();
        SURFACES.sort(Comparator.comparingDouble(pos -> camera.distanceToSqr(pos.getX() + 8, pos.getY() + 8, pos.getZ() + 8)));
        RenderRegionCache regions = new RenderRegionCache();
        for (BlockPos pos : SURFACES) {
            int y = SectionPos.blockToSectionCoord(pos.getY());
            for (var style : columns.styles(ChunkPos.asLong(pos))) {
                var key = style.key();
                if (SectionPos.blockToSectionCoord(key.layerY()) == y ||
                        (!key.weakWater() && SectionPos.blockToSectionCoord(key.floorY()) == y)) {
                    meshes.request(level, regions, SectionPos.asLong(pos), key, camera);
                }
            }
        }
        meshes.prune();
    }

    private static void collectSurfaces(ClientLevel level, RealmColumns columns) {
        SURFACES.clear();
        if (!columns.active()) return;
        var sections = new LongOpenHashSet();
        columns.forEachCandidate(chunk -> {
            int x = ChunkPos.getX(chunk), z = ChunkPos.getZ(chunk);
            if (level.getChunk(x, z, ChunkStatus.FULL, false) == null) return;
            for (var style : columns.styles(chunk)) {
                sections.add(SectionPos.asLong(x, SectionPos.blockToSectionCoord(style.key().layerY()), z));
                if (!style.key().weakWater()) sections.add(SectionPos.asLong(x, SectionPos.blockToSectionCoord(style.key().floorY()), z));
            }
        });
        for (long section : sections) SURFACES.add(SectionPos.of(section).origin());
    }

    /** 境外保留 Embeddium 的地形。发布不可变视图后，只重编裁剪有变化的非空分区及其邻接面。 */
    private static void updateMask(ClientLevel level, Long2ObjectMap<int[]> next) {
        var old = cuts(level).columns;
        if (old.isEmpty() && next.isEmpty()) return;
        mask = next.isEmpty() ? EMPTY : new Mask(level, next);
        var changed = new LongOpenHashSet(old.keySet());
        changed.addAll(next.keySet());
        var rebuild = new LongOpenHashSet();
        for (long key : changed) {
            int[] a = old.get(key), b = next.get(key);
            if (Arrays.equals(a, b)) continue;
            int x = ChunkPos.getX(key), z = ChunkPos.getZ(key);
            int from = level.getMaxBuildHeight();
            int minX = 15, maxX = 0, minZ = 15, maxZ = 0;
            for (int i = 0; i < 256; i++) {
                int before = a == null ? Integer.MAX_VALUE : RealmColumns.cutHeight(a, i & 15, i >> 4);
                int after = b == null ? Integer.MAX_VALUE : RealmColumns.cutHeight(b, i & 15, i >> 4);
                if (before == after) continue;
                from = Math.min(from, Math.min(before, after));
                minX = Math.min(minX, i & 15);
                maxX = Math.max(maxX, i & 15);
                minZ = Math.min(minZ, i >> 4);
                maxZ = Math.max(maxZ, i >> 4);
            }
            if (from == level.getMaxBuildHeight()) continue;
            // WorldSlice 在分区的六个面各额外复制两格。
            int minSection = Math.max(level.getMinSection(), (Math.max(level.getMinBuildHeight(), from) - 2) >> 4);
            for (int cx = x + ((minX - 2) >> 4); cx <= x + ((maxX + 2) >> 4); cx++) {
                for (int cz = z + ((minZ - 2) >> 4); cz <= z + ((maxZ + 2) >> 4); cz++) {
                    var chunk = level.getChunk(cx, cz, ChunkStatus.FULL, false);
                    if (chunk == null) continue;
                    for (int y = minSection; y < level.getMaxSection(); y++) {
                        if (!chunk.getSection(y - level.getMinSection()).hasOnlyAir()) rebuild.add(SectionPos.asLong(cx, y, cz));
                    }
                }
            }
        }
        var renderer = Minecraft.getInstance().levelRenderer;
        // setSectionDirty 会回调 invalidate；仅裁剪发生变化时无需重烘境面。
        rebuilding = true;
        try {
            for (long pos : rebuild) renderer.setSectionDirty(SectionPos.x(pos), SectionPos.y(pos), SectionPos.z(pos));
        } finally {
            rebuilding = false;
        }
    }

    public static void invalidate(ClientLevel level, int x, int y, int z) {
        var mc = Minecraft.getInstance();
        if (!mc.isSameThread()) mc.execute(() -> RealmRenderState.dirty(level, x, y, z));
        else if (!rebuilding) RealmRenderState.dirty(level, x, y, z);
    }

    public static Mask cuts(ClientLevel level) {
        Mask current = mask;
        return current.level == level ? current : EMPTY;
    }

    public static void draw(RenderType type, PoseStack view, double x, double y, double z) {
        if (!deferred) drawLayer(type, view, RenderSystem.getProjectionMatrix(), x, y, z);
    }

    /** Oculus 使用多重渲染目标。待光影完成合成，在领域后处理取景深前向主目标补画境面。 */
    public static void drawDeferred(PoseStack view, Matrix4f projection, Vec3 camera) {
        if (!deferred || SURFACES.isEmpty()) return;
        var state = RealmPostChain.GlSnapshot.capture();
        try {
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
            // 光影合成后深度写入可能仍关闭，后处理会把没有深度的境面识别为天空。
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            drawLayer(RenderType.solid(), view, projection, camera.x, camera.y, camera.z);
            drawLayer(RenderType.translucent(), view, projection, camera.x, camera.y, camera.z);
        } finally {
            state.restore();
        }
    }

    private static void drawLayer(RenderType type, PoseStack view, Matrix4f projection, double x, double y, double z) {
        if (type != RenderType.solid() && type != RenderType.translucent()) return;
        var shader = AvernusShaders.realmChunk(type);
        if (shader == null || SURFACES.isEmpty()) return;
        type.setupRenderState();
        try {
            shader.setSampler("Sampler0", RenderSystem.getShaderTexture(0));
            shader.setSampler("Sampler2", RenderSystem.getShaderTexture(2));
            shader.safeGetUniform("ModelViewMat").set(view.last().pose());
            shader.safeGetUniform("ProjMat").set(projection);
            shader.safeGetUniform("ColorModulator").set(RenderSystem.getShaderColor());
            shader.safeGetUniform("FogStart").set(RenderSystem.getShaderFogStart());
            shader.safeGetUniform("FogEnd").set(RenderSystem.getShaderFogEnd());
            shader.safeGetUniform("FogColor").set(RenderSystem.getShaderFogColor());
            shader.safeGetUniform("FogShape").set(RenderSystem.getShaderFogShape().getIndex());
            RealmRenderState.setupShader(shader);
            shader.apply();
            boolean reverse = type == RenderType.translucent();
            for (int i = 0; i < SURFACES.size(); i++) {
                BlockPos pos = SURFACES.get(reverse ? SURFACES.size() - 1 - i : i);
                if (shader.CHUNK_OFFSET != null) {
                    shader.CHUNK_OFFSET.set((float) (pos.getX() - x), (float) (pos.getY() - y), (float) (pos.getZ() - z));
                    shader.CHUNK_OFFSET.upload();
                }
                RealmRenderState.draw(pos, type, shader, null);
            }
        } finally {
            if (shader.CHUNK_OFFSET != null) shader.CHUNK_OFFSET.set(0.0F, 0.0F, 0.0F);
            VertexBuffer.unbind();
            shader.clear();
            type.clearRenderState();
        }
    }
}

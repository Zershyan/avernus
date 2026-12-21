package io.zershyan.avernus.client.realm_render;

import io.zershyan.avernus.realm.RealmSets;
import io.zershyan.avernus.registry.AvernusShaders;
import io.zershyan.avernus.util.mixin.avernus.client.IMixinViewArea;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.client.renderer.ViewArea;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.renderer.chunk.RenderRegionCache;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** 保留原版区块缓冲，只对受影响列做裁剪和补绘。 */
public final class RealmRenderState {
    private static final RealmColumns COLUMNS = new RealmColumns();
    private static final RealmSectionMeshes MESHES = new RealmSectionMeshes();
    private static final List<ChunkRenderDispatcher.RenderChunk> DRAW = new ArrayList<>();
    private static final List<ChunkRenderDispatcher.RenderChunk> SUPPLEMENT = new ArrayList<>();
    private static @Nullable ClientLevel world;
    private static Vec3 cameraPosition = Vec3.ZERO;
    private static boolean warming;
    private static long warmTick = Long.MIN_VALUE;

    private RealmRenderState() {
    }

    public static boolean active() {
        return COLUMNS.active();
    }

    public static void reset() {
        world = null;
        warming = false;
        warmTick = Long.MIN_VALUE;
        EmbeddiumTerrain.reset();
        COLUMNS.close();
        RealmEnclosure.reset();
        MESHES.reset();
        DRAW.clear();
        SUPPLEMENT.clear();
    }

    public static boolean hides(BlockPos pos) {
        return COLUMNS.hides(pos);
    }

    public static boolean inWeakWaterAbyss(BlockPos pos) {
        return COLUMNS.abyss.contains(pos);
    }

    public static void renderWeakWaterAbyss(RenderLevelStageEvent event) {
        COLUMNS.abyss.render(event);
    }

    public static void dirty(@Nullable ClientLevel level, int x, int y, int z) {
        if (level == null || level != world) return;
        COLUMNS.dirty(x, z);
        MESHES.dirty(x, y, z);
    }

    public static void prepare(ClientLevel level, ViewArea view, Camera camera, Frustum frustum, List<ChunkRenderDispatcher.RenderChunk> vanilla) {
        if (!AvernusShaders.terrainReady()) return;
        boolean wasActive = active();
        BlockPos center = updateColumns(level, camera);
        DRAW.clear();
        SUPPLEMENT.clear();
        long time = level.getGameTime();
        var realms = RealmSets.of(level).all();
        boolean wasWarming = warming;
        warming = false;
        if (!realms.isEmpty()) {
            MESHES.beginFrame();
            RenderRegionCache regions = null;
            if (active()) {
                regions = new RenderRegionCache();
                prepareActive(level, view, frustum, vanilla, regions);
            }
            for (var realm : realms) {
                if (!RealmVisibility.visibleToCamera(realm, camera.getEntity()) || realm.closeTime() >= 0
                        || time > realm.startTime() + realm.timeline().shatterDelay()) continue;
                warming = true;
                if (time == warmTick) break;
                if (regions == null) regions = new RenderRegionCache();
                RealmPrewarm.request(level, realm, view, frustum, center, cameraPosition, MESHES, regions);
            }
            if (warming) warmTick = time;
        }
        if (active() || warming) MESHES.prune();
        else if (wasActive || wasWarming) MESHES.reset();
    }

    private static BlockPos updateColumns(ClientLevel level, Camera camera) {
        if (world != level) {
            reset();
            world = level;
        }
        var player = Minecraft.getInstance().player;
        BlockPos center = player != null ? player.blockPosition() : camera.getBlockPosition();
        cameraPosition = camera.getPosition();
        RealmEnclosure.update(level, camera);
        COLUMNS.update(level, camera.getEntity(), SectionPos.blockToSectionCoord(center.getX()),
                SectionPos.blockToSectionCoord(center.getZ()), Minecraft.getInstance().options.getEffectiveRenderDistance());
        return center;
    }

    /** Embeddium 没有可用的原版 RenderChunk，境面只需要分区坐标和自己的 VBO。 */
    public static void prepareEmbeddium(ClientLevel level, Camera camera) {
        if (!AvernusShaders.terrainReady()) return;
        boolean wasActive = active();
        updateColumns(level, camera);
        if (wasActive && !active()) MESHES.reset();
        EmbeddiumTerrain.prepare(level, COLUMNS, MESHES, cameraPosition);
    }

    private static void prepareActive(ClientLevel level, ViewArea view, Frustum frustum, List<ChunkRenderDispatcher.RenderChunk> vanilla,
                                      RenderRegionCache regions) {
        Set<ChunkRenderDispatcher.RenderChunk> existing = new HashSet<>(vanilla);
        List<ChunkRenderDispatcher.RenderChunk> relevant = new ArrayList<>();
        BlockPos.MutableBlockPos origin = new BlockPos.MutableBlockPos();
        IMixinViewArea lookup = (IMixinViewArea) view;
        COLUMNS.forEachCandidate(chunk -> {
            int x = ChunkPos.getX(chunk), z = ChunkPos.getZ(chunk);
            if (level.getChunk(x, z, ChunkStatus.FULL, false) == null) return;
            int layer = COLUMNS.minimumLayer(chunk);
            var range = COLUMNS.boundary(chunk);
            int firstY = range == null ? layer : Math.min(layer, range.minY());
            int lastY = layer != Integer.MAX_VALUE ? level.getMaxSection() - 1
                    : range == null ? level.getMinSection() - 1 : SectionPos.blockToSectionCoord(range.maxY());
            for (int sy = Math.max(level.getMinSection(), SectionPos.blockToSectionCoord(firstY)); sy <= lastY; sy++) {
                origin.set(SectionPos.sectionToBlockCoord(x), SectionPos.sectionToBlockCoord(sy), SectionPos.sectionToBlockCoord(z));
                ChunkRenderDispatcher.RenderChunk section = lookup.avernus$sectionAt(origin);
                if (section == null || !origin.equals(section.getOrigin()) || !frustum.isVisible(section.getBoundingBox())) continue;
                relevant.add(section);
                if (existing.add(section)) SUPPLEMENT.add(section);
            }
        });
        DRAW.addAll(vanilla);
        DRAW.addAll(SUPPLEMENT);
        if (RealmEnclosure.active()) DRAW.removeIf(section -> !RealmEnclosure.keeps(section));
        if (!SUPPLEMENT.isEmpty()) DRAW.sort(Comparator.comparingDouble(RealmRenderState::distance));
        relevant.sort(Comparator.comparingDouble(RealmRenderState::distance));
        for (var section : relevant) requestSurface(level, regions, section);
        for (var section : relevant) requestBoundary(level, regions, section);
    }

    private static double distance(ChunkRenderDispatcher.RenderChunk section) {
        var origin = section.getOrigin();
        return cameraPosition.distanceToSqr(origin.getX() + 8.0, origin.getY() + 8.0, origin.getZ() + 8.0);
    }

    private static long chunk(BlockPos origin) {
        return ChunkPos.asLong(SectionPos.blockToSectionCoord(origin.getX()), SectionPos.blockToSectionCoord(origin.getZ()));
    }

    private static void requestSurface(ClientLevel level, RenderRegionCache regions, ChunkRenderDispatcher.RenderChunk section) {
        BlockPos origin = section.getOrigin();
        long key = SectionPos.asLong(origin);
        for (var style : COLUMNS.styles(chunk(origin))) {
            if (sameLayer(style.key(), origin)) MESHES.request(level, regions, key, style.key(), cameraPosition);
        }
    }

    private static void requestBoundary(ClientLevel level, RenderRegionCache regions, ChunkRenderDispatcher.RenderChunk section) {
        BlockPos origin = section.getOrigin();
        var range = COLUMNS.boundary(chunk(origin));
        if (range != null && range.intersects(origin.getY())) MESHES.request(level, regions, SectionPos.asLong(origin), null, cameraPosition);
    }

    /** 分区是否含该形态的境面层或底板层。 */
    private static boolean sameLayer(RealmMeshKey style, BlockPos origin) {
        int section = SectionPos.blockToSectionCoord(origin.getY());
        return SectionPos.blockToSectionCoord(style.layerY()) == section || SectionPos.blockToSectionCoord(style.floorY()) == section;
    }

    public static List<ChunkRenderDispatcher.RenderChunk> supplement() {
        return SUPPLEMENT;
    }

    public static void setupShader(ShaderInstance shader) {
        int size = COLUMNS.size();
        shader.setSampler("RealmColumns", COLUMNS.texture());
        shader.safeGetUniform("RealmBounds").set(COLUMNS.minX(), COLUMNS.minZ(), COLUMNS.maxX(), COLUMNS.maxZ());
        shader.safeGetUniform("RealmTableOrigin").set(Math.floorMod(COLUMNS.minX(), size), Math.floorMod(COLUMNS.minZ(), size));
        shader.safeGetUniform("RealmTableSize").set(size);
        RealmEnclosure.setupShader(shader, cameraPosition);
    }

    public static boolean hasAdditional(ChunkRenderDispatcher.RenderChunk section, RenderType type) {
        BlockPos origin = section.getOrigin();
        long chunk = chunk(origin), pos = SectionPos.asLong(origin);
        var range = COLUMNS.boundary(chunk);
        if (range != null && range.intersects(origin.getY()) && MESHES.hasLayer(pos, null, type)) return true;
        for (var style : COLUMNS.styles(chunk)) {
            if (sameLayer(style.key(), origin) && MESHES.hasLayer(pos, style.key(), type)) return true;
        }
        return false;
    }

    public static void drawLayer(RenderType type, ShaderInstance shader, double camX, double camY, double camZ) {
        boolean reverse = type == RenderType.translucent();
        var iterator = DRAW.listIterator(reverse ? DRAW.size() : 0);
        var offset = shader.CHUNK_OFFSET;
        while (reverse ? iterator.hasPrevious() : iterator.hasNext()) {
            var section = reverse ? iterator.previous() : iterator.next();
            boolean vanilla = !section.getCompiledChunk().isEmpty(type);
            if (!vanilla && !hasAdditional(section, type)) continue;
            BlockPos origin = section.getOrigin();
            if (offset != null) {
                offset.set((float) (origin.getX() - camX), (float) (origin.getY() - camY), (float) (origin.getZ() - camZ));
                offset.upload();
            }
            draw(origin, type, shader, vanilla ? section : null);
        }
        if (offset != null) {
            offset.set(0.0F, 0.0F, 0.0F);
            offset.upload();
        }
    }

    static void draw(BlockPos origin, RenderType type, ShaderInstance shader, @Nullable ChunkRenderDispatcher.RenderChunk vanilla) {
        long chunk = chunk(origin), pos = SectionPos.asLong(origin);
        var uniform = shader.getUniform("RealmSectionOrigin");
        var mode = shader.getUniform("RealmMeshMode");
        var label = shader.getUniform("RealmStyle");
        if (uniform == null || mode == null || label == null) {
            if (vanilla != null) drawVanilla(vanilla, type);
            return;
        }
        uniform.set(origin.getX(), origin.getY(), origin.getZ());
        uniform.upload();
        if (vanilla != null) {
            mode.set(COLUMNS.minimumLayer(chunk) < origin.getY() + 16 || COLUMNS.abyss.hasTile(chunk) ? 0 : -1);
            mode.upload();
            drawVanilla(vanilla, type);
        }
        var range = COLUMNS.boundary(chunk);
        if (range != null && range.intersects(origin.getY()) && MESHES.hasLayer(pos, null, type)) {
            mode.set(1);
            mode.upload();
            MESHES.draw(pos, null, type, origin, cameraPosition);
        }
        for (var style : COLUMNS.styles(chunk)) {
            if (!sameLayer(style.key(), origin) || !MESHES.hasLayer(pos, style.key(), type)) continue;
            mode.set(2);
            mode.upload();
            label.set(style.id());
            label.upload();
            MESHES.draw(pos, style.key(), type, origin, cameraPosition);
        }
    }

    private static void drawVanilla(ChunkRenderDispatcher.RenderChunk section, RenderType type) {
        var vertices = section.getBuffer(type);
        vertices.bind();
        vertices.draw();
    }
}

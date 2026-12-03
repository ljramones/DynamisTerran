package org.dynamisengine.terrain.physics.collision;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.dynamisengine.terrain.api.config.MaterialTag;
import org.dynamisengine.terrain.api.state.Vector3f;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;
import org.dynamisengine.terrain.core.landscape.LandscapeTile;
import org.dynamisengine.terrain.physics.material.PhysicsMaterial;

public final class TerrainCollisionManager {
    public static final float ACTIVE_RADIUS_METRES = 512f;
    public static final int CHUNK_SIZE_TEXELS = 64;

    private HeightmapData heightmap;
    private final float worldScale;
    private final long originX;
    private final long originZ;
    private final boolean bounded;
    private long exportedRevision;
    private final CollisionWorld collisionWorld;
    private final Map<Long, TerrainChunk> activeChunks = new HashMap<>();

    private TerrainCollisionManager(
        final HeightmapData heightmap,
        final float worldScale,
        final CollisionWorld collisionWorld, final long originX, final long originZ, final boolean bounded
    ) {
        this.heightmap = heightmap;
        this.worldScale = worldScale;
        this.exportedRevision = heightmap.revision();
        this.collisionWorld = collisionWorld;
        this.originX = originX;
        this.originZ = originZ;
        this.bounded = bounded;
    }

    /** Compatibility overload for callers holding a source height scale. The heightmap already stores metres. */
    public static TerrainCollisionManager create(
        final HeightmapData heightmap,
        final float worldScale,
        final float heightScale,
        final CollisionWorld collisionWorld
    ) {
        return create(heightmap, worldScale, collisionWorld);
    }

    public static TerrainCollisionManager create(
        final HeightmapData heightmap, final float worldScale, final CollisionWorld collisionWorld
    ) {
        return new TerrainCollisionManager(heightmap, worldScale, collisionWorld, 0, 0, false);
    }

    /** Chunks use tile-local indices and place their bodies at world origins. */
    public static TerrainCollisionManager create(final LandscapeTile tile, final CollisionWorld collisionWorld) {
        return new TerrainCollisionManager(tile.copyHeightmap(), 1f, collisionWorld, tile.firstX(), tile.firstZ(), true);
    }

    /** Supplies an edited snapshot of the same window for the next camera update. */
    public void replaceLandscapeTile(final LandscapeTile tile) {
        if (!this.bounded || tile.firstX() != this.originX || tile.firstZ() != this.originZ
            || tile.width() != this.heightmap.width() || tile.height() != this.heightmap.height()) {
            throw new IllegalArgumentException("Replacement landscape tile must cover the same window");
        }
        this.heightmap = tile.copyHeightmap();
        this.exportedRevision = this.heightmap.revision() - 1;
    }

    public void update(final Vector3f cameraPosition) {
        final float chunkWorldSize = CHUNK_SIZE_TEXELS * this.worldScale;
        final float localX = (float) ((double) cameraPosition.x() - this.originX);
        final float localZ = (float) ((double) cameraPosition.z() - this.originZ);
        final int cx = (int) Math.floor(localX / chunkWorldSize);
        final int cz = (int) Math.floor(localZ / chunkWorldSize);
        final int radiusChunks = Math.max(1, (int) Math.ceil(ACTIVE_RADIUS_METRES / chunkWorldSize));

        final Set<Long> desired = new HashSet<>();
        for (int dz = -radiusChunks; dz <= radiusChunks; dz++) {
            for (int dx = -radiusChunks; dx <= radiusChunks; dx++) {
                final int chunkX = cx + dx;
                final int chunkZ = cz + dz;
                if (this.bounded && (chunkX < 0 || chunkZ < 0
                    || (long) chunkX * CHUNK_SIZE_TEXELS >= this.heightmap.width() - 1
                    || (long) chunkZ * CHUNK_SIZE_TEXELS >= this.heightmap.height() - 1)) {
                    continue;
                }

                final float centerX = chunkX * chunkWorldSize + 0.5f * this.worldScale * cellsInChunk(chunkX, this.heightmap.width());
                final float centerZ = chunkZ * chunkWorldSize + 0.5f * this.worldScale * cellsInChunk(chunkZ, this.heightmap.height());
                final float dist = distance(localX, localZ, centerX, centerZ);
                if (dist > ACTIVE_RADIUS_METRES) {
                    continue;
                }

                final long key = key(chunkX, chunkZ);
                desired.add(key);
                if (this.exportedRevision != this.heightmap.revision() || !this.activeChunks.containsKey(key)) {
                    final TerrainChunk previous = this.activeChunks.put(key, buildChunk(chunkX, chunkZ));
                    if (previous != null) {
                        release(previous);
                    }
                }
            }
        }

        final Set<Long> toRemove = new HashSet<>(this.activeChunks.keySet());
        toRemove.removeAll(desired);
        for (Long key : toRemove) {
            final TerrainChunk chunk = this.activeChunks.remove(key);
            release(chunk);
        }
        this.exportedRevision = this.heightmap.revision();
    }

    public PhysicsMaterial materialForTag(final MaterialTag tag) {
        return switch (tag) {
            case GRASS -> PhysicsMaterial.of(0.6f, 0.4f, "grass");
            case ROCK -> PhysicsMaterial.of(0.9f, 0.1f, "rock");
            case MUD -> PhysicsMaterial.of(0.4f, 0.8f, "mud");
            case SNOW -> PhysicsMaterial.of(0.3f, 0.6f, "snow");
            case SAND -> PhysicsMaterial.of(0.5f, 0.7f, "sand");
            case ASPHALT -> PhysicsMaterial.of(0.8f, 0.2f, "asphalt");
            case WATER -> PhysicsMaterial.of(0.1f, 0.0f, "water");
            default -> PhysicsMaterial.DEFAULT;
        };
    }

    public int activeChunkCount() {
        return this.activeChunks.size();
    }

    public boolean hasCollisionAt(final float worldX, final float worldZ) {
        final float chunkWorldSize = CHUNK_SIZE_TEXELS * this.worldScale;
        final double x = (double) worldX - this.originX;
        final double z = (double) worldZ - this.originZ;
        int chunkX = (int) Math.floor(x / chunkWorldSize);
        int chunkZ = (int) Math.floor(z / chunkWorldSize);
        if (this.bounded) {
            if (x < 0 || z < 0 || x > this.heightmap.width() - 1 || z > this.heightmap.height() - 1) {
                return false;
            }
            chunkX = Math.min(chunkX, (this.heightmap.width() - 2) / CHUNK_SIZE_TEXELS);
            chunkZ = Math.min(chunkZ, (this.heightmap.height() - 2) / CHUNK_SIZE_TEXELS);
        }
        return this.activeChunks.containsKey(key(chunkX, chunkZ));
    }

    public void destroy() {
        for (TerrainChunk chunk : this.activeChunks.values()) {
            release(chunk);
        }
        this.activeChunks.clear();
    }

    private void release(final TerrainChunk chunk) {
        this.collisionWorld.removeRigidBody(chunk.rigidBodyHandle());
        this.collisionWorld.destroyShape(chunk.collisionShapeHandle());
    }

    private TerrainChunk buildChunk(final int chunkX, final int chunkZ) {
        final int x0 = chunkX * CHUNK_SIZE_TEXELS;
        final int z0 = chunkZ * CHUNK_SIZE_TEXELS;
        final int width = cellsInChunk(chunkX, this.heightmap.width()) + 1;
        final int height = cellsInChunk(chunkZ, this.heightmap.height()) + 1;
        final float[] heights = new float[width * height];

        int i = 0;
        for (int z = 0; z < height; z++) {
            for (int x = 0; x < width; x++) {
                heights[i++] = this.heightmap.pixelAt(x0 + x, z0 + z);
            }
        }

        final long shape = this.collisionWorld.createHeightfieldShape(chunkX, chunkZ, width, height, heights, this.worldScale);
        final float worldOriginX = (float) (this.originX + (double) x0 * this.worldScale);
        final float worldOriginZ = (float) (this.originZ + (double) z0 * this.worldScale);
        final int chunkSize = Math.max(width, height) - 1;
        final float worldSize = chunkSize * this.worldScale;
        final long body;
        try {
            body = this.collisionWorld.createStaticBody(shape, worldOriginX, worldOriginZ);
        } catch (RuntimeException | Error failure) {
            this.collisionWorld.destroyShape(shape);
            throw failure;
        }

        return new TerrainChunk(chunkX, chunkZ, chunkSize, worldOriginX, worldOriginZ, worldSize, shape, body);
    }

    private int cellsInChunk(final int chunk, final int sampleCount) {
        return this.bounded ? Math.min(CHUNK_SIZE_TEXELS, sampleCount - 1 - chunk * CHUNK_SIZE_TEXELS) : CHUNK_SIZE_TEXELS;
    }

    private static float distance(final float x0, final float z0, final float x1, final float z1) {
        final float dx = x1 - x0;
        final float dz = z1 - z0;
        return (float) Math.sqrt(dx * dx + dz * dz);
    }

    private static long key(final int x, final int z) {
        return (((long) x) << 32) ^ (z & 0xFFFFFFFFL);
    }
}

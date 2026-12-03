package org.dynamisengine.terrain.core.landscape;

import com.cognitivedynamics.noisegen.FastNoiseLite;
import com.cognitivedynamics.noisegen.NoiseSeeds;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;

/** Immutable version-one landscape on a one-metre lattice anchored at world (0, 0). */
public final class LandscapeRecipe {
    public static final int VERSION = 1;
    private static final long MAX_EXACT_INDEX = 1L << 53;

    private final long worldSeed;
    private final float baseElevation;
    private final List<RollingHills> hills;
    private final LandscapeLake lake;

    LandscapeRecipe(final long worldSeed, final float baseElevation, final List<RollingHills> hills, final LandscapeLake lake) {
        this.worldSeed = worldSeed;
        this.baseElevation = baseElevation;
        this.hills = List.copyOf(hills);
        this.lake = lake;
    }

    public long worldSeed() {
        return this.worldSeed;
    }

    public float baseElevation() {
        return this.baseElevation;
    }

    public List<RollingHills> hills() {
        return this.hills;
    }

    public LandscapeTile evaluate(final long firstX, final long firstZ, final int width, final int height) {
        return evaluate(firstX, firstZ, width, height, List.of());
    }

    /** Evaluates the requested samples plus one neighbour on each side for edited surface normals. */
    public LandscapeTile evaluate(
        final long firstX, final long firstZ, final int width, final int height, final List<LandscapeStamp> edits
    ) {
        return prepare(edits).evaluate(firstX, firstZ, width, height);
    }

    /** Resolves regional drainage once for all tiles using this ordered edit snapshot. */
    public PreparedLandscape prepare(final List<LandscapeStamp> edits) {
        final List<LandscapeStamp> snapshot = List.copyOf(edits);
        LakeWater water = null;
        if (this.lake != null) {
            final long x = (long) this.lake.drainageRegion().minX();
            final long z = (long) this.lake.drainageRegion().minZ();
            final var region = evaluateTile(x, z, this.lake.width(), this.lake.height(), snapshot, null);
            water = new BasinGrid(x, z, region.copyHeightmap()).solve(this.lake);
        }
        return new PreparedLandscape(this, snapshot, water);
    }

    LandscapeTile evaluateTile(
        final long firstX, final long firstZ, final int width, final int height,
        final List<LandscapeStamp> edits, final LakeWater water
    ) {
        checkWindow(firstX, width);
        checkWindow(firstZ, height);
        final int stride = Math.addExact(width, 2);
        final int rows = Math.addExact(height, 2);
        final int count = Math.multiplyExact(stride, rows);
        final HeightmapData ground = HeightmapData.empty(stride, rows);
        Arrays.fill(ground.pixels(), this.baseElevation);
        final float[] field = new float[count];
        final long x0 = firstX - 1;
        final long z0 = firstZ - 1;
        for (RollingHills hill : this.hills) {
            if (hill.region().maxX() < x0 || hill.region().minX() > firstX + width
                || hill.region().maxZ() < z0 || hill.region().minZ() > firstZ + height) {
                continue;
            }
            final FastNoiseLite noise = new FastNoiseLite(featureSeed(hill.id()));
            noise.SetNoiseType(FastNoiseLite.NoiseType.OpenSimplex2S);
            noise.SetFrequency(1f / hill.spacingMetres());
            noise.fillGrid2D(field, 0, stride, rows, (double) x0, (double) z0, 1.0, 1.0);
            for (int z = 0; z < rows; z++) {
                for (int x = 0; x < stride; x++) {
                    final int i = z * stride + x;
                    final double weight = hill.region().weight(x0 + x, z0 + z, hill.blendMetres());
                    ground.pixels()[i] += (float) (field[i] * (0.5 * hill.reliefMetres()) * weight);
                }
            }
        }
        if (this.lake != null && this.lake.placement() instanceof LandscapeLake.Ellipse ellipse) {
            ellipse.shape(ground, x0, z0);
        }
        for (LandscapeStamp edit : edits) {
            edit.apply(ground, x0, z0);
        }
        return new LandscapeTile(firstX, firstZ, ground, water);
    }

    // FNV-1a over the exact UTF-8 ID is part of recipe v1. No feature settings enter the seed.
    int featureSeed(final String id) {
        long key = 0xcbf29ce484222325L;
        for (byte b : id.getBytes(StandardCharsets.UTF_8)) {
            key = (key ^ Byte.toUnsignedInt(b)) * 0x100000001b3L;
        }
        return NoiseSeeds.derive(this.worldSeed, key);
    }

    private static void checkWindow(final long first, final int size) {
        if (size <= 0 || first <= -MAX_EXACT_INDEX || first > MAX_EXACT_INDEX - size) {
            throw new IllegalArgumentException("Window and its neighbours must fit the exact double sample lattice");
        }
    }

    /** World-space rectangle. The blend tapers smoothly towards the inside of its boundary. */
    public record Region(double minX, double minZ, double maxX, double maxZ) {
        public Region {
            if (!Double.isFinite(minX) || !Double.isFinite(minZ) || !Double.isFinite(maxX)
                || !Double.isFinite(maxZ) || minX >= maxX || minZ >= maxZ) {
                throw new IllegalArgumentException("Region must have finite, increasing bounds");
            }
        }

        private double weight(final long x, final long z, final float blend) {
            final double edge = Math.min(Math.min(x - minX, maxX - x), Math.min(z - minZ, maxZ - z));
            if (edge < 0) {
                return 0;
            }
            if (edge >= blend) {
                return 1;
            }
            final double t = edge / blend;
            return t * t * (3 - 2 * t);
        }
    }

    /** Spacing sets the typical horizontal scale. Relief is the nominal peak-to-trough range. */
    public record RollingHills(String id, Region region, float spacingMetres, float reliefMetres, float blendMetres) {
        public RollingHills {
            Objects.requireNonNull(region, "region");
            if (id == null || id.isBlank()) {
                throw new IllegalArgumentException("A hill region requires a stable ID");
            }
            if (!Float.isFinite(spacingMetres) || spacingMetres <= 0 || !Float.isFinite(1f / spacingMetres)
                || !Float.isFinite(reliefMetres) || reliefMetres < 0 || !Float.isFinite(blendMetres) || blendMetres < 0) {
                throw new IllegalArgumentException("Spacing must be positive and relief and blend nonnegative and finite");
            }
        }
    }
}

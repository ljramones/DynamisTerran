package org.dynamisengine.terrain.core.landscape;

import java.util.Objects;
import org.dynamisengine.terrain.api.descriptor.BlendMode;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;
import org.dynamisengine.terrain.core.heightmap.HeightmapOps;

/** An immutable edit centred on a shared sample index, with elevations or deltas in metres. */
public final class LandscapeStamp {
    private final long centerX;
    private final long centerZ;
    private final HeightmapData stamp;
    private final BlendMode mode;
    private final float strength;

    public LandscapeStamp(
        final long centerX, final long centerZ, final HeightmapData stamp, final BlendMode mode, final float strength
    ) {
        if (!Float.isFinite(strength)) {
            throw new IllegalArgumentException("Stamp strength must be finite");
        }
        this.centerX = centerX;
        this.centerZ = centerZ;
        this.stamp = HeightmapData.ofR32F(stamp.pixels(), stamp.width(), stamp.height());
        this.mode = Objects.requireNonNull(mode, "mode");
        this.strength = strength;
    }

    void apply(final HeightmapData ground, final long x0, final long z0) {
        // Reject distant edits before narrowing a global index to a local texel.
        final int halfW = this.stamp.width() / 2;
        final int halfH = this.stamp.height() / 2;
        if (this.centerX <= x0 + halfW - this.stamp.width() || this.centerX >= x0 + ground.width() + halfW
            || this.centerZ <= z0 + halfH - this.stamp.height() || this.centerZ >= z0 + ground.height() + halfH) {
            return;
        }
        HeightmapOps.applyStamp(ground, this.stamp, this.mode, this.strength,
            Math.toIntExact(this.centerX - x0), Math.toIntExact(this.centerZ - z0));
    }
}

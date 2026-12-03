package org.dynamisengine.terrain.core.landscape;

import java.util.Optional;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;
import org.dynamisengine.terrain.core.heightmap.HeightmapOps;

/** A snapshot of a finished window, including one sample of edited ground around its perimeter. */
public final class LandscapeTile {
    private final long firstX;
    private final long firstZ;
    private final HeightmapData padded;
    private final LakeWater water;

    LandscapeTile(final long firstX, final long firstZ, final HeightmapData padded, final LakeWater water) {
        this.firstX = firstX;
        this.firstZ = firstZ;
        this.padded = padded;
        this.water = water;
    }

    /** The same regional coverage is shared by every tile evaluated from one prepared landscape. */
    public Optional<LakeWater> lake() {
        return Optional.ofNullable(this.water);
    }

    public long firstX() {
        return this.firstX;
    }

    public long firstZ() {
        return this.firstZ;
    }

    public int width() {
        return this.padded.width() - 2;
    }

    public int height() {
        return this.padded.height() - 2;
    }

    /** Bilinear elevation inside this tile, clamped at its edges. Subtract the origin in double precision. */
    public float heightAt(final double worldX, final double worldZ) {
        final float x = (float) Math.clamp(worldX - this.firstX, 0.0, width() - 1.0);
        final float z = (float) Math.clamp(worldZ - this.firstZ, 0.0, height() - 1.0);
        return HeightmapOps.heightAt(this.padded, x + 1f, z + 1f, 1f);
    }

    /** Independent metre samples for a runtime tile, excluding its one-sample border. */
    public HeightmapData copyHeightmap() {
        final HeightmapData output = HeightmapData.empty(width(), height());
        copyInterior(this.padded.pixels(), output.pixels(), 1);
        return output;
    }

    /** Row-major XYZ normals using the same Sobel operator as imported ground. */
    public float[] normals() {
        final float[] output = new float[Math.multiplyExact(width() * height(), 3)];
        copyInterior(HeightmapOps.generateNormals(this.padded, 1f), output, 3);
        return output;
    }

    private void copyInterior(final float[] source, final float[] target, final int components) {
        final int rowSize = width() * components;
        for (int z = 0; z < height(); z++) {
            final int start = ((z + 1) * this.padded.width() + 1) * components;
            System.arraycopy(source, start, target, z * rowSize, rowSize);
        }
    }
}

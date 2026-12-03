package org.dynamisengine.terrain.core.landscape;

import java.util.BitSet;

/** Immutable placement preview and water-coverage query in world metres. */
public final class LakeWater {
    public record Point(double x, double z) {}
    /** Unsigned one-byte terrain coverage values for CPU materials and R8_UINT render textures. */
    public static final byte DRY = 0, SHORE = 1, WATER = 2;

    private final String id;
    private final BasinGrid grid;
    private final int site;
    private final int outlet;
    private final double requestedLevel;
    private final double level;
    private final BitSet wet;
    private final int wetSamples;

    LakeWater(String id, BasinGrid grid, int site, int outlet, double requestedLevel) {
        if (!Double.isFinite(requestedLevel)) {
            throw new IllegalArgumentException("Requested level must be finite");
        }
        this.id = id;
        this.grid = grid;
        this.site = site;
        this.outlet = outlet;
        this.requestedLevel = requestedLevel;
        level = Math.min(requestedLevel, grid.elevation(outlet));
        wet = grid.inundated(site, level);
        wetSamples = wet.cardinality();
    }

    public String id() { return id; }
    public Point site() { return grid.position(site); }
    public Point outlet() { return grid.position(outlet); }
    public double spillElevation() { return grid.elevation(outlet); }
    public double requestedLevel() { return requestedLevel; }
    public double level() { return level; }
    public double shortfall() { return requestedLevel - level; }
    public int wetSamples() { return wetSamples; }
    public boolean holdsRequestedLevel() { return wetSamples > 0 && shortfall() == 0; }

    /** Zero for dry land, disconnected depressions and points outside the drainage region. */
    public double depthAt(double worldX, double worldZ) {
        return grid.depthAt(wet, level, worldX, worldZ);
    }

    public boolean isWetSample(long x, long z) {
        return x >= grid.firstX && x < grid.firstX + grid.width && z >= grid.firstZ && z < grid.firstZ + grid.height
            && wet.get(grid.index(x, z));
    }

    /** One-sample strip of dry bank directly adjacent to connected water on the world lattice. */
    public boolean isShoreSample(long x, long z) {
        return coverAt(x, z) == SHORE;
    }

    public byte coverAt(long x, long z) {
        if (isWetSample(x, z)) {
            return WATER;
        }
        boolean atBank = isWetSample(x - 1, z) || isWetSample(x + 1, z)
            || isWetSample(x, z - 1) || isWetSample(x, z + 1);
        return atBank ? SHORE : DRY;
    }

    LakeWater atLevel(double elevation) {
        return new LakeWater(id, grid, site, outlet, elevation);
    }
}

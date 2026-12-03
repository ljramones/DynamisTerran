package org.dynamisengine.terrain.core.landscape;

import java.util.Objects;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;

/** One standing lake. The inclusive one-metre study region drains freely at its perimeter. */
public record LandscapeLake(String id, LandscapeRecipe.Region drainageRegion, Placement placement, float waterLevel) {
    public sealed interface Placement permits Site, Search, Ellipse {}

    /** Choose a sample inside the intended wet area on existing terrain. */
    public record Site(long x, long z) implements Placement {}

    /** Prefer a basin that holds the requested level, then the greatest retained depth. */
    public record Search() implements Placement {}

    /**
     * Shape inside an ellipse. The bank occupies the outer bankWidth metres along each radial
     * profile, with its crest halfway across the bank and a smooth transition to original ground.
     * All dimensions and elevations are in metres. Bed and crest are independent of water level.
     */
    public record Ellipse(long x, long z, double radiusX, double radiusZ, double bankWidth,
                          float bedElevation, float crestElevation, float maxCut, float maxFill) implements Placement {
        public Ellipse {
            if (!Double.isFinite(radiusX) || !Double.isFinite(radiusZ) || !Double.isFinite(bankWidth)
                || bankWidth <= 0 || bankWidth > Math.min(radiusX, radiusZ)
                || !Float.isFinite(bedElevation) || !Float.isFinite(crestElevation) || crestElevation < bedElevation
                || !Float.isFinite(maxCut) || maxCut < 0 || !Float.isFinite(maxFill) || maxFill < 0) {
                throw new IllegalArgumentException("Invalid lake footprint, bank, elevations or earthwork limits");
            }
        }

        void shape(final HeightmapData ground, final long firstX, final long firstZ) {
            final int fromX = (int) Math.clamp(Math.ceil((x - firstX) - radiusX), 0, ground.width());
            final int fromZ = (int) Math.clamp(Math.ceil((z - firstZ) - radiusZ), 0, ground.height());
            final int toX = (int) Math.clamp(Math.floor((x - firstX) + radiusX), -1, ground.width() - 1);
            final int toZ = (int) Math.clamp(Math.floor((z - firstZ) + radiusZ), -1, ground.height() - 1);
            for (int iz = fromZ; iz <= toZ; iz++) {
                for (int ix = fromX; ix <= toX; ix++) {
                    final double dx = (firstX + ix) - x;
                    final double dz = (firstZ + iz) - z;
                    final double radius = Math.hypot(dx / radiusX, dz / radiusZ);
                    if (radius >= 1) {
                        continue;
                    }
                    final double inset = radius == 0 ? Math.min(radiusX, radiusZ) : Math.hypot(dx, dz) * (1 - radius) / radius;
                    final double original = ground.pixelAt(ix, iz);
                    final double t = 2 * inset / bankWidth;
                    final double target = t < 1 ? blend(original, crestElevation, t)
                        : blend(crestElevation, bedElevation, Math.min(t - 1, 1));
                    ground.setPixel(ix, iz, (float) Math.clamp(target, original - maxCut, original + maxFill));
                }
            }
        }

        private static double blend(final double a, final double b, final double t) {
            return a + (b - a) * t * t * (3 - 2 * t);
        }
    }

    public LandscapeLake {
        if (id == null || id.isBlank() || !Float.isFinite(waterLevel)) {
            throw new IllegalArgumentException("A lake requires a stable ID and finite water elevation");
        }
        Objects.requireNonNull(placement, "placement");
        Objects.requireNonNull(drainageRegion, "drainageRegion");
        checkAxis(drainageRegion.minX(), drainageRegion.maxX());
        checkAxis(drainageRegion.minZ(), drainageRegion.maxZ());
        if (placement instanceof Site site) {
            checkInterior(site.x, site.z, 0, 0, drainageRegion);
        } else if (placement instanceof Ellipse ellipse) {
            checkInterior(ellipse.x, ellipse.z, ellipse.radiusX, ellipse.radiusZ, drainageRegion);
        }
    }

    private static void checkAxis(final double min, final double max) {
        if (min != Math.rint(min) || max != Math.rint(max) || min <= -(1L << 53) || max >= (1L << 53)
            || max - min < 2 || max - min > Integer.MAX_VALUE - 3) {
            throw new IllegalArgumentException("Drainage bounds require whole metre indices and at least three samples per axis");
        }
    }

    private static void checkInterior(long x, long z, double rx, double rz, LandscapeRecipe.Region region) {
        if (x - region.minX() <= rx || region.maxX() - x <= rx
            || z - region.minZ() <= rz || region.maxZ() - z <= rz) {
            throw new IllegalArgumentException("The drainage region must surround the site and its entire footprint");
        }
    }

    int width() { return (int) (drainageRegion.maxX() - drainageRegion.minX()) + 1; }
    int height() { return (int) (drainageRegion.maxZ() - drainageRegion.minZ()) + 1; }
}

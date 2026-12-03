package org.dynamisengine.terrain.core.landscape;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Comparator;
import java.util.PriorityQueue;
import org.dynamisengine.terrain.core.heightmap.HeightmapData;

/** Connectivity of the bilinear heightfield within a fixed, open drainage boundary. */
final class BasinGrid {
    final long firstX;
    final long firstZ;
    final int width;
    final int height;
    final int samples;
    private final double[] elevations;

    BasinGrid(long firstX, long firstZ, HeightmapData ground) {
        this.firstX = firstX;
        this.firstZ = firstZ;
        width = ground.width();
        height = ground.height();
        samples = Math.multiplyExact(width, height);
        elevations = new double[Math.addExact(samples, Math.multiplyExact(width - 1, height - 1))];
        for (int i = 0; i < samples; i++) {
            elevations[i] = ground.pixels()[i];
            if (!Double.isFinite(elevations[i])) {
                throw new IllegalArgumentException("Drainage requires finite ground elevations");
            }
        }
        // Diagonally opposite low corners connect at the bilinear saddle inside the cell.
        // Corner-only four/eight-neighbour floods respectively overestimate/underestimate this pass.
        for (int z = 0; z < height - 1; z++) {
            for (int x = 0; x < width - 1; x++) {
                int i = z * width + x;
                double a = elevations[i], b = elevations[i + 1], c = elevations[i + width], d = elevations[i + width + 1];
                double saddle = Double.NaN;
                if (Math.max(a, d) < Math.min(b, c) || Math.max(b, c) < Math.min(a, d)) {
                    saddle = a - (b - a) * (c - a) / (a - b - c + d);
                }
                elevations[saddleIndex(x, z)] = saddle;
            }
        }
    }

    private int saddleIndex(int x, int z) {
        return samples + z * (width - 1) + x;
    }

    private int neighbours(int node, int[] into) {
        if (node >= samples) {
            int cell = node - samples;
            int corner = cell / (width - 1) * width + cell % (width - 1);
            into[0] = corner;
            into[1] = corner + 1;
            into[2] = corner + width;
            into[3] = corner + width + 1;
            return 4;
        }
        int x = node % width, z = node / width, n = 0;
        if (x > 0) into[n++] = node - 1;
        if (x < width - 1) into[n++] = node + 1;
        if (z > 0) into[n++] = node - width;
        if (z < height - 1) into[n++] = node + width;
        for (int cz = Math.max(0, z - 1); cz <= Math.min(z, height - 2); cz++) {
            for (int cx = Math.max(0, x - 1); cx <= Math.min(x, width - 2); cx++) {
                int saddle = saddleIndex(cx, cz);
                if (!Double.isNaN(elevations[saddle])) into[n++] = saddle;
            }
        }
        return n;
    }

    private record Front(int node, double level) {}

    /** Priority flood from all open edges. Carry the highest point on each lowest escape path. */
    LakeWater solve(LandscapeLake lake) {
        int[] outlets = new int[elevations.length];
        Arrays.fill(outlets, -1);
        var queue = new PriorityQueue<>(Comparator.comparingDouble(Front::level).thenComparingInt(Front::node));
        for (int i = 0; i < samples; i++) {
            if (i < width || i >= samples - width || i % width == 0 || i % width == width - 1) {
                outlets[i] = i;
                queue.add(new Front(i, elevations[i]));
            }
        }
        int[] adjacent = new int[8];
        while (!queue.isEmpty()) {
            Front current = queue.remove();
            int n = neighbours(current.node, adjacent);
            for (int j = 0; j < n; j++) {
                int next = adjacent[j];
                if (outlets[next] >= 0) {
                    continue;
                }
                // Any later front has at least this escape level and must cross the same next node.
                int outlet = elevations[next] >= current.level ? next : outlets[current.node];
                outlets[next] = outlet;
                queue.add(new Front(next, elevations[outlet]));
            }
        }

        int site = switch (lake.placement()) {
            case LandscapeLake.Site s -> index(s.x(), s.z());
            case LandscapeLake.Ellipse e -> index(e.x(), e.z());
            case LandscapeLake.Search ignored -> findSite(lake.waterLevel(), outlets);
        };
        return new LakeWater(lake.id(), this, site, outlets[site], lake.waterLevel());
    }

    private int findSite(double requested, int[] outlets) {
        int best = width + 1;
        boolean bestHolds = false;
        double bestDepth = -1;
        for (int z = 1; z < height - 1; z++) {
            for (int x = 1; x < width - 1; x++) {
                int i = z * width + x;
                double spill = elevations[outlets[i]];
                double depth = Math.max(0, Math.min(requested, spill) - elevations[i]);
                boolean holds = depth > 0 && spill >= requested;
                if ((holds && !bestHolds) || (holds == bestHolds && depth > bestDepth)) {
                    best = i;
                    bestDepth = depth;
                    bestHolds = holds;
                }
            }
        }
        return best;
    }

    int index(long x, long z) {
        return (int) (z - firstZ) * width + (int) (x - firstX);
    }

    double elevation(int node) {
        return elevations[node];
    }

    LakeWater.Point position(int node) {
        if (node < samples) {
            return new LakeWater.Point(firstX + node % width, firstZ + node / width);
        }
        int cell = node - samples;
        int x = cell % (width - 1), z = cell / (width - 1);
        int i = z * width + x;
        double a = elevations[i], b = elevations[i + 1], c = elevations[i + width], d = elevations[i + width + 1];
        double mixed = a - b - c + d;
        return new LakeWater.Point((firstX + x) + (a - c) / mixed, (firstZ + z) + (a - b) / mixed);
    }

    BitSet inundated(int site, double level) {
        var wet = new BitSet(elevations.length);
        if (elevations[site] >= level) {
            return wet;
        }
        int[] queue = new int[elevations.length];
        int head = 0, tail = 0;
        queue[tail++] = site;
        wet.set(site);
        int[] adjacent = new int[8];
        while (head < tail) {
            int n = neighbours(queue[head++], adjacent);
            for (int j = 0; j < n; j++) {
                int next = adjacent[j];
                if (!wet.get(next) && elevations[next] < level) {
                    wet.set(next);
                    queue[tail++] = next;
                }
            }
        }
        // Only terrain sample flags are needed by subsequent coverage queries.
        wet.clear(samples, elevations.length);
        return wet;
    }

    double depthAt(BitSet wet, double level, double x, double z) {
        double lx = x - firstX, lz = z - firstZ;
        if (!(lx >= 0 && lx <= width - 1 && lz >= 0 && lz <= height - 1)) {
            return 0;
        }
        int ix = Math.min((int) lx, width - 2), iz = Math.min((int) lz, height - 2);
        double u = lx - ix, v = lz - iz;
        int left = iz * width + ix, right = left + 1;
        double west = elevations[left] + v * (elevations[left + width] - elevations[left]);
        double east = elevations[right] + v * (elevations[right + width] - elevations[right]);
        // Follow a non-ascending path from this point to a corner of its own submerged component.
        int edge = west <= east ? left : right;
        int corner = elevations[edge] <= elevations[edge + width] ? edge : edge + width;
        return wet.get(corner) ? Math.max(0, level - (west + u * (east - west))) : 0;
    }
}

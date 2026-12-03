package org.dynamisengine.terrain.core.landscape;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Authors a generated base, named hill regions and a bounded lake in world metres. */
public final class LandscapeBuilder {
    private final long worldSeed;
    private float baseElevation;
    private final List<LandscapeRecipe.RollingHills> hills = new ArrayList<>();
    private LandscapeLake lake;

    private LandscapeBuilder(final long worldSeed) {
        this.worldSeed = worldSeed;
    }

    public static LandscapeBuilder create(final long worldSeed) {
        return new LandscapeBuilder(worldSeed);
    }

    public LandscapeBuilder baseElevation(final float metres) {
        if (!Float.isFinite(metres)) {
            throw new IllegalArgumentException("Base elevation must be finite");
        }
        this.baseElevation = metres;
        return this;
    }

    public LandscapeBuilder rollingHills(
        final String id, final LandscapeRecipe.Region region, final float spacingMetres,
        final float reliefMetres, final float blendMetres
    ) {
        final var feature = new LandscapeRecipe.RollingHills(id, region, spacingMetres, reliefMetres, blendMetres);
        if ((this.lake != null && this.lake.id().equals(id)) || this.hills.stream().anyMatch(hill -> hill.id().equals(id))) {
            throw new IllegalArgumentException("Duplicate landscape feature ID: " + id);
        }
        this.hills.add(feature);
        return this;
    }

    /** Sets the bounded lake for this recipe. The drainage region may span multiple tiles. */
    public LandscapeBuilder lake(final LandscapeLake lake) {
        Objects.requireNonNull(lake, "lake");
        if (this.hills.stream().anyMatch(hill -> hill.id().equals(lake.id()))) {
            throw new IllegalArgumentException("Duplicate landscape feature ID: " + lake.id());
        }
        this.lake = lake;
        return this;
    }

    public LandscapeRecipe build() {
        return new LandscapeRecipe(this.worldSeed, this.baseElevation, this.hills, this.lake);
    }
}

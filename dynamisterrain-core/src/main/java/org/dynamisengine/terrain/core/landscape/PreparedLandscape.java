package org.dynamisengine.terrain.core.landscape;

import java.util.List;
import java.util.Optional;

/** Immutable recipe and edits with drainage resolved independently of tile load order. */
public final class PreparedLandscape {
    private final LandscapeRecipe recipe;
    private final List<LandscapeStamp> edits;
    private final LakeWater water;

    PreparedLandscape(LandscapeRecipe recipe, List<LandscapeStamp> edits, LakeWater water) {
        this.recipe = recipe;
        this.edits = edits;
        this.water = water;
    }

    public Optional<LakeWater> lake() {
        return Optional.ofNullable(water);
    }

    public LandscapeTile evaluate(long firstX, long firstZ, int width, int height) {
        return recipe.evaluateTile(firstX, firstZ, width, height, edits, water);
    }

    /** Refill the selected basin on the same finished ground, keeping earlier snapshots usable. */
    public PreparedLandscape withWaterLevel(double metres) {
        if (water == null) {
            throw new IllegalStateException("This landscape has no lake");
        }
        return new PreparedLandscape(recipe, edits, water.atLevel(metres));
    }
}

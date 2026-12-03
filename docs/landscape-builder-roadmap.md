# Landscape builder roadmap

Working draft 8 · 3 December 2026 · Bounded lake verified across two tiles, forest placement next

Build a wooded lake in rolling hills across two adjacent terrain tiles. An author chooses the shape and scale of the hills, where the lake sits, and where trees may grow. Terrain produces ground heights, materials, water coverage, and foliage placements. A player standing on the bank should see and collide with the same bank after an edit or a tile reload.

This is the detailed plan for the generator's first playable proof of concept and its follow-on mountain and harbour fixtures. [Terrain generator roadmap](terrain-generator-roadmap.md)

## Ownership and authoring

`LandscapeBuilder` produces an immutable recipe in world coordinates. A recipe describes a region that can span many tiles. A tile is a requested window into that region. The existing `TerrainDescriptorBuilder` assembles runtime tile resources and settings. Its imported-heightmap and original procedural paths retain their inputs and saved seeds. [Landscape builder](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/landscape/LandscapeBuilder.java) · [Terrain descriptor builder](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/builder/TerrainDescriptorBuilder.java) · [Terrain ownership review](dynamisterrain-architecture-review.md)

| Feature | Author controls | Terrain output |
|---|---|---|
| Rolling hills | Region, typical hill spacing, relief in metres, blend distance | A smoothly varying elevation field with a controllable edge |
| Lake | Site or search region and water elevation. Shaping also specifies basin outline, bed elevation, bank width and cut and fill limits. | A retained water level, bounded wet area, shoreline and outlet on existing or shaped ground |
| Forest | Region, species mix, density, clearings, slope and elevation limits | Reproducible foliage placements on eligible ground |
| Mountain range | Ridge path, peak elevations, width, roughness | A connected range with identifiable peaks and foothills |
| Natural harbour | Coastal footprint, sea level, entrance path, channel width and minimum depth | A sheltered bay with a continuous channel to open water |

FastNoiseLite supplies seeded fields for hills, roughness and density. Terrain interprets those fields in metres and applies landforms, edits and placement rules. LightEngine schedules drawing, DynamisGPU executes GPU work, and physics consumes the ground surface. Games and content authors choose where settlements and shipping routes belong and place buildings, docks and gameplay entities.

The first wooded-lake recipe can carry an optional regional ecosystem profile, such as temperate woodland. It supplies defaults for species mix, forest density and site preferences. Authors can override those defaults, and terrain containment determines whether a site can hold water. A future climate system can supply regional values through the same recipe inputs. Saving the resolved values with the recipe makes the example reproducible.

## First playable example

Use two 257 × 257 sample tiles at one-metre spacing. Start the first tile at X = 0 m and the second at X = 256 m, so both store the shared edge. Centre the lake on that edge at Z = 128 m. Extend the forest across the bank and into both tiles. Record a recipe version, one world seed and a stable ID for each feature so a saved example can be reproduced. These dimensions and the initial elliptical basin are proposed test fixtures.

1. Generate the base ground and hills. Shape the basin, then apply terrain edits. Derive normals and slope from the finished ground, including samples across the shared edge.
2. Check that the finished basin can hold water at the requested elevation. Mark the submerged ground connected to the basin interior as wet. Derive the shoreline and shore material from that coverage. Keep the bed profile independent of the water elevation so raising the water within the basin moves the shore.
3. Evaluate forest candidates from world-space cells using the forest ID and world seed. Filter them against the final slope, water coverage and clearings. Give each candidate one owning tile, including at shared edges.

## Lake placement and gravity

Still water has one world-Y elevation across the whole lake. The maximum level a basin can retain is its spill elevation, the lowest level at which water can escape over a rim or through a pass to lower ground. Evaluate that escape path on the finished terrain across tile boundaries. An authored outline can guide the basin cut, but only the resulting ground can hold the water. Apply this check to author-selected sites and procedural candidates alike. An ecosystem profile can favour a wet region among suitable sites.

### Find or shape a basin

**Find a basin** evaluates the existing ground at a chosen site or searches a region for a basin that can retain the requested water level. **Shape a basin** permits earthworks inside a footprint chosen by the author. The author sets the maximum cut depth and fill height in metres relative to the original ground. Recheck all escape paths after shaping, including paths beyond the footprint and across tile edges.

For either mode, the preview shows the predicted shoreline at the retainable level, marks the lowest outlet and reports any shortfall from the requested water elevation in metres.

Milestone 3 exercises these cases.

- An unbroken mountainside drains downhill. Reject a standing lake there even if the climate favours lakes.
- A high mountain bowl spanning two tiles holds a lake. Both tiles report the same water elevation in either load order, including beside a steep bank.
- A stamp lowers a pass below the waterline. Recompute the spill elevation and wet area so the basin retains water only up to the new outlet.
- Request 120 m in a basin whose lowest outlet is at 117 m. The preview reports a 3 m shortfall. Deepening the bed alone gives the same result. With at most 2 m of fill at the outlet, at least 1 m of shortfall remains. With sufficient permitted fill, accept 120 m only if the entire rim can retain it.

**Water level.** For the first wooded lake, the author sets the water elevation in metres, subject to the basin's spill elevation. A later water-balance model can track stored volume over time. Rain, snowmelt and streams supply water from the surrounding catchment, which may extend beyond the loaded tiles. Groundwater can feed or drain the lake, and evaporation and surface outflow remove water. The shape of the bed converts the stored volume to a level. Both approaches use the same bed, outlet and shoreline calculation.

## Delivery sequence

Milestones 1–3 passed their CPU and headless acceptance checks. The bounded lake now has a runnable placement preview. Milestone 4 completes the first playable scene when the two tiles draw together in the host, the player collides with the visible bank after an edit or reload, and raising the lake removes submerged trees while preserving the bed. Milestones 5 and 6 extend the builder to mountains and harbours. The environmental processes below are longer-term experiments with sequencing to be decided after the playable scene.

| Milestone | Work | Acceptance |
|---|---|---|
| 1. Agree on surface units | Establish world elevation in metres for decoded and generated heights. Apply input scaling once. Trace a known sample through the CPU query, terrain vertex and collision shape. | A full-height R16 sample with a 10 m scale reads as 10 m along all three paths, within the encoding precision. Repeat with R32F and an edited sample. |
| 2. Generate rolling hills across tiles | Add an opt-in CPU recipe evaluator and a hills feature. Derive world positions from a common origin and integer sample indices. Make feature seeds independent of tile and evaluation order. | Evaluating both tiles separately, in either order, matches a single 513 × 257 reference window at the same sample positions. Exercise the shared edge with a stamp and compare final heights and normals there. |
| 3. Carve and fill a bounded lake | Check basin containment and derive connected water coverage from the finished ground. Use the same coverage for drawing water and classifying the shore. | Pass the gravity and outlet cases above. The shoreline crosses the tile edge continuously. A disconnected low depression stays dry. Raising water within the basin floods part of the bank while the bed stays fixed. |
| 4. Grow the forest and demonstrate the scene | Extend existing scatter rules to use global cell coordinates and the lake mask. Exercise the recipe through tile loading, terrain and water drawing, surface queries and collision export. | Reversing tile load order or reloading a tile reproduces the same placements with no duplicates. Raising the lake removes submerged trees. Changing forest density leaves the ground and lake intact. Show the two-tile scene and retain a numerical regression fixture. |
| 5. Add mountain ranges | Place a ridge from an authored path and elevations, then add seeded variation and blend its foothills into the base. | Sample a profile across the ridge and along the peaks. A range crossing tiles retains its path, elevation profile and shared edges. |
| 6. Add natural harbours | Compose a coastal inlet, sheltering land and a channel cut to sea level. Share the lake’s coverage and shoreline machinery. | A connected path from the entrance to the inner bay meets the requested width and minimum depth at the specified sea level. Isolated low ground inland stays dry. |

## Geological events, flowing water and wind

A landscape can have a history before the first tile loads. A proposed authoring workflow is to choose an event, such as a landslide, and an interval of environmental change, such as several wet seasons. World generation can evaluate that history once and save the resulting ground. Later, a world simulation could supply new events and elapsed time during play. DynamisTerrain would own the resulting changes in elevation and material and supply the updated surface to rendering and collision.

Rain and snowmelt can produce surface runoff that converges into streams and rivers. Flow can cut channels, erode banks and transport sediment. Where a river slows as it enters a lake, it can deposit sediment and gradually build a delta. Wind can also reshape ground during quiet geological periods. Its direction and strength, the supply of loose material, moisture and vegetation determine where soil or sand is picked up and where it settles.

A first experiment could follow a landslide that dams the outlet of the wooded lake. The slide leaves a scar upslope and deposits debris in the channel. The higher outlet increases the volume the basin can hold. With continued inflow, the water rises and can flood trees along the old bank. Once water overtops the debris, runoff can cut a new outlet and carry sediment downstream. The example distinguishes an immediate geological change from the effects that accumulate afterward.

For a later acceptance test, put the slide on one tile and the downstream deposit on the other. Given the same initial surface, event and runoff history, both load orders should agree with a single regional reference on the outlet elevation, deposited sediment and shoreline. Reloading a tile should restore its state at the saved time. The existing hydraulic and thermal erosion passes operate on tile-local arrays, so cross-boundary transport needs its own test. [Procedural generator](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/procedural/ProceduralHeightmapGenerator.java)

A second fixture could put a patch of dry sand on the tile seam, with shelter on either side. Reversing the prevailing wind should move deposition to the opposite downwind shelter. In a closed test region, account for the sand removed, the sand still in transport and the sand deposited across both tiles.

### Longer-term environmental processes

- **Ground and climate.** Bedrock strength influences where channels cut, and soil permeability influences how quickly a basin drains. Sun exposure and shelter affect snowmelt and soil moisture even on opposite banks of the same lake. Freeze–thaw can loosen rock over successive winters, and glaciers can carve basins over geological time.
- **Ecology over time.** Roots stabilize banks, and fallen trees or beaver dams can redirect streams. A proposed lake-and-forest test follows three dry summers with water losses exceeding inflow. The shoreline recedes across the existing bed, and the exposed bank progresses from bare sediment to young vegetation as time passes.
- **Coasts and harbours.** Evaluate channel clearance at low tide. Over longer intervals, waves and currents can move sediment across the entrance, and changes in sea level can flood or expose the surrounding coast.

## Implementation notes from the current code

- **Surface units.** The December 3 probe and the subsequent regression test both reproduced 10 m in the query and 100 m at the collision shape builder. R16 decoding now supplies the only conversion from unsigned normalized input to metres. R32F files already contain metres. The original procedural generator applies its descriptor scale while producing the heightmap. Queries, stamps, the R32F runtime height texture, terrain vertices and collision use those elevations directly. Edits can go below zero or above the original R16 range. [HeightmapData](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/heightmap/HeightmapData.java) · [Height queries](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/heightmap/HeightmapOps.java) · [Collision export](../dynamisterrain-physics/src/main/java/org/dynamisengine/terrain/physics/collision/TerrainCollisionManager.java)
- **Plan for tile neighbours.** The current generator samples tile-local indices, erodes a local array and centres its stamps. The first recipe can use direct hills and basin shaping. When enabling erosion for recipes, compare independently generated tiles against a larger reference window after erosion. Gradients and erosion both need neighbouring terrain at a boundary. [Procedural generator](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/procedural/ProceduralHeightmapGenerator.java)
- **Water and scatter integration.** The bounded water shader reads tile coverage and ground elevations, and the shore material reads the same coverage image. The in-memory water pass skips dry tiles and counts record calls. A running host still needs to bind the images and issue device draws. Scatter accepts slope, altitude, flow and density inputs and currently derives candidates from tile-local cells. [Water descriptor](../dynamisterrain-api/src/main/java/org/dynamisengine/terrain/api/descriptor/WaterDesc.java) · [Water render pass](../dynamisterrain-vulkan/src/main/java/org/dynamisengine/terrain/vulkan/water/WaterRenderPass.java) · [Scatter rules](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/scatter/ScatterRuleEngine.java)
- **Connect the two-tile runtime.** The in-memory terrain pass accepts a landscape tile's world origin, heights and finished normals. Collision bodies cover the tile's cells and share the boundary samples. An edited recipe window can replace the active collision surface on the next update. The public service still exposes one active tile. Milestone 4 needs world-position routing and a running consumer for the visible scene, including device-side placement, edge normals and LOD transitions. [Terrain service](../dynamisterrain-api/src/main/java/org/dynamisengine/terrain/api/service/TerrainService.java)
- **Measure GPU work against the CPU example.** After the playable example works, time generation, texture transfer and time to first visible tile separately. Compare against the CPU surface and shoreline fixtures. DynamisGPU's large-world, graph and analytic-gradient work landed on main after 1.15.0. [FastNoiseLite Nouveau shader guide](https://github.com/ljramones/fastnoiselitenouveau/blob/main/docs/SHADERS.md) · [DynamisGPU noise module](https://github.com/ljramones/DynamicGPU/tree/main/dynamis-gpu-noise)

## First slice results · 3 December 2026

Recipe version 1 uses a one-metre grid anchored at world (0, 0). Each hill region has a stable ID, typical spacing, nominal peak-to-trough relief and an inward blend distance. Regions add elevation in recipe order. FastNoiseLite Nouveau 1.3.0 fills each window from double world coordinates derived from integer sample indices. The seed comes from the 64-bit world seed and the UTF-8 feature ID. The evaluator replays the same ordered world stamps over a one-sample border before computing Sobel normals. [CPU evaluator](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/landscape/LandscapeRecipe.java)

```java
var region = new LandscapeRecipe.Region(-64, -64, 580, 320);
float hillSpacing = 80f, relief = 32f, edgeBlend = 24f;
var recipe = LandscapeBuilder.create(783L).baseElevation(30f)
    .rollingHills("lake hills", region, hillSpacing, relief, edgeBlend).build();
var west = recipe.evaluate(0, 0, 257, 257);
var east = recipe.evaluate(256, 0, 257, 257);
```

| Acceptance check | Observed result |
|---|---|
| R16, R32F and the original generator | Full-height R16 at scale 10 yielded 10 m in the query, uploaded texel, vertex Y and collision buffer. The same checks passed for a −7.25 m R32F import and a saved-seed procedural fixture. Stamps above and below the import range reached active collision at a stationary camera. The legacy 5 × 5 output retained its pre-change hash. |
| Two tiles against one 513 × 257 window | Every height and XYZ normal component matched exactly in both evaluation orders, before and after the seam stamp. A stamp lying just beyond a tile changed its edge normal. A distant window retained one-metre detail beyond float coordinate precision. |
| Headless runtime at the shared edge | All 257 shared samples from each tile reached the full-resolution CDLOD vertex and collision buffers in both load orders. Vertex normals matched the reference within 0.000001 per component. At (256, 128), the stamp raised the surface from 37.909573 m to 44.909573 m. The two collision managers maintained 32 active bodies in total after replacement. |

The full Maven reactor passed all 177 tests on Temurin 25.0.4. Reproduce with `mvn test`. The runtime fixture reads back the in-memory vertex buffer at zero LOD morph and captures the arrays and world origins sent to the collision adapter. The tessellation and horizon-bake compute shaders also compiled and passed SPIR-V validation. Device rendering, a physics-engine contact test and the visible lake-and-forest scene remain later checks. [Tile comparisons](../dynamisterrain-core/src/test/java/org/dynamisengine/terrain/core/landscape/LandscapeRecipeTest.java) · [Runtime surface checks](../dynamisterrain-vulkan/src/test/java/org/dynamisengine/terrain/vulkan/lod/TerrainSurfaceContractTest.java)

**Lake authoring decision.** Site selection and permission to alter the ground are independent authoring choices. The first implementation supports a marked or searched site on existing ground and a shaped ellipse at an authored centre. The ellipse supplies the two-tile fixture. An automatic search for a site to reshape can follow when an author needs that combination.

## Bounded lake results

The CPU evaluator supports one standing lake per recipe. Give it a drainage region large enough to surround the basin and its possible outlets. Its perimeter drains freely, even when it cuts through a larger landform. An undersized region can therefore underestimate the retained level. A prepared landscape evaluates that region after hills, permitted earthworks and ordered stamps. All tiles drawn from the snapshot share its water result. Changing the level refills the same site on the same ground. [Lake authoring API](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/landscape/LandscapeLake.java) · [Prepared landscape](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/landscape/PreparedLandscape.java)

On existing ground, regional search first prefers a basin that holds the requested level, then the greatest retained depth. Equal candidates are visited in increasing Z and X order. At a chosen site, the lowest escape path sets the spill elevation. The calculation includes passes between grid samples on the bilinearly interpolated surface. Only lower ground connected to the selected site fills. [Drainage solver](../dynamisterrain-core/src/main/java/org/dynamisengine/terrain/core/landscape/BasinGrid.java)

| Acceptance check | Observed result |
|---|---|
| Gravity, outlets and edits | A sloping mountainside held zero wet samples. A 120 m request spilled at 117 m and left a separate low area dry. An edit opened a 114 m pass. A diagonal pass between 100 m and 124 m corners spilled at 112 m. |
| Earthwork limits | Cutting the bed by 7 m left the 117 m outlet intact. With at most 2 m of fill the same fixture held 119 m. With sufficient fill it held 120 m. Samples outside the ellipse retained their original elevations. |
| Shoreline across the seam | Both 257 × 257 loads agreed with regional coverage at every sample in both orders. Raising the level from 22 to 32 m flooded new bank samples on the shared edge. All heights and normals in the 513 × 257 window stayed identical. |
| Edited bank through rendering and collision | Cutting a 3 m wide strip of samples through the shared bank dropped a 32 m lake to 25 m. On both tiles all 257 edge heights matched the edited queries, full-resolution terrain vertices and active collision buffers. Edge normals and uploaded water coverage also matched. |
| Water and material inputs | Wet and dry tiles uploaded the expected coverage bytes. The water and shore material bindings referenced the same image. The in-memory pass skipped the dry tile. Both ordinary and bounded water and terrain shader pairs linked and passed SPIR-V validation. |

All 188 tests passed on Temurin 25.0.4 with the terrain parity and Vulkan validation flags enabled. Native device draws, LOD transitions in a running host and physics-engine contacts remain milestone 4 checks. [CPU lake tests](../dynamisterrain-core/src/test/java/org/dynamisengine/terrain/core/landscape/LandscapeLakeTest.java) · [Bounded render inputs](../dynamisterrain-vulkan/src/test/java/org/dynamisengine/terrain/vulkan/BoundedLakeRenderTest.java) · [Edited surface and collision](../dynamisterrain-vulkan/src/test/java/org/dynamisengine/terrain/vulkan/lod/TerrainSurfaceContractTest.java)

### Reproduce the placement preview

The two panels use seed 783 and the same bed. At 22 m, 3,231 ground samples are wet. Requesting 42 m fills 5,071 samples before the lake spills at 37.91 m. The red diamond marks the calculated outlet and the dashed line marks the shared edge. [Headless CPU example](../examples/LakePreview.java)

![Two maps of the same hills with the shoreline at 22 m and at the 37.91 m outlet](lake-placement-preview.png)

Run from the repository root on JDK 25. The optional last two arguments set the requested water elevations.

```sh
mvn -pl dynamisterrain-core -am compile
java -Djava.awt.headless=true \
  --class-path "dynamisterrain-core/target/classes:dynamisterrain-api/target/classes:$HOME/.m2/repository/com/cognitivedynamics/fastnoiselitenouveau/1.3.0/fastnoiselitenouveau-1.3.0.jar" \
  examples/LakePreview.java dynamisterrain-core/target/lake-preview.png 22 42
```

**Next implementation step.** Scatter forest candidates from shared world cells and filter them using connected water depth at the tree position. Raise the lake, lower it again and verify which tree IDs survive. A forest density change should preserve the bed, outlet and shoreline.

**Next authoring decision.** Does the preview's ellipse plus local terrain stamps give enough shoreline control for the first playable scene, or does an author need to draw a cove directly? The forest can proceed with either answer.

## Decisions for the next revision

| Decision | Proposed starting point | What would change it |
|---|---|---|
| Which base surfaces can take landscape features? | Deliver the first recipe on a generated base. Design the evaluator to accept imported elevations in the same units. | A first consumer with an authored map would make imported terrain plus procedural overlays part of the first example. |
| How much shape control does the first lake need? | Use an ellipse for the two-tile fixture, with independent bed and water elevations. | An author asking for irregular coves could use a seeded basin outline. A required hand-drawn outline would bring polygon or spline support forward. Both use the same containment check. |
| How do overlapping landforms and player edits compose? | Apply authored landforms in explicit recipe order, then apply edits and recompute affected water, material and foliage data. Keep feature IDs stable when reordering. | A need for cuts, fills or protected areas to override that order should come with an example and an expected ground profile. |

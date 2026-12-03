# Terrain generator roadmap

3 December 2026 · Proposed delivery plan for DynamisTerrain

**The first complete generator should let an author create a region, edit it, save it and traverse it in a running game.** A mountain watershed, its lake, a river and the receiving coast should agree on where water goes. A player returning to an edited bank should find the same ground, vegetation and collision surface after the tiles have been evicted or the game restarted. The wooded lake is the first playable proof of concept (POC) and a permanent regression scene for that larger goal.

## Product scope and ownership

DynamisTerrain owns ground elevations in world metres, terrain edits, surface materials, shorelines, foliage placement, queries and the data supplied to rendering and collision. Authors work with hill spacing, relief, bank width, lake level, forest density and limits on cut and fill. Optional regional climate and ecosystem inputs supply defaults. World and sky systems supply environmental conditions and elapsed time. LightEngine schedules drawing, DynamisGPU executes GPU work, and physics consumes the resulting shapes. Game systems own settlements, traffic, network authority and gameplay consequences. [Architecture review](dynamisterrain-architecture-review.md)

The architecture identifies **Core World Surface** (0.1.0), **Streaming World** (0.2.0) and **World Platform** (0.3.0). The milestones below use those capabilities and add author-visible acceptance tests. The proposed first regional release ends at milestone 4. The historical version targets provide context for planning releases. [Architecture](DynamisTerrain_Architecture.docx) · [Feature wishlist](DynamisTerrain_WishList.docx)

## Delivery milestones

### 1. Establish a reproducible ground surface

**Verified on the CPU and in-memory adapters.** Imported R16 and R32F data, the original seeded generator and edits produce elevations in metres. Opt-in rolling hills use FastNoiseLite Nouveau 1.3.0, a world seed and stable feature IDs. Adjacent tiles derive sample positions from shared integer indices and include neighbouring ground when calculating normals.

Two 257 × 257 tiles at one-metre spacing matched a 513 × 257 window for every height and normal component in either load order, before and after a seam stamp. Full-height R16 at scale 10 yielded 10 m in the query, terrain vertex and collision shape buffer. All 177 tests passed on JDK 25 in the recorded run. These checks establish the CPU reference for later device tests. [First-slice evidence](landscape-builder-roadmap.md#first-slice-results--3-december-2026)

### 2. Demonstrate the wooded lake across two tiles

**In progress.** The two hills tiles now share a bounded lake. Authors can find a basin on existing ground or shape an ellipse within cut and fill limits. A runnable CPU preview shows the retained shoreline, lowest outlet and water-level shortfall. Editing a pass on the tile seam updated water coverage, terrain vertices and collision buffers in the headless fixture. Forest placement from deterministic world-space candidates and walking the bank in a running host are next. [Bounded lake results and preview](landscape-builder-roadmap.md#bounded-lake-results)

**Acceptance.** A draining mountainside rejects standing water. A mountain bowl can hold a level lake across the seam. Requesting 120 m with an outlet at 117 m exposes the 3 m shortfall. Raising the water within the basin moves the shoreline and removes submerged trees while preserving the bed. Changing forest density leaves the hills and lake intact. In a running host, walk the edited bank, cross the seam through a level-of-detail transition, unload and reload the tiles in reverse order, and verify visible ground against physics contacts. Retain both the runnable scene and the numerical fixture. This POC comprises milestones 1–4 of the detailed landscape plan. [Landscape builder roadmap](landscape-builder-roadmap.md)

### 3. Generate a connected region from ridge to coast

Build on the POC's surface, outlet and placement rules. Describe or generate the large landforms first, including ridge paths, valleys, coastal inlets and sea level. Determine catchments and outlets across the region so that upstream terrain can affect a tile before the player visits it. Generate river channels, connected lakes and harbour entrances against those elevations. Apply materials and ecosystem rules to the resulting slopes, water coverage and climate. Allow explicit feature order, authored masks and local overrides.

**Acceptance.** Trace a continuous drainage route from a mountain catchment through a lake outlet to the sea. Verify the ridge profile across tiles, keep a disconnected inland hollow dry, and measure the minimum width and depth along the harbour channel at the specified sea level. Regenerate the region with a different tile traversal order and compare elevations, water connectivity and foliage IDs. A change to the forest mix affects eligible vegetation independently of the watershed. [Mountain and harbour fixtures](landscape-builder-roadmap.md#delivery-sequence)

### 4. Ship an editable, persistent, streamed regional world

Combine regional generation with a versioned recipe, imported elevation bases, material painting, reusable stamps and terrain-conforming roads. Save the generator version, resolved ecosystem inputs, feature IDs and ordered edits. Define how authored and player edits replay when a base recipe changes. Preserve the original generator for existing descriptors and saved seeds. Stream tiles asynchronously under a memory budget, update collision and navigation consumers after edits, and expose tile state, materials, water and edit differences for inspection.

**Regional release acceptance.** In the ridge-to-coast scene, lower a lake outlet and paint a road across a tile boundary. Save, restart, revisit from the opposite direction and compare ground samples, outlet elevation, road alignment, material tags, foliage identities and physics contacts with the saved result. Load an older recipe and verify its reference samples. Traverse a region larger than the resident tile budget and record peak memory, time to first visible tile, missing tiles, frame time and collision availability. Retain the device, scene, settings and results with the release.

Use the 300 km/h predictive-loading scenario and the existing 1080p terrain target of under 3.5 ms GPU time on RTX 3070-class hardware as benchmarks. Record the actual device and agree on a resident memory limit and permitted loading latency before qualifying the release. Evaluate DynamisGPU's `dynamis-gpu-noise` against the CPU scene, including texture transfer time and edit-to-visible latency. Use declared precision tolerances for device results. [Performance targets](../README.md#design-targets-rtx-3070-class-gpu-1080p) · [CPU and GPU evaluation notes](landscape-builder-roadmap.md#implementation-notes-from-the-current-code)

### 5. Give landscapes a history

Build on persistent, connected regions. First bake a specified sequence of events and environmental conditions into a saved landscape. Then use the same inputs to advance a live world from its saved time. Geological uplift or a landslide can alter drainage. Runoff, rivers, waves and wind transport material. Bedrock, soil permeability, snowmelt, groundwater and evaporation influence channel formation and lake levels. Vegetation can stabilize a bank and colonize exposed ground over time.

**Acceptance.** Place a landslide on one tile and its downstream deposit on another. Check the changed outlet, sediment balance and shoreline against a regional reference after the same event and runoff history. Reverse the wind across a dry sand patch and verify that deposition shifts downwind. Follow a lake through three dry summers, save mid-sequence and verify that resuming reaches the same ground, water and vegetation state as uninterrupted advancement. [Environmental fixtures](landscape-builder-roadmap.md#geological-events-flowing-water-and-wind)

### 6. Extend to geospatial and planetary worlds

This World Platform track can proceed from milestone 4 independently of landscape evolution. Import real digital elevation models and vector data with explicit horizontal and vertical reference systems. Place road splines, bridges, tunnels and biome overrides against imported terrain. Extend sampling, local up and level-of-detail transitions to planetary coordinates. Expose versioned terrain modifier interfaces for external tools and game frameworks.

**Acceptance.** Import a surveyed region and compare elevations and road crossings with control points using the dataset's stated accuracy. Save and reimport a local override. Traverse a long route crossing projection or tile boundaries and measure surface continuity, precision and collision alignment. A custom modifier should reproduce its saved output with a recorded version and seed. [World Platform scope](DynamisTerrain_Architecture.docx)

## How the wishlist fits

The original wishlist retains the individual feature entries and version proposals. This mapping identifies where each area first matters to an author or running consumer. [Complete wishlist](DynamisTerrain_WishList.docx)

| Wishlist areas | Delivery and later extensions |
|---|---|
| Heightmap and geometry, materials and splatmaps, micro-terrain | Milestones 1–2 establish elevations, terrain vertices and shore materials. Milestone 4 verifies streamed LOD, layered materials, weather response and the distinction between visual detail and collision geometry. Layered surfaces and voxel geometry are later representation choices. |
| Water, foliage and scatter, narrative and ecological constraints | Milestones 2–3 deliver bounded lakes, forest rules, rivers and coastal channels. Milestone 4 saves vegetation changes. Milestone 5 adds evolving beds, biological succession and coastal transport. FFT ocean rendering is a separate Streaming World capability. |
| Roads and paths, physics and collision | Milestones 2–4 cover traversable ground, spline corridors, surface contact and invalidation after edits. Imported transport networks, bridges and tunnels belong to milestone 6. |
| Sky and VFX integration | The POC establishes consumer seams. Subsequent host tests exercise weather-driven materials and foliage, and route ground, splash or deformation events to the appropriate effects. |
| Streaming and performance, tooling and authoring, debugging and diagnostics | The POC needs an inspectable shoreline and contact surface. Milestone 4 adds save/reload, reusable content, residency and performance diagnostics. Milestone 6 adds geospatial authoring tools. |
| Multiplayer and persistence, modding and extensibility | Milestone 4 supplies versioned edits and replayable terrain state. Milestone 6 exposes extension interfaces. The game framework owns transport, server reconciliation, prediction and scripting bindings. |

## Decisions to revisit with evidence

The wooded lake can proceed with the existing one-metre CPU fixture and authored water level. Use the POC to decide how much hand-drawn shoreline control authors need. Use the regional traversal to select the streaming budget and the first acceleration candidate. Choose the first geological process and first geospatial dataset with their consumers when those tracks begin. The CPU fixtures and saved regional world remain regression cases as those capabilities arrive.

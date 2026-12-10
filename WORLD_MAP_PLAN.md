# RE:ZERO – Complete Minecraft World Plan
Target: Minecraft Java 1.21.1 / Fabric

Status: **Planning baseline only.** None of the regions below should be described as complete until generated and checked in-game.

## World layout

Use a single coherent regional map. Coordinates below are relative planning coordinates, not claims about exact canon distances. A seed-derived transform (translation plus optional 90-degree rotation/reflection) will move the whole layout for each new world while preserving the distances and road connections between regions. A given world must keep the same transformed coordinates after reload.

| Region | Planned relative center (X, Z) | Design identity | Main connections |
|---|---:|---|---|
| Lugunica Royal Capital | (0, 0) | Layered walled capital, elevated royal castle, noble quarter, market, commoner and poorer outer districts | Lifaus Highway; western road to Pristella; northern road to Karsten |
| Roswaal Estate / Manor | (-5200, -2400) | White manor, dark roofs, gardens, wings, towers and interior rooms | Arlam road; forest trail; Sanctuary route |
| Arlam Village | (-4300, -2600) | Small timber-and-stone village, central larger hall, farms, bridges and protective boundary stones | Manor road; forest path |
| Elior Forest | (-7600, -900) | Dense cold forest, frozen clearings, old elven settlement ruins, ice formations and caves | Northern wilderness trail from the Mathers domain |
| Sanctuary | (-3300, -5200) | Forest clearing, modest cottages, short fence, old stone gate, trial/tomb area and underground chambers | Winding forest road from manor/Arlam region |
| Karsten Estate | (2600, -3900) | Formal noble estate, training courtyard, stables, gardens and service buildings | Capital's southern/eastern road |
| Pristella | (8500, 800) | Lake city with outer walls, canals, multiple water gates, bridges, plazas and dense districts | Capital via long western trade road; lakeside routes |
| Witch Cult abandoned sites | (-900, 5200) and scattered *within a defined southern forest zone* | Ruined shrines, abandoned woodland buildings and underground chambers | Hidden paths branching from the southern road |
| Mountain ranges / rivers / lakes | Between regional centers | Natural transition corridors, passes, river valleys, waterfalls, caves and wilderness | Shape roads and travel routes |
| Augria Sand Dunes & Pleiades Watchtower | (12500, 6500) | Arid dune region, rocky approaches, buried ruins, tower exterior and multi-level interior/archive | Long eastern expedition route; dangerous wilderness buffer |

## Regional scale and construction rules

- Reserve a planning footprint for each major region before placing detailed buildings.
- Generate natural terrain and biome transition first; build roads and bridges second; landmarks and interiors third; loot, signs and map markers last.
- Use the same coordinate transform for every region, road, marker and structure.
- Do not place a region on unsuitable terrain without a terrain-adaptation pass.
- Avoid replacing large areas of existing player builds. Add a configurable generation radius and an explicit opt-in for destructive terrain edits.
- Generate near players in bounded batches; never attempt to place the whole world in one server tick.
- Keep a persistent per-region generation marker so reopening a world does not duplicate builds.
- Use vanilla 1.21.1 blocks initially. Custom biome definitions require a compatible data-driven worldgen/datapack stage and separate validation; decorative particles alone are not a custom biome.
- Export each verified landmark as a reusable structure template/schematic where the selected format and tooling support it.

## Navigation names

Planned MineZero locate identifiers:
- `capital`
- `manor`
- `arlam`
- `elior`
- `sanctuary`
- `karsten`
- `pristella`
- `witch_temple`
- `watchtower`

The locate command must report the transformed coordinates and distance. It must not claim a structure exists before its region has been generated.

## Delivery phases and acceptance checks

1. **Map foundation:** seed transform, region registry, fixed relative coordinates, locate output and saved region states.
2. **Natural geography:** large-scale terrain corridors, forests, snowfields, rivers, lakes, mountain passes and desert transition.
3. **Core Mathers cluster:** manor, Arlam Village, Elior Forest and Sanctuary, including roads and interiors.
4. **Capital and Karsten:** capital districts, palace, Karsten estate and connecting highways.
5. **Pristella:** lake basin, canals, water gates, bridges and districts.
6. **Witch Cult locations:** abandoned sites, ruins and underground spaces.
7. **Augria and Watchtower:** dunes, approach routes, tower floors, archive and caves.
8. **Loot, markers and exports:** balanced region-specific loot, named markers, schematic exports and performance pass.

A phase is complete only after: successful Gradle build, world-generation test on a fresh 1.21.1 world, reload/persistence test, locate test, and visual inspection of the generated region. The current four-landmark generator is only an early prototype and does not yet satisfy this complete-world plan.

## Reference and canon notes

This is a fan-made, Re:Zero-inspired Minecraft interpretation, not an exact reproduction of the CurseForge map. Published location summaries support the broad relationships and visual identities; exact distances and the full coordinate layout above are project design choices. The CurseForge gallery includes visual references for the manor, Sanctuary, palace interiors and the Pleiades Watchtower surroundings.

# Developing Ted's Structural Physics

Notes for whoever picks this up next (Ted, Claude, or another developer). Read this before changing anything. Player
documentation is in [how-it-works.md](how-it-works.md) and [settings.md](settings.md).

## The short version

- Plain Java 21 with **no Gradle**. `javac` compiles against the jars from a NeoForge install plus the Sable jar
  (see [building.md](building.md)). Uses Mojang mappings, the same names NeoForge uses at runtime.
- Targets **Minecraft 1.21.1, NeoForge 21.1.268, Sable 1.2.2**. `neoforge.mods.toml` pins Sable to `[1.2.0,2.0.0)`.
  Sable 2.x moved and renamed APIs this mod uses (sub-level storage, removal reasons, kinematic movement). Porting to
  2.x is real work: check every `dev.ryanhcode.sable` import.
- The modpack also runs **Auto Sable Physics 0.3.7** and **Sable: Destructive 1.7.2**, and several features exist
  only to get along with them (see Interop). Test with them installed.
- Each feature module has an `enabled` switch in `Config` and is meant to be fully off when disabled: no
  recipes (via `ModuleCondition`), no events.
- Every change is tested on a headless server with a command script before shipping (see Testing).

## Code map

`src/com/ted/physics/`

| File | What it is |
|---|---|
| `TedPhysics` | Mod entry point: registers items, blocks, payloads, configs, the creative tab, the shutdown hook. |
| `Config` | Every setting (common and client specs). Keep [settings.md](settings.md) in sync. |
| `ServerEvents` | Hub for game events: block place/break, right-click routing (tethers, trunk settle, lift parts), level tick, login/dimension sync. |
| `PlacedBlocks` | SavedData of which blocks a player placed. **Only placed blocks are judged**; terrain never is. |
| `Materials` | Per-block reach (span limit), with config overrides. |
| `StressEngine` | The core. Finds the connected component around a change, works out each block's distance from support (BFS: up costs 0, sideways 1, hanging `hangingCost`; stairs act as braces; tethers add seeds/edges), sends stress levels to clients, and collapses overloaded spans into a Sable sub-level. Excludes hanging lift carriages. Owns tether load and snapping. |
| `Bodies`, `Wake`, `Runaway` | Helpers for Sable sub-levels: create from blocks, wake neighbours, cap runaway speeds and spins. |
| `ImpactDamage` | Damage from moving sub-levels by speed. |
| `SoilRoofs` | Dirt-tunnel ceilings: watch ceilings exposed by player digging, flood-fill open stretches, warn, then cave in. |
| `TreeService`, `TreeFall` | Tree detection, the felling pivot (hinge on the stump), breakup into items, loose-trunk cap. `isLooseTrunk` is used by `TrunkSettle`. |
| `Notches` | Lumberjack notch cuts per log side (SavedData). Client side: `client/ClientNotches`. |
| `HookService`, `LogHookItem` | Log Hook tether and dragging. |
| `TrunkSettle` | Right-click a still trunk sub-level with a block to place it back as world logs at the nearest axis (18° tolerance). |
| `LiftService` | Lifts (the biggest and most delicate file, see below). |
| `Tethers` | Rope and chain lines: SavedData `tedphysics_tethers`, the sneak-use flow, untie, snapping, sync. Client rendering in `client/ClientTethers`. |
| `StructureRules`, `mixin/ChunkGeneratorMixin` | Structure filter: the mixin wraps `ChunkGenerator.tryGenerateStructure` and asks `StructureRules.allowed`. |
| `ShutdownTidy` | JVM shutdown hook that moves Sable: Destructive's snapshot out of `crash-reports/`. |
| `Hints` | Field Guide unlocks and one-time hints. |
| `ModuleTests`, `TestTools` | Operator-only `/tedphysics test ...` and `/tedphysics m ...` commands used by the headless tests. Keep them working. |
| `content/` | Blocks and items: rope, pulley/crank/basket (three `Tier`s), rails and carts, `PartSwap` (tier swap in place), `ModuleCondition` (recipe condition tied to config). |
| `client/` | Heatmap and particles (`StressEffects`), rope HUD, crank half-highlight, tether rendering, hints, keys. |
| `net/` | Payloads: stress levels, notches, hook, hints, tethers (full list and pending anchor). |
| `mixin/BaseRailMixin` | Iron-rail top speed from config. |

`res/` contains `neoforge.mods.toml`, the mixin config, assets (blockstates, models, textures, `lang/en_us.json`)
and data: recipes, loot tables, advancements (the Field Guide), block tags, and
`data/autosablephysics/tags/block/immobile.json`.

## How the lift works (read before touching `LiftService`)

1. **Gather.** Clicking a crank starts from the basket and collects the carriage. Anything connected at or below the
   basket's Y counts. Above it, a block counts only if it stands on the carriage, is a crank, or has no collision
   shape. Blocks that might count later wait in a `waiting` set and are re-checked. This is what stops a carriage
   swallowing a bridge or landing it touches. Blocks above the pulley never count, and `builtLooking` remembers a
   landing floor so it doesn't ride along.
2. **Move.** The carriage becomes a **kinematic** Sable sub-level, moved a little every tick, one whole block per
   step. Before each step `clear()` checks the cells ahead. Passable cells (`canBeReplaced`, which includes water)
   are fine. Riders are carried. The pulley pays out rope (`SPOOLED`, waterlogged in water) or winds it in.
3. **Stop.** At the top, on landing, out of rope, when blocked, on a click, or when afloat. `finish()` places plain
   blocks back into the world **and removes the sub-level in the same tick**. Never leave a moment where the
   sub-level overlaps placed blocks: Sable: Destructive sees overlapping solids as a collision and sends out
   shockwaves (particles and knockback). Riders are resettled on the new blocks.
4. **At rest** it's ordinary blocks. `StressEngine` treats a carriage hanging from its rope (`hangingCarriages`) as
   stress 0, so it doesn't need span support. Auto Sable Physics may still grab unsupported carriage blocks;
   `reclaimIfCarriage` undoes that and logs "carriage kept on its rope".
5. **Floating.** `floorY` is the lowest carried layer from the basket's Y minus 1 up. Going down, it stops at the
   first step where a floor block is in water (`water()` = source, or flowing at least 4/8 deep). Going up, if water
   sits on the floor at the start, `toSurface` stops it when that clears. `restingAfloat` blocks sinking further.
   `dryDeck` removes thin film water over the deck. Lift parts use `forceSolidOn()` so flowing water can't wash them away.

## Interop and gotchas

- **Sable API notes:** `SubLevelRemovalReason` is in `dev.ryanhcode.sable.sublevel.storage`. The lift
  checks the cells ahead itself (`clear()`), not through Sable collisions.
- **Auto Sable Physics** turns unsupported blocks into physics objects. Lift parts are tagged `immobile` (see
  `res/data/autosablephysics/...`), and carriages are reclaimed as above.
- **Sable: Destructive** reacts to overlapping solids (so avoid overlaps) and writes a shutdown snapshot (handled by
  `ShutdownTidy`).
- **Crash Assistant** treats any new file in `crash-reports/` as a crash. Don't write anything there.
- Pools in the pack (Geotectonic cenotes, possibly Flowing Fluids too) can have a thin, unticked level-7 water film
  on top. That's why floating ignores shallow water.
- `ModuleTests.commands(ctx)` takes a `CommandBuildContext` (needed for block-state arguments).
- The stress BFS is capped by `maxComponentBlocks`. Large builds are the main performance risk.

## Testing

Tests are command scripts in `tests/*.txt`, run on a bare dedicated server. Results are log lines starting with
`TEDTEST`.

- Server: NeoForge 21.1.268, `eula=true`, an operator console. `mods_base` = Sable 1.2.2, Auto Sable Physics 0.3.7,
  Sable: Destructive 1.7.2 and the test jar. A second set (`mods_full`) has the whole modpack minus client-only mods,
  for compatibility boots.
- **Rebuilding the server in a new session:** Ted's instance folder has
  `_upload_kit/dev/tedphysics-testserver-kit.tgz` (scripts, configs, `mods_base`, the Lift Lab / Test Range / TedCheck
  worlds, `server.properties`, and `mods_full_list.txt`). Unpack it to `~/srv`, install Temurin JDK 21 to
  `~/jdk/jdk-21.0.13.1+2` (or fix the path in `run_once.sh`), and run the NeoForge 21.1.268 installer with
  `--installServer ~/srv` to restore `libraries/`. For `mods_full`, copy the modpack's mods folder and remove the
  client-only mods (Iris, Sodium and its addons, Xaero's maps, ETF/EMF, sound and music mods, Jade's client bits...).
  `mods_full_list.txt` shows what was in it.
- `tests/run_once.sh <file> <seconds>` starts the server, waits for `Done (`, feeds the script (`sleep N` lines
  pause), then stops it. `tests/t.sh <file>` resets `testworld`, copies `tedphysics-test.jar` in, runs, and prints
  the `TEDTEST` lines. Keep runs under ~170 s.
- Useful `/tedphysics m` commands: `build x1 y1 z1 x2 y2 z2 <state>` (fill and mark as player-placed), `useon`,
  `click`, `crank x y z up|down`, `liftcheck`, `column <label> x y z n` (prints n blocks downward), `scan`,
  `stressat`, `tie`, `tethers`, `trunkbuild`, `structures`, `breakas`, `leave`, `rider`. Under `/tedphysics test`:
  `fell`, `drag`, `span`, `tunnel`, `tunnelcheck`, `probe`, `victim`, `scrap`.
- Builds need real support in scripts: an unsupported deck collapses before the test gets going. Copy the pillar
  setup from `cenote4.txt` or `water3.txt`.
- Regression set to run before a release: `lift.txt`, `cenote4.txt`, `water3.txt`, `tether.txt`, `trunk2.txt`,
  `tunnel.txt`, `fell.txt`, `span.txt`, `structures.txt`. See [tests/README.md](../tests/README.md).
- `tests/lab/` and `tests/range/` hold `build.py` scripts that generate the "TedPhysics Lift Lab" and
  "TedPhysics Test Range" creative worlds for hands-on testing.

## Release checklist

1. Bump `version=` in `res/META-INF/neoforge.mods.toml` and `Implementation-Version` in `MANIFEST.MF`.
2. Build (`./build.sh <version>`). The jar lands in `builds/<version>/`.
3. Run the regression set. Boot once with the full modpack (`mods_full`) to catch load-order or mixin conflicts.
4. Add a section to `docs/changelog.md` written for players, and update `how-it-works.md` and `settings.md` if behaviour or config changed.
5. Commit and push. Upload the jar to CurseForge.

## Ideas not done yet

- Sable 2.x port, if the rest of the pack moves.
- A shader-pack fix if carriages render black under Iris (Make It Compatible: Sable has one, but only for Sable 2.x).

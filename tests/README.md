# Headless tests

A bare test server (NeoForge 21.1.268 + Sable 1.2.2 + this mod) runs a command file, then stops.
Every result line in the log starts with `TEDTEST`.

- `run_once.sh <commands-file> <max-seconds>`: start the server, feed commands once it's up
  (lines `sleep N` pause), stop it.
- `fell.txt`: plants trees on a sky platform, notches and cuts each one toward a given side, and records
  every physics object for 20 seconds: start/end position, top speed, top upward speed, top spin.
  Flags `LAUNCHED`, `TOO_FAST`, `SPINNING`, `DID_NOT_FALL`, `WRONG_DIRECTION`.

The `/tedphysics test ...` commands are for operators only.

## Files
- `fell*.txt`: felling batches (mixed species, big branching oaks, dark oak, neighbours, hillsides, trunks falling across trunks).
- `span.txt`: beams of planks, stone bricks, logs and iron at and past their limits.
- `drag*.txt`: Log Hook on flat ground, 1- and 2-block steps, a 3-block wall, hooked in the middle, down a 2-block drop,
  through leaves, into a standing trunk, over another log.
- `t.sh <file>`: fresh world, latest test jar, run, print the TEDTEST lines.

- `mix.txt`: drag over a fallen log (clear area) plus trees falling on still villagers.
- `felldrag.txt`, `fd2.txt`: fell real trees (oak, birch, big branching oaks), then drag them 30 blocks.

- `scrap.txt`: cuts trees while a stray leaf clump becomes a physics object first (the "poof" race).
- `terr.txt`, `hill.txt`: felled trees and logs dragged down terraces, a 45 degree slope, and 2-block drops.
- `fell8.txt`: tall birches on a terraced hillside.

## Last results (0.5.2)
All pass, including the poof race and every downhill drag.

## Previous results (0.5.1)
All felling, span and drag cases pass, including dragging over a fallen log and dragging felled branching oaks.
Trees falling on a villager did 1 to 7 hearts (by size and where they hit), knocked it back about 11 m/s, no launch.

## Rope, lifts, rails (0.7.0)
- `rope.txt`: rope hangs and drops when its support goes; grass drops fiber.
- `lift.txt`: seven lifts (land, raise to top, out of rope, too heavy, blocked, iron, stop midway) with chests and riders.
- `carts.txt`: top speed of each cart on each rail.
- `all.txt`: all of the above in one world (run once with every module on, once with them off).
Commands: `/tedphysics m lift|crank|liftcheck|column|grass|cart|recipes`.

## Test Range world
`tests/range/build.py` writes `range.txt`, the command script that builds "TedPhysics Test Range" (a flat world:
bedrock, 100 stone, 3 dirt, grass) with every station along one road. Run it on the test server with
`level-type=minecraft:flat` and the generator settings in build.py's header, then copy the world into saves and set
`allowCommands` in level.dat.

## Later modules (0.7.x to 0.8.x)
- `cenote4.txt`: lifts down a deep shaft past a bridge (the carriage mustn't take the bridge; the pulley mustn't zero its stress).
- `tether.txt`: a 21-gap deck with no lines collapses; with rope and chain lines it holds, showing load %; breaking an anchor drops it.
- `trunk2.txt`: felled trunks settled into world logs with the right axis.
- `structures.txt`: structure rules (never and spawn-zone lists).
- `water.txt`, `water3.txt`: floating carriages. Lowered into a pool, a carriage floats with its floor at the
  surface and won't sink further. A sunk carriage rises to the surface, then lifts out. A thin water film is ignored
  and wiped off the deck. The crank survives under water.

## Last results (0.8.2)
All of the above pass, along with `cenote4.txt`. The full modpack boots with 0.8.1. 0.8.2 only changes the Field Guide key default and the hint text.

# Building from source

The mod is compiled directly with `javac`, with no Gradle project, against the jars a normal
NeoForge install already has.

## You need

- **Java 21** (JDK)
- A Minecraft profile that has already run **NeoForge 21.1.x** at least once, so its `libraries`
  folder is populated
- The **Sable 1.2.x** jar, plus `sable-companion-common` (it's packed inside the Sable jar under
  `META-INF/jarjar/`; unzip it out)

## Layout

```
src/com/ted/physics/          Java source
  StressEngine.java           span limits, collapse, stress levels
  Materials.java              per-material reach
  PlacedBlocks.java           remembers which blocks players placed
  TreeService.java            tree felling, tipping and breakup
  Notches.java                lumberjack notch cuts (saved per world)
  HookService.java            Log Hook tether and dragging
  LogHookItem.java            the Log Hook item
  ImpactDamage.java           damage from moving physics objects
  Runaway.java                speed limits for physics objects
  Config.java                 all settings
  client/                     heatmap, wedges, rope, hints, keys
  net/                        client/server packets
res/                          mods.toml, textures, language, recipe, Field Guide
MANIFEST.MF                   jar manifest
build.sh                      compile + package
builds/<version>/             finished jars
```

## Build

Edit the paths at the top of `build.sh`, then run:

```
./build.sh 0.3.7
```

It compiles, packages `out/tedphysics-<version>.jar`, and copies it to `builds/<version>/`.
Bump `version=` in `res/META-INF/neoforge.mods.toml` and `Implementation-Version` in `MANIFEST.MF`
to match.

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

See the code map in [DEVELOPING.md](DEVELOPING.md). In short: `src/` Java source, `res/` mods.toml, assets and data,
`MANIFEST.MF`, `build.sh`, `builds/<version>/` finished jars, `tests/` headless test scripts.

## Build

Edit the paths at the top of `build.sh`, then run:

```
./build.sh 0.8.2
```

It compiles, packages `out/tedphysics-<version>.jar`, and copies it to `builds/<version>/`.
Bump `version=` in `res/META-INF/neoforge.mods.toml` and `Implementation-Version` in `MANIFEST.MF`
to match.

`SABLE_COMPANION` must point at `sable-companion-common-1.21.1-1.6.0.jar`. It's inside the Sable jar at
`META-INF/jarjar/`: unzip it out, for example into `./lib/`. `lib/` is git-ignored, so the Sable jars never get committed.

On Windows (Git Bash) the script uses an argument file and Windows paths, since the command line would be too long.
If `$LIBS` holds other Forge versions too (a CurseForge install does), set `SERVER_LIBS` to a NeoForge 21.1.268
server's `libraries/` folder: the build then uses exactly that set plus the client jars and LWJGL from `$LIBS`.
`JAVAC` and `JAR` choose the JDK tools if they aren't on the PATH. For example:

```
SERVER_LIBS=../server/libraries JAVAC="/c/Program Files/Java/jdk-24/bin/javac" JAR="/c/Program Files/Java/jdk-24/bin/jar" ./build.sh 0.8.2
```

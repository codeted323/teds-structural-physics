# Ted's Structural Physics

A Minecraft mod that makes building, digging, hauling and tree-cutting feel physical. It's built on top of the
[Sable](https://www.curseforge.com/minecraft/mc-mods/sable) physics engine and made for the "Vanilla Physics" modpack.

Mod id `tedphysics` · current version **0.8.2** · Minecraft **1.21.1** · **NeoForge**

## What it does

**Building**
- **Your builds need support.** Blocks you place can only reach so far sideways from something solid (planks about
  6, stone 7, metal 14...). Overdo it and the overhang snaps off and falls as one piece. Natural terrain is never touched.
- **You can see the strain.** Creaks, cracks, dust and smoke warn you before something fails. **H** shows a
  green → yellow → red heatmap of every span.
- **Stairs work as braces.** A stair block under an overhang carries it like a diagonal knee brace.
- **Rope and chain tethers.** Sneak + right-click two blocks with rope or chain to string a line between them that
  holds up a span (rope holds 24 blocks, chain 96). Overload it and it snaps. They sag, and the heatmap tints them by load.

**Digging**
- **Dirt tunnels need shoring.** Dig out under dirt and the ceiling needs props (wood or stone in the ceiling, or
  posts in the walls) every few blocks, or it dusts, creaks and caves in. Natural caves are left alone.

**Hauling**
- **Rope.** Grass drops plant fiber, fiber makes rope, rope hangs and can be climbed like a vine.
- **Lifts.** Hang a pulley, hook a basket on it, put a crank wheel on the basket, build a carriage onto the basket
  (floor, walls, chests) and crank it up and down a shaft with you riding on it. Wood, stone and iron tiers set depth,
  speed and load. Right-click a part with another tier to swap it in place.
- **Carriages float.** Lower one into water and it stops with its floor at the waterline, like a raft. Crank a sunk
  one up and it rises to the surface.
- **Wooden and stone rails and carts.** Cheap early tracks, slower than iron.

**Trees**
- **Trees really fall.** Chop the base and the whole tree tips over, crashes down and can hurt you. In Lumberjack
  mode (default) you notch the trunk to choose which way it goes.
- **The Log Hook** drags fallen trunks around. Leaves snap off as they scrape, and grass gets flattened.
- **Build on a fallen trunk.** Right-click a still trunk with a block and it settles into normal logs, so you can use it as a bridge.

**Everything else**
- **Falling things hurt.** Moving physics objects damage what they hit, based on speed.
- **Structure rules.** No villages or big castles, and only "natural" structures (mineshafts and the like) within
  1024 blocks of spawn. All of it can be changed in the config.
- **Field Guide** (no key by default; bind one in Controls). An in-game guide that unlocks as you go.
- **Quiet quits.** Moves Sable: Destructive's shutdown snapshot out of `crash-reports/`, so Crash Assistant stops
  popping up every time you close the game.

## Requirements

| | Version | |
|---|---|---|
| Minecraft | 1.21.1 (Java) | |
| NeoForge | 21.1.x (built and tested on **21.1.268**) | |
| Java | 21 | comes with the CurseForge launcher |
| **Sable** | **1.2.x** (tested 1.2.2). **Not 2.0.** | required. The mod refuses to load on Sable 2.0 because Sable's API changed. |

Optional mods it works with (none of them are required):

| Mod | What changes |
|---|---|
| Auto Sable Physics (0.3.7) | Lift parts are tagged `immobile`, so it won't knock a carriage loose. Carriage blocks it grabs are put back on their rope. |
| Sable: Destructive (1.7.2) | Its shutdown snapshot is tidied away (see Quiet quits). Carriages never overlap world blocks, so they don't set off its shockwaves. |
| Create (6.0.x) | Create girders count as the strongest building material. |
| Terralith, YUNG's Better Mineshafts | Covered by the default structure rules. |

It has to be installed on **both** the server and every player's client, and everyone needs the **same version**.

## Install

1. In CurseForge, open the profile, click **⋯**, then **Open Folder**, then go into `mods`.
2. Move any older `tedphysics-*.jar` out, then drop the new jar in.
3. Launch.

Jars for each version are in [`builds/`](builds/) (for example `builds/0.8.2/tedphysics-0.8.2.jar`).

## Documentation

- [How it works](docs/how-it-works.md): every feature in detail.
- [Settings](docs/settings.md): every config option.
- [Developing](docs/DEVELOPING.md): code map, design notes, gotchas, the test server and the release checklist.
- [Building from source](docs/building.md)
- [Changelog](docs/changelog.md)

## License

MIT. See [LICENSE](LICENSE).

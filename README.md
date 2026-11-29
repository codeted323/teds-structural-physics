# Ted's Structural Physics

A small Minecraft mod that makes building and tree-cutting feel physical, built on top of the
[Sable](https://www.curseforge.com/minecraft/mc-mods/sable) physics engine.

- **Your builds need support.** Blocks you place can only reach so far sideways from something solid.
  Overdo it and the overhang snaps off and falls as one piece. Natural terrain is left alone.
- **You can see the strain.** Creaks, cracks, dust and smoke warn you before something fails, and the
  **H** key shows a green → yellow → red heatmap of every span.
- **Dirt tunnels need shoring.** Dig out under dirt and the ceiling needs props (wood or stone in the
  ceiling, or posts in the walls) every few blocks, or it dusts, creaks and caves in.
- **Rope and lifts.** Grass drops plant fiber for rope. Hang a pulley, crank and basket, build a carriage
  onto the basket and crank it up and down a mineshaft. Wood, stone and iron tiers set depth, speed and load.
- **Wooden and stone rails and carts.** Cheap early tracks, slower than iron.
- **Stairs work as braces.** A stair block under an overhang carries it like a diagonal brace.
- **Trees really fall.** Chop the base and the whole tree tips over, crashes down, can hurt you, and
  stays a log you can drag (or breaks into items, if you turn that on). In Lumberjack mode you notch the trunk to choose which way it goes.
- **The Log Hook.** Drag fallen trunks around. Leaves snap off as they scrape, and grass gets flattened.
- **Falling things hurt.** Moving physics objects damage whatever they hit, based on how fast they're going.
- **Field Guide (J).** An in-game guide that unlocks as you go.

## Download

Grab the newest jar from the [`builds/`](builds/) folder. Each version has its own folder, for example
`builds/0.3.6/tedphysics-0.3.6.jar`. Open the file on GitHub and click the download button (↓).

Everyone playing together (host and players joining) needs the **same version**.

## Requirements

| | Version |
|---|---|
| Minecraft | 1.21.1 (Java) |
| Mod loader | NeoForge 21.1.x |
| Sable | 1.2.x (not 2.0) |

## Install

1. In CurseForge, open the profile, click the **⋯** menu, then **Open Folder**.
2. Go into the `mods` folder.
3. Delete any older `tedphysics-*.jar` there, then drop the new jar in.
4. Launch the game.

## Documentation

- [How it works](docs/how-it-works.md): span limits, the heatmap, braces, tree felling and notching,
  the Log Hook, impact damage.
- [Settings](docs/settings.md): every config option, and where to change them in-game.
- [Building from source](docs/building.md)
- [Changelog](docs/changelog.md)

## License

MIT. See [LICENSE](LICENSE).

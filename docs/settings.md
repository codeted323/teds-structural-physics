# Settings

Change these in-game under **Mods → Ted's Structural Physics → Config**, or edit the files in the
profile's `config` folder:

- `tedphysics-common.toml`: gameplay. In multiplayer, the host's file is the one that counts.
- `tedphysics-client.toml`: what you see. Each player sets their own.

The in-game screen lists every setting below with a plain label (hover for the full text). Recipe switches need a restart,
structure settings only affect new chunks; the rest apply as soon as you press Done.

## Gameplay (`tedphysics-common.toml`)

### `[span]`

| Setting | Default | What it does |
|---|---|---|
| `enabled` | `true` | Player-placed blocks have span limits. |
| `limitMultiplier` | `1.2` | Multiplies every material's reach. `2.0` = everything spans twice as far. |
| `overrides` | `[]` | Per-block reach, e.g. `"minecraft:oak_planks=8"`, `"create:metal_girder=20"`. |
| `maxComponentBlocks` | `8000` | Largest connected build checked at once (performance cap). |
| `collapseWholeSpan` | `true` | A failed span breaks at its last support and the whole overhang falls as one piece. |
| `hangingCost` | `2` | Strain for each block hanging straight down (sideways is 1). |

### `[impacts]`

| Setting | Default | What it does |
|---|---|---|
| `enabled` | `true` | Moving physics objects hurt players and mobs. |
| `minSpeed` | `4.0` | Hit speed (blocks/second) below which nothing gets hurt. |
| `damagePerSpeed` | `2.0` | Damage per block/second above `minSpeed` (2 = one heart). |

### `[trees]`

| Setting | Default | What it does |
|---|---|---|
| `fellingMode` | `LUMBERJACK` | `VANILLA`, `FALL_AWAY`, or `LUMBERJACK` (notch to aim the fall). |
| `tipStrength` | `1.0` | How hard felled trees are pushed over. |
| `breakIntoItems` | `false` | A fallen tree breaks into items once it settles. Off: it stays a log you can drag; the canopy's saplings and sticks drop when it shatters. |
| `maxLooseTrunks` | `64` | Most loose trunks kept in loaded areas; past it the oldest ones 32+ blocks from every player break into logs. 0 = no limit. |
| `settleToBuild` | `true` | Right-click a still fallen trunk with a block to settle it into world logs you can build on. |
| `settleSeconds` | `15` | Seconds a fallen tree must lie still before it breaks up. |
| `maxSeconds` | `90` | Breaks the tree up after this long even if it's still moving. |

### `[tunnels]`

| Setting | Default | What it does |
|---|---|---|
| `enabled` | `true` | Dirt ceilings that players dig out from under need props, or they cave in. |
| `soilBlocks` | `#minecraft:dirt`, clay, dirt path, farmland | Blocks that make a soft ceiling (`#` = block tag). Sand and gravel already fall on their own. |
| `maxOpenCeiling` | `7` | Most dirt-ceiling blocks in one unpropped stretch (about 7 blocks of 1-wide tunnel, or 3 of 2-wide). |
| `maxOpenWidth` | `2` | Widest unpropped dirt ceiling, in blocks. |
| `propReach` | `2` | How far a prop holds the ceiling around it. |
| `warningSeconds` | `20` | Roughly how long a failing ceiling dusts and creaks before it goes. |
| `caveInMinRadius` / `caveInMaxRadius` | `4` / `6` | Size of a cave-in, in blocks out from the weak spot along the tunnel. |
| `creativeDigs` | `false` | Also watch ceilings dug out in creative mode. |

### `[rope]`

| Setting | Default | What it does |
|---|---|---|
| `enabled` | `true` | Grass drops plant fiber; fiber and string craft into rope. Off: no drops, no rope recipes (restart for recipes). |
| `fiberChance` | `0.35` | Chance that breaking grass or a fern by hand drops plant fiber. |

### `[lift]`

| Setting | Default | What it does |
|---|---|---|
| `enabled` | `true` | Pulleys, cranks and baskets work and can be crafted. Needs rope on. |
| `woodenPulleyDepth` / `stonePulleyDepth` / `ironPulleyDepth` | `24` / `64` / `192` | How deep each pulley reaches (blocks of rope). |
| `woodenCrankSpeed` / `stoneCrankSpeed` / `ironCrankSpeed` | `1.5` / `2.5` / `4.0` | Lift speed, blocks per second. |
| `woodenBasketCapacity` / `stoneBasketCapacity` / `ironBasketCapacity` | `16` / `48` / `128` | Most blocks a basket carries, itself included. |
| `floatOnWater` | `true` | Carriages lowered into water float with their floor at the waterline; sunk ones rise to the surface when cranked up. |

### `[rails]`

| Setting | Default | What it does |
|---|---|---|
| `enabled` | `true` | Wooden/stone rails and carts are slower than iron and can be crafted. Off: vanilla speed, no recipes. |
| `woodenRailSpeed` / `stoneRailSpeed` | `3.2` / `6` | Top speed on these rails, blocks per second. |
| `ironRailSpeed` | `9.6` | Top speed on vanilla iron (and powered, detector, activator) rails. Vanilla is 8. |
| `woodenCartSpeed` / `stoneCartSpeed` | `4` / `6.5` | Top speed of these carts on any rail (iron minecart: 8). |

### `[tethers]`

| Setting | Default | What it does |
|---|---|---|
| `enabled` | `true` | Sneak + right-click two blocks with rope or chain to string a supporting line. |
| `ropeHolds` | `24` | Blocks a rope can hold up before it snaps. |
| `chainHolds` | `96` | Blocks a chain can hold up before it snaps. |
| `maxLength` | `48` | Longest line, in blocks (it also uses that many items). |

### `[structures]`

| Setting | Default | What it does |
|---|---|---|
| `enabled` | `true` | Apply the structure rules. |
| `spawnClearRadius` | `1024` | Within this many blocks of world spawn, only `nearSpawn` structures generate. `0` = no clear zone. |
| `never` | villages, Terralith fortified/mage, mansion, trial chambers, ancient city, monument | Never generate these. A `*` at the end matches the start of an id (`minecraft:village_*`). |
| `nearSpawn` | mineshafts, YUNG's mineshafts, stronghold, buried treasure, Nether and End structures | The only structures allowed in the clear zone. |

Only affects newly generated land.

## Display (`tedphysics-client.toml`)

| Setting | Default | What it does |
|---|---|---|
| `indicatorLevel` | `1` | `0` = no stress effects, `1` = creaks, cracks, dust and smoke, `2` = also start with the heatmap on. |
| `range` | `48` | How far away (blocks) stress effects and the heatmap show. |

## Keys

| Key | Action |
|---|---|
| **H** | Toggle the stress heatmap |
| (none) | Open the Field Guide (no key by default; bind one in Controls) |

Both can be rebound under Options → Controls.

## Winch adapter (0.9.2, needs Create)

| Key | Default | What it does |
|---|---|---|
| `winchEnabled` | `true` | A spinning shaft into a winch adapter turns the crank beside it. |
| `winchReverse` | `false` | Swap which way of spinning raises the lift. |
| `winchMinRpm` | `4.0` | Slower shafts are ignored. |
| `winchFullRpm` | `64.0` | At or above this the lift runs at the crank's own speed; below it, proportionally slower. |

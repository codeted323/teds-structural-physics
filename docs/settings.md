# Settings

Change these in-game under **Mods → Ted's Structural Physics → Config**, or edit the files in the
profile's `config` folder:

- `tedphysics-common.toml`: gameplay. In multiplayer, the host's file is the one that counts.
- `tedphysics-client.toml`: what you see. Each player sets their own.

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
| `settleSeconds` | `15` | Seconds a fallen tree must lie still before it breaks up. |
| `maxSeconds` | `90` | Breaks the tree up after this long even if it's still moving. |

## Display (`tedphysics-client.toml`)

| Setting | Default | What it does |
|---|---|---|
| `indicatorLevel` | `1` | `0` = no stress effects, `1` = creaks, cracks, dust and smoke, `2` = also start with the heatmap on. |
| `range` | `48` | How far away (blocks) stress effects and the heatmap show. |

## Keys

| Key | Action |
|---|---|
| **H** | Toggle the stress heatmap |
| **J** | Open the Field Guide |

Both can be rebound under Options → Controls.

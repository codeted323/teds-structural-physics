# How it works

## Span limits

Only blocks **you place** follow these rules. The mod remembers which blocks were placed by a player, so
mountains, cave ceilings and village houses never fall on their own.

Every block has a **reach**: how far it can stick out sideways from proper support.

| Material | Base reach (blocks) |
|---|---|
| Girders (e.g. Create metal girders) | 16 |
| Metal blocks | 12 |
| Obsidian | 10 |
| Logs | 7 |
| Concrete, deepslate | 7 |
| Stone, bricks | 6 |
| Planks and other wood | 5 |
| Glass, ice, leaves, wool, other soft blocks | 1 |

All values are multiplied by the `limitMultiplier` setting (default **1.2**), so planks reach 6 blocks by default.

**How strain adds up**, counted from the nearest supported column:

- Going **up** a column costs nothing. A tall pillar is fine.
- Going **sideways** costs 1 per block.
- **Hanging** a block straight down from something costs 2 (setting: `hangingCost`).

**What counts as support:** the ground, or any solid natural block (stone, dirt and the like). Leaves,
grass, flowers and very soft blocks don't count, so a pier propped on a tree's leaves will still fall.

**When a span fails** (default `collapseWholeSpan = true`), it breaks at its last vertical support and
everything connected to the overhang that isn't standing on its own grounded column falls together as
one physics object.

## Stress indicators and the heatmap

As a span nears its limit you'll hear creaks and see cracks, dust and smoke on the most strained blocks.

Press **H** to toggle the heatmap. Each player-built block is tinted:

- **green**: barely loaded
- **yellow**: around half its limit
- **red**: at its limit; one more block out will fail

## Stairs as braces

A stair placed under an overhang acts as a diagonal brace: the block diagonally up from it is carried
as if it were sitting on a column. Use them like real-life knee braces under a deck or pier.

## Trees

There are three felling modes (setting: `fellingMode`):

- **VANILLA**: trees behave like normal Minecraft.
- **FALL_AWAY**: break the base log and the whole tree tips over away from you.
- **LUMBERJACK** (default): you notch the trunk to choose which way it falls.

In every mode except VANILLA, a falling tree is a real physics object. It crashes through things, can
hurt anyone it hits, and once it has lain still for 15 seconds (or after 90 seconds at most) it breaks
apart into the logs, saplings and sticks you'd normally get.

A falling tree's leaves are brittle: leaves it pushes into on neighboring trees break, and its own leaves
snap off when they hit something solid, so canopies don't hold a tree up. Logs still collide for real.

### Lumberjack notching

Any natural trunk log with at least two more logs above it can be notched.

- Chopping the trunk takes the **same total time as normal**. If you **stop partway, the cut stays**.
  Come back later and only the rest of the time is left.
- Each side of the log remembers its own cut. You see it as a dark wedge in that side that grows wider
  and deeper with each chop, with grain lines bunching toward the middle.
- **When one more chop will drop the tree, the wedge pulses red** and the tree creaks and sheds dust.
  With the heatmap on (H), the cut log goes green → yellow → red, hitting full red at that last chop.
- **Which way it falls:** toward the most deeply notched side, unless that's the side you're finishing from.
  So the real-life technique works: cut a notch on the side you want it to fall toward, then walk around
  and finish from the back. If you only ever cut from one side, it falls toward you, so watch out.

## The Log Hook

Recipe: two iron ingots across the top, then a stick below the right-hand ingot and another below that.

```
I I
  S
  S
```

- **Hold right-click** while your crosshair is on any part of a fallen log or loose physics object (within 6 blocks) to hook it. A rope runs from your hand to
  the nearest wood block. Let go to drop it.
- The rope is about 1.5 blocks long and doesn't stretch. Once it's taut you can't walk farther away;
  you drag the object along instead. You walk at about 60% speed while dragging.
- If it catches on a step, it hops up so you can pull it over a block (at most every 2 seconds).
- While you're standing on it or pressed against it, it holds still. Step clear to start pulling again.
- If it's wedged and you keep straining for about a second, the rope slips off with a snap.
- Leaves that scrape against things snap off, sometimes dropping a stick. Leaves on standing trees that it's pulled into break, so it can't hang up in a canopy. Grass, flowers and brush in
  its path get flattened.
- **Sneak + right-click** a block with the hook to inspect its reach and current strain.

## Impact damage

Moving physics objects (falling trees, collapsing builds, things you're dragging) hurt players and mobs
they hit. Damage depends on how fast the object is moving at the point of contact. Below 4 blocks per
second nothing gets hurt, and above that it's 1 heart per block-per-second, up to 7 hearts per hit.
The object you're dragging with the Log Hook can't hurt you. A newly created object
can't hurt anyone during its first second, so a tree can't hit you the instant it breaks free.

## Safety limits

Sometimes the physics engine shoves two overlapping objects apart with a huge burst. To keep that from
launching trees into the sky or players across the map:

- physics objects are capped at about **9 blocks/second upward**, **18 blocks/second sideways**, and a few turns per second of spin
- falling straight down is not capped
- anything on a rope is held to walking speed, with very little spin
- players can't be flung much faster than a strong knockback; elytra and riptide tridents are exempt

## Field Guide and hints

Press **J** for the Field Guide, an advancement tree that unlocks pages as you discover things
(your first beam, braces, timber, the Log Hook, and so on). Small toast pop-ups give one-time hints
the first time something relevant happens.

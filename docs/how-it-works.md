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

## Dirt tunnels

When you mine out the block under a dirt-type block (dirt, grass, coarse/rooted dirt, podzol, mycelium, mud,
moss, clay, paths, farmland), that dirt becomes a watched ceiling. Only ceilings exposed by player mining are
watched, so natural caves, overhangs and the rubble from a cave-in stay as they are.

- **Props.** Any wood, stone, brick or other non-dirt block in the ceiling layer holds the dirt within 2 blocks
  of it. So does a post or beam right under that layer: for example a log in the wall at head height, or a log
  column in the middle of a room. Natural stone counts, so stone ceilings and stone walls are fine.
- **Open stretches.** Connected dirt ceiling that no prop reaches is an open stretch. It holds if it's no more than
  7 blocks and no more than 2 wide. In practice: a 1-wide tunnel needs a prop about every 10 blocks, a 2-wide one
  about every 7, and a room needs a column or a stone/wood ceiling patch every 5 blocks.
- **Warning.** A stretch over the limit turns red in Stress View (H), sheds dust, creaks and crumbles for about
  20 seconds. Prop it in time and it settles back down. Sneak + right-click it with the Log Hook to see how long is left.
- **Cave-in.** Otherwise the ceiling drops around its weakest point, 4 to 6 blocks out along the tunnel, up to 3
  blocks deep in the middle. Props stop it. The dirt falls as falling blocks: it fills the tunnel, can hurt you,
  and can bury you. The new hollow it leaves above the rubble isn't watched, so cave-ins don't chain.

Sand and gravel already fall in vanilla the moment you dig under them, so they're left out.

## Rope

Breaking short grass, tall grass or ferns by hand drops Plant Fiber about a third of the time. Recipes: 3 fiber in a
column = 2 rope, 3 string in a column = 3 rope, 4 fiber = 1 string. Rope hangs from the underside of a block, from
rope or a pulley, or tied to the side of a block (a cliff edge), and falls if that goes. Climb it like a vine.

Each right-click pays out up to 10 rope downward (fewer if that's all you carry) and stops at the bottom. Click the
hanging rope again for 10 more, until it reaches the ground. Look at a rope or pulley to see how long it is and how far
it is to the bottom.

## Lifts

Parts: a **Pulley** hung under a beam, a **Basket** hooked onto it (right-click the pulley with the basket: any rope
hanging there winds up and comes back to you, and the basket hangs right under the pulley), and a **Crank Wheel** on
the side of the basket, so it rides with you. The pulley pays out its own rope as you go down. Build a floor, walls, chests, whatever, onto the
basket: everything you built that touches it rides along. Click the top half of the crank wheel to raise, the bottom half to
lower, and click again to stop (works with anything in your hand). (A crank beside the pulley at the top also works, for a lift you send
down empty.)

- **Pulley tier = depth** (wood 24, stone 64, iron 192 blocks). The pulley pays out its own rope as it lowers and
  winds it back in going up; rope you hung yourself pops back out as items at the top.
- **Crank tier = speed** (wood 1.5, stone 2.5, iron 4 blocks a second).
- **Basket tier = load** (wood 16, stone 48, iron 128 blocks, the basket included).
- It stops at the top, when it lands on something, when the pulley runs out of reach, or when you stop it, always
  on a whole block. At rest it's plain blocks again, so it saves like any build, and a carriage hanging on its rope
  doesn't need span support.
- While it moves, the carriage is one physics object; you, mobs and dropped items ride on it. Blocks above the pulley
  never come along, and a lift left touching a station's floor won't take the station on its next trip.

## Rails and carts

Wooden rails (planks + sticks, 16) and stone rails (cobblestone + sticks, 16) work like plain rails with lower top
speeds: 3.2 and 6 blocks a second. Iron rails are a bit faster than vanilla here: 9.6 (vanilla 8). Wooden carts (5
wooden slabs) and stone carts (5 cobblestone) top out at 4 and 6.5. A cart goes at the slower of its own and its
rail's limit, so an iron minecart on wooden rails does 3.2.

## Stairs as braces

A stair placed under an overhang acts as a diagonal brace: the block diagonally up from it is carried
as if it were sitting on a column. Use them like real-life knee braces under a deck or pier.

## Trees

There are three felling modes (setting: `fellingMode`):

- **VANILLA**: trees behave like normal Minecraft.
- **FALL_AWAY**: break the base log and the whole tree tips over away from you.
- **LUMBERJACK** (default): you notch the trunk to choose which way it falls.

In every mode except VANILLA, a cut tree **always falls**. The final chop shakes the canopy apart (the
leaves' drops still come with the tree), and the trunk pivots on the stump like a real tree on its hinge wood:
it starts slowly, speeds up, and swings down until a log hits something solid. Other trees' leaves in its way
just break; only trunks and solid blocks stop it. It lands with a thud. From then on it's a normal physics object you can drag with the Log Hook or chop up for logs. The canopy's
saplings and sticks drop when it shatters. (With `breakIntoItems` on, a tree that has lain still for 15 seconds
breaks apart into the items you'd normally get instead.)

### Lumberjack notching

Any natural trunk log with at least two more logs above it can be notched.

- Chopping the trunk takes the **same total time as normal**. If you **stop partway, the cut stays**.
  Come back later and only the rest of the time is left.
- Each side of the log remembers its own cut. You see it as a dark wedge in that side that grows wider
  and deeper with each chop, with grain lines bunching toward the middle.
- **When one more chop will drop the tree, the wedge pulses red** and the tree creaks and sheds dust.
  With the heatmap on (H), the cut log goes green → yellow → red, hitting full red at that last chop.
- **Which way it falls:** always toward the side with the biggest cut, counting the finishing chop.
  Cut a deep notch on the side you want it to fall toward, then finish from the back with less. If you only ever
  cut from one side, it falls toward you, so watch out.

## The Log Hook

Recipe: two iron ingots across the top, then a stick below the right-hand ingot and another below that.

```
I I
  S
  S
```

- **Hold right-click** while your crosshair is on any part of a fallen log (within 6 blocks) to hook it.
  Let go to drop it.
- It's a stick on a rope: the hooked point follows you at about 1.5 blocks, and the rest trails behind you in a
  line, lying on the ground. Hook it at an end and it follows straight behind you; hook it in the middle and it's
  slower and swings around into line.
- It's dragged up steps of up to 2 blocks, but not up anything taller, and never over your head. One end (or
  the middle, on a bump) always rests on something.
- It's never thrown: it moves only as far as you pull it, and when you let go it just lies there.
- Its leaves come off when you hook it (sometimes dropping sticks). Leaves it's pulled into break, and grass and
  flowers get flattened.
- If it's wedged and you keep pulling for a couple of seconds, the rope slips off with a snap.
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

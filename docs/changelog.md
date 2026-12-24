# Changelog

## 0.9.4

- **The Grapple Hook is gone** (item, recipe and its three settings; Ted, Dec 24). Zip lines, rope and the rest are as
  before. One already in a world or a chest disappears when the world loads. Backwoods 0.7.62 or later goes with this.

## 0.9.3

- **Readable settings screen.** Mods > Ted's Structural Physics > Config has been there since 0.1.0, but 22 of the newer
  settings (tethers, grapple and zip, winch, structures, loose trunks, `settleToBuild`) showed as raw key names.
  Every setting now has a plain label, including `fellingMode` ("Tree felling": VANILLA, FALL_AWAY, LUMBERJACK). Hover
  text is the setting's comment. `tools/gen_config_lang.py` adds labels for any new setting.
- Nothing is read only at startup except recipes: the switches that add or remove recipes (`rope.enabled`,
  `lift.enabled`, `rails.enabled`, ...) need a restart. `structures.*` only affects chunks generated afterward. Everything
  else (tree felling, spans, impacts, tunnels, lift and rail speeds, tether limits) takes effect as soon as you press Done.
  Edits are saved to the toml then.

## 0.9.2

- **Winch Adapter (needs Create, optional):** iron and a Create cogwheel make it. Put it against a crank wheel that sits
  beside a pulley (the fixed crank, not one riding a basket) and feed a Create shaft into either end of its axis. A
  turning shaft runs the lift: one way raises, the other lowers, faster turns it faster (full crank speed at
  `winchFullRpm` 64, nothing below `winchMinRpm` 4), and stopping the shaft stops the lift. A lift started by hand is left
  alone. Switches: `winchEnabled`, `winchReverse`.
- Without Create nothing changes: the adapter is not registered and no Create class is loaded.
- Building needs the Create jar and its bundled libraries (`CREATE_LIBS`, default `../create-libs`) on the classpath.
- Tests: `tests/winch.txt` (needs the Create jar; a creative motor drives lifts both ways and stops them), and `tests/lift.txt`
  with no Create loaded.
- Not done: stress cost for the adapter, a turning animation, goggle readout.

## 0.9.1

- **Grapple Hook** (iron, rope, stick): right-click toward a block up to 24 away (`grappleReach`); it pays rope out
  from there, like rope over a ledge or down a wall, up to 40 (`grappleMaxRope`) from the rope in your pack. 64 uses.
- **Zip Handle** (3 iron, 2 rope): hold it beside a rope line that slopes down and right-click; you ride to the low end
  at `zipSpeed` 10 blocks a second. Sneak to let go. Flat lines refuse. Rope or treated rope lines, not chain.
- Tests: `tests/grapple_zip.txt` (ledge of 15: 15 rope placed; zip rides to the low end; a flat line is refused).
- Not built: Create winch adapter.

## 0.9.0 (partial B5: treated rope only)

- **Treated Rope:** 4 rope and a honeycomb make 4. A rope line (sneak + right-click two blocks) made of it holds
  40 blocks instead of 24 (`tethers.treatedRopeHolds`). Not placeable as a hanging rope. Test: `tests/tether_treated.txt`
  (same deck: 55% and 48% load with treated rope, 92% and 79% with plain).
- Not yet built from B5: grapple hook, zip line, winch adapter.

## 0.8.3
- Hint pop-ups (the Field Guide tip on world open, and the others) no longer run off the left edge of the screen: long
  tips now wrap onto several lines inside a normal-width box.

## 0.8.2
- The Field Guide no longer has a key by default, so J is free (the Backwoods journal uses it and has a Field Guide
  button). Bind one under Controls, "Ted's Structural Physics", if you want it back.

## 0.8.1
- Floating ignores the thin film of spreading water some pools have on top (cenotes especially): a carriage floats in
  the real top layer of water, and that film no longer counts as "under water", so cranking up from afloat lifts it
  normally instead of popping it up a block. Only water at least half a block deep counts.
- When a carriage settles afloat it wipes that film off its deck, so the deck is dry and level with the water.

## 0.8.0
- Carriages float. Lowered into water, a carriage stops with its floor in the top layer of water: a raft you can swim
  up to and climb onto. Cranking down again says it won't go any lower.
- A carriage that's under water rises to the surface when you crank it up, then stops; crank again to lift it out.
- Cranks, pulleys and baskets no longer get washed away by water (a sunk crank used to pop off and float away).
- Rope paid out into water is waterlogged, and carriage blocks set down in water (fences, slabs...) are waterlogged.
- Config: `[lift] floatOnWater` (on).

## 0.7.9
- Lifts hanging from a bridge: the carriage no longer swallows the bridge deck it touches (a basket in a notch, or
  railings next to the deck). Above the basket's level only what stands on the carriage rides along.
- A pulley on a bridge no longer makes the whole bridge show (and count as) "no stress": only the hanging carriage is
  held by the rope; the bridge is judged as usual.
- Fallen trunks: right-click a trunk that's lying still with a block, rope or lift part to build on it. It settles into
  place as ordinary logs, turned square to the world, so torches, pulleys and baskets stand the right way up. (It has to
  lie within about 18 degrees of square; settled logs count as solid ground.)
- Rope and chain tethers: sneak + right-click a block holding rope or chain, then sneak + right-click a second block.
  It takes one item per block of length; while aiming, a line under the crosshair says how much you need and have.
  A tether holds its span up from the other end, up to 24 blocks for rope and 96 for chain (config), then snaps.
  In stress view tethers are tinted green to red by load. Sneak + right-click an end with an empty hand to untie;
  breaking an end drops it.

## 0.7.8
- New [structures] settings: villages (vanilla and Terralith's fortified ones), woodland mansions, Terralith mage
  towers, trial chambers, ancient cities and ocean monuments never generate; within 1024 blocks of world spawn only
  mineshafts, strongholds and buried treasure do. Small ruins, outposts, huts and shipwrecks still appear farther out.
  All of it is in the config, and it only affects land generated from now on.

## 0.7.7
- Clicking the crank to stop: the lift hurries into the next whole block (at most about a fifth of a second), so it
  stops when you click instead of drifting on.

## 0.7.6
- Stopping a lift no longer sets off a burst of particles and a knock-back. (0.7.5 kept the moving copy over the new
  blocks for a moment; the overlap made Sable: Destructive fire an impact "shockwave".) The plain blocks are now sent
  to the client just before the moving copy is removed, in the same tick.
- A landing floor stays behind again, even one the mod didn't see you place.

## 0.7.5
- Crank wheel: the half you're pointing at lights up (green = up, orange = down), with "Up" or "Down" under the crosshair.
- Stopping a lift no longer makes the carriage blink: the moving copy stays a moment until the plain blocks are drawn.
- A resting carriage hangs from its rope: if the thing it was resting on is broken (a fence post, say), it stays put
  instead of another physics mod (Auto Sable Physics) dropping it. Riders are stood back on it.
- Swap parts in place: right-click a basket, pulley or crank with a different tier of the same part. Nothing else moves;
  you get the old part back.
- Blocks touching the carriage that the mod lost track of (say, put back after a fall) ride along again, as long as
  they look built (planks, fences...) rather than natural ground.
- Saving and quitting while riding sets the lift down with you on it first, so you load back in standing on it.
- Crash Assistant no longer pops up on every normal quit (Sable: Destructive's shutdown note is moved out of
  crash-reports/ into logs/sable-destructive/).

## 0.7.4
- Lifts: riders are set back down on the floor when the carriage stops, lands or reaches the top, so you no longer
  slide off, sink through the floor or get bumped off when you click to stop.
- A basket placed in the air comes with a floor block under it (oak planks, cobblestone or smooth stone by tier).
- Crank sits flush against the side of the basket, with a thinner shape.
- Rope can hang down into water (it becomes waterlogged), e.g. into a flooded cenote.
- Lift refusals (too heavy, out of rope, blocked, no pulley or basket) show in chat so the whole message wraps and fits.
- The rope item icon is the hanging twisted rope again.
- Crash Assistant no longer reports a "crash" on every quit (it was picking up Sable: Destructive's shutdown log).

## 0.7.3
- Crank wheel: click the top half to go up, the bottom half to go down, again to stop. No sneaking, and it works with
  anything in your hand (sneak-clicking while holding an item used to place the item instead).
- Cave-ins: a deep, rolling rumble for a couple of seconds and a cloud of dust that rolls out along the tunnel.
- Dirt tunnels: 20 seconds of warning (was 10) and 7 blocks of open ceiling (was 6).
- Rope: click the top of a ledge's edge block to drop rope over the edge in front of you. Rope tied to a side shows a
  knot, and only stays up while that block does.
- Rails: wooden rails 3.2 and wooden carts 4 blocks/s (20% slower); iron rails 9.6 (20% faster than vanilla).
  Darker stone rails; wooden rails redrawn as close-set ties so they don't look like ladders.

## 0.7.2
- Rope pays out 10 at a time (or what you carry) straight down to the bottom with each right-click, and can be tied to
  the side of a block, so you can drop it over a cliff edge or down a cenote.
- Look at a rope or pulley: it shows how long the rope is and how far it is to the bottom.
- Right-click a pulley with a basket to hook it on; hanging rope winds up and comes back to you.
- Cranks on a carriage always ride along.
- Everything is in its own "Ted's Structural Physics" creative tab.
- Shorter Field Guide entries (long ones ran off the screen in narrow windows); removed the Seasons entry (that mod
  isn't in the pack).
- New rope icon, pulley model with a proper wheel.

## 0.7.1
- The crank wheel goes on the side of the basket and rides along, so you can raise, lower and stop the lift from
  inside it, top or bottom. (A crank beside the pulley still works too.)

## 0.7.0: rope, lifts, rails
Each is its own module with an on/off switch (off also removes its recipes) and its own settings.
- **Rope:** grass and ferns drop plant fiber; fiber or string craft into rope; rope hangs, climbs like a vine, and
  extends downward when you right-click it with more rope.
- **Lifts:** pulleys, crank wheels and baskets in wood, stone and iron. Build a carriage onto a basket and crank it
  up and down. Pulley tier sets depth, crank tier speed, basket tier load. Carriages keep chest contents and carry
  riders, and go back to plain blocks whenever they stop.
- **Rails:** wooden and stone rails and carts, slower than iron.
- Field Guide entries for all three. Test commands under `/tedphysics m ...` (see tests/README.md).

## 0.6.0: dirt tunnels
- Dirt ceilings you dig out from under need props. Wood or stone in the ceiling, or a post or beam right under it,
  holds the dirt within 2 blocks. An open stretch over 6 blocks, or over 2 wide, dusts, creaks and crumbles for
  about 10 seconds (red in Stress View), then caves in 4 to 6 blocks out from its weak spot, stopping at props.
- Only ceilings exposed by player mining are watched; caves and cave-in rubble are left alone.
- New `[tunnels]` settings, a Field Guide entry ("Mind the Ceiling"), a hint toast, and Log Hook readout for ceilings.
- Test commands: `/tedphysics test tunnel <pos> <len> <width> <height> [dig|untracked]` and `tunnelcheck`.

## 0.5.4
- Limit on loose tree trunks (`maxLooseTrunks`, default 64) in loaded areas. Past it, the oldest trunks more than
  32 blocks from every player break into logs. Never one you're near or dragging. 0 = no limit.

## 0.5.3
- Felled trees now stay as logs by default (`breakIntoItems = false`). The canopy's saplings and sticks drop when it
  shatters at the final chop. Turn `breakIntoItems` back on to have settled trees break into items as before.

## 0.5.2
- Fixed trees occasionally "poofing" right after being cut: when a stray scrap (like leftover leaves) became a physics
  object a tick before the trunk, the scrap was taken for the tree and the real trunk was snapped off as a "branch".
  The tree is now always the piece with the most logs; a later, bigger piece takes over; only smaller pieces snap off.
- Log Hook drags down hills: when a tilted log's corners catch on an edge, it pivots further over the edge instead of
  getting stuck. Tested down 1-block terraces, a 45 degree slope and a hill of 2-block drops.
- Test server now also runs Auto Sable Physics and Sable: Destructive, like the real pack.

## 0.5.1
- Log Hook drags a log over another fallen log: other loose objects count as ground, so it rests on and pivots over them.
- Log Hook checks the object's real shape (branches included), so felled branching oaks drag without popping.
- A freshly felled tree can be hooked as soon as it has landed (not only after it finishes settling).
- Gentler hand-off when a tree catches early on something low.
- Test commands: `/tedphysics test victim <pos> <ticks>` (a still villager that reports damage and knockback).

## 0.5.0: tested on a headless server
Found and fixed with automated tests (about 40 trees, 8 span cases, 9 drag cases):
- Trees: no more launches on landing. The tree is held at the last position checked clear (not where the engine drifted
  it, partly sunk into the ground), and the engine's speed is set exactly rather than "cancelled", which fed back on itself.
- Trees: every corner of every log is checked, not just the middle, so branches can't sink into the ground.
- Trees: control waits a tick or two for the engine to finish setting up the new body (no jolt at the start).
- Trees: 2x2 trunks (dark oak, big spruce) fall only when the last base log is cut.
- Trees: a branch that comes loose as its own piece snaps off instead of tumbling.
- Trees land on earlier trunks and other physics objects instead of being pushed into them.
- Log Hook: the whole log's shape is checked before it's moved; it lifts over steps up to 2 blocks, slides off ledges
  (level until its middle passes the edge, then tips), stops at 3-block walls and trunks, breaks through leaves.
- Log Hook: holding still is done by placing it, not by cancelling speed (which could run away).
- Operator test commands: `/tedphysics test fell|span|log|drag|probe` (see tests/README.md).

## 0.4.2
- Leaves drift down off a falling tree's crown, with a burst when it lands (particles only).

## 0.4.1
- The canopy shatters at the final chop; only the trunk falls. (Leaves on a falling body were launching trees like
  cannons, and made big trees too large to fall.)
- If nothing turns a cut trunk into a physics object within a few ticks, this mod does it itself, so cut trees always fall.
- After landing, the trunk is held still for a moment, released with no speed, then speed-limited for a few seconds.
  Caught early on something low (a slope), it keeps tipping gently instead.
- Every physics body is woken before it's moved or changed (avoids Sable's "island should be awake" crash).

## 0.4.0: trees and the Log Hook rebuilt
- **Trees fall on a hinge.** A cut tree always falls, pivoting on the stump toward its biggest cut (the finishing chop counts).
  It swings like a real tree, slow then fast, under full control: no bouncing away, no getting propped up.
  Leaves in its path (its own or other trees') break. When a log hits something solid, the canopy shatters and the
  trunk lands with a thud. Trunks still stop on other trunks.
- **The Log Hook drags like a stick on a rope.** The hooked point follows you; the log trails behind in a line,
  resting on the ground. It's dragged up steps of up to 2 blocks, never rises over your head, and is never given
  any speed, so it can't be flung. Its leaves come off when hooked, and leaves it's pulled into break.
  Hooked near the middle it's slower and swings into line behind you.

## 0.3.9
- The object you're dragging with the Log Hook can no longer hurt you (it swings around behind you).
- A single physics impact does at most 7 hearts of damage.

## 0.3.8
- Log Hook aims at whatever block of a loose object your crosshair is on (within 6 blocks), so long trunks and leaning logs can be hooked from either end.
- A dragged log breaks neighboring trees' leaves it pushes into, including when it's hung up and not moving.
- Crash avoidance: never reshapes or nudges a resting physics body (Sable's engine can crash with "island should be awake").

## 0.3.7
- Falling trees no longer hang up in neighboring canopies: leaves they push into break, and their own leaves snap off on solid blocks.
- Log Hook: fixed the runaway loop when standing on or against the hooked log (it would float, fling, or pin you). The log now holds still until you step clear.
- Log Hook: the rope can't lift the log, hops over steps are smaller and at most every 2 seconds, and the rope slips off (with a snap sound) if the log is wedged and you keep pulling.
- Tighter speed and spin limits on anything on a rope; gentler knockback from impacts; lower cap on player launches.

## 0.3.6
- Notch wedge grows live while you chop, replacing vanilla's crack overlay on trunk logs.
- Log Hook rope halved to about 1.5 blocks and no longer stretches. Walk at about 60% speed while dragging (was about 20%).
- Speed limits on physics objects and players, to stop wild launches.

## 0.3.5
- Notch cuts stick on any trunk log with two logs above it, not just the bottom one.
- Cuts are drawn as a growing dark wedge with grain lines; it pulses red when one chop is left.
- Heatmap shows notched logs from green to red.
- Felled trees no longer jump toward the player; new physics objects can't hurt anyone for their first second.

## 0.3.4
- Log Hook reworked: hold right-click to drag, a tether behind you, hops over steps, leaves snap off, brush gets flattened.

## 0.3.3
- Three felling modes (Vanilla / Fall Away / Lumberjack) with a Config button in the Mods menu.
- Lumberjack notching: partial cuts are kept, and the notch decides the fall direction.

## 0.3.2 and earlier
- Span limits, stress indicators and heatmap, stairs as braces, tree tipping and breakup,
  impact damage, Field Guide (J), hint toasts, Log Hook.
- Span limits doubled after playtesting (multiplier 0.6 → 1.2).
- Natural support must be a solid block (leaves no longer hold up builds).

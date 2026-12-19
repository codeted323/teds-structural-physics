package com.ted.physics;

import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.List;

public final class Config {
    public static final ModConfigSpec COMMON_SPEC;
    public static final ModConfigSpec.BooleanValue SPAN_ENABLED;
    public static final ModConfigSpec.DoubleValue SPAN_MULTIPLIER;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> SPAN_OVERRIDES;
    public static final ModConfigSpec.IntValue MAX_COMPONENT_BLOCKS;
    public static final ModConfigSpec.BooleanValue COLLAPSE_WHOLE_SPAN;
    public static final ModConfigSpec.IntValue HANGING_COST;
    public static final ModConfigSpec.BooleanValue IMPACT_DAMAGE;
    public static final ModConfigSpec.DoubleValue IMPACT_MIN_SPEED;
    public static final ModConfigSpec.DoubleValue IMPACT_DAMAGE_MULT;
    public enum FellingMode { VANILLA, FALL_AWAY, LUMBERJACK }
    public static final ModConfigSpec.EnumValue<FellingMode> FELLING_MODE;
    public static final ModConfigSpec.DoubleValue TREE_TIP_STRENGTH;
    public static final ModConfigSpec.BooleanValue TREE_BREAKUP;
    public static final ModConfigSpec.IntValue MAX_LOOSE_TRUNKS;
    public static final ModConfigSpec.IntValue TREE_SETTLE_SECONDS;
    public static final ModConfigSpec.BooleanValue TRUNK_SETTLE;
    public static final ModConfigSpec.IntValue TREE_MAX_SECONDS;

    public static final ModConfigSpec.BooleanValue ROOF_ENABLED;
    public static final ModConfigSpec.ConfigValue<List<? extends String>> ROOF_SOIL;
    public static final ModConfigSpec.IntValue ROOF_MAX_OPEN;
    public static final ModConfigSpec.IntValue ROOF_MAX_WIDTH;
    public static final ModConfigSpec.IntValue ROOF_SUPPORT_REACH;
    public static final ModConfigSpec.IntValue ROOF_WARNING_SECONDS;
    public static final ModConfigSpec.IntValue ROOF_COLLAPSE_MIN;
    public static final ModConfigSpec.IntValue ROOF_COLLAPSE_MAX;
    public static final ModConfigSpec.BooleanValue ROOF_CREATIVE;

    public static final ModConfigSpec.BooleanValue ROPE_ENABLED;
    public static final ModConfigSpec.DoubleValue FIBER_CHANCE;
    public static final ModConfigSpec.BooleanValue LIFT_ENABLED;
    public static final ModConfigSpec.BooleanValue LIFT_FLOAT;
    public static final ModConfigSpec.BooleanValue WINCH_ENABLED, WINCH_REVERSE;
    public static final ModConfigSpec.DoubleValue WINCH_MIN_RPM, WINCH_FULL_RPM;
    public static final ModConfigSpec.IntValue[] PULLEY_DEPTH = new ModConfigSpec.IntValue[3];
    public static final ModConfigSpec.DoubleValue[] CRANK_SPEED = new ModConfigSpec.DoubleValue[3];
    public static final ModConfigSpec.IntValue[] BASKET_CAPACITY = new ModConfigSpec.IntValue[3];
    public static final ModConfigSpec.BooleanValue RAILS_ENABLED;
    public static final ModConfigSpec.DoubleValue WOODEN_RAIL_SPEED;
    public static final ModConfigSpec.DoubleValue IRON_RAIL_SPEED;
    public static final ModConfigSpec.BooleanValue STRUCTURES_ENABLED;
    public static final ModConfigSpec.BooleanValue TETHERS_ENABLED;
    public static final ModConfigSpec.IntValue ROPE_HOLDS, TREATED_HOLDS, GRAPPLE_REACH, GRAPPLE_MAX_ROPE;
    public static final ModConfigSpec.BooleanValue GRAPPLE_ENABLED, ZIP_ENABLED;
    public static final ModConfigSpec.DoubleValue ZIP_SPEED, ZIP_GRAB;
    public static final ModConfigSpec.IntValue CHAIN_HOLDS;
    public static final ModConfigSpec.IntValue TETHER_MAX_LENGTH;
    public static final ModConfigSpec.IntValue STRUCTURE_SPAWN_RADIUS;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> STRUCTURES_NEVER;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> STRUCTURES_NEAR_SPAWN;
    public static final ModConfigSpec.DoubleValue STONE_RAIL_SPEED;
    public static final ModConfigSpec.DoubleValue WOODEN_CART_SPEED;
    public static final ModConfigSpec.DoubleValue STONE_CART_SPEED;

    public static final ModConfigSpec CLIENT_SPEC;
    public static final ModConfigSpec.IntValue INDICATOR_LEVEL;
    public static final ModConfigSpec.IntValue INDICATOR_RANGE;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.push("span");
        SPAN_ENABLED = b.comment("Player-placed blocks have span limits and snap when overextended.")
                .define("enabled", true);
        SPAN_MULTIPLIER = b.comment("Multiplies every material's span limit. 2.0 = everything spans twice as far.")
                .defineInRange("limitMultiplier", 1.2, 0.25, 10.0);
        SPAN_OVERRIDES = b.comment("Per-block span limits, e.g. \"minecraft:oak_planks=8\" or \"create:metal_girder=20\".")
                .defineListAllowEmpty("overrides", List.of(), () -> "minecraft:stone=6", o -> o instanceof String s && s.contains("="));
        MAX_COMPONENT_BLOCKS = b.comment("Largest connected build checked at once (performance cap).")
                .defineInRange("maxComponentBlocks", 8000, 256, 100000);
        COLLAPSE_WHOLE_SPAN = b.comment("true: an overloaded span breaks at its last vertical support and the whole overhang falls as one piece.",
                        "false: only the blocks past their limit fall.")
                .define("collapseWholeSpan", true);
        HANGING_COST = b.comment("Strain added for each block hanging straight down from something (sideways reach adds 1).")
                .defineInRange("hangingCost", 2, 1, 10);
        b.pop();
        b.push("impacts");
        IMPACT_DAMAGE = b.comment("Moving physics objects (falling trees, collapsing builds) hurt players and mobs they hit.")
                .define("enabled", true);
        IMPACT_MIN_SPEED = b.comment("Hit speed (blocks per second) below which nothing gets hurt.")
                .defineInRange("minSpeed", 4.0, 0.5, 50.0);
        IMPACT_DAMAGE_MULT = b.comment("Damage per block-per-second above minSpeed (2 = one heart).")
                .defineInRange("damagePerSpeed", 2.0, 0.0, 20.0);
        b.pop();
        b.push("trees");
        FELLING_MODE = b.comment("How trees fall when you chop the base.",
                        "VANILLA: this mod leaves trees alone.",
                        "FALL_AWAY: trees tip over away from you.",
                        "LUMBERJACK: stop chopping partway and the cut stays. The tree falls toward the side cut most",
                        "  (notch one side, finish from the other). Cut from one side only and it falls toward you.")
                .defineEnum("fellingMode", FellingMode.LUMBERJACK);
        TREE_TIP_STRENGTH = b.comment("How hard felled trees are pushed over.")
                .defineInRange("tipStrength", 1.0, 0.0, 5.0);
        TREE_BREAKUP = b.comment("After a felled tree stops moving, it breaks into item drops. Off: the trunk stays as a",
                        "log you can drag around (the canopy's saplings and sticks drop when it shatters).")
                .define("breakIntoItems", false);
        MAX_LOOSE_TRUNKS = b.comment("Most loose tree trunks kept in loaded areas. Past this, the oldest ones more than",
                        "32 blocks from every player break into items. 0 = no limit.")
                .defineInRange("maxLooseTrunks", 64, 0, 10000);
        TRUNK_SETTLE = b.comment("Right-click a fallen trunk that's lying still with a block (or rope, pulley...) to build on it: it settles",
                        "into place as ordinary logs, turned square to the world, so what you build on it stands the right way up.",
                        "It has to be lying within about 18 degrees of square. Once settled it can't be dragged with the log hook.")
                .define("settleToBuild", true);
        TREE_SETTLE_SECONDS = b.comment("Seconds a fallen tree must lie still before breaking into items.")
                .defineInRange("settleSeconds", 15, 0, 300);
        TREE_MAX_SECONDS = b.comment("Break the tree into items after this many seconds even if it is still moving.")
                .defineInRange("maxSeconds", 90, 5, 600);
        b.pop();
        b.push("tunnels");
        ROOF_ENABLED = b.comment("Dirt ceilings that players dig out from under need propping, or they cave in.",
                        "Only ceilings exposed by player digging count; caves and the surface are left alone.")
                .define("enabled", true);
        ROOF_SOIL = b.comment("Blocks that make a soft ceiling. \"#\" means a block tag. Sand and gravel already fall on their own.")
                .defineListAllowEmpty("soilBlocks", List.of("#minecraft:dirt", "minecraft:clay", "minecraft:dirt_path", "minecraft:farmland"),
                        () -> "minecraft:dirt", o -> o instanceof String);
        ROOF_MAX_OPEN = b.comment("Most dirt-ceiling blocks allowed in one open (unpropped) stretch.",
                        "7 = about 7 blocks of 1-wide tunnel, or 3 blocks of 2-wide, between props.")
                .defineInRange("maxOpenCeiling", 7, 1, 256);
        ROOF_MAX_WIDTH = b.comment("Widest unpropped dirt ceiling, in blocks.")
                .defineInRange("maxOpenWidth", 2, 1, 16);
        ROOF_SUPPORT_REACH = b.comment("How far (blocks) a prop holds up the dirt ceiling around it. A prop is any wood, stone",
                        "or other non-dirt block in the ceiling layer, or a post or beam right under that layer.")
                .defineInRange("propReach", 2, 1, 8);
        ROOF_WARNING_SECONDS = b.comment("About how long a failing ceiling dusts and creaks before it caves in.")
                .defineInRange("warningSeconds", 20, 1, 120);
        ROOF_COLLAPSE_MIN = b.comment("Smallest cave-in, in blocks out from the weak spot along the tunnel.")
                .defineInRange("caveInMinRadius", 4, 1, 16);
        ROOF_COLLAPSE_MAX = b.comment("Largest cave-in, in blocks out from the weak spot along the tunnel.")
                .defineInRange("caveInMaxRadius", 6, 1, 16);
        ROOF_CREATIVE = b.comment("Also watch ceilings dug out in creative mode.")
                .define("creativeDigs", false);
        b.pop();
        b.push("rope");
        ROPE_ENABLED = b.comment("Grass drops plant fiber; fiber and string craft into rope you can hang and climb.",
                        "Off: no fiber drops and no rope recipes (rope you already have still works). Restart to change recipes.")
                .define("enabled", true);
        FIBER_CHANCE = b.comment("Chance that breaking grass or a fern by hand drops plant fiber.")
                .defineInRange("fiberChance", 0.35, 0.0, 1.0);
        b.pop();
        b.push("lift");
        LIFT_ENABLED = b.comment("Pulleys, cranks and baskets: build a carriage on a basket and crank it up and down a rope.",
                        "Pulley tier = how deep, crank tier = how fast, basket tier = how many blocks it carries. Needs rope on.")
                .define("enabled", true);
        LIFT_FLOAT = b.comment("A carriage lowered into water floats: it stops with its floor in the top layer of water, so you can",
                        "climb onto it from the water. One that's under water rises to the surface when you crank it up.")
                .define("floatOnWater", true);
        String[] tn = {"wooden", "stone", "iron"};
        int[] depth = {24, 64, 192};
        double[] speed = {1.5, 2.5, 4.0};
        int[] cap = {16, 48, 128};
        for (int i = 0; i < 3; i++) {
            PULLEY_DEPTH[i] = b.comment("Most rope a " + tn[i] + " pulley pays out (blocks deep).")
                    .defineInRange(tn[i] + "PulleyDepth", depth[i], 1, 1024);
        }
        for (int i = 0; i < 3; i++) {
            CRANK_SPEED[i] = b.comment("How fast a " + tn[i] + " crank moves the lift (blocks per second).")
                    .defineInRange(tn[i] + "CrankSpeed", speed[i], 0.1, 20.0);
        }
        for (int i = 0; i < 3; i++) {
            BASKET_CAPACITY[i] = b.comment("Most blocks a " + tn[i] + " basket carries (the basket and everything built onto it).")
                    .defineInRange(tn[i] + "BasketCapacity", cap[i], 1, 4096);
        }
        b.pop();
        b.push("rails");
        RAILS_ENABLED = b.comment("Wooden and stone rails and carts: cheap, and slower than iron.",
                        "Off: they run at vanilla speed and their recipes go away (restart to change recipes).")
                .define("enabled", true);
        WOODEN_RAIL_SPEED = b.comment("Top speed on wooden rails, blocks per second.")
                .defineInRange("woodenRailSpeed", 3.2, 0.5, 8.0);
        IRON_RAIL_SPEED = b.comment("Top speed on vanilla iron rails (and powered, detector, activator rails), blocks per second.",
                        "Vanilla is 8. Much above 10 and carts start flying off corners.")
                .defineInRange("ironRailSpeed", 9.6, 1.0, 12.0);
        STONE_RAIL_SPEED = b.comment("Top speed on stone rails, blocks per second.")
                .defineInRange("stoneRailSpeed", 6.0, 0.5, 8.0);
        WOODEN_CART_SPEED = b.comment("Top speed of a wooden cart on any rail, blocks per second (iron minecart: 8).")
                .defineInRange("woodenCartSpeed", 4.0, 0.5, 12.0);
        STONE_CART_SPEED = b.comment("Top speed of a stone cart on any rail, blocks per second.")
                .defineInRange("stoneCartSpeed", 6.5, 0.5, 12.0);
        b.pop();

        b.comment("Ropes and chains strung between two blocks to hold up a span: sneak + right-click the first block",
                "holding rope or chain, then sneak + right-click the second. Sneak + right-click an end with an empty hand to untie.").push("tethers");
        TETHERS_ENABLED = b.comment("Allow tying spans up with rope and chain.").define("enabled", true);
        ROPE_HOLDS = b.comment("How many blocks a rope can hold up before it snaps.")
                .defineInRange("ropeHolds", 24, 1, 10000);
        CHAIN_HOLDS = b.comment("How many blocks a chain can hold up before it snaps.")
                .defineInRange("chainHolds", 96, 1, 10000);
        WINCH_ENABLED = b.comment("The winch adapter (needs Create): a spinning Create shaft into it turns the crank beside it, so a lift runs on its own.")
                .define("winchEnabled", true);
        WINCH_REVERSE = b.comment("Swap which way of spinning raises the lift.").define("winchReverse", false);
        WINCH_MIN_RPM = b.comment("The adapter ignores a shaft turning slower than this (rpm).").defineInRange("winchMinRpm", 4.0, 0.0, 256.0);
        WINCH_FULL_RPM = b.comment("At this shaft speed (rpm) or faster the lift moves at the crank's own speed; slower turns it slower.")
                .defineInRange("winchFullRpm", 64.0, 1.0, 256.0);
        GRAPPLE_ENABLED = b.comment("The grapple hook: throw it at a block and it pays rope out from there.").define("grappleEnabled", true);
        GRAPPLE_REACH = b.comment("How far the grapple hook can throw, in blocks.").defineInRange("grappleReach", 24, 4, 64);
        GRAPPLE_MAX_ROPE = b.comment("Most rope one throw pays out.").defineInRange("grappleMaxRope", 40, 10, 128);
        ZIP_ENABLED = b.comment("The zip handle: ride a rope line downhill.").define("zipEnabled", true);
        ZIP_SPEED = b.comment("Zip line speed, blocks per second.").defineInRange("zipSpeed", 10.0, 2.0, 30.0);
        ZIP_GRAB = b.comment("How close to a rope line you must be (blocks) to grab it with the handle.").defineInRange("zipGrab", 3.0, 1.0, 6.0);
        TREATED_HOLDS = b.comment("How many blocks a treated (waxed) rope can hold up before it snaps.")
                .defineInRange("treatedRopeHolds", 40, 1, 10000);
        TETHER_MAX_LENGTH = b.comment("Longest rope or chain you can string, in blocks (it also takes that many items).")
                .defineInRange("maxLength", 48, 2, 256);
        b.pop();

        b.comment("Which generated structures appear, and where. Only affects land generated from now on:",
                "places you've already explored keep what they have.",
                "Names are structure ids; a * at the end matches the start (\"minecraft:village_*\" is every village).",
                "/locate may still point at a spot where a turned-off structure would have been.").push("structures");
        STRUCTURES_ENABLED = b.comment("Apply the rules below.").define("enabled", true);
        STRUCTURE_SPAWN_RADIUS = b.comment("Around world spawn (blocks), only the structures in nearSpawn generate. 0 = no clear zone.")
                .defineInRange("spawnClearRadius", 1024, 0, 100000);
        STRUCTURES_NEVER = b.comment("Never generate these anywhere: villages, big castles and loot-heavy structures.")
                .defineListAllowEmpty("never", java.util.List.of(
                        "minecraft:village_*", "terralith:fortified_*", "minecraft:mansion", "terralith:mage_*",
                        "minecraft:trial_chambers", "minecraft:ancient_city", "minecraft:monument"),
                        () -> "minecraft:", o -> o instanceof String);
        STRUCTURES_NEAR_SPAWN = b.comment("The only structures allowed inside the clear zone (everything not in 'never' is fine outside it).",
                        "Nether and End structures are listed so the zone doesn't touch those dimensions.")
                .defineListAllowEmpty("nearSpawn", java.util.List.of(
                        "minecraft:mineshaft*", "bettermineshafts:*", "minecraft:stronghold", "minecraft:buried_treasure",
                        "minecraft:fortress", "minecraft:bastion_remnant", "minecraft:nether_fossil", "minecraft:ruined_portal_nether",
                        "minecraft:end_city"),
                        () -> "minecraft:", o -> o instanceof String);
        b.pop();
        COMMON_SPEC = b.build();

        ModConfigSpec.Builder c = new ModConfigSpec.Builder();
        INDICATOR_LEVEL = c.comment("Stress indicators. 0 = none, 1 = creaks, cracks, dust and smoke (default), 2 = also start with the heatmap on.",
                        "Press the Stress View key (H by default) to toggle the green/yellow/red heatmap any time.")
                .defineInRange("indicatorLevel", 1, 0, 2);
        INDICATOR_RANGE = c.comment("How far away (blocks) stress effects and the heatmap are shown.")
                .defineInRange("range", 48, 8, 128);
        CLIENT_SPEC = c.build();
    }

    private Config() {}
}

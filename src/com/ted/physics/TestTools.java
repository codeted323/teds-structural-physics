package com.ted.physics;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.blocks.BlockStateArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Test commands for running the mod on a headless server without a player. Every result line starts with
 * "TEDTEST" so it's easy to pull out of the log.
 *
 *   /tedphysics test fell <log pos> <north|south|east|west>   notch that side, finish from the back, cut it
 *   /tedphysics test span <pos> <length> <block>               3-high pillar + overhanging beam, as if player-built
 *   /tedphysics test probe <label> <ticks>                     record every physics object for a while
 */
public final class TestTools {
    private TestTools() {}

    /** Per physics object: where it started and ended, and the worst speeds it hit. */
    static final class Track {
        Vector3d start, end;
        double maxSpeed, maxUp, maxSpin;
        int ticks;
    }

    static final class Probe {
        final String label;
        final long until;
        final Map<SubLevel, Track> tracks = new IdentityHashMap<>();
        final Vector3d expectDir; // for felling: which way the tree should land (may be null)
        final BlockPos origin;
        Probe(String label, long until, Vector3d expectDir, BlockPos origin) {
            this.label = label; this.until = until; this.expectDir = expectDir; this.origin = origin;
        }
    }

    private static final List<Probe> PROBES = new ArrayList<>();

    public static boolean active() { return !PROBES.isEmpty(); }

    public static void log(String msg) { TedPhysics.LOG.info("TEDTEST " + msg); }

    public static void register(CommandDispatcher<CommandSourceStack> d, net.minecraft.commands.CommandBuildContext ctx) {
        d.register(Commands.literal("tedphysics").requires(s -> s.hasPermission(2))
                .then(Commands.literal("test")
                        .then(Commands.literal("fell")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("dir", StringArgumentType.word())
                                                .executes(c -> fell(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                        StringArgumentType.getString(c, "dir"))))))
                        .then(Commands.literal("span")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("length", IntegerArgumentType.integer(1, 40))
                                                .then(Commands.argument("block", BlockStateArgument.block(ctx))
                                                        .executes(c -> span(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                                IntegerArgumentType.getInteger(c, "length"),
                                                                BlockStateArgument.getBlock(c, "block").getState()))))))
                        .then(Commands.literal("probe")
                                .then(Commands.argument("label", StringArgumentType.word())
                                        .then(Commands.argument("ticks", IntegerArgumentType.integer(1, 2400))
                                                .executes(c -> {
                                                    ServerLevel l = c.getSource().getLevel();
                                                    PROBES.add(new Probe(StringArgumentType.getString(c, "label"),
                                                            l.getGameTime() + IntegerArgumentType.getInteger(c, "ticks"), null, null));
                                                    return 1;
                                                }))))));
    }

    private static int fell(CommandSourceStack src, BlockPos pos, String dirName) {
        ServerLevel level = src.getLevel();
        Direction dir = Direction.byName(dirName);
        if (dir == null || !dir.getAxis().isHorizontal()) { src.sendFailure(Component.literal("dir must be north/south/east/west")); return 0; }
        BlockState state = level.getBlockState(pos);
        if (!Notches.isTrunkBase(level, pos, state)) {
            log("fell " + pos.toShortString() + " FAIL not a notchable trunk log (" + state + ")");
            return 0;
        }
        // Notch the fall side deep, then finish from the opposite side (standing there, facing the tree).
        Notches.testCut(level, pos, dir, 0.6f);
        FakePlayer fp = FakePlayerFactory.getMinecraft(level);
        BlockPos stand = pos.relative(dir.getOpposite(), 2);
        fp.moveTo(stand.getX() + 0.5, pos.getY(), stand.getZ() + 0.5, dir.toYRot(), 0);
        PROBES.add(new Probe("fell-" + dirName + "@" + pos.toShortString(), level.getGameTime() + 400,
                new Vector3d(dir.getStepX(), 0, dir.getStepZ()), pos));
        boolean broke = fp.gameMode.destroyBlock(pos);
        log("fell " + pos.toShortString() + " cut toward " + dirName + " broke=" + broke);
        return 1;
    }

    private static int span(CommandSourceStack src, BlockPos pos, int length, BlockState block) {
        ServerLevel level = src.getLevel();
        PlacedBlocks placed = PlacedBlocks.get(level);
        List<BlockPos> beam = new ArrayList<>();
        for (int y = 0; y < 3; y++) {
            BlockPos p = pos.above(y);
            level.setBlock(p, block, 3);
            placed.add(p);
        }
        BlockPos top = pos.above(2);
        for (int i = 1; i <= length; i++) {
            BlockPos p = top.east(i);
            level.setBlock(p, block, 3);
            placed.add(p);
            beam.add(p);
            StressEngine.markDirty(level, p);
        }
        PROBES.add(new Probe("span-" + length + "x" + block.getBlock().getName().getString().replace(' ', '_'),
                level.getGameTime() + 200, null, top));
        log("span built at " + pos.toShortString() + " length " + length + " of " + block);
        return 1;
    }

    /** Called every server tick. */
    public static void tick(ServerLevel level) {
        if (PROBES.isEmpty()) return;
        long now = level.getGameTime();
        List<SubLevel> subs;
        try {
            SubLevelContainer c = SubLevelContainer.getContainer(level);
            subs = c == null ? List.of() : new ArrayList<>(c.getAllSubLevels());
        } catch (Throwable t) { subs = List.of(); }
        for (Probe pr : new ArrayList<>(PROBES)) {
            for (SubLevel s : subs) {
                if (!(s instanceof ServerSubLevel sub) || s.isRemoved()) continue;
                Vector3dc p = sub.logicalPose().position();
                if (pr.origin != null && p.distance(pr.origin.getX(), pr.origin.getY(), pr.origin.getZ()) > 40) continue;
                Track t = pr.tracks.computeIfAbsent(s, k -> new Track());
                if (t.start == null) t.start = new Vector3d(p);
                t.end = new Vector3d(p);
                Vector3dc v = sub.latestLinearVelocity, w = sub.latestAngularVelocity;
                t.maxSpeed = Math.max(t.maxSpeed, v.length());
                t.maxUp = Math.max(t.maxUp, v.y());
                t.maxSpin = Math.max(t.maxSpin, w.length());
                t.ticks++;
            }
            if (now >= pr.until) {
                PROBES.remove(pr);
                report(level, pr);
            }
        }
    }

    private static void report(ServerLevel level, Probe pr) {
        log(pr.label + " RESULT objects=" + pr.tracks.size());
        int i = 0;
        for (Track t : pr.tracks.values()) {
            Vector3d move = new Vector3d(t.end).sub(t.start);
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("%s obj%d ticks=%d start=(%.1f,%.1f,%.1f) end=(%.1f,%.1f,%.1f) maxSpeed=%.1f maxUp=%.1f maxSpin=%.2f",
                    pr.label, i++, t.ticks, t.start.x, t.start.y, t.start.z, t.end.x, t.end.y, t.end.z, t.maxSpeed, t.maxUp, t.maxSpin));
            List<String> problems = new ArrayList<>();
            if (t.maxUp > 9.5) problems.add("LAUNCHED");
            if (t.maxSpeed > 25) problems.add("TOO_FAST");
            if (t.maxSpin > 4.5) problems.add("SPINNING");
            if (pr.expectDir != null && pr.origin != null) {
                double dx = t.end.x - (pr.origin.getX() + 0.5), dz = t.end.z - (pr.origin.getZ() + 0.5);
                double along = dx * pr.expectDir.x + dz * pr.expectDir.z;
                double h = Math.sqrt(dx * dx + dz * dz);
                sb.append(String.format(" landedAlong=%.1f fromStump=%.1f", along, h));
                if (h < 1.5) problems.add("DID_NOT_FALL");
                else if (along < h * 0.7) problems.add("WRONG_DIRECTION");
            }
            sb.append(problems.isEmpty() ? " OK" : " PROBLEM " + String.join(",", problems));
            log(sb.toString());
        }
        if (pr.tracks.isEmpty() && pr.expectDir != null) log(pr.label + " PROBLEM no physics object appeared (tree never fell)");
    }
}

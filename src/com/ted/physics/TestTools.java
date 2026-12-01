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
        double maxSpeed, maxUp, maxSpin, peakSpeed;
        int ticks;
        long firstTick, peakAt;
    }

    static final class Probe {
        final String label;
        final long until;
        final Map<SubLevel, Track> tracks = new IdentityHashMap<>();
        final Vector3d expectDir; // for felling: which way the tree should land (may be null)
        final BlockPos origin;
        SubLevel only; // follow just this object
        Probe(String label, long until, Vector3d expectDir, BlockPos origin) {
            this.label = label; this.until = until; this.expectDir = expectDir; this.origin = origin;
        }
    }

    private static final List<Probe> PROBES = new ArrayList<>();

    /** A stand-in player walking away with a hooked log. */
    static final class Drag {
        final String label; final FakePlayer fp; final double dx, dz; int ticksLeft; final int total;
        final Vector3d startPlayer; Vector3d startHook; boolean hooked; int releasedAt = -1; double maxGap;
        Drag(String label, FakePlayer fp, double dx, double dz, int ticks) {
            this.label = label; this.fp = fp; this.dx = dx; this.dz = dz; this.ticksLeft = ticks; this.total = ticks;
            this.startPlayer = new Vector3d(fp.getX(), fp.getY(), fp.getZ());
        }
    }
    private static final List<Drag> DRAGS = new ArrayList<>();
    private static int fakeCount = 0;

    public static boolean active() { return !PROBES.isEmpty(); }
    public static boolean hookDebug = false;

    public static void log(String msg) { TedPhysics.LOG.info("TEDTEST " + msg); }

    public static void register(CommandDispatcher<CommandSourceStack> d, net.minecraft.commands.CommandBuildContext ctx) {
        d.register(Commands.literal("tedphysics").requires(s -> s.hasPermission(2))
                .then(ModuleTests.commands(ctx))
                .then(Commands.literal("test")
                        .then(Commands.literal("fell")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("dir", StringArgumentType.word())
                                                .executes(c -> fell(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                        StringArgumentType.getString(c, "dir"), false))
                                                .then(Commands.literal("scrap")
                                                        .executes(c -> fell(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                                StringArgumentType.getString(c, "dir"), true))))))
                        .then(Commands.literal("span")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("length", IntegerArgumentType.integer(1, 40))
                                                .then(Commands.argument("block", BlockStateArgument.block(ctx))
                                                        .executes(c -> span(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                                IntegerArgumentType.getInteger(c, "length"),
                                                                BlockStateArgument.getBlock(c, "block").getState()))))))
                        .then(Commands.literal("log")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("length", IntegerArgumentType.integer(1, 20))
                                                .executes(c -> makeLog(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                        IntegerArgumentType.getInteger(c, "length"))))))
                        .then(Commands.literal("drag")
                                .then(Commands.argument("label", StringArgumentType.word())
                                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                                .then(Commands.argument("dir", StringArgumentType.word())
                                                        .then(Commands.argument("ticks", IntegerArgumentType.integer(1, 1200))
                                                                .executes(c -> drag(c.getSource(), StringArgumentType.getString(c, "label"),
                                                                        BlockPosArgument.getLoadedBlockPos(c, "from"),
                                                                        StringArgumentType.getString(c, "dir"),
                                                                        IntegerArgumentType.getInteger(c, "ticks"))))))))
                        .then(Commands.literal("victim")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("ticks", IntegerArgumentType.integer(1, 1200))
                                                .executes(c -> victim(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                        IntegerArgumentType.getInteger(c, "ticks"))))))
                        .then(Commands.literal("tunnel")
                                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                        .then(Commands.argument("length", IntegerArgumentType.integer(1, 40))
                                                .then(Commands.argument("width", IntegerArgumentType.integer(1, 9))
                                                        .then(Commands.argument("height", IntegerArgumentType.integer(1, 4))
                                                                .executes(c -> tunnel(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                                        IntegerArgumentType.getInteger(c, "length"), IntegerArgumentType.getInteger(c, "width"),
                                                                        IntegerArgumentType.getInteger(c, "height"), true))
                                                                .then(Commands.literal("dig")
                                                                        .executes(c -> tunnelDig(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                                                IntegerArgumentType.getInteger(c, "length"), IntegerArgumentType.getInteger(c, "width"),
                                                                                IntegerArgumentType.getInteger(c, "height"))))
                                                                .then(Commands.literal("untracked")
                                                                        .executes(c -> tunnel(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                                                IntegerArgumentType.getInteger(c, "length"), IntegerArgumentType.getInteger(c, "width"),
                                                                                IntegerArgumentType.getInteger(c, "height"), false))))))))
                        .then(Commands.literal("tunnelcheck")
                                .then(Commands.argument("label", StringArgumentType.word())
                                        .then(Commands.argument("pos", BlockPosArgument.blockPos())
                                                .then(Commands.argument("length", IntegerArgumentType.integer(1, 40))
                                                        .then(Commands.argument("width", IntegerArgumentType.integer(1, 9))
                                                                .then(Commands.argument("height", IntegerArgumentType.integer(1, 4))
                                                                        .executes(c -> tunnelCheck(c.getSource(), StringArgumentType.getString(c, "label"),
                                                                                BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                                                IntegerArgumentType.getInteger(c, "length"), IntegerArgumentType.getInteger(c, "width"),
                                                                                IntegerArgumentType.getInteger(c, "height")))))))))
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

    /** A block of dirt with a tunnel dug into it along +x (open at the start), as if a player dug it. */
    private static int tunnel(CommandSourceStack src, BlockPos pos, int len, int width, int height, boolean tracked) {
        ServerLevel level = src.getLevel();
        var dirt = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        for (int x = 0; x < len + 3; x++)
            for (int y = 0; y < height + 3; y++)
                for (int z = -2; z < width + 2; z++)
                    level.setBlock(pos.offset(x, y, z), dirt, 2);
        for (int x = 0; x < len; x++)
            for (int y = 0; y < height; y++)
                for (int z = 0; z < width; z++)
                    level.setBlock(pos.offset(x, y, z), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 3);
        if (tracked) {
            for (int x = 0; x < len; x++)
                for (int z = 0; z < width; z++) SoilRoofs.onDug(level, null, pos.offset(x, height - 1, z));
        }
        log("tunnel " + pos.toShortString() + " len " + len + " width " + width + " height " + height + (tracked ? "" : " untracked"));
        return 1;
    }

    /** Same, but a stand-in survival player mines every block (goes through the normal block-break event). */
    private static int tunnelDig(CommandSourceStack src, BlockPos pos, int len, int width, int height) {
        ServerLevel level = src.getLevel();
        var dirt = net.minecraft.world.level.block.Blocks.DIRT.defaultBlockState();
        for (int x = 0; x < len + 3; x++)
            for (int y = 0; y < height + 3; y++)
                for (int z = -2; z < width + 2; z++)
                    level.setBlock(pos.offset(x, y, z), dirt, 2);
        FakePlayer fp = FakePlayerFactory.getMinecraft(level);
        fp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        int broke = 0;
        for (int x = 0; x < len; x++)
            for (int z = 0; z < width; z++)
                for (int y = height - 1; y >= 0; y--) {
                    BlockPos b = pos.offset(x, y, z);
                    fp.moveTo(b.getX() + 0.5, b.getY(), b.getZ() - 0.5, 0, 0);
                    if (fp.gameMode.destroyBlock(b)) broke++;
                }
        log("tunnel dug " + pos.toShortString() + " len " + len + " width " + width + " height " + height + " broke " + broke
                + " watched " + SoilRoofs.roofs(level).size());
        return 1;
    }

    private static int tunnelCheck(CommandSourceStack src, String label, BlockPos pos, int len, int width, int height) {
        ServerLevel level = src.getLevel();
        int air = 0, total = 0, roof = 0;
        for (int x = 0; x < len; x++)
            for (int z = 0; z < width; z++) {
                for (int y = 0; y < height; y++) {
                    total++;
                    if (!SoilRoofs.soil(level.getBlockState(pos.offset(x, y, z)))) air++;
                }
                if (!level.getBlockState(pos.offset(x, height, z)).isAir()) roof++;
            }
        int watched = 0;
        for (int x = 0; x < len; x++)
            for (int z = 0; z < width; z++) if (SoilRoofs.stressAt(level, pos.offset(x, height, z)) >= 0) watched++;
        boolean collapsed = air < total;
        log("tunnel " + label + " " + (collapsed ? "COLLAPSED" : "HELD") + " open " + air + "/" + total
                + " ceilingLeft " + roof + " watched " + watched);
        return 1;
    }

    private static int fell(CommandSourceStack src, BlockPos pos, String dirName, boolean scrap) {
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
        PROBES.add(new Probe("fell-" + dirName + "@" + pos.toShortString(), level.getGameTime() + 600,
                new Vector3d(dir.getStepX(), 0, dir.getStepZ()), pos));
        boolean broke = fp.gameMode.destroyBlock(pos);
        if (scrap) {
            // Like the other physics mod sometimes does: a stray clump of leaves becomes its own object first.
            BlockPos lp = pos.above(4).relative(dir.getClockWise(), 2);
            level.setBlock(lp, net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState(), 3);
            level.setBlock(lp.above(), net.minecraft.world.level.block.Blocks.OAK_LEAVES.defaultBlockState(), 3);
            try {
                dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(level, lp, List.of(lp, lp.above()),
                        new dev.ryanhcode.sable.companion.math.BoundingBox3i(lp.getX(), lp.getY(), lp.getZ(), lp.getX(), lp.getY() + 1, lp.getZ()));
                log("scrap made at " + lp.toShortString());
            } catch (Throwable t) { log("scrap FAIL " + t); }
        }
        log("fell " + pos.toShortString() + " cut toward " + dirName + " broke=" + broke);
        return 1;
    }

    /** A loose horizontal log lying east-west, starting at pos. */
    private static int makeLog(CommandSourceStack src, BlockPos pos, int length) {
        ServerLevel level = src.getLevel();
        List<BlockPos> blocks = new ArrayList<>();
        BlockState log = net.minecraft.world.level.block.Blocks.OAK_LOG.defaultBlockState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X);
        for (int i = 0; i < length; i++) { BlockPos p = pos.east(i); level.setBlock(p, log, 3); blocks.add(p); }
        try {
            dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(level, pos, blocks,
                    new dev.ryanhcode.sable.companion.math.BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + length - 1, pos.getY(), pos.getZ()));
            log("log made at " + pos.toShortString() + " length " + length);
        } catch (Throwable t) { log("log FAIL " + t); }
        return 1;
    }

    /** A stand-in player at `from` hooks the nearest loose object and walks `dir` for `ticks`. */
    private static int drag(CommandSourceStack src, String label, BlockPos from, String dirName, int ticks) {
        ServerLevel level = src.getLevel();
        Direction dir = Direction.byName(dirName);
        if (dir == null || !dir.getAxis().isHorizontal()) { src.sendFailure(Component.literal("bad dir")); return 0; }
        FakePlayer fp = FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(
                java.util.UUID.nameUUIDFromBytes(("tedtest-drag-" + (fakeCount++)).getBytes()), "tedtest" + fakeCount));
        fp.moveTo(from.getX() + 0.5, from.getY(), from.getZ() + 0.5, dir.getOpposite().toYRot(), 20);
        ServerSubLevel target = null;
        double best = 12;
        for (ServerSubLevel s : TreeService.nearby(level, new net.minecraft.world.phys.Vec3(fp.getX(), fp.getY(), fp.getZ()), 12)) {
            double d = s.logicalPose().position().distance(fp.getX(), fp.getY(), fp.getZ());
            if (d < best) { best = d; target = s; }
        }
        if (target == null) {
            StringBuilder sb = new StringBuilder();
            for (ServerSubLevel s : TreeService.nearby(level, new net.minecraft.world.phys.Vec3(fp.getX(), fp.getY(), fp.getZ()), 30)) {
                var p = s.logicalPose().position();
                sb.append(String.format(" (%.1f,%.1f,%.1f d=%.1f)", p.x(), p.y(), p.z(), p.distance(fp.getX(), fp.getY(), fp.getZ())));
            }
            log("drag " + label + " FAIL nothing within 8; nearby:" + sb);
            return 0;
        }
        if (!HookService.start(fp, target)) { log("drag " + label + " FAIL hook refused: " + HookService.lastRefusal); return 0; }
        Drag d = new Drag(label, fp, dir.getStepX() * 0.13, dir.getStepZ() * 0.13, ticks);
        d.hooked = true;
        var hp = HookService.hookPoint(fp);
        d.startHook = new Vector3d(hp.x, hp.y, hp.z);
        DRAGS.add(d);
        Probe pr = new Probe("drag-" + label, level.getGameTime() + ticks + 40, null, from);
        pr.only = target;
        PROBES.add(pr);
        log("drag " + label + " hooked, walking " + dirName + " for " + ticks + " ticks");
        return 1;
    }

    private static double groundY(ServerLevel level, double x, double z, double fromY) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int y = (int) Math.floor(fromY) + 3; y > fromY - 8; y--) {
            m.set(Math.floor(x), y, Math.floor(z));
            BlockState s = level.getBlockState(m);
            if (!s.getCollisionShape(level, m).isEmpty()) return y + 1;
        }
        return fromY;
    }

    private static void tickDrags(ServerLevel level) {
        for (Drag d : new ArrayList<>(DRAGS)) {
            if (d.ticksLeft-- > 0 && d.hooked) {
                double nx = d.fp.getX() + d.dx, nz = d.fp.getZ() + d.dz;
                double ny = groundY(level, nx, nz, d.fp.getY());
                if (ny - d.fp.getY() > 2.1) { nx = d.fp.getX(); nz = d.fp.getZ(); ny = d.fp.getY(); } // a wall: can't walk on
                // The real rope stops you when it's taut and the log won't come: same here.
                var hp = HookService.hookPoint(d.fp);
                if (hp != null) {
                    double gx = nx - hp.x, gz = nz - hp.z;
                    double gap = Math.sqrt(gx * gx + gz * gz);
                    d.maxGap = Math.max(d.maxGap, gap);
                    if (gap > HookService.TETHER + 0.6) { nx = d.fp.getX(); nz = d.fp.getZ(); ny = d.fp.getY(); }
                }
                d.fp.moveTo(nx, ny, nz, d.fp.getYRot(), 20);
                d.hooked = HookService.pull(d.fp);
                if (!d.hooked) d.releasedAt = d.total - d.ticksLeft;
            } else {
                if (d.hooked) HookService.stop(d.fp);
                DRAGS.remove(d);
                var hp = HookService.hookPoint(d.fp);
                Vector3d pl = new Vector3d(d.fp.getX(), d.fp.getY(), d.fp.getZ());
                log(String.format("drag %s DONE playerMoved=%.1f maxRopeGap=%.2f %s", d.label, pl.distance(d.startPlayer), d.maxGap,
                        d.releasedAt >= 0 ? "rope SLIPPED at tick " + d.releasedAt : "held to the end"));
            }
        }
    }

    static final class Victim { net.minecraft.world.entity.LivingEntity fp; int left; float startHp; double maxSpeed, maxUp; Vector3d start; }
    private static final List<Victim> VICTIMS = new ArrayList<>();

    /** A stand-in player standing still at pos: reports damage taken and how hard it was thrown. */
    private static int victim(CommandSourceStack src, BlockPos pos, int ticks) {
        ServerLevel level = src.getLevel();
        var fp = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        if (fp == null) return 0;
        fp.setNoAi(true);
        fp.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0, 0);
        level.addFreshEntity(fp);
        fp.setHealth(20f);
        Victim v = new Victim();
        v.fp = fp; v.left = ticks; v.startHp = fp.getHealth(); v.start = new Vector3d(fp.getX(), fp.getY(), fp.getZ());
        VICTIMS.add(v);
        log("victim standing at " + pos.toShortString());
        return 1;
    }

    private static void tickVictims(ServerLevel level) {
        for (Victim v : new ArrayList<>(VICTIMS)) {
            var dm = v.fp.getDeltaMovement();
            v.maxSpeed = Math.max(v.maxSpeed, dm.length() * 20);
            v.maxUp = Math.max(v.maxUp, dm.y * 20);
            if (--v.left <= 0 || !v.fp.isAlive()) {
                VICTIMS.remove(v);
                log(String.format("victim at (%.0f,%.0f,%.0f) RESULT health %.1f -> %.1f%s moved=%.1f maxSpeed=%.1f maxUp=%.1f",
                        v.start.x, v.start.y, v.start.z, v.startHp, v.fp.getHealth(), v.fp.isAlive() ? "" : " (DIED)",
                        new Vector3d(v.fp.getX(), v.fp.getY(), v.fp.getZ()).distance(v.start), v.maxSpeed, v.maxUp));
                v.fp.discard();
            }
        }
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
        ModuleTests.tick(level);
        if (!DRAGS.isEmpty()) tickDrags(level);
        if (!VICTIMS.isEmpty()) tickVictims(level);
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
                if (pr.only != null && s != pr.only) continue;
                Vector3dc p = sub.logicalPose().position();
                if (pr.origin != null && p.distance(pr.origin.getX(), pr.origin.getY(), pr.origin.getZ()) > 40) continue;
                Track t = pr.tracks.get(s);
                if (t == null) {
                    // A felling probe only follows its own tree: an object that first shows up right over the stump.
                    if (pr.expectDir != null) {
                        double dx = p.x() - (pr.origin.getX() + 0.5), dz = p.z() - (pr.origin.getZ() + 0.5);
                        if (dx * dx + dz * dz > 2.5 * 2.5) continue;
                    }
                    t = new Track();
                    pr.tracks.put(s, t);
                }
                if (t.start == null) t.start = new Vector3d(p);
                t.end = new Vector3d(p);
                Vector3dc v = sub.latestLinearVelocity, w = sub.latestAngularVelocity;
                if (t.ticks == 0) t.firstTick = now;
                t.ticks++;
                if (t.ticks <= 2) continue; // a just-created body's first velocity readings are meaningless
                t.maxSpeed = Math.max(t.maxSpeed, v.length());
                if (v.length() > t.peakSpeed) { t.peakSpeed = v.length(); t.peakAt = now - t.firstTick; }
                t.maxUp = Math.max(t.maxUp, v.y());
                t.maxSpin = Math.max(t.maxSpin, w.length());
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
            sb.append(String.format("%s obj%d ticks=%d start=(%.1f,%.1f,%.1f) end=(%.1f,%.1f,%.1f) maxSpeed=%.1f(at tick %d) maxUp=%.1f maxSpin=%.2f",
                    pr.label, i++, t.ticks, t.start.x, t.start.y, t.start.z, t.end.x, t.end.y, t.end.z, t.maxSpeed, t.peakAt, t.maxUp, t.maxSpin));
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

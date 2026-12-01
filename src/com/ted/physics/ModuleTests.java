package com.ted.physics;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.ted.physics.content.Content;
import com.ted.physics.content.TedMinecart;
import com.ted.physics.content.Tier;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import java.util.ArrayList;
import java.util.List;

/** Test commands for the rope, lift and rails modules (results logged as TEDTEST lines). */
final class ModuleTests {
    private ModuleTests() {}

    static void log(String s) { TestTools.log(s); }

    static LiteralArgumentBuilder<CommandSourceStack> commands() {
        var root = Commands.literal("m");
        // lift <top pos> <pulley> <crank> <basket> <rope> <floor radius> [chest]
        root.then(Commands.literal("lift").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("p", StringArgumentType.word()).then(Commands.argument("c", StringArgumentType.word())
                        .then(Commands.argument("b", StringArgumentType.word()).then(Commands.argument("rope", IntegerArgumentType.integer(0, 200))
                                .then(Commands.argument("floor", IntegerArgumentType.integer(0, 4))
                                        .executes(c -> lift(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                                StringArgumentType.getString(c, "p"), StringArgumentType.getString(c, "c"), StringArgumentType.getString(c, "b"),
                                                IntegerArgumentType.getInteger(c, "rope"), IntegerArgumentType.getInteger(c, "floor"))))))))));
        root.then(Commands.literal("crank").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.literal("up").executes(c -> crank(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), false)))
                .then(Commands.literal("down").executes(c -> crank(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), true)))));
        root.then(Commands.literal("crankplot").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .executes(c -> {
                    BlockPos plot = LiftService.plotPosOf(c.getSource().getLevel(), BlockPosArgument.getBlockPos(c, "pos"));
                    if (plot == null) { log("crankplot: not moving"); return 0; }
                    LiftService.crank(c.getSource().getLevel(), plot, null, false);
                    log("crankplot " + BlockPosArgument.getBlockPos(c, "pos").toShortString() + " -> stop requested");
                    return 1;
                })));
        root.then(Commands.literal("liftcheck").then(Commands.argument("label", StringArgumentType.word())
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .executes(c -> liftCheck(c.getSource(), StringArgumentType.getString(c, "label"), BlockPosArgument.getLoadedBlockPos(c, "pos"))))));
        root.then(Commands.literal("column").then(Commands.argument("label", StringArgumentType.word())
                .then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("n", IntegerArgumentType.integer(1, 64))
                        .executes(c -> column(c.getSource(), StringArgumentType.getString(c, "label"), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                IntegerArgumentType.getInteger(c, "n")))))));
        root.then(Commands.literal("grass").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("n", IntegerArgumentType.integer(1, 64))
                        .executes(c -> grass(c.getSource(), BlockPosArgument.getLoadedBlockPos(c, "pos"), IntegerArgumentType.getInteger(c, "n"))))));
        root.then(Commands.literal("cart").then(Commands.argument("label", StringArgumentType.word())
                .then(Commands.argument("pos", BlockPosArgument.blockPos()).then(Commands.argument("cart", StringArgumentType.word())
                        .then(Commands.argument("rail", StringArgumentType.word())
                                .executes(c -> cart(c.getSource(), StringArgumentType.getString(c, "label"), BlockPosArgument.getLoadedBlockPos(c, "pos"),
                                        StringArgumentType.getString(c, "cart"), StringArgumentType.getString(c, "rail"))))))));
        // click <pos> <face> <item: rope|basket> <count> : a stand-in player right-clicks that face holding the item
        root.then(Commands.literal("click").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("face", StringArgumentType.word()).then(Commands.argument("item", StringArgumentType.word())
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                                .executes(c -> click(c.getSource(), BlockPosArgument.getBlockPos(c, "pos"), StringArgumentType.getString(c, "face"),
                                        StringArgumentType.getString(c, "item"), IntegerArgumentType.getInteger(c, "count"))))))));
        // clickedge <pos> <dir>: stand west of the block facing <dir> and right-click its TOP face with 64 rope
        root.then(Commands.literal("clickedge").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("dir", StringArgumentType.word()).executes(c -> {
                    ServerLevel level = c.getSource().getLevel();
                    BlockPos pos = BlockPosArgument.getBlockPos(c, "pos");
                    Direction d = Direction.byName(StringArgumentType.getString(c, "dir"));
                    FakePlayer fp = FakePlayerFactory.getMinecraft(level);
                    fp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                    fp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(Content.ROPE_ITEM.get(), 64));
                    fp.moveTo(pos.getX() + 0.5 - d.getStepX(), pos.getY() + 1, pos.getZ() + 0.5 - d.getStepZ(), d.toYRot(), 60);
                    var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
                    var res = fp.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(fp, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
                    BlockState top = level.getBlockState(pos.relative(d));
                    log("clickedge " + pos.toShortString() + " facing " + d + " -> " + res + ", in hand " + fp.getMainHandItem().getCount()
                            + ", rope at edge: " + (Content.isRope(top) ? ("tied=" + top.getValue(com.ted.physics.content.RopeBlock.TIED) + " to " + top.getValue(com.ted.physics.content.RopeBlock.FACING)) : "none"));
                    return 1;
                }))));
        // clickcrank <pos> top|bottom : a survival player HOLDING a crank right-clicks that half of the wheel (full vanilla path)
        root.then(Commands.literal("clickcrank").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("half", StringArgumentType.word()).executes(c -> {
                    ServerLevel level = c.getSource().getLevel();
                    BlockPos pos = BlockPosArgument.getBlockPos(c, "pos");
                    boolean top = StringArgumentType.getString(c, "half").equals("top");
                    FakePlayer fp = FakePlayerFactory.getMinecraft(level);
                    fp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                    fp.setShiftKeyDown(false);
                    ItemStack held = new ItemStack(Content.CRANKS.get(0).get(), 4);
                    fp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
                    fp.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 2.5, 180, 0);
                    var hit = new net.minecraft.world.phys.BlockHitResult(new net.minecraft.world.phys.Vec3(pos.getX() + 0.5, pos.getY() + (top ? 0.8 : 0.2), pos.getZ() + 0.9),
                            Direction.SOUTH, pos, false);
                    LiftService.lastMessage = "";
                    var res = fp.gameMode.useItemOn(fp, level, held, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                    int cranksNear = 0;
                    for (BlockPos q : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 2)))
                        if (Content.isCrank(level.getBlockState(q))) cranksNear++;
                    log("clickcrank " + pos.toShortString() + " " + (top ? "top" : "bottom") + " holding a crank -> " + res + " says " + LiftService.lastMessage
                            + ", cranks nearby " + cranksNear);
                    return 1;
                }))));
        // useon <pos> <face> <item id>: a stand-in player right-clicks that face holding one of the item (block first, like a real click)
        root.then(Commands.literal("useon").then(Commands.argument("pos", BlockPosArgument.blockPos())
                .then(Commands.argument("face", StringArgumentType.word()).then(Commands.argument("item", StringArgumentType.greedyString()).executes(c -> {
                    ServerLevel level = c.getSource().getLevel();
                    BlockPos pos = BlockPosArgument.getBlockPos(c, "pos");
                    Direction d = Direction.byName(StringArgumentType.getString(c, "face"));
                    var item = net.minecraft.core.registries.BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(StringArgumentType.getString(c, "item")));
                    FakePlayer fp = FakePlayerFactory.getMinecraft(level);
                    fp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                    fp.setShiftKeyDown(false);
                    fp.getInventory().clearContent();
                    ItemStack held = new ItemStack(item, 1);
                    fp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, held);
                    fp.moveTo(pos.getX() + 0.5 + d.getStepX() * 2, pos.getY() + d.getStepY() * 2, pos.getZ() + 0.5 + d.getStepZ() * 2, 0, 0);
                    var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos).relative(d, 0.45).add(0, 0.2, 0), d, pos, false);
                    var res = fp.gameMode.useItemOn(fp, level, held, net.minecraft.world.InteractionHand.MAIN_HAND, hit);
                    StringBuilder inv = new StringBuilder();
                    for (int i = 0; i < fp.getInventory().getContainerSize(); i++) {
                        ItemStack it = fp.getInventory().getItem(i);
                        if (!it.isEmpty()) inv.append(it.getCount()).append("x").append(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(it.getItem()).getPath()).append(' ');
                    }
                    log("useon " + pos.toShortString() + " " + item + " -> " + res + ", now " + level.getBlockState(pos).getBlock()
                            + ", inventory " + inv);
                    return 1;
                })))));
        // breakas <pos>: a stand-in survival player breaks the block (fires the same events a real player does)
        root.then(Commands.literal("breakas").then(Commands.argument("pos", BlockPosArgument.blockPos()).executes(c -> {
            ServerLevel level = c.getSource().getLevel();
            BlockPos pos = BlockPosArgument.getBlockPos(c, "pos");
            FakePlayer fp = FakePlayerFactory.getMinecraft(level);
            fp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
            fp.moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 2.5, 0, 0);
            String was = level.getBlockState(pos).getBlock().toString();
            boolean ok = fp.gameMode.destroyBlock(pos);
            log("breakas " + pos.toShortString() + " " + was + " -> " + ok);
            return 1;
        })));
        // leave <pos>: a stand-in player at pos logs out
        root.then(Commands.literal("leave").then(Commands.argument("pos", net.minecraft.commands.arguments.coordinates.Vec3Argument.vec3()).executes(c -> {
            ServerLevel level = c.getSource().getLevel();
            var v = net.minecraft.commands.arguments.coordinates.Vec3Argument.getVec3(c, "pos");
            FakePlayer fp = FakePlayerFactory.getMinecraft(level);
            fp.moveTo(v.x, v.y, v.z, 0, 0);
            LiftService.playerLeaving(fp);
            log("leave at " + v);
            return 1;
        })));
        root.then(Commands.literal("structures").executes(c -> {
            log("structures skipped " + new java.util.TreeMap<>(StructureRules.SKIPPED));
            log("structures allowed " + new java.util.TreeMap<>(StructureRules.ALLOWED));
            return 1;
        }));
        root.then(Commands.literal("recipes").executes(c -> {
            var rm = c.getSource().getServer().getRecipeManager();
            StringBuilder sb = new StringBuilder();
            for (String id : new String[]{"rope_from_fiber", "wooden_pulley", "iron_basket", "wooden_rail", "stone_minecart"}) {
                boolean has = rm.byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("tedphysics", id)).isPresent();
                sb.append(id).append(has ? "=yes " : "=no ");
            }
            log("recipes " + sb);
            return 1;
        }));
        return root;
    }

    private static Tier tier(String s) { return switch (s) { case "stone" -> Tier.STONE; case "iron" -> Tier.IRON; default -> Tier.WOOD; }; }

    /** A beam with a pulley under it, a crank beside the pulley, rope, a basket, a plank floor under the basket, a chest and a rider. */
    private static int lift(CommandSourceStack src, BlockPos top, String p, String c, String b, int rope, int floor) {
        ServerLevel level = src.getLevel();
        PlacedBlocks placed = PlacedBlocks.get(level);
        level.setBlock(top, Blocks.STONE.defaultBlockState(), 3);
        level.setBlock(top.east(), Blocks.STONE.defaultBlockState(), 3);
        BlockPos pulley = top.below();
        level.setBlock(pulley, Content.PULLEYS.get(tier(p).ordinal()).get().defaultBlockState(), 3);
        for (int i = 1; i <= rope; i++) level.setBlock(pulley.below(i), Content.ROPE.get().defaultBlockState(), 3);
        BlockPos basket = pulley.below(rope + 1);
        level.setBlock(basket, Content.BASKETS.get(tier(b).ordinal()).get().defaultBlockState(), 3);
        placed.add(basket);
        BlockPos crankPos = basket.south();
        level.setBlock(crankPos, Content.CRANKS.get(tier(c).ordinal()).get().defaultBlockState()
                .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.SOUTH), 3);
        placed.add(crankPos);
        if (floor > 0) {
            for (int dx = -floor; dx <= floor; dx++) for (int dz = -floor; dz <= floor; dz++) {
                BlockPos f = basket.offset(dx, -1, dz);
                level.setBlock(f, Blocks.OAK_PLANKS.defaultBlockState(), 3);
                placed.add(f);
            }
            BlockPos chest = basket.offset(-1, 0, 0);
            level.setBlock(chest, Blocks.CHEST.defaultBlockState(), 3);
            placed.add(chest);
            if (level.getBlockEntity(chest) instanceof ChestBlockEntity cb) cb.setItem(0, new ItemStack(Items.DIAMOND, 7));
            ArmorStand rider = new ArmorStand(level, basket.getX() + 1.5, basket.getY(), basket.getZ() + 0.5);
            rider.setCustomName(net.minecraft.network.chat.Component.literal("rider"));
            level.addFreshEntity(rider);
        }
        log("lift built pulley " + pulley.toShortString() + " crank " + basket.south().toShortString() + " basket " + basket.toShortString()
                + " " + p + "/" + c + "/" + b + " rope " + rope);
        return 1;
    }

    private static int crank(CommandSourceStack src, BlockPos pos, boolean down) {
        LiftService.lastMessage = "";
        LiftService.crank(src.getLevel(), pos, null, down);
        log("crank " + pos.toShortString() + (down ? " down" : " up") + " -> " + LiftService.lastMessage);
        return 1;
    }

    private static int liftCheck(CommandSourceStack src, String label, BlockPos pulley) {
        ServerLevel level = src.getLevel();
        int rope = 0, spooled = 0;
        BlockPos p = pulley.below();
        while (rope < 400 && Content.isRope(level.getBlockState(p))) {
            if (level.getBlockState(p).getValue(com.ted.physics.content.RopeBlock.SPOOLED)) spooled++;
            rope++; p = p.below();
        }
        boolean basket = Content.isBasket(level.getBlockState(p));
        String chest = "none";
        if (level.getBlockEntity(p.offset(-1, 0, 0)) instanceof ChestBlockEntity cb) chest = cb.getItem(0).getCount() + "x" + cb.getItem(0).getItem();
        int floor = 0;
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++)
            if (level.getBlockState(p.offset(dx, -1, dz)).is(Blocks.OAK_PLANKS)) floor++;
        String rider = "none";
        for (ArmorStand a : level.getEntitiesOfClass(ArmorStand.class, new AABB(pulley).inflate(8, 250, 8)))
            rider = String.format("y=%.2f (basket y %d)", a.getY(), p.getY());
        boolean moving = LiftService.moving(level, pulley);
        String crankAt = Content.isCrank(level.getBlockState(p.south())) ? "on basket" : "MISSING";
        log("liftcheck " + label + " rope " + rope + " (spooled " + spooled + ") basket " + (basket ? "at " + p.toShortString() : "MISSING")
                + " crank " + crankAt + " floor " + floor + " chest " + chest + " rider " + rider + (moving ? " STILL MOVING" : "")
                + " placedBasket " + PlacedBlocks.get(level).isPlaced(p) + " stress " + StressEngine.stressAt(level, p));
        return 1;
    }

    private static int click(CommandSourceStack src, BlockPos pos, String face, String item, int count) {
        ServerLevel level = src.getLevel();
        FakePlayer fp = FakePlayerFactory.getMinecraft(level);
        fp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        fp.getInventory().clearContent();
        var it = item.equals("basket") ? Content.LIFT_ITEMS.get(2).get() : Content.ROPE_ITEM.get();
        fp.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(it, count));
        Direction d = Direction.byName(face);
        fp.moveTo(pos.getX() + 0.5 + d.getStepX() * 2, pos.getY() + d.getStepY() * 2, pos.getZ() + 0.5 + d.getStepZ() * 2, 0, 0);
        var hit = new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos).relative(d, 0.5), d, pos, false);
        var res = fp.getMainHandItem().useOn(new net.minecraft.world.item.context.UseOnContext(fp, net.minecraft.world.InteractionHand.MAIN_HAND, hit));
        int left = fp.getMainHandItem().getCount();
        int ropeInv = 0;
        for (int i = 0; i < fp.getInventory().getContainerSize(); i++)
            if (fp.getInventory().getItem(i).is(Content.ROPE_ITEM.get())) ropeInv += fp.getInventory().getItem(i).getCount();
        log("click " + pos.toShortString() + " " + face + " " + item + " x" + count + " -> " + res + ", in hand " + left + ", rope in inventory " + ropeInv);
        return 1;
    }

    private static int column(CommandSourceStack src, String label, BlockPos top, int n) {
        ServerLevel level = src.getLevel();
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) {
            BlockState s = level.getBlockState(top.below(i));
            sb.append(s.isAir() ? "." : BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath()).append(' ');
        }
        int ropeItems = 0;
        for (ItemEntity it : level.getEntitiesOfClass(ItemEntity.class, new AABB(top).inflate(3, n + 3, 3)))
            if (it.getItem().is(Content.ROPE_ITEM.get())) ropeItems += it.getItem().getCount();
        log("column " + label + ": " + sb + "| rope items dropped " + ropeItems);
        return 1;
    }

    private static int grass(CommandSourceStack src, BlockPos pos, int n) {
        ServerLevel level = src.getLevel();
        FakePlayer fp = FakePlayerFactory.getMinecraft(level);
        fp.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        int broke = 0;
        for (int i = 0; i < n; i++) {
            BlockPos g = pos.offset(i, 0, 0);
            level.setBlock(g.below(), Blocks.GRASS_BLOCK.defaultBlockState(), 3);
            level.setBlock(g, Blocks.SHORT_GRASS.defaultBlockState(), 3);
            fp.moveTo(g.getX() + 0.5, g.getY(), g.getZ() - 1.5, 0, 0);
            if (fp.gameMode.destroyBlock(g)) broke++;
        }
        int fiber = 0;
        for (ItemEntity it : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(n + 3, 3, 3)))
            if (it.getItem().is(Content.PLANT_FIBER.get())) fiber += it.getItem().getCount();
        log("grass broke " + broke + " fiber " + fiber + String.format(" (%.0f%%)", 100.0 * fiber / Math.max(1, broke)));
        return 1;
    }

    // ---- carts: a straight 40-block line of rail, a cart pushed hard; record its top speed ----
    static final class CartRun { String label; AbstractMinecart cart; double prevX; int ticks; double max; }
    static final List<CartRun> CARTS = new ArrayList<>();

    private static int cart(CommandSourceStack src, String label, BlockPos pos, String cartKind, String railKind) {
        ServerLevel level = src.getLevel();
        BlockState rail = switch (railKind) {
            case "wood" -> Content.WOODEN_RAIL.get().defaultBlockState();
            case "stone" -> Content.STONE_RAIL.get().defaultBlockState();
            default -> Blocks.RAIL.defaultBlockState();
        };
        for (int i = 0; i < 60; i++) {
            level.setBlock(pos.offset(i, -1, 0), Blocks.STONE.defaultBlockState(), 3);
            level.setBlock(pos.offset(i, 0, 0), rail.setValue(net.minecraft.world.level.block.RailBlock.SHAPE,
                    net.minecraft.world.level.block.state.properties.RailShape.EAST_WEST), 3);
        }
        AbstractMinecart cart = switch (cartKind) {
            case "wood" -> new TedMinecart(Content.WOODEN_CART.get(), level, true);
            case "stone" -> new TedMinecart(Content.STONE_CART.get(), level, false);
            default -> new Minecart(level, 0, 0, 0);
        };
        cart.setPos(pos.getX() + 0.5, pos.getY() + 0.0625, pos.getZ() + 0.5);
        level.addFreshEntity(cart);
        // a passenger, so it coasts like a ridden cart
        var v = net.minecraft.world.entity.EntityType.VILLAGER.create(level);
        if (v != null) { v.setNoAi(true); v.moveTo(cart.getX(), cart.getY(), cart.getZ()); level.addFreshEntity(v); v.startRiding(cart, true); }
        cart.setDeltaMovement(3.0, 0, 0);
        CartRun r = new CartRun();
        r.label = label; r.cart = cart; r.prevX = cart.getX();
        CARTS.add(r);
        return 1;
    }

    static void tick(ServerLevel level) {
        for (var it = CARTS.iterator(); it.hasNext(); ) {
            CartRun r = it.next();
            if (r.cart.level() != level) continue;
            r.ticks++;
            if (r.ticks % 20 == 1 && r.ticks < 60) r.cart.setDeltaMovement(3.0, 0, 0); // keep shoving it
            double dx = r.cart.getX() - r.prevX;
            r.prevX = r.cart.getX();
            if (r.ticks > 2) r.max = Math.max(r.max, Math.abs(dx) * 20);
            if (r.ticks >= 60) {
                log(String.format("cart %s top speed %.2f blocks/s", r.label, r.max));
                it.remove();
            }
        }
    }

    @SuppressWarnings("unused")
    private static final Direction UNUSED = Direction.UP;
}

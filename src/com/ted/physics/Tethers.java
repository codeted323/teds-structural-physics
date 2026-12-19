package com.ted.physics;

import com.ted.physics.content.Content;
import com.ted.physics.net.TetherPayload;
import com.ted.physics.net.TetherPendingPayload;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Ropes and chains strung between two blocks. A tether holds up the structure at one end from whatever the other end
 * is fixed to (a cliff, a tower), up to a load: past it the tether snaps and the span is judged without it.
 */
public final class Tethers {
    private Tethers() {}

    public static final int ROPE = 0, CHAIN = 1, TREATED = 2;

    public static final class Tether {
        public final long a, b;
        public final int kind;
        public int load; // percent of what it can hold, last time it was judged
        Tether(long a, long b, int kind) { this.a = a; this.b = b; this.kind = kind; }
        public int length() { return Tethers.length(BlockPos.of(a), BlockPos.of(b)); }
        public long other(long end) { return end == a ? b : a; }
    }

    public static final class Data extends SavedData {
        final List<Tether> list = new ArrayList<>();

        static Data get(ServerLevel level) {
            return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(Data::new, Data::load), "tedphysics_tethers");
        }

        static Data load(CompoundTag tag, HolderLookup.Provider reg) {
            Data d = new Data();
            ListTag l = tag.getList("t", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) {
                CompoundTag t = l.getCompound(i);
                d.list.add(new Tether(t.getLong("a"), t.getLong("b"), t.getByte("k")));
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            ListTag l = new ListTag();
            for (Tether t : list) {
                CompoundTag c = new CompoundTag();
                c.putLong("a", t.a); c.putLong("b", t.b); c.putByte("k", (byte) t.kind);
                l.add(c);
            }
            tag.put("t", l);
            return tag;
        }
    }

    record Pending(long pos, int kind) {}
    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    public static List<Tether> all(ServerLevel level) { return Data.get(level).list; }

    public static int kindOf(ItemStack s) {
        if (s.is(Items.CHAIN)) return CHAIN;
        if (s.is(Content.ROPE_ITEM.get())) return ROPE;
        if (s.is(Content.TREATED_ROPE.get())) return TREATED;
        return -1;
    }

    /** The item a tether of this kind is made of (and gives back). */
    public static net.minecraft.world.item.Item itemFor(int kind) {
        return kind == CHAIN ? Items.CHAIN : kind == TREATED ? Content.TREATED_ROPE.get() : Content.ROPE_ITEM.get();
    }

    public static int capacity(int kind) {
        return kind == CHAIN ? Config.CHAIN_HOLDS.get() : kind == TREATED ? Config.TREATED_HOLDS.get() : Config.ROPE_HOLDS.get();
    }

    /** Where the line meets the block: the middle of the block's surface facing the other end. */
    public static Vec3 anchorPoint(BlockPos at, BlockPos toward) {
        Vec3 c = Vec3.atCenterOf(at);
        Vec3 d = Vec3.atCenterOf(toward).subtract(c);
        double m = Math.max(Math.abs(d.x), Math.max(Math.abs(d.y), Math.abs(d.z)));
        if (m < 1e-6) return c;
        return c.add(d.scale(0.5 / m));
    }

    public static int length(BlockPos a, BlockPos b) {
        return Math.max(1, (int) Math.ceil(anchorPoint(a, b).distanceTo(anchorPoint(b, a))));
    }

    /** Sneak + right-click a block holding rope or chain (or nothing, to untie). True = the click was used. */
    public static boolean onSneakUse(ServerLevel level, ServerPlayer player, BlockPos pos, ItemStack stack) {
        if (!Config.TETHERS_ENABLED.get()) return false;
        int kind = kindOf(stack);
        if (stack.isEmpty()) return untie(level, player, pos);
        if (kind < 0) return false;
        Pending p = PENDING.get(player.getUUID());
        if (p == null || p.kind != kind) {
            PENDING.put(player.getUUID(), new Pending(pos.asLong(), kind));
            sendPending(player, pos.asLong(), kind);
            player.displayClientMessage(Component.translatable(kind == CHAIN ? "tedphysics.tether.start_chain" : "tedphysics.tether.start_rope"), true);
            return true;
        }
        BlockPos a = BlockPos.of(p.pos);
        if (a.equals(pos)) {
            PENDING.remove(player.getUUID());
            sendPending(player, 0, -1);
            player.displayClientMessage(Component.translatable("tedphysics.tether.cancel"), true);
            return true;
        }
        int len = length(a, pos);
        int max = Config.TETHER_MAX_LENGTH.get();
        int have = player.getAbilities().instabuild ? Integer.MAX_VALUE : count(player, kind);
        if (len > max) { player.displayClientMessage(Component.translatable("tedphysics.tether.too_long", len, max), true); return true; }
        if (len > have) { player.displayClientMessage(Component.translatable("tedphysics.tether.not_enough", len, have), true); return true; }
        if (level.getBlockState(a).isAir()) {
            PENDING.remove(player.getUUID()); sendPending(player, 0, -1);
            player.displayClientMessage(Component.translatable("tedphysics.tether.cancel"), true);
            return true;
        }
        if (blocked(level, a, pos)) { player.displayClientMessage(Component.translatable("tedphysics.tether.blocked"), true); return true; }
        if (!player.getAbilities().instabuild) take(player, kind, len);
        Tether t = new Tether(a.asLong(), pos.asLong(), kind);
        Data d = Data.get(level);
        d.list.add(t);
        d.setDirty();
        PENDING.remove(player.getUUID());
        sendPending(player, 0, -1);
        level.playSound(null, pos, kind == CHAIN ? SoundEvents.CHAIN_PLACE : SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 0.9f);
        player.displayClientMessage(Component.translatable("tedphysics.tether.tied", len), true);
        StressEngine.markDirty(level, a);
        StressEngine.markDirty(level, pos);
        TestTools.log("tether tied " + a.toShortString() + " to " + pos.toShortString() + " kind " + kind + " length " + len);
        sync(level);
        return true;
    }

    /** For tests: tie without a player. */
    public static Tether tie(ServerLevel level, BlockPos a, BlockPos b, int kind) {
        Tether t = new Tether(a.asLong(), b.asLong(), kind);
        Data d = Data.get(level);
        d.list.add(t);
        d.setDirty();
        StressEngine.markDirty(level, a);
        StressEngine.markDirty(level, b);
        sync(level);
        return t;
    }

    private static boolean untie(ServerLevel level, ServerPlayer player, BlockPos pos) {
        Data d = Data.get(level);
        boolean any = false;
        for (var it = d.list.iterator(); it.hasNext(); ) {
            Tether t = it.next();
            if (t.a != pos.asLong() && t.b != pos.asLong()) continue;
            it.remove();
            any = true;
            ItemStack back = new ItemStack(itemFor(t.kind), t.length());
            if (!player.getAbilities().instabuild && !player.getInventory().add(back)) player.drop(back, false);
            StressEngine.markDirty(level, BlockPos.of(t.a));
            StressEngine.markDirty(level, BlockPos.of(t.b));
        }
        if (!any) return false;
        d.setDirty();
        player.displayClientMessage(Component.translatable("tedphysics.tether.untied"), true);
        sync(level);
        return true;
    }

    private static boolean blocked(ServerLevel level, BlockPos a, BlockPos b) {
        Vec3 pa = anchorPoint(a, b), pb = anchorPoint(b, a);
        Vec3 d = pb.subtract(pa);
        Vec3 s = pa.add(d.scale(0.02)), e = pb.subtract(d.scale(0.02));
        BlockHitResult hit = level.clip(new ClipContext(s, e, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                net.minecraft.world.phys.shapes.CollisionContext.empty()));
        if (hit.getType() == HitResult.Type.MISS) return false;
        return !hit.getBlockPos().equals(a) && !hit.getBlockPos().equals(b);
    }

    private static int count(ServerPlayer p, int kind) {
        int n = 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (kindOf(s) == kind) n += s.getCount();
        }
        return n;
    }

    private static void take(ServerPlayer p, int kind, int n) {
        for (int i = 0; i < p.getInventory().getContainerSize() && n > 0; i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (kindOf(s) != kind) continue;
            int k = Math.min(n, s.getCount());
            s.shrink(k);
            n -= k;
        }
    }

    /** Tethers touching this structure: end inside it, other end anywhere. */
    public static List<Tether> touching(ServerLevel level, LongSet comp) {
        List<Tether> out = new ArrayList<>();
        for (Tether t : Data.get(level).list) if (comp.contains(t.a) || comp.contains(t.b)) out.add(t);
        return out;
    }

    /** Is the end outside the structure something that holds? (Not air, not a loose item.) */
    public static boolean fixedEnd(ServerLevel level, long end) {
        BlockPos p = BlockPos.of(end);
        return level.isLoaded(p) && !level.getBlockState(p).isAir();
    }

    public static void snap(ServerLevel level, Tether t) {
        Data d = Data.get(level);
        if (!d.list.remove(t)) return;
        d.setDirty();
        Vec3 pa = Vec3.atCenterOf(BlockPos.of(t.a)), pb = Vec3.atCenterOf(BlockPos.of(t.b));
        Vec3 mid = pa.add(pb).scale(0.5);
        level.playSound(null, BlockPos.containing(mid), t.kind == CHAIN ? SoundEvents.CHAIN_BREAK : SoundEvents.LEASH_KNOT_BREAK,
                SoundSource.BLOCKS, 1.5f, 0.6f);
        // Most of a snapped line is lost; a few bits drop.
        int back = Math.max(1, t.length() / 3);
        level.addFreshEntity(new ItemEntity(level, pb.x, pb.y, pb.z,
                new ItemStack(itemFor(t.kind), back)));
        TestTools.log("tether snapped " + BlockPos.of(t.a).toShortString() + " - " + BlockPos.of(t.b).toShortString() + " load " + t.load + "%");
        sync(level);
    }

    private static void dropWhole(ServerLevel level, Tether t) {
        Vec3 p = Vec3.atCenterOf(BlockPos.of(t.a)).add(Vec3.atCenterOf(BlockPos.of(t.b))).scale(0.5);
        level.addFreshEntity(new ItemEntity(level, p.x, p.y, p.z,
                new ItemStack(itemFor(t.kind), t.length())));
    }

    private static long lastSync = 0;
    private static boolean loadsChanged = false;

    public static void setLoad(ServerLevel level, Tether t, int pct) {
        pct = Math.max(0, Math.min(100, pct));
        if (t.load != pct) { t.load = pct; loadsChanged = true; }
    }

    public static void tick(ServerLevel level) {
        Data d = Data.get(level);
        if (d.list.isEmpty()) return;
        long now = level.getGameTime();
        if (now % 10 == 0) {
            boolean changed = false;
            for (var it = d.list.iterator(); it.hasNext(); ) {
                Tether t = it.next();
                BlockPos a = BlockPos.of(t.a), b = BlockPos.of(t.b);
                if (!level.isLoaded(a) || !level.isLoaded(b)) continue;
                if (level.getBlockState(a).isAir() || level.getBlockState(b).isAir()) {
                    it.remove();
                    dropWhole(level, t);
                    changed = true;
                    StressEngine.markDirty(level, a);
                    StressEngine.markDirty(level, b);
                    TestTools.log("tether fell off " + a.toShortString() + " - " + b.toShortString());
                }
            }
            if (changed) { d.setDirty(); sync(level); }
        }
        if (loadsChanged && now - lastSync > 10) { loadsChanged = false; sync(level); }
    }

    public static void sync(ServerLevel level) {
        lastSync = level.getGameTime();
        TetherPayload p = payload(level);
        for (ServerPlayer sp : level.players()) PacketDistributor.sendToPlayer(sp, p);
    }

    public static void syncTo(ServerPlayer sp) {
        PacketDistributor.sendToPlayer(sp, payload(sp.serverLevel()));
    }

    private static TetherPayload payload(ServerLevel level) {
        List<Tether> l = Data.get(level).list;
        long[] a = new long[l.size()], b = new long[l.size()];
        byte[] k = new byte[l.size()], ld = new byte[l.size()];
        for (int i = 0; i < l.size(); i++) {
            Tether t = l.get(i);
            a[i] = t.a; b[i] = t.b; k[i] = (byte) t.kind; ld[i] = (byte) t.load;
        }
        return new TetherPayload(a, b, k, ld);
    }

    private static void sendPending(ServerPlayer sp, long pos, int kind) {
        PacketDistributor.sendToPlayer(sp, new TetherPendingPayload(pos, (byte) kind));
    }

    public static void forget(ServerPlayer sp) { PENDING.remove(sp.getUUID()); }
}

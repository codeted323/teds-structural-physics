package com.ted.physics.content;

import com.ted.physics.Config;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Grapple hook: throw it at a block up to grapple.reach away and it bites in, paying rope out from the spot (the same
 * way rope goes over a ledge or down a wall) for you to climb. Uses rope from your pack.
 */
public class GrappleItem extends Item {
    public GrappleItem(Properties p) { super(p); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player p, InteractionHand hand) {
        ItemStack self = p.getItemInHand(hand);
        if (!(level instanceof ServerLevel sl)) return InteractionResultHolder.success(self);
        if (!Config.GRAPPLE_ENABLED.get()) return InteractionResultHolder.pass(self);
        double reach = Config.GRAPPLE_REACH.get();
        Vec3 eye = p.getEyePosition(), to = eye.add(p.getLookAngle().scale(reach));
        BlockHitResult hit = sl.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (hit.getType() != HitResult.Type.BLOCK) {
            p.displayClientMessage(Component.translatable("tedphysics.grapple.miss"), true);
            return InteractionResultHolder.fail(self);
        }
        int n = throwAt(sl, p, hit);
        if (n == 0) {
            p.displayClientMessage(Component.translatable("tedphysics.grapple.norope"), true);
            return InteractionResultHolder.fail(self);
        }
        self.hurtAndBreak(1, p, hand == InteractionHand.OFF_HAND ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND);
        p.getCooldowns().addCooldown(this, 20);
        sl.playSound(null, hit.getBlockPos(), SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.8f, 1.4f);
        return InteractionResultHolder.consume(self);
    }

    /** Pays rope out from the hit block, as far as the pack's rope and grapple.maxRope allow. Returns blocks placed. */
    public static int throwAt(ServerLevel level, Player p, BlockHitResult hit) {
        int total = 0, max = Config.GRAPPLE_MAX_ROPE.get();
        BlockHitResult at = hit;
        for (int round = 0; round < 8 && total < max; round++) {
            ItemStack rope = findRope(p);
            if (rope.isEmpty()) break;
            int before = rope.getCount();
            boolean creative = p.getAbilities().instabuild;
            if (creative && rope.getCount() < 1) break;
            var res = rope.getItem().useOn(new UseOnContext(level, p, InteractionHand.MAIN_HAND, rope, at) {});
            int placed = creative ? RopeItem.PER_CLICK : before - rope.getCount();
            if (!res.consumesAction() || placed <= 0) break;
            total += placed;
            if (placed < RopeItem.PER_CLICK) break;
            BlockPos bottom = findHanging(level, hit);
            if (bottom == null) break;
            at = new BlockHitResult(Vec3.atCenterOf(bottom), Direction.DOWN, bottom, false);
        }
        return total;
    }

    private static ItemStack findRope(Player p) {
        if (p.getAbilities().instabuild) return new ItemStack(Content.ROPE_ITEM.get(), 64);
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Content.ROPE_ITEM.get())) return s;
        }
        return ItemStack.EMPTY;
    }

    /** The lowest hanging rope in the cells around where the hook landed, or null. */
    private static BlockPos findHanging(ServerLevel level, BlockHitResult hit) {
        BlockPos c = hit.getBlockPos();
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) for (int dy = -1; dy <= 1; dy++) {
            BlockPos q = c.offset(dx, dy, dz);
            if (Content.isRope(level.getBlockState(q))) return RopeItem.bottomOf(level, q);
        }
        return null;
    }
}

package com.ted.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

public class ServerEvents {

    @SubscribeEvent
    public void onPlace(BlockEvent.EntityPlaceEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        if (!(e.getEntity() instanceof Player)) return;
        BlockPos pos = e.getPos();
        if (StressEngine.inSubLevelPlot(level, pos)) return;
        PlacedBlocks.get(level).add(pos);
        StressEngine.markDirty(level, pos);
        if (e.getEntity() instanceof ServerPlayer sp) Hints.once(sp, "first_build");
    }

    @SubscribeEvent
    public void onBreak(BlockEvent.BreakEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = e.getPos();
        if (StressEngine.inSubLevelPlot(level, pos)) return;
        PlacedBlocks placed = PlacedBlocks.get(level);
        if (e.getPlayer() instanceof ServerPlayer sp) {
            if (e.getState().is(BlockTags.LOGS) && !placed.isPlaced(pos)) {
                org.joml.Vector3d dir = null;
                if (Notches.enabled() && Notches.isTrunkBase(level, pos, e.getState())) dir = Notches.fallDirection(sp, pos);
                TreeService.onLogBroken(level, sp, pos, placed, dir);
            } else {
                TreeService.onBlockBroken(level, sp, pos);
            }
        }
        SoilRoofs.onDug(level, e.getPlayer() instanceof ServerPlayer sp2 ? sp2 : null, pos);
        if (Config.ROPE_ENABLED.get() && !e.getPlayer().isCreative()
                && (e.getState().is(net.minecraft.world.level.block.Blocks.SHORT_GRASS) || e.getState().is(net.minecraft.world.level.block.Blocks.TALL_GRASS)
                || e.getState().is(net.minecraft.world.level.block.Blocks.FERN) || e.getState().is(net.minecraft.world.level.block.Blocks.LARGE_FERN))
                && level.random.nextDouble() < Config.FIBER_CHANCE.get()) {
            net.minecraft.world.level.block.Block.popResource(level, pos, new net.minecraft.world.item.ItemStack(com.ted.physics.content.Content.PLANT_FIBER.get()));
        }
        placed.remove(pos);
        StressEngine.forgetBlock(level, pos);
        for (Direction d : Direction.values()) StressEngine.markDirty(level, pos.relative(d));
    }

    @SubscribeEvent
    public void onNeighbor(BlockEvent.NeighborNotifyEvent e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        BlockPos pos = e.getPos();
        SoilRoofs.onChanged(level, pos);
        PlacedBlocks placed = PlacedBlocks.get(level);
        if (Notches.get(level).has(pos.asLong()) && !level.getBlockState(pos).is(BlockTags.LOGS)) Notches.clear(level, pos);
        // A settled physics object turning back into blocks: those blocks stay "player built".
        if (!placed.isPlaced(pos) && StressEngine.inRestoreZone(level, pos)) {
            net.minecraft.world.level.block.state.BlockState s = level.getBlockState(pos);
            if (Materials.structural(level, pos, s) && !StressEngine.inSubLevelPlot(level, pos)) {
                placed.add(pos);
                StressEngine.markDirty(level, pos);
            }
        }
        boolean relevant = placed.isPlaced(pos);
        if (!relevant) for (Direction d : Direction.values()) if (placed.isPlaced(pos.relative(d))) { relevant = true; break; }
        if (!relevant) return;
        if (level.getBlockState(pos).isAir() && placed.isPlaced(pos)) {
            placed.remove(pos);
            StressEngine.forgetBlock(level, pos);
        }
        for (Direction d : Direction.values()) {
            BlockPos n = pos.relative(d);
            if (placed.isPlaced(n)) { StressEngine.markDirty(level, n); break; }
        }
        if (placed.isPlaced(pos)) StressEngine.markDirty(level, pos);
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load e) {
        if (e.getLevel() instanceof ServerLevel level) {
            StressEngine.chunkLoaded(level, e.getChunk().getPos());
            SoilRoofs.chunkLoaded(level, e.getChunk().getPos());
        }
    }

    @SubscribeEvent
    public void onChunkWatch(ChunkWatchEvent.Sent e) {
        StressEngine.sendChunk(e.getPlayer(), e.getLevel(), e.getPos());
        Notches.sendChunk(e.getPlayer(), e.getLevel(), e.getPos());
        SoilRoofs.sendChunk(e.getPlayer(), e.getLevel(), e.getPos());
    }

    @SubscribeEvent
    public void onLevelTick(LevelTickEvent.Post e) {
        if (!(e.getLevel() instanceof ServerLevel level)) return;
        TreeService.ensureObserver(level);
        StressEngine.tick(level);
        SoilRoofs.tick(level);
        LiftService.tick(level);
        Tethers.tick(level);
        TreeService.tick(level);
        HookService.tick(level);
        Runaway.tick(level);
        TestTools.tick(level);
        ImpactDamage.tick(level);
    }

    @SubscribeEvent
    public void onLeftClick(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || !Notches.enabled()) return;
        if (sp.isCreative()) return;
        var action = e.getAction();
        if (action == net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.Action.START) {
            if (Notches.isTrunkBase(sp.serverLevel(), e.getPos(), sp.serverLevel().getBlockState(e.getPos())))
                Notches.startMining(sp, e.getPos(), e.getFace());
        } else if (action == net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock.Action.ABORT) {
            Notches.abortMining(sp, e.getPos());
        }
    }

    @SubscribeEvent
    public void onRightClickBlock(net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock e) {
        if (!(e.getLevel() instanceof ServerLevel sl) || !(e.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp)) return;
        // Sneak + right-click with rope or chain (or an empty hand on a tied block): string a tether.
        if (sp.isShiftKeyDown() && e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND
                && !StressEngine.inSubLevelPlot(sl, e.getPos())) {
            var clicked = sl.getBlockState(e.getPos());
            boolean ropeOnRope = Tethers.kindOf(e.getItemStack()) == Tethers.ROPE
                    && (com.ted.physics.content.Content.isRope(clicked) || com.ted.physics.content.Content.isPulley(clicked));
            if (!ropeOnRope && Tethers.onSneakUse(sl, sp, e.getPos(), e.getItemStack())) {
                e.setCanceled(true);
                e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
                return;
            }
        }
        if (!Config.TRUNK_SETTLE.get()) return;
        var item = e.getItemStack().getItem();
        boolean building = item instanceof net.minecraft.world.item.BlockItem
                || net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getNamespace().equals(TedPhysics.MODID)
                && !(item instanceof com.ted.physics.LogHookItem);
        if (!building || !StressEngine.inSubLevelPlot(sl, e.getPos())) return;
        if (TrunkSettle.tryBuildOn(sl, sp, e.getPos())) {
            e.setCanceled(true);
            e.setCancellationResult(net.minecraft.world.InteractionResult.SUCCESS);
        }
    }

    @SubscribeEvent
    public void onLoggedOut(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent e) {
        if (e.getEntity() instanceof net.minecraft.server.level.ServerPlayer sp) LiftService.playerLeaving(sp);
    }

    @SubscribeEvent
    public void onServerStopping(net.neoforged.neoforge.event.server.ServerStoppingEvent e) { LiftService.stopAll(); }

    @SubscribeEvent
    public void onCommands(net.neoforged.neoforge.event.RegisterCommandsEvent e) {
        TestTools.register(e.getDispatcher(), e.getBuildContext());
    }

    @SubscribeEvent
    public void onBreakSpeed(net.neoforged.neoforge.event.entity.player.PlayerEvent.BreakSpeed e) {
        if (!Notches.enabled() || Notches.rawSpeed() || e.getPosition().isEmpty()) return;
        BlockPos pos = e.getPosition().get();
        float total;
        if (e.getEntity().level() instanceof ServerLevel sl) total = Notches.get(sl).total(pos.asLong());
        else total = com.ted.physics.client.ClientNotches.total(pos);
        if (total > 0) e.setNewSpeed(e.getNewSpeed() * Notches.speedFactor(total));
    }

    @SubscribeEvent
    public void onLogin(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) { Hints.once(sp, "field_guide"); Tethers.syncTo(sp); }
    }

    @SubscribeEvent
    public void onDimension(net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerChangedDimensionEvent e) {
        if (e.getEntity() instanceof ServerPlayer sp) { Tethers.forget(sp); Tethers.syncTo(sp); }
    }

    @SubscribeEvent
    public void onClone(net.neoforged.neoforge.event.entity.player.PlayerEvent.Clone e) {
        if (e.getOriginal() instanceof ServerPlayer from && e.getEntity() instanceof ServerPlayer to) Hints.copy(from, to);
    }

    @SubscribeEvent
    public void onPlayerTick(net.neoforged.neoforge.event.tick.PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer sp) || sp.tickCount % 10 != 0) return;
        if (sp.getMainHandItem().is(TedPhysics.LOG_HOOK.get()) || sp.getOffhandItem().is(TedPhysics.LOG_HOOK.get())) {
            Hints.once(sp, "log_hook");
        }
    }
}

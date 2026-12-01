package com.ted.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.util.List;

/** The [structures] config: some structures never, and only a few near world spawn. */
public final class StructureRules {
    private StructureRules() {}

    /** What was turned away / let through since the server started (for the test command). */
    public static final java.util.concurrent.ConcurrentHashMap<String, Integer> SKIPPED = new java.util.concurrent.ConcurrentHashMap<>();
    public static final java.util.concurrent.ConcurrentHashMap<String, Integer> ALLOWED = new java.util.concurrent.ConcurrentHashMap<>();

    public static boolean allowed(Holder<Structure> structure, ChunkPos pos) {
        try {
            if (!Config.STRUCTURES_ENABLED.get()) return true;
            String id = structure.unwrapKey().map(k -> k.location().toString()).orElse(null);
            if (id == null) return true;
            if (matches(id, Config.STRUCTURES_NEVER.get())) {
                SKIPPED.merge("never " + id, 1, Integer::sum);
                return false;
            }
            int r = Config.STRUCTURE_SPAWN_RADIUS.get();
            if (r <= 0 || matches(id, Config.STRUCTURES_NEAR_SPAWN.get())) return true;
            BlockPos spawn = spawn();
            double dx = pos.getMiddleBlockX() - spawn.getX(), dz = pos.getMiddleBlockZ() - spawn.getZ();
            if (dx * dx + dz * dz < (double) r * r) {
                SKIPPED.merge("near spawn " + id, 1, Integer::sum);
                return false;
            }
            ALLOWED.merge(id, 1, Integer::sum);
            return true;
        } catch (Throwable t) {
            return true;
        }
    }

    private static BlockPos spawn() {
        try {
            var server = ServerLifecycleHooks.getCurrentServer();
            if (server != null && server.overworld() != null) return server.overworld().getSharedSpawnPos();
        } catch (Throwable ignored) {}
        return BlockPos.ZERO;
    }

    static boolean matches(String id, List<? extends String> patterns) {
        for (String p : patterns) {
            if (p.endsWith("*") ? id.startsWith(p.substring(0, p.length() - 1)) : id.equals(p)) return true;
        }
        return false;
    }
}

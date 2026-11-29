package com.ted.physics;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/** How far each material can reach without support underneath. */
public final class Materials {
    private static final Map<Block, Integer> CACHE = new IdentityHashMap<>();
    private static Map<ResourceLocation, Integer> overrides = null;
    private static double cachedMultiplier = -1;
    private static List<? extends String> cachedOverrideList = null;

    private Materials() {}

    public static int limit(BlockState state) {
        double mult = Config.SPAN_MULTIPLIER.get();
        List<? extends String> ov = Config.SPAN_OVERRIDES.get();
        if (mult != cachedMultiplier || ov != cachedOverrideList) {
            CACHE.clear();
            overrides = parse(ov);
            cachedMultiplier = mult;
            cachedOverrideList = ov;
        }
        return CACHE.computeIfAbsent(state.getBlock(), b -> compute(state, mult));
    }

    private static Map<ResourceLocation, Integer> parse(List<? extends String> list) {
        Map<ResourceLocation, Integer> m = new HashMap<>();
        for (String s : list) {
            String[] p = s.split("=", 2);
            try {
                ResourceLocation id = ResourceLocation.tryParse(p[0].trim());
                if (id != null) m.put(id, Math.max(1, Integer.parseInt(p[1].trim())));
            } catch (Exception ignored) {
            }
        }
        return m;
    }

    private static int compute(BlockState state, double mult) {
        Block block = state.getBlock();
        ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
        Integer o = overrides.get(id);
        if (o != null) return o;
        return Math.max(1, (int) Math.round(base(state, id.getPath()) * mult));
    }

    private static int base(BlockState s, String name) {
        SoundType snd = s.getSoundType();
        if (name.contains("girder")) return 16;
        if (snd == SoundType.METAL || snd == SoundType.NETHERITE_BLOCK || snd == SoundType.COPPER
                || snd == SoundType.CHAIN || snd == SoundType.ANVIL || snd == SoundType.HEAVY_CORE
                || name.contains("iron") || name.contains("steel") || name.contains("brass")) return 12;
        if (name.contains("obsidian")) return 10;
        if (name.contains("glass") || name.contains("ice")) return 1;
        if (s.is(BlockTags.LEAVES) || s.is(BlockTags.WOOL) || s.is(BlockTags.WOOL_CARPETS)) return 1;
        if (s.is(BlockTags.LOGS)) return 7;
        if (s.is(BlockTags.PLANKS) || s.is(BlockTags.WOODEN_SLABS) || s.is(BlockTags.WOODEN_STAIRS)
                || snd == SoundType.WOOD || snd == SoundType.NETHER_WOOD || snd == SoundType.BAMBOO_WOOD
                || snd == SoundType.CHERRY_WOOD) return 5;
        if (name.contains("concrete") && !name.contains("powder")) return 7;
        if (snd == SoundType.DEEPSLATE || snd == SoundType.DEEPSLATE_BRICKS || snd == SoundType.DEEPSLATE_TILES
                || snd == SoundType.POLISHED_DEEPSLATE) return 7;
        if (snd == SoundType.STONE || snd == SoundType.NETHER_BRICKS || snd == SoundType.TUFF
                || snd == SoundType.TUFF_BRICKS || snd == SoundType.MUD_BRICKS || snd == SoundType.CALCITE
                || snd == SoundType.BASALT || snd == SoundType.NETHERRACK) return 6;
        if (snd == SoundType.GRAVEL || snd == SoundType.SAND || snd == SoundType.GRASS || snd == SoundType.ROOTED_DIRT
                || snd == SoundType.MUD || snd == SoundType.SNOW || snd == SoundType.POWDER_SNOW) return 1;
        float hardness = s.getBlock().defaultDestroyTime();
        if (hardness < 0) return 64; // unbreakable
        return Math.max(2, Math.min(8, Math.round(hardness * 2f)));
    }

    /** Can this block carry load at all (has a collision shape)? */
    public static boolean structural(BlockGetter level, BlockPos pos, BlockState state) {
        return !state.isAir() && !state.getCollisionShape(level, pos).isEmpty();
    }
}

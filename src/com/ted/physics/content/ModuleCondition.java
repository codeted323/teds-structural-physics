package com.ted.physics.content;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.ted.physics.Config;
import net.neoforged.neoforge.common.conditions.ICondition;

/** Recipe condition: {"type": "tedphysics:module", "module": "rope" | "lift" | "rails"}. Off in the config = no recipe. */
public record ModuleCondition(String module) implements ICondition {
    public static final MapCodec<ModuleCondition> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codec.STRING.fieldOf("module").forGetter(ModuleCondition::module)).apply(i, ModuleCondition::new));

    @Override
    public boolean test(IContext context) { return enabled(module); }

    public static boolean enabled(String module) {
        try {
            return switch (module) {
                case "rope" -> Config.ROPE_ENABLED.get();
                case "lift" -> Config.LIFT_ENABLED.get() && Config.ROPE_ENABLED.get();
                case "rails" -> Config.RAILS_ENABLED.get();
                default -> true;
            };
        } catch (Throwable notLoadedYet) {
            return true;
        }
    }

    @Override
    public MapCodec<? extends ICondition> codec() { return CODEC; }
}

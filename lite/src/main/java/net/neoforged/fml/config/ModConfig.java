package net.neoforged.fml.config;

import net.neoforged.neoforge.common.ModConfigSpec;

public record ModConfig(ModConfigSpec getSpec) {
    public enum Type { SERVER }
}

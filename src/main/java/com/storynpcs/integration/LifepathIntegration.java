package com.storynpcs.integration;

import com.dwurdy.lifepath.api.LifepathApi;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.editor.form.EditorCatalog;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.function.Function;

/** Skills, species and specializations of Lifepath. */
final class LifepathIntegration implements Integration {

    LifepathIntegration() {
        LifepathApi.version(); // fails here, and only here, with a Lifepath that has no API yet
    }

    @Override
    public int measure(ServerPlayer player, OutsideKind kind, String target) {
        ResourceLocation id = ResourceLocation.tryParse(target);
        if (id == null) return 0;
        if (kind == LifepathKinds.SKILL_LEVEL) return LifepathApi.level(player, id);
        if (kind == LifepathKinds.SPECIES) return id.equals(LifepathApi.species(player)) ? 1 : 0;
        if (kind == LifepathKinds.SPECIALIZATION) return id.equals(LifepathApi.specialization(player)) ? 1 : 0;
        return 0;
    }

    @Override
    public List<EditorCatalog.Entry> choices(OutsideKind kind) {
        if (kind == LifepathKinds.SPECIES) return entries(LifepathApi.species(), LifepathApi::speciesName);
        if (kind == LifepathKinds.SPECIALIZATION) {
            return entries(LifepathApi.specializations(), LifepathApi::specializationName);
        }
        return entries(LifepathApi.skills(), LifepathApi::skillName);
    }

    private static List<EditorCatalog.Entry> entries(List<ResourceLocation> ids,
                                                     Function<ResourceLocation, Component> name) {
        return ids.stream().map(id -> new EditorCatalog.Entry(id.toString(), name.apply(id).getString())).toList();
    }

    @Override
    public Component name(OutsideKind kind, String target) {
        ResourceLocation id = ResourceLocation.tryParse(target);
        if (id == null) return Component.literal(target);
        if (kind == LifepathKinds.SPECIES) return LifepathApi.speciesName(id);
        return kind == LifepathKinds.SPECIALIZATION ? LifepathApi.specializationName(id) : LifepathApi.skillName(id);
    }

    @Override
    public boolean canGive(ServerPlayer player, OutsideKind kind, String target, int amount) {
        ResourceLocation id = ResourceLocation.parse(target);
        return LifepathApi.level(player, id) < LifepathApi.maxLevel(id);
    }

    @Override
    public void give(ServerPlayer player, OutsideKind kind, String target, int amount) {
        ResourceLocation id = ResourceLocation.parse(target);
        if (kind == LifepathKinds.SKILL_LEVELS) {
            LifepathApi.addLevels(player, id, amount);
        } else {
            LifepathApi.addXp(player, id, amount, ServerSettings.LIFEPATH_MULTIPLY_XP.get());
        }
    }
}

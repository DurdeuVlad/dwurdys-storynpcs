package com.storynpcs.integration;

import com.storynpcs.integration.OutsideKind.Measure;

import java.util.List;

/** What Lifepath knows about a player and can give. */
final class LifepathKinds {

    static final OutsideKind SKILL_LEVEL = OutsideKind.conditionAndStep("lifepath:skill_level", Measure.NUMBER);
    static final OutsideKind SPECIES = OutsideKind.conditionAndStep("lifepath:species", Measure.YES_NO);
    static final OutsideKind SPECIALIZATION =
            OutsideKind.conditionAndStep("lifepath:specialization", Measure.YES_NO);
    static final OutsideKind SKILL_XP = OutsideKind.reward("lifepath:skill_xp");
    static final OutsideKind SKILL_LEVELS = OutsideKind.reward("lifepath:skill_levels");

    static final List<OutsideKind> ALL = List.of(SKILL_LEVEL, SPECIES, SPECIALIZATION, SKILL_XP, SKILL_LEVELS);

    private LifepathKinds() {}
}

package com.storynpcs.editor.npc;

import com.storynpcs.domain.ability.AbilityTrigger;
import com.storynpcs.domain.ability.AbilityType;
import com.storynpcs.domain.ability.NpcAbility;
import com.storynpcs.domain.ai.WaypointPath;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.companion.CompanionProfile;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.faction.FactionStanding;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcAvailability;
import com.storynpcs.domain.npc.NpcBodyPart;
import com.storynpcs.domain.npc.NpcCosmeticPart;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcEmote;
import com.storynpcs.domain.npc.NpcMark;
import com.storynpcs.domain.npc.NpcStats;
import com.storynpcs.domain.npc.NpcVariant;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.domain.npc.TacticalStance;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.role.social.BardRole;
import com.storynpcs.domain.role.social.HealerRole;
import com.storynpcs.domain.role.social.PostmanRole;
import com.storynpcs.domain.role.transporter.TransporterRole;
import com.storynpcs.editor.npc.FormField.Action;
import com.storynpcs.editor.npc.FormField.FormException;
import com.storynpcs.editor.npc.FormField.Kind;
import com.storynpcs.editor.npc.FormField.Option;
import com.storynpcs.editor.npc.FormField.Source;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Builds the rows of {@link NpcForm}, section by section. Times are in seconds
 * here and in ticks in the definition; choices carry the definition's own
 * names as values. A row's language key is its id, so a new row needs a text
 * under {@code gui.storynpcs.npc_form.<id>}, and {@code <id>.hint} when
 * {@link #hinted} is used.
 */
final class FormRows {

    private static final double TICKS = 20.0;

    private final NpcForm form;
    private final NpcDefinition npc;
    private final List<FormField> rows = new ArrayList<>();
    /** While set, new rows only show in "All" mode. */
    private boolean advanced;

    FormRows(NpcForm form) {
        this.form = form;
        this.npc = form.npc();
    }

    List<FormField> build(FormSection section) {
        switch (section) {
            case LOOK -> look();
            case TALK -> talk();
            case FIGHT -> fight();
            case MOVEMENT -> movement();
            case ROLE -> role();
            case ITEMS -> items();
            case AVAILABILITY -> availability();
            case RULES -> rules();
        }
        return List.copyOf(rows);
    }

    // ---- sections ----

    private void look() {
        NpcDisplay display = npc.getDisplay();
        FormField name = text("look.name", 64, display::getName, value -> display.setName(value.trim())).required();
        if (!form.catalog().names().isEmpty()) name.action(Action.RANDOM_NAME);
        hinted(text("look.title", 64, display::getTitle, value -> display.setTitle(value.trim())));
        choice("look.body", "body", NpcVariant.values(), display::getVariant, display::setVariant);
        choice("look.skin_from", "skin_from", NpcDisplay.SkinSource.values(),
                display::getSkinSource, display::setSkinSource);
        switch (display.getSkinSource()) {
            case PLAYER -> text("look.skin_player", 64, display::getSkinPlayer, value -> {
                display.setSkinPlayer(value.trim());
                display.setSkinSource(NpcDisplay.SkinSource.PLAYER);
            }).required();
            case URL -> hinted(text("look.skin_url", 512, display::getSkinUrl, value -> {
                display.setSkinUrl(value.trim());
                display.setSkinSource(NpcDisplay.SkinSource.URL);
            })).required();
            default -> pick("look.skin", Source.TEXTURE, display::getSkinTexture, display::setSkinTexture).required();
        }
        hinted(whole("look.size", 1, 30, display::getModelSize, display::setModelSize));
        choice("look.pose", "pose", NpcAi.AnimationStance.values(),
                npc.getAi()::getAnimationStance, npc.getAi()::setAnimationStance);
        choice("look.show_name", List.of("always", "fighting", "never"), "show_name",
                () -> !display.isShowName() || display.getShowNameMode() == 1 ? "never"
                        : display.getShowNameMode() == 2 ? "fighting" : "always",
                value -> {
                    display.setShowName(!value.equals("never"));
                    display.setShowNameMode(value.equals("never") ? 1 : value.equals("fighting") ? 2 : 0);
                });

        header("look.header.mark");
        NpcMark mark = npc.getEffectiveMarks().isEmpty() ? new NpcMark() : npc.getEffectiveMarks().get(0);
        choice("look.mark", List.of("0", "1", "2", "3", "4"), "mark",
                () -> String.valueOf(Math.min(4, mark.getType())),
                value -> {
                    int type = Integer.parseInt(value);
                    if (mark.getType() == 0 && type != 0 && mark.getColor() == 0xFFFFFF) mark.setColor(0xFFD700);
                    mark.setType(type);
                    replaceFirstMark(type == 0 ? null : mark);
                });
        if (mark.getType() != 0) {
            color("look.mark_color", mark::getColor, mark::setColor);
            hinted(pick("look.mark_quest", Source.QUEST, () -> text(mark.getQuest()),
                    value -> mark.setQuest(id(value))));
        }

        advanced = true;
        header("look.header.details");
        color("look.tint", display::getTint, display::setTint);
        decimal("look.width", 0.1, 8, display::getScaleX, value -> display.setScaleX((float) value));
        decimal("look.height", 0.1, 8, display::getScaleY, value -> display.setScaleY((float) value));
        decimal("look.depth", 0.1, 8, display::getScaleZ, value -> display.setScaleZ((float) value));
        pick("look.cloak", Source.TEXTURE, display::getCloakTexture, display::setCloakTexture);
        hinted(pick("look.glow", Source.TEXTURE, display::getGlowTexture, display::setGlowTexture));
        if (!display.getGlowTexture().isBlank()) {
            toggle("look.glow_in_dark", display::isOverlayGlowing, display::setOverlayGlowing);
        }
        hinted(toggle("look.skin_layers", display::isShowLayers, display::setShowLayers));
        toggle("look.breathing", display::hasLivingAnimation, display::setLivingAnimation);
        toggle("look.invisible", () -> display.getVisibility() == 1, value -> display.setVisibility(value ? 1 : 0));
        toggle("look.statue", () -> display.getHitboxState() == 1, value -> display.setHitboxState(value ? 1 : 0));
        choice("look.boss_bar", List.of("0", "2", "1"), "boss_bar",
                () -> String.valueOf(display.getBossBarMode()),
                value -> display.setBossBarMode(Integer.parseInt(value)));
        if (display.getBossBarMode() != 0) {
            choice("look.boss_bar_color", "boss_bar_color", NpcDisplay.BossBarColor.values(),
                    display::getBossBarColor, display::setBossBarColor);
        }

        header("look.header.parts");
        for (NpcBodyPart part : NpcBodyPart.values()) bodyPart(display, part);
    }

    private void bodyPart(NpcDisplay display, NpcBodyPart part) {
        String id = "look.part." + lower(part);
        NpcCosmeticPart worn = display.getParts().get(part);
        List<Option> styles = new ArrayList<>();
        styles.add(new Option("", FormText.of("option.off")));
        for (int type = 0; type <= part.maxType(); type++) {
            styles.add(new Option(String.valueOf(type), FormText.of("option.style", type + 1)));
        }
        add(id, Kind.CHOICE).options(styles).bind(() -> worn == null ? "" : String.valueOf(worn.type()), value -> {
            if (value.isEmpty()) {
                display.clearPart(part);
            } else {
                display.setPart(new NpcCosmeticPart(part, Integer.parseInt(value),
                        worn == null ? 0xFFFFFF : worn.color(),
                        worn == null ? NpcCosmeticPart.PartBehavior.ANIMATED : worn.behavior()));
            }
        });
        if (worn == null) return;
        // Read again on every change: typing a color does not rebuild the rows.
        Supplier<NpcCosmeticPart> now = () -> display.getParts().getOrDefault(part, worn);
        color(id + ".color", () -> now.get().color(),
                value -> display.setPart(new NpcCosmeticPart(part, now.get().type(), value, now.get().behavior())))
                .label(FormText.of("look.part_color"));
        choice(id + ".motion", "part_motion", NpcCosmeticPart.PartBehavior.values(), () -> now.get().behavior(),
                value -> display.setPart(new NpcCosmeticPart(part, now.get().type(), now.get().color(), value)))
                .label(FormText.of("look.part_motion"));
    }

    private void replaceFirstMark(NpcMark mark) {
        List<NpcMark> marks = new ArrayList<>(npc.getEffectiveMarks());
        if (!marks.isEmpty()) marks.remove(0);
        if (mark != null) marks.add(0, mark);
        npc.setMark(null);
        npc.setMarks(marks);
    }

    private void talk() {
        header("talk.header.conversation");
        hinted(pick("talk.dialogue", Source.DIALOGUE, () -> text(npc.getDialogueId()),
                value -> npc.setDialogueId(id(value))));
        hinted(add(npc.getDialogueId() == null ? "talk.create_dialogue" : "talk.edit_dialogue", Kind.ACTION)
                .action(npc.getDialogueId() == null ? Action.CREATE_DIALOGUE : Action.EDIT_DIALOGUE));

        hinted(header("talk.header.lines"));
        for (NpcVoice.Moment moment : NpcVoice.Moment.values()) {
            // A conversation takes the place of the line on a click; one written earlier stays reachable.
            if (moment == NpcVoice.Moment.INTERACT && npc.getDialogueId() != null
                    && form.lines(moment).isEmpty()) continue;
            advanced = moment == NpcVoice.Moment.KILL;
            lines(moment);
        }
        advanced = true;
        Supplier<NpcVoice> voice = () -> npc.getVoice() == null ? new NpcVoice() : npc.getVoice();
        hinted(whole("talk.idle_seconds", NpcVoice.MIN_IDLE_SECONDS, NpcVoice.MAX_IDLE_SECONDS,
                () -> voice.get().getIdleSeconds(), value -> form.voice().setIdleSeconds(value)))
                .unit("seconds");
        whole("talk.range", 1, NpcVoice.MAX_RANGE, () -> voice.get().getRange(),
                value -> form.voice().setRange(value)).unit("blocks");
        toggle("talk.in_chat", () -> voice.get().isShowInChat(), value -> form.voice().setShowInChat(value));

        advanced = false;
        header("talk.header.sounds");
        for (NpcVoice.Cue cue : NpcVoice.Cue.values()) {
            advanced = cue == NpcVoice.Cue.STEP || cue == NpcVoice.Cue.ATTACK;
            pick("talk.sound." + lower(cue), Source.SOUND, () -> voice.get().soundFor(cue).orElse(""),
                    value -> form.voice().setSound(cue, value));
        }
        advanced = true;
        hinted(decimal("talk.pitch", 0.5, 2, () -> voice.get().getPitch(), value -> form.voice().setPitch((float) value)));
    }

    private void lines(NpcVoice.Moment moment) {
        List<String> said = form.lines(moment);
        String id = "talk.line." + lower(moment);
        FormField last = null;
        // One empty row is always there to type in; it only counts once it has text.
        for (int i = 0; i < Math.max(1, said.size()); i++) {
            int at = i;
            FormField row = add(id + "." + i, Kind.TEXT).maxLength(NpcVoice.MAX_LINE_LENGTH)
                    .label(i == 0 ? FormText.of(id) : FormText.literal(""))
                    .bind(() -> at < said.size() ? said.get(at) : "", value -> {
                        while (said.size() <= at) said.add("");
                        said.set(at, value);
                        form.commitLines(moment);
                    });
            if (said.size() > 1) {
                row.remove(() -> {
                    said.remove(at);
                    form.forget(id + ".");
                    form.commitLines(moment);
                });
            }
            last = row;
        }
        if (said.size() < NpcVoice.MAX_LINES_PER_MOMENT) {
            last.more(() -> {
                if (!said.isEmpty() && !said.get(said.size() - 1).isBlank()) said.add("");
            });
        }
    }

    private void fight() {
        NpcStats stats = npc.getStats();
        NpcAi ai = npc.getAi();
        NpcStats.Ranged ranged = stats.getRanged();
        NpcStats.Melee melee = stats.getMelee();
        hinted(pick("fight.faction", Source.FACTION, () -> text(npc.getFactionId()),
                value -> npc.setFactionId(id(value))));
        hinted(choice("fight.stance", "stance", TacticalStance.values(), ai::getTacticalStance, ai::setTacticalStance));
        hinted(toggle("fight.on_sight", ai::isAttackOnSight, ai::setAttackOnSight));
        if (ai.isAttackOnSight() && npc.getFactionId() == null && ai.getTargetFactionIds().isEmpty()) {
            note("fight.no_enemies");
        }
        decimal("fight.health", 0.5, 100_000, stats::getMaxHealth, stats::setMaxHealth);
        decimal("fight.damage", 0, 10_000, stats::getAttackDamage, stats::setAttackDamage);
        whole("fight.notice", 0, 128, stats::getAggroRange, stats::setAggroRange).unit("blocks");
        choice("fight.defeat", "defeat", NpcStats.Defeat.Mode.values(),
                stats.getDefeat()::getMode, stats.getDefeat()::setMode);
        if (stats.getDefeat().getMode() == NpcStats.Defeat.Mode.HIDE) {
            whole("fight.respawn", 0, 86_400, stats::getRespawnTimeSeconds, stats::setRespawnTimeSeconds).unit("seconds");
        }
        if (stats.getDefeat().getMode() == NpcStats.Defeat.Mode.FLEE) {
            whole("fight.flee_health", 0, 100, stats.getDefeat()::getFleeHealthPercent,
                    stats.getDefeat()::setFleeHealthPercent).unit("percent");
        }

        header("fight.header.ranged");
        toggle("fight.ranged", ranged::isEnabled, ranged::setEnabled);
        if (ranged.isEnabled()) {
            decimal("fight.ranged_damage", 0, 10_000, ranged::getDamage, ranged::setDamage);
            decimal("fight.ranged_range", 0.5, 128, ranged::getRange, ranged::setRange).unit("blocks");
            seconds("fight.ranged_delay", 1, 1_200, ranged::getDelayTicks, ranged::setDelayTicks);
            whole("fight.ranged_accuracy", 0, 100, ranged::getAccuracyPercent, ranged::setAccuracyPercent).unit("percent");
            advanced = true;
            whole("fight.ranged_shots", 1, 16, ranged::getShotCount, ranged::setShotCount);
            seconds("fight.ranged_burst", 1, 600, ranged::getFireRateTicks, ranged::setFireRateTicks);
            decimal("fight.ranged_speed", 0.1, 10, ranged::getProjectileSpeed, ranged::setProjectileSpeed);
            decimal("fight.ranged_size", 0.01, 8, ranged::getProjectileSize, ranged::setProjectileSize);
            decimal("fight.ranged_blast", 0, 64, ranged::getAreaDamage, ranged::setAreaDamage);
            toggle("fight.ranged_gravity", ranged::isGravityAffected, ranged::setGravityAffected);
            toggle("fight.ranged_trail", ranged::hasTrail, ranged::setTrail);
            if (ranged.hasTrail()) {
                pick("fight.ranged_particle", Source.PARTICLE, ranged::getTrailParticleId, ranged::setTrailParticleId);
            }
            pick("fight.ranged_sound", Source.SOUND, ranged::getImpactSoundId, ranged::setImpactSoundId);
            effect("fight.ranged_effect", ranged::getEffectId, ranged::setEffectId,
                    ranged::getEffectDurationTicks, ranged::setEffectDurationTicks,
                    ranged::getEffectAmplifier, ranged::setEffectAmplifier);
        }

        advanced = false;
        hinted(header("fight.header.abilities"));
        for (AbilityType type : AbilityType.values()) ability(type);

        advanced = true;
        header("fight.header.melee");
        seconds("fight.melee_delay", 1, 1_200, melee::getAttackDelayTicks, melee::setAttackDelayTicks);
        decimal("fight.melee_reach", 0.5, 64, melee::getAttackRange, melee::setAttackRange).unit("blocks");
        decimal("fight.melee_knockback", 0, 10, melee::getKnockbackStrength, melee::setKnockbackStrength);
        effect("fight.melee_effect", melee::getEffectId, melee::setEffectId,
                melee::getEffectDurationTicks, melee::setEffectDurationTicks,
                melee::getEffectAmplifier, melee::setEffectAmplifier);

        header("fight.header.tactics");
        choice("fight.target", "target", NpcAi.TargetPriority.values(), ai::getTargetPriority, ai::setTargetPriority);
        choice("fight.tactic", "tactic", NpcAi.TacticalBehavior.values(),
                ai::getTacticalBehavior, ai::setTacticalBehavior);
        if (ai.getTacticalBehavior() != NpcAi.TacticalBehavior.NONE) {
            whole("fight.tactic_radius", 1, 64, ai::getTacticalRadius, ai::setTacticalRadius).unit("blocks");
        }
        toggle("fight.sprint", ai::isSprintToTarget, ai::setSprintToTarget);
        toggle("fight.leap", ai::isLeapAtTarget, ai::setLeapAtTarget);
        toggle("fight.panic", ai::isPanicOnHurt, ai::setPanicOnHurt);
        toggle("fight.avoid", ai::isAvoidTargets, ai::setAvoidTargets);
        toggle("fight.defend_allies", ai::isDefendAllies, ai::setDefendAllies);
        if (ai.isDefendAllies()) {
            whole("fight.ally_radius", 0, 64, ai::getAllyDefenseRadius, ai::setAllyDefenseRadius).unit("blocks");
        }
        hinted(whole("fight.tolerance", 0, 100, ai::getStrikeTolerance, ai::setStrikeTolerance));
        seconds("fight.calm_down", 40, 72_000, ai::getAggroDurationTicks, ai::setAggroDurationTicks);
        hinted(whole("fight.witness", 0, 64, ai::getWitnessRadius, ai::setWitnessRadius)).unit("blocks");
        idList("fight.enemies", Source.FACTION, 64, ai.getTargetFactionIds(), ai::setTargetFactionIds);

        hinted(header("fight.header.resist"));
        var resist = stats.getResistances();
        percent("fight.resist.melee", resist::getMelee, resist::setMelee);
        percent("fight.resist.arrow", resist::getArrow, resist::setArrow);
        percent("fight.resist.explosion", resist::getExplosion, resist::setExplosion);
        percent("fight.resist.knockback", resist::getKnockback, resist::setKnockback);
        header("fight.header.immune");
        var immune = stats.getImmunities();
        toggle("fight.immune.potion", immune::isPotion, immune::setPotion);
        toggle("fight.immune.fall", immune::isFall, immune::setFall);
        toggle("fight.immune.fire", immune::isFire, immune::setFire);
        toggle("fight.immune.sunlight", immune::isSunlight, immune::setSunlight);
        toggle("fight.immune.drowning", immune::isDrowning, immune::setDrowning);
        toggle("fight.immune.cobweb", immune::isCobweb, immune::setCobweb);

        header("fight.header.life");
        decimal("fight.regen", 0, 1_000, stats::getHealthRegenPerSecond, stats::setHealthRegenPerSecond);
        decimal("fight.combat_regen", 0, 1_000, stats::getCombatRegenPerSecond, stats::setCombatRegenPerSecond);
        whole("fight.xp", 0, 100_000, stats::getXpReward, stats::setXpReward);
        choice("fight.creature", "creature", NpcStats.CreatureType.values(),
                stats::getCreatureType, stats::setCreatureType);
        hinted(pick("fight.transform", Source.NPC, () -> text(ai.getDefeatTransformId()),
                value -> ai.setDefeatTransformId(id(value))));
    }

    private void effect(String id, Supplier<String> effect, Consumer<String> setEffect,
                        IntSupplier ticks, IntConsumer setTicks, IntSupplier level, IntConsumer setLevel) {
        pick(id, Source.EFFECT, effect, value -> {
            setEffect.accept(value);
            // An effect with no duration does nothing, which is never what picking one means.
            if (!value.isBlank() && ticks.getAsInt() == 0) setTicks.accept(100);
        }).label(FormText.of("fight.effect"));
        if (effect.get() == null || effect.get().isBlank()) return;
        seconds(id + "_time", 0, 6_000, ticks, setTicks).label(FormText.of("fight.effect_time"));
        whole(id + "_level", 1, 5, () -> level.getAsInt() + 1, value -> setLevel.accept(value - 1))
                .label(FormText.of("fight.effect_level"));
    }

    /** One switch per ability type. A definition may hold several of a type; those stay as they are. */
    private void ability(AbilityType type) {
        String id = "fight.ability." + lower(type);
        List<NpcAbility> same = npc.getAbilities().stream().filter(a -> a.getType() == type).toList();
        FormField row = hinted(toggle(id, () -> !same.isEmpty(), on -> {
            List<NpcAbility> all = new ArrayList<>(npc.getAbilities());
            all.removeIf(a -> a.getType() == type);
            if (on) {
                NpcAbility added = new NpcAbility(type, defaultTrigger(type));
                added.setCooldownTicks(type == AbilityType.BLOCK ? 60 : 100);
                added.setChance(type == AbilityType.BLOCK || type == AbilityType.SMASH ? 0.3 : 1.0);
                if (type == AbilityType.SMASH) added.setBonusDamage(3.0);
                all.add(added);
            }
            npc.setAbilities(all);
        }));
        if (same.isEmpty()) return;
        if (same.size() > 1) {
            row.label(FormText.of("fight.ability.several", FormText.of(id), same.size()));
            return;
        }
        NpcAbility ability = same.get(0);
        boolean before = advanced;
        advanced = true;
        List<AbilityTrigger> triggers = Arrays.stream(AbilityTrigger.values()).filter(type::allows).toList();
        if (triggers.size() > 1) {
            choice(id + ".when", "ability_when", triggers.toArray(AbilityTrigger[]::new),
                    ability::getTrigger, ability::setTrigger).label(FormText.of("fight.ability_when"));
        }
        whole(id + ".chance", 1, 100, () -> (int) Math.round(ability.getChance() * 100),
                value -> ability.setChance(value / 100.0)).label(FormText.of("fight.ability_chance"))
                .unit("percent");
        seconds(id + ".cooldown", 0, (int) NpcAbility.MAX_COOLDOWN_TICKS, () -> (int) ability.getCooldownTicks(),
                ability::setCooldownTicks).label(FormText.of("fight.ability_cooldown"));
        switch (type) {
            case BLOCK -> whole(id + ".amount", 0, 100,
                    () -> (int) Math.round((1 - ability.effectiveDamageMultiplier()) * 100),
                    value -> ability.setDamageMultiplier(1 - value / 100.0))
                    .label(FormText.of("fight.ability_blocked")).unit("percent");
            case PULL, PUSH -> {
                abilityRange(id, ability);
                decimal(id + ".strength", 0, NpcAbility.MAX_STRENGTH, ability::effectiveStrength,
                        ability::setStrength).label(FormText.of("fight.ability_strength"));
            }
            case SMASH -> decimal(id + ".bonus", 0, NpcAbility.MAX_BONUS_DAMAGE, ability::effectiveBonusDamage,
                    ability::setBonusDamage).label(FormText.of("fight.ability_bonus"));
            case SNARE -> {
                abilityRange(id, ability);
                seconds(id + ".time", 1, NpcAbility.MAX_DURATION_TICKS, ability::effectiveDurationTicks,
                        ability::setDurationTicks).label(FormText.of("fight.effect_time"));
                whole(id + ".level", 1, NpcAbility.MAX_AMPLIFIER + 1, () -> ability.effectiveAmplifier() + 1,
                        value -> ability.setAmplifier(value - 1)).label(FormText.of("fight.effect_level"));
            }
            case TELEPORT -> abilityRange(id, ability);
        }
        advanced = before;
    }

    private void abilityRange(String id, NpcAbility ability) {
        decimal(id + ".range", NpcAbility.MIN_RANGE, NpcAbility.MAX_RANGE, ability::effectiveRange,
                ability::setRange).label(FormText.of("fight.ability_range")).unit("blocks");
    }

    private static AbilityTrigger defaultTrigger(AbilityType type) {
        for (AbilityTrigger trigger : List.of(AbilityTrigger.UPDATE, AbilityTrigger.ATTACK, AbilityTrigger.DAMAGED)) {
            if (type.allows(trigger)) return trigger;
        }
        throw new IllegalStateException("ability type " + type + " allows no trigger");
    }

    private void movement() {
        NpcAi ai = npc.getAi();
        hinted(choice("move.type", "movement", NpcAi.MovementType.values(),
                () -> ai.getMovementType() == null ? NpcAi.MovementType.STANDING : ai.getMovementType(),
                ai::setMovementType));
        NpcAi.MovementType type = ai.getMovementType();
        if (type == NpcAi.MovementType.WANDERING) {
            whole("move.range", 0, 128, ai::getWalkingRange, ai::setWalkingRange).unit("blocks");
        }
        if (type == NpcAi.MovementType.PATHING) {
            WaypointPath path = ai.getWaypointPath();
            note("move.path", path.size());
            choice("move.path_mode", "path_mode", WaypointPath.PatrolMode.values(), path::getMode, path::setMode);
        }
        hinted(decimal("move.speed", 0, 5, npc.getStats()::getMovementSpeed, npc.getStats()::setMovementSpeed));
        hinted(toggle("move.go_home", ai::isReturnToStart, ai::setReturnToStart));
        toggle("move.look_at_players", ai::isWatchClosest, ai::setWatchClosest);
        toggle("move.doors", ai::isDoorInteract, ai::setDoorInteract);
        advanced = true;
        toggle("move.break_doors", ai::isDoorBust, ai::setDoorBust);
        toggle("move.avoid_water", ai::isAvoidWater, ai::setAvoidWater);
        toggle("move.seek_shade", ai::isSeekShade, ai::setSeekShade);
        toggle("move.shelter", ai::isShelterIndoors, ai::setShelterIndoors);
    }

    private void role() {
        header("role.header.services");
        int offers = npc.getTrader() == null ? 0 : npc.getTrader().getListings().size();
        hinted(add("role.trade", Kind.ACTION).action(Action.OPEN_TRADE)
                .label(npc.getTrader() == null && npc.getBanker() == null ? FormText.of("role.trade")
                        : npc.getBanker() == null ? FormText.of("role.trade_shop", offers)
                        : npc.getTrader() == null ? FormText.of("role.trade_bank")
                        : FormText.of("role.trade_both", offers)));
        travel();
        hire();
        mail();
        header("role.header.job");
        job();
        advanced = true;
        header("role.header.support");
        healer();
        bard();
    }

    private void travel() {
        TransporterRole travel = npc.getTransporter();
        hinted(toggle("role.travel", () -> travel != null,
                on -> npc.setTransporter(on ? new TransporterRole() : null)));
        if (travel == null) return;
        idList("role.destinations", Source.TRANSPORT, 64, travel.getOfferedDestinationIds(),
                travel::setOfferedDestinationIds);
        hinted(whole("role.travel_fee", -1, 100_000, travel::getFeeOverride, travel::setFeeOverride)).unit("emeralds");
    }

    private void hire() {
        CompanionProfile hire = npc.getCompanion();
        hinted(toggle("role.hire", () -> hire != null, on -> npc.setCompanion(on ? new CompanionProfile() : null)));
        if (hire == null) return;
        whole("role.wage", 0, 100_000, hire::getWageAmount, hire::setWageAmount).unit("emeralds");
        advanced = true;
        // A Minecraft day is 24000 ticks; wages are thought of in days.
        decimal("role.wage_days", 0.1, 100, () -> hire.getWageIntervalTicks() / 24_000.0,
                value -> hire.setWageIntervalTicks((int) Math.round(value * 24_000))).unit("days");
        choice("role.unpaid", "unpaid", CompanionProfile.InsufficientFundsPolicy.values(),
                hire::getInsufficientFundsPolicy, hire::setInsufficientFundsPolicy);
        choice("role.owner_away", "owner_away", CompanionProfile.UnloadPolicy.values(),
                hire::getUnloadPolicy, hire::setUnloadPolicy);
        toggle("role.defend_owner", npc.getAi()::isDefendOwner, npc.getAi()::setDefendOwner);
        advanced = false;
    }

    private void mail() {
        PostmanRole mail = npc.getPostman();
        hinted(toggle("role.mail", () -> mail != null, on -> npc.setPostman(on ? new PostmanRole() : null)));
        if (mail == null) return;
        whole("role.mail_fee", 0, 100_000, mail::getFeePerMessage, mail::setFeePerMessage).unit("emeralds");
    }

    private void job() {
        JobConfig job = npc.getJob();
        List<Option> jobs = new ArrayList<>();
        jobs.add(new Option("", FormText.of("option.none")));
        for (JobType type : JobType.values()) jobs.add(option("job", type));
        FormField row = add("role.job", Kind.CHOICE).options(jobs)
                .bind(() -> job == null || job.getType() == null ? "" : job.getType().name(), value -> {
                    form.forget("role.job_");
                    npc.setJob(value.isEmpty() ? null : new JobConfig(JobType.valueOf(value)));
                });
        if (job == null || job.getType() == null) return;
        row.hint(FormText.of("role.job_hint." + lower(job.getType())));
        switch (job.getType()) {
            case HEALER, BARD, GUARD -> decimal("role.job_radius", 0.5, 64,
                    job::getEffectRadiusBlocks, job::setEffectRadiusBlocks).unit("blocks");
            case FARMER -> decimal("role.job_radius", 0.5, 64,
                    job::getWorkRadiusBlocks, job::setWorkRadiusBlocks).unit("blocks");
            case CHUNK_LOADER -> hinted(whole("role.job_chunks", 0, 4, job::getChunkRadius, job::setChunkRadius));
            case SPAWNER -> {
                pick("role.job_spawn", Source.NPC, () -> text(job.getSpawnDefinitionId()),
                        value -> job.setSpawnDefinitionId(id(value))).required();
                whole("role.job_spawn_count", 1, 32, job::getSpawnCount, job::setSpawnCount);
                whole("role.job_spawn_max", 1, 64, job::getMaxSpawnedAlive, job::setMaxSpawnedAlive);
            }
            case ITEM_GIVER -> {
                pick("role.job_item", Source.ITEM, () -> text(job.getItemId()),
                        value -> job.setItemId(id(value))).required();
                whole("role.job_item_count", 1, 64, job::getItemCount, job::setItemCount);
                seconds("role.job_item_wait", 0, Integer.MAX_VALUE,
                        job::getInteractionCooldownTicks, job::setInteractionCooldownTicks);
            }
            case BUILDER -> {
                pick("role.job_building", Source.SCHEMATIC, () -> text(job.getBuildSchematicId()),
                        value -> job.setBuildSchematicId(id(value))).required();
                hinted(toggle("role.job_maintain", job::isBuildMaintain, job::setBuildMaintain));
            }
            case PUPPET -> puppet(job);
            case CONVERSATION -> pick("role.job_script", Source.SCRIPT, () -> text(job.getScriptId()),
                    value -> job.setScriptId(id(value)));
            case FOLLOWER -> { }
        }
        if (job.getType() != JobType.FOLLOWER && job.getType() != JobType.ITEM_GIVER) {
            seconds("role.job_every", 1, 72_000, job::getTickPeriod, job::setTickPeriod);
        }
        advanced = true;
        toggle("role.job_enabled", job::isEnabled, job::setEnabled);
        advanced = false;
    }

    /** A puppet plays one emote, or all of them in turn. */
    private void puppet(JobConfig job) {
        List<Option> emotes = new ArrayList<>();
        emotes.add(new Option("", FormText.of("option.emote.all")));
        for (NpcEmote emote : NpcEmote.values()) {
            if (emote != NpcEmote.NONE) {
                emotes.add(new Option("storynpcs:" + lower(emote), FormText.of("option.emote." + lower(emote))));
            }
        }
        add("role.job_emote", Kind.CHOICE).options(emotes)
                .bind(() -> text(job.getScriptId()), value -> job.setScriptId(id(value)));
    }

    private void healer() {
        HealerRole healer = npc.getHealer();
        hinted(toggle("role.healer", () -> healer != null, on -> npc.setHealer(on ? new HealerRole() : null)));
        if (healer == null) return;
        decimal("role.heal_amount", 0.5, 100, healer::getHealAmount,
                value -> healer.setHealAmount((float) value)).unit("health");
        decimal("role.heal_range", 0.5, 64, healer::getRangeBlocks, healer::setRangeBlocks).unit("blocks");
        seconds("role.heal_wait", 0, 72_000, healer::getCooldownTicks, healer::setCooldownTicks);
        choice("role.heal_who", "heal_who", HealerRole.TargetPolicy.values(),
                healer::getTargetPolicy, healer::setTargetPolicy);
    }

    private void bard() {
        BardRole bard = npc.getBard();
        hinted(toggle("role.bard", () -> bard != null, on -> npc.setBard(on ? new BardRole() : null)));
        if (bard == null) return;
        pick("role.bard_effect", Source.EFFECT, () -> text(bard.getBuffEffect()),
                value -> bard.setBuffEffect(id(value)));
        decimal("role.bard_range", 0.5, 64, bard::getEffectRadiusBlocks, bard::setEffectRadiusBlocks).unit("blocks");
        seconds("role.bard_time", 0, 6_000, bard::getPlayDurationTicks, bard::setPlayDurationTicks);
        seconds("role.bard_wait", 0, 72_000, bard::getCooldownTicks, bard::setCooldownTicks);
    }

    private void items() {
        var inventory = npc.getInventory();
        note("items.summary", inventory.getEquipment().size(),
                inventory.getDrops().stream().filter(drop -> drop != null && drop.getItem() != null).count());
        add("items.open", Kind.ACTION).action(Action.OPEN_ITEMS);
        whole("items.min_xp", 0, 100_000, inventory::getMinExp, inventory::setMinExp);
        whole("items.max_xp", 0, 100_000, inventory::getMaxExp, inventory::setMaxExp);
    }

    private void availability() {
        List<DialogueCondition> conditions = form.conditions();
        note(conditions.isEmpty() ? "seen.everyone" : "seen.only");
        for (int i = 0; i < conditions.size(); i++) condition(conditions, i);
        if (conditions.size() < NpcAvailability.MAX_CONDITIONS) {
            add("seen.add", Kind.ACTION).run(() -> {
                List<DialogueCondition> more = new ArrayList<>(conditions);
                more.add(fresh(DialogueCondition.Type.QUEST_STATUS));
                setConditions(more);
            });
        }
        NpcAvailability availability = npc.getAvailability();
        if (conditions.isEmpty() || availability == null) return;
        header("seen.header.others");
        hinted(choice("seen.otherwise", "otherwise", NpcAvailability.Otherwise.values(),
                availability::getOtherwise, availability::setOtherwise));
        if (availability.getOtherwise() == NpcAvailability.Otherwise.REFUSE) {
            text("seen.refusal", NpcVoice.MAX_LINE_LENGTH, availability::getRefusal, availability::setRefusal);
        }
    }

    private void setConditions(List<DialogueCondition> conditions) {
        if (npc.getAvailability() == null) npc.setAvailability(new NpcAvailability());
        npc.getAvailability().setConditions(conditions);
        form.forget("seen.if.");
    }

    /** A condition as it starts out: complete except for what only the author can choose. */
    private static DialogueCondition fresh(DialogueCondition.Type type) {
        return switch (type) {
            case QUEST_STATUS -> new DialogueCondition(type, "", "==", "COMPLETED");
            case FACTION_STANDING -> new DialogueCondition(type, "", "==", "FRIENDLY");
            case FACTION_POINTS -> new DialogueCondition(type, "", ">=", "0");
            case HAS_ITEM -> new DialogueCondition(type, "", ">=", "1");
            case HAS_PERMISSION -> new DialogueCondition(type, "2", "==", "");
            case DIALOGUE_SEEN -> new DialogueCondition(type, "", "==", "true");
            case TIME_OF_DAY -> new DialogueCondition(type, "DAY", "==", "");
            case PLAYER_LEVEL -> new DialogueCondition(type, "LEVEL", ">=", "10");
            case SCOREBOARD -> new DialogueCondition(type, "", ">=", "1");
        };
    }

    private void condition(List<DialogueCondition> conditions, int at) {
        DialogueCondition condition = conditions.get(at);
        String id = "seen.if." + at;
        choice(id + ".type", "condition", DialogueCondition.Type.values(), condition::getType, type -> {
            List<DialogueCondition> changed = new ArrayList<>(conditions);
            changed.set(at, fresh(type));
            setConditions(changed);
        }).label(FormText.of("seen.condition", at + 1)).remove(() -> {
            List<DialogueCondition> fewer = new ArrayList<>(conditions);
            fewer.remove(at);
            setConditions(fewer);
        });
        Supplier<String> target = condition::getTarget;
        Consumer<String> setTarget = condition::setTarget;
        switch (condition.getType()) {
            case QUEST_STATUS -> {
                pick(id + ".target", Source.QUEST, target, setTarget).required().label(FormText.of("seen.quest"));
                operator(id, condition, "==", "!=");
                choice(id + ".value", "quest_status", QuestProgressState.Status.values(),
                        () -> parsed(QuestProgressState.Status.class, condition.getValue(),
                                QuestProgressState.Status.COMPLETED),
                        value -> condition.setValue(value.name())).label(FormText.of("seen.quest_status"));
            }
            case FACTION_STANDING -> {
                pick(id + ".target", Source.FACTION, target, setTarget).required().label(FormText.of("seen.faction"));
                choice(id + ".value", "standing", FactionStanding.values(),
                        () -> parsed(FactionStanding.class, condition.getValue(), FactionStanding.FRIENDLY),
                        value -> condition.setValue(value.name())).label(FormText.of("seen.standing"));
            }
            case FACTION_POINTS -> {
                pick(id + ".target", Source.FACTION, target, setTarget).required().label(FormText.of("seen.faction"));
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, -1_000_000, 1_000_000).label(FormText.of("seen.points"));
            }
            case HAS_ITEM -> {
                pick(id + ".target", Source.ITEM, target, setTarget).required().label(FormText.of("seen.item"));
                amount(id, condition, 1, 10_000).label(FormText.of("seen.amount"));
            }
            case HAS_PERMISSION -> text(id + ".target", 128, target, value -> setTarget.accept(value.trim()))
                    .required().label(FormText.of("seen.permission")).hint(FormText.of("seen.permission.hint"));
            case DIALOGUE_SEEN -> {
                pick(id + ".target", Source.DIALOGUE, target, setTarget).required().label(FormText.of("seen.dialogue"));
                choice(id + ".value", List.of("true", "false"), "dialogue_seen",
                        () -> "false".equalsIgnoreCase(condition.getValue()) ? "false" : "true",
                        condition::setValue).label(FormText.of("seen.dialogue_state"));
            }
            case TIME_OF_DAY -> choice(id + ".target", List.of("DAY", "NIGHT"), "time",
                    () -> condition.getTarget().trim().toUpperCase(Locale.ROOT), setTarget)
                    .label(FormText.of("seen.time"));
            case PLAYER_LEVEL -> {
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, 0, 1_000_000).label(FormText.of("seen.level"));
            }
            case SCOREBOARD -> {
                text(id + ".target", 128, target, value -> setTarget.accept(value.trim()))
                        .required().label(FormText.of("seen.objective"));
                operator(id, condition, ">=", "<=", ">", "<", "==");
                amount(id, condition, Integer.MIN_VALUE, Integer.MAX_VALUE).label(FormText.of("seen.score"));
            }
        }
    }

    private void operator(String id, DialogueCondition condition, String... operators) {
        List<Option> options = Arrays.stream(operators)
                .map(op -> new Option(op, FormText.of("option.compare." + switch (op) {
                    case "==" -> "is";
                    case "!=" -> "is_not";
                    case ">=" -> "at_least";
                    case "<=" -> "at_most";
                    case ">" -> "more_than";
                    default -> "less_than";
                }))).toList();
        add(id + ".operator", Kind.CHOICE).label(FormText.of("seen.compare")).options(options)
                .bind(() -> condition.getOperator() == null || condition.getOperator().isBlank()
                        ? "==" : condition.getOperator().trim(), condition::setOperator);
    }

    private FormField amount(String id, DialogueCondition condition, int min, int max) {
        return add(id + ".value", Kind.NUMBER).required()
                .bind(() -> condition.getValue() == null || condition.getValue().isBlank()
                                ? "1" : condition.getValue().trim(),
                        value -> condition.setValue(String.valueOf(number(value, min, max, true).intValue())));
    }

    private void rules() {
        note("rules.summary", npc.getRules() == null ? 0 : npc.getRules().size());
        hinted(add("rules.open", Kind.ACTION).action(Action.OPEN_RULES));
        advanced = true;
        idList("rules.scripts", Source.SCRIPT, 64, new LinkedHashSet<>(npc.getScripts()),
                ids -> npc.setScripts(new ArrayList<>(ids)));
    }

    // ---- row kinds ----

    private FormField add(String id, Kind kind) {
        FormField row = new FormField(id, kind, FormText.of(id)).advanced(advanced);
        rows.add(row);
        return row;
    }

    /** Adds the tooltip that explains the row. */
    private static FormField hinted(FormField row) {
        return row.hint(FormText.of(row.id() + ".hint"));
    }

    private FormField header(String id) { return add(id, Kind.HEADER); }

    private void note(String id, Object... args) { add(id, Kind.NOTE).label(FormText.of(id, args)); }

    private FormField text(String id, int maxLength, Supplier<String> read, Consumer<String> write) {
        return add(id, Kind.TEXT).maxLength(maxLength).bind(() -> read.get() == null ? "" : read.get(), write);
    }

    private FormField pick(String id, Source source, Supplier<String> read, Consumer<String> write) {
        return add(id, Kind.PICK).source(source).maxLength(512)
                .bind(() -> read.get() == null ? "" : read.get(), write);
    }

    private FormField toggle(String id, BooleanSupplier read, Consumer<Boolean> write) {
        return add(id, Kind.TOGGLE).bind(() -> String.valueOf(read.getAsBoolean()),
                value -> write.accept(Boolean.parseBoolean(value)));
    }

    private FormField whole(String id, int min, int max, IntSupplier read, IntConsumer write) {
        return add(id, Kind.NUMBER).required().bind(() -> String.valueOf(read.getAsInt()),
                value -> write.accept(number(value, min, max, true).intValue()));
    }

    private FormField decimal(String id, double min, double max, DoubleSupplier read, DoubleConsumer write) {
        return add(id, Kind.NUMBER).required().bind(() -> plain(read.getAsDouble()),
                value -> write.accept(number(value, min, max, false).doubleValue()));
    }

    /** Ticks in the definition, seconds on screen. */
    private FormField seconds(String id, int minTicks, int maxTicks, IntSupplier read, IntConsumer write) {
        return add(id, Kind.NUMBER).required().bind(() -> plain(read.getAsInt() / TICKS),
                value -> write.accept((int) Math.round(
                        number(value, minTicks / TICKS, maxTicks / TICKS, false).doubleValue() * TICKS))).unit("seconds");
    }

    /** Resistances run from 0 (double damage) over 1 (normal) to 2 (immune); shown as -100 to 100 percent. */
    private void percent(String id, DoubleSupplier read, DoubleConsumer write) {
        whole(id, -100, 100, () -> (int) Math.round((read.getAsDouble() - 1) * 100),
                value -> write.accept(1 + value / 100.0)).unit("percent");
    }

    private FormField color(String id, IntSupplier read, IntConsumer write) {
        return add(id, Kind.COLOR).required().maxLength(7)
                .bind(() -> String.format(Locale.ROOT, "#%06X", read.getAsInt()), value -> {
                    String hex = value.trim().startsWith("#") ? value.trim().substring(1) : value.trim();
                    if (!hex.matches("[0-9a-fA-F]{6}")) throw new FormException(FormText.of("error.color"));
                    write.accept(Integer.parseInt(hex, 16));
                });
    }

    private <E extends Enum<E>> FormField choice(String id, String group, E[] values,
                                                Supplier<E> read, Consumer<E> write) {
        return add(id, Kind.CHOICE).options(Arrays.stream(values).map(value -> option(group, value)).toList())
                .bind(() -> read.get() == null ? "" : read.get().name(), value -> write.accept(
                        Arrays.stream(values).filter(v -> v.name().equals(value)).findFirst().orElseThrow()));
    }

    private FormField choice(String id, List<String> values, String group,
                             Supplier<String> read, Consumer<String> write) {
        return add(id, Kind.CHOICE).options(values.stream().map(value -> new Option(value,
                FormText.of("option." + group + "." + value.toLowerCase(Locale.ROOT)))).toList()).bind(read, write);
    }

    private static Option option(String group, Enum<?> value) {
        return new Option(value.name(), FormText.of("option." + group + "." + lower(value)));
    }

    /** A set of ids: one row each, and one empty row to add the next. */
    private void idList(String id, Source source, int max, Set<NamespacedId> ids,
                        Consumer<Set<NamespacedId>> write) {
        List<NamespacedId> all = new ArrayList<>(ids);
        for (int i = 0; i <= all.size() && i < max; i++) {
            int at = i;
            boolean isNew = i == all.size();
            FormField row = pick(id + "." + i, source, () -> isNew ? "" : text(all.get(at)), value -> {
                NamespacedId chosen = id(value);
                List<NamespacedId> changed = new ArrayList<>(all);
                if (!isNew) changed.remove(at);
                if (chosen != null) changed.add(Math.min(at, changed.size()), chosen);
                write.accept(new LinkedHashSet<>(changed));
            }).label(i == 0 ? FormText.of(id) : FormText.literal(""));
            if (!isNew) {
                row.remove(() -> {
                    List<NamespacedId> fewer = new ArrayList<>(all);
                    fewer.remove(at);
                    write.accept(new LinkedHashSet<>(fewer));
                    form.forget(id + ".");
                });
            }
        }
    }

    // ---- values ----

    private static BigDecimal number(String value, double min, double max, boolean whole) {
        BigDecimal number;
        try {
            // A comma is what half the world types for a decimal point.
            number = new BigDecimal(value.trim().replace(',', '.'));
        } catch (NumberFormatException e) {
            throw new FormException(FormText.of("error.number"));
        }
        if (whole && number.stripTrailingZeros().scale() > 0) {
            throw new FormException(FormText.of("error.whole_number"));
        }
        if (number.compareTo(BigDecimal.valueOf(min)) < 0 || number.compareTo(BigDecimal.valueOf(max)) > 0) {
            throw new FormException(FormText.of("error.range", plain(min), plain(max)));
        }
        return number;
    }

    private static String plain(double value) {
        String text = BigDecimal.valueOf(value).setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
        return text.equals("-0") ? "0" : text;
    }

    private static NamespacedId id(String value) {
        if (value.isBlank()) return null;
        try {
            return NamespacedId.of(value.trim());
        } catch (IllegalArgumentException e) {
            throw new FormException(FormText.of("error.id"));
        }
    }

    private static String text(NamespacedId id) { return id == null ? "" : id.toString(); }

    private static <E extends Enum<E>> E parsed(Class<E> type, String value, E fallback) {
        for (E constant : type.getEnumConstants()) {
            if (constant.name().equalsIgnoreCase(value == null ? "" : value.trim())) return constant;
        }
        return fallback;
    }

    private static String lower(Enum<?> value) { return value.name().toLowerCase(Locale.ROOT); }
}

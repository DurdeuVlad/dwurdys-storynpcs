package com.storynpcs.editor.npc;

import com.storynpcs.domain.auction.ItemFilter;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.ability.AbilityTrigger;
import com.storynpcs.domain.ability.AbilityType;
import com.storynpcs.domain.ability.NpcAbility;
import com.storynpcs.domain.ai.WaypointPath;
import com.storynpcs.domain.animation.AnimationMoment;
import com.storynpcs.domain.companion.CompanionProfile;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobEffect;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcAvailability;
import com.storynpcs.domain.npc.NpcBodyLimb;
import com.storynpcs.domain.npc.NpcBodyPart;
import com.storynpcs.domain.npc.NpcCosmeticPart;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.npc.NpcLimbScale;
import com.storynpcs.domain.npc.NpcMark;
import com.storynpcs.domain.npc.NpcStats;
import com.storynpcs.domain.npc.NpcVariant;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.domain.npc.TacticalStance;
import com.storynpcs.domain.role.social.BardRole;
import com.storynpcs.domain.role.social.HealerRole;
import com.storynpcs.domain.role.social.PostmanRole;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.domain.role.smith.UpgradeCost;
import com.storynpcs.domain.role.smith.UpgradeStep;
import com.storynpcs.domain.role.trainer.Lesson;
import com.storynpcs.domain.role.auction.AuctioneerRole;
import com.storynpcs.domain.role.trainer.TrainerRole;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.domain.role.trader.TraderRole;
import com.storynpcs.domain.role.transporter.TransporterRole;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Action;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Option;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.integration.FarmersDelightKinds;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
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
final class FormRows extends RowBuilder {

    /** More than one NPC needs; each is a few rows. */
    private static final int MAX_SPELLS = 16;

    /** The other variants are mobs, which have a list of their own. */
    private static final NpcVariant[] HUMAN_BODIES = Arrays.stream(NpcVariant.values())
            .filter(NpcVariant::isHumanoid).toArray(NpcVariant[]::new);

    private final NpcForm form;
    private final NpcDefinition npc;

    FormRows(NpcForm form) {
        super(form);
        this.form = form;
        this.npc = form.npc();
    }

    List<FormField> build(FormSection section) {
        switch (section) {
            case LOOK -> look();
            case TALK -> talk();
            case FIGHT -> fight();
            case BOSS -> { return new BossRows(form).build(); }
            case MOVEMENT -> movement();
            case DAY -> { return new DayRows(form).build(); }
            case ROLE -> role();
            case ITEMS -> items();
            case AVAILABILITY -> availability();
            case RULES -> rules();
        }
        return rows();
    }

    // ---- sections ----

    private void look() {
        NpcDisplay display = npc.getDisplay();
        FormField name = text("look.name", 64, display::getName, value -> display.setName(value.trim())).required();
        List<String> names = form.catalog().names();
        if (!names.isEmpty()) {
            name.side(FormText.literal("🎲"), null, () -> form.set(name,
                    names.get((names.indexOf(display.getName()) + 1) % names.size())));
        }
        hinted(text("look.title", 64, display::getTitle, value -> display.setTitle(value.trim())));
        hinted(pick("look.mob", Source.MOB, display::mobId, value -> {
            display.becomeMob(value.trim());
            form.forget("look.mob_");
        })).whenEmpty(FormText.of("look.mob_none"));
        if (display.isMob()) mob(display);
        else human(display);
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

        if (!display.isMob()) animations(display);

        advanced = true;
        header("look.header.details");
        color("look.tint", display::getTint, display::setTint);
        decimal("look.width", 0.1, 8, display::getScaleX, value -> display.setScaleX((float) value));
        decimal("look.height", 0.1, 8, display::getScaleY, value -> display.setScaleY((float) value));
        decimal("look.depth", 0.1, 8, display::getScaleZ, value -> display.setScaleZ((float) value));
        toggle("look.invisible", () -> display.getVisibility() == 1, value -> display.setVisibility(value ? 1 : 0));
        toggle("look.statue", () -> display.getHitboxState() == 1, value -> display.setHitboxState(value ? 1 : 0));
        choice("look.boss_bar", List.of("0", "2", "1"), "boss_bar",
                () -> String.valueOf(display.getBossBarMode()),
                value -> display.setBossBarMode(Integer.parseInt(value)));
        if (display.getBossBarMode() != 0) {
            choice("look.boss_bar_color", "boss_bar_color", NpcDisplay.BossBarColor.values(),
                    display::getBossBarColor, display::setBossBarColor);
            hinted(toggle("look.secret_boss", display::isSecretBoss, display::setSecretBoss));
        }

        if (!display.isMob()) humanDetails(display);
    }

    private void human(NpcDisplay display) {
        choice("look.body", "body", HUMAN_BODIES, display::getVariant, display::setVariant);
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
            case PAINTED -> hinted(pick("look.skin_painted", Source.SKIN, display::getSkinPainted, value -> {
                display.setSkinPainted(value);
                display.setSkinSource(NpcDisplay.SkinSource.PAINTED);
            })).required();
            default -> pick("look.skin", Source.TEXTURE, display::getSkinTexture, display::setSkinTexture).required();
        }
        hinted(add("look.paint", Kind.ACTION)).action(Action.OPEN_SKIN);
    }

    /** These move the parts of the human figure; a mob moves in its own way. */
    private void animations(NpcDisplay display) {
        hinted(header("look.header.animations"));
        for (AnimationMoment moment : AnimationMoment.values()) {
            advanced = moment == AnimationMoment.ATTACKING || moment == AnimationMoment.WORKING;
            hinted(pick("look.animation." + lower(moment), Source.ANIMATION,
                    () -> text(display.getAnimations().get(moment)), value -> display.setAnimation(moment, id(value))));
        }
        advanced = false;
        hinted(add("look.open_animations", Kind.ACTION).action(Action.OPEN_ANIMATIONS));
    }

    /** What makes a mob look different from others of its kind; its skin is its own. */
    private void mob(NpcDisplay display) {
        String mob = display.mobId();
        for (MobTraits.Trait trait : MobTraits.of(mob)) {
            choice("look.mob_trait." + trait.name(), trait.values(), "mob",
                    () -> MobTraits.read(trait, display.getMobData()), value -> {
                        display.setMobData(MobTraits.write(trait, display.getMobData(), value));
                        form.forget("look.mob_data");
                    });
        }
        if (MobTraits.canBeYoung(mob)) {
            toggle("look.mob_young", () -> MobTraits.isYoung(display.getMobData()), value -> {
                display.setMobData(MobTraits.young(mob, display.getMobData(), value));
                form.forget("look.mob_data");
            });
        }
        advanced = true;
        hinted(pick("look.mob_texture", Source.MOB_TEXTURE, display::getMobTexture, display::setMobTexture))
                .whenEmpty(FormText.of("look.mob_texture_own"));
        hinted(text("look.mob_data", 2048, display::getMobData, value -> {
            if (!MobTraits.isData(value)) throw new FormField.FormException(FormText.of("error.mob_data"));
            display.setMobData(value);
        }));
        advanced = false;
    }

    private void humanDetails(NpcDisplay display) {
        header("look.header.skin");
        pick("look.cloak", Source.TEXTURE, display::getCloakTexture, display::setCloakTexture);
        hinted(pick("look.glow", Source.TEXTURE, display::getGlowTexture, display::setGlowTexture));
        if (!display.getGlowTexture().isBlank()) {
            toggle("look.glow_in_dark", display::isOverlayGlowing, display::setOverlayGlowing);
        }
        hinted(toggle("look.skin_layers", display::isShowLayers, display::setShowLayers));
        toggle("look.breathing", display::hasLivingAnimation, display::setLivingAnimation);

        hinted(header("look.header.proportions"));
        for (NpcBodyLimb limb : NpcBodyLimb.values()) limb(display, limb);

        header("look.header.parts");
        for (NpcBodyPart part : NpcBodyPart.values()) bodyPart(display, part);
    }

    private void limb(NpcDisplay display, NpcBodyLimb limb) {
        String id = "look.limb." + limb.wire();
        Supplier<NpcLimbScale> now = () -> display.getBodyScale().getOrDefault(limb, NpcLimbScale.NORMAL);
        Consumer<NpcLimbScale> set = scale -> {
            Map<NpcBodyLimb, NpcLimbScale> all = new EnumMap<>(NpcBodyLimb.class);
            all.putAll(display.getBodyScale());
            all.put(limb, scale);
            display.setBodyScale(all);
        };
        decimal(id + ".width", NpcLimbScale.MIN, NpcLimbScale.MAX, () -> now.get().width(),
                value -> set.accept(new NpcLimbScale((float) value, now.get().height(), now.get().depth())));
        decimal(id + ".height", NpcLimbScale.MIN, NpcLimbScale.MAX, () -> now.get().height(),
                value -> set.accept(new NpcLimbScale(now.get().width(), (float) value, now.get().depth())));
        decimal(id + ".depth", NpcLimbScale.MIN, NpcLimbScale.MAX, () -> now.get().depth(),
                value -> set.accept(new NpcLimbScale(now.get().width(), now.get().height(), (float) value)));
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
        List<NamespacedId> more = npc.getMoreDialogues();
        if (npc.getDialogueId() != null || !more.isEmpty()) {
            advanced = more.isEmpty();
            hinted(header("talk.header.more"));
            idList("talk.more", Source.DIALOGUE, 12, new LinkedHashSet<>(more),
                    chosen -> npc.setMoreDialogues(new ArrayList<>(chosen)));
            advanced = false;
        }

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
        include(new LevelRows(form).level());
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
        for (AbilityType type : AbilityType.values()) {
            if (type != AbilityType.SPELL) ability(type);
        }
        spells();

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

    /** Spells of another mod: only where that mod is, or where the NPC has some already. */
    private void spells() {
        OutsideKind kind = OutsideMod.allKinds().filter(any -> any.canBe(OutsideKind.Use.SPELL)).findFirst().orElseThrow();
        List<NpcAbility> all = npc.getAbilities();
        List<NpcAbility> spells = all.stream().filter(ability -> ability.getType() == AbilityType.SPELL).toList();
        boolean works = form.catalog().outside().containsKey(kind.id());
        if (!works && spells.isEmpty()) return;
        hinted(header("fight.header.spells"));
        if (!works) note("fight.spell.missing");
        for (int i = 0; i < spells.size(); i++) spell("fight.spell." + i, i + 1, spells.get(i), kind);
        if (!works || spells.size() >= MAX_SPELLS) return;
        add("fight.spell.add", Kind.ACTION).label(FormText.of("fight.spell.add")).run(() -> {
            NpcAbility added = new NpcAbility(AbilityType.SPELL, AbilityTrigger.UPDATE);
            added.setLevel(1);
            added.setCooldownTicks(100);
            added.setRange(added.effectiveRange());
            List<NpcAbility> more = new ArrayList<>(all);
            more.add(added);
            npc.setAbilities(more);
        });
    }

    private void spell(String id, int number, NpcAbility spell, OutsideKind kind) {
        outsideTarget(id + ".spell", kind, () -> spell.getSpell() == null ? "" : spell.getSpell(), spell::setSpell)
                .label(FormText.of("fight.spell", number)).remove(() -> {
                    List<NpcAbility> fewer = new ArrayList<>(npc.getAbilities());
                    fewer.removeIf(ability -> ability == spell);
                    npc.setAbilities(fewer);
                    form.forget("fight.spell.");
                });
        whole(id + ".level", 1, NpcAbility.MAX_SPELL_LEVEL, spell::effectiveLevel, spell::setLevel)
                .label(FormText.of("fight.effect_level"));
        choice(id + ".when", "ability_when",
                new AbilityTrigger[] {AbilityTrigger.UPDATE, AbilityTrigger.ATTACK, AbilityTrigger.DAMAGED},
                spell::getTrigger, spell::setTrigger).label(FormText.of("fight.ability_when"));
        seconds(id + ".cooldown", 0, (int) NpcAbility.MAX_COOLDOWN_TICKS, () -> (int) spell.getCooldownTicks(),
                spell::setCooldownTicks).label(FormText.of("fight.ability_cooldown"));
        whole(id + ".health", 1, 100, () -> spell.getBelowHealthPercent() == null ? 100 : spell.getBelowHealthPercent(),
                value -> spell.setBelowHealthPercent(value == 100 ? null : value))
                .label(FormText.of("fight.spell_health")).hint(FormText.of("fight.spell_health.hint")).unit("percent");
        boolean before = advanced;
        advanced = true;
        whole(id + ".chance", 1, 100, () -> (int) Math.round(spell.getChance() * 100),
                value -> spell.setChance(value / 100.0)).label(FormText.of("fight.ability_chance")).unit("percent");
        if (spell.getTrigger() == AbilityTrigger.UPDATE) abilityRange(id, spell);
        advanced = before;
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
            case SPELL -> { } // has rows of its own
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
        NamespacedId sameShop = npc.getTrader() == null ? null : npc.getTrader().getSameShopAs();
        hinted(add("role.trade", Kind.ACTION).action(Action.OPEN_TRADE)
                .label(sameShop != null ? FormText.of("role.trade_shared")
                        : npc.getTrader() == null && npc.getBanker() == null ? FormText.of("role.trade")
                        : npc.getBanker() == null ? FormText.of("role.trade_shop", offers)
                        : npc.getTrader() == null ? FormText.of("role.trade_bank")
                        : FormText.of("role.trade_both", offers)));
        hinted(pick("role.same_shop", Source.NPC, () -> text(sameShop), value -> shareShop(id(value))));
        travel();
        hire();
        mail();
        train();
        smith();
        auction();
        header("role.header.job");
        job();
        advanced = true;
        header("role.header.support");
        healer();
        bard();
    }

    /** Without offers of its own, an NPC that no longer shares a shop has none. */
    private void shareShop(NamespacedId other) {
        if (npc.getId() != null && npc.getId().equals(other)) {
            throw new FormException(FormText.of("error.same_shop"));
        }
        TraderRole trader = npc.getTrader() == null ? new TraderRole() : npc.getTrader();
        trader.setSameShopAs(other);
        npc.setTrader(other == null && trader.getListings().isEmpty() ? null : trader);
    }

    private void travel() {
        TransporterRole travel = npc.getTransporter();
        hinted(toggle("role.travel", () -> travel != null,
                on -> npc.setTransporter(on ? new TransporterRole() : null)));
        if (travel == null) return;
        idList("role.destinations", Source.TRANSPORT, 64, travel.getOfferedDestinationIds(),
                travel::setOfferedDestinationIds);
        hinted(pick("role.travel_station", Source.TRANSPORT, () -> text(travel.getStationId()),
                value -> travel.setStationId(id(value))));
        if (travel.getStationId() != null) {
            choice("role.travel_found", "travel_found", TransporterRole.Discovery.values(),
                    travel::getDiscovery, travel::setDiscovery);
        }
        hinted(whole("role.travel_fee", -1, 100_000, travel::getFeeOverride, travel::setFeeOverride));
        item("role.travel_item", travel::getFeeItem, travel::setFeeItem).required();
    }

    private void hire() {
        CompanionProfile hire = npc.getCompanion();
        hinted(toggle("role.hire", () -> hire != null, on -> npc.setCompanion(on ? new CompanionProfile() : null)));
        if (hire == null) return;
        whole("role.wage", 0, 100_000, hire::getWageAmount, hire::setWageAmount);
        item("role.wage_item", hire::getWageItem, hire::setWageItem).required();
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
        hinted(whole("role.mail_fee", 0, 100_000, mail::getFeePerMessage, mail::setFeePerMessage));
        item("role.mail_item", mail::getFeeItem, mail::setFeeItem).required();
    }

    private void train() {
        TrainerRole trainer = npc.getTrainer();
        hinted(toggle("role.train", () -> trainer != null, on -> {
            if (on != (trainer != null)) npc.setTrainer(on ? new TrainerRole() : null);
        }));
        if (trainer == null) return;
        List<Lesson> lessons = trainer.getLessons();
        for (int i = 0; i < lessons.size(); i++) lesson("role.lesson." + i, trainer, i);
        Optional<OutsideKind> first = anyOutside(OutsideKind.Use.REWARD);
        if (first.isEmpty()) {
            note("role.lesson_nothing");
        } else if (lessons.size() < TrainerRole.MAX_LESSONS) {
            add("role.lesson_add", Kind.ACTION).run(() ->
                    lessons.add(new Lesson(TrainerRole.newId(), first.get().id(), "", 100)));
        }
    }

    private void auction() {
        AuctioneerRole auction = npc.getAuctioneer();
        hinted(toggle("role.auction", () -> auction != null, on -> {
            if (on != (auction != null)) npc.setAuctioneer(on ? new AuctioneerRole() : null);
        }));
        if (auction == null) return;
        hinted(item("role.auction_item", auction::getPriceItem, auction::setPriceItem)).required();
        hinted(text("role.auction_accepts", 2_048, () -> String.join(", ", auction.getAccepts()), value -> {
            var entries = ItemFilter.parse(value).filter(all -> all.size() <= AuctioneerRole.MAX_ACCEPTS);
            auction.setAccepts(entries.orElseThrow(() -> new FormException(FormText.of("error.item_list"))));
        })).whenEmpty(FormText.of("role.auction_accepts.empty"));
        advanced = true;
        hinted(text("role.auction_market", AuctioneerRole.MAX_MARKET, auction::getMarket, value -> {
            if (!value.isBlank() && !AuctioneerRole.isMarket(value.trim())) throw new FormException(FormText.of("error.market"));
            auction.setMarket(value.trim());
        }));
        auctionFee("role.auction_sale_fee", auction::getSaleFeePercent, auction::setSaleFeePercent);
        auctionFee("role.auction_listing_fee", auction::getListingFeePercent, auction::setListingFeePercent);
        advanced = false;
    }

    /** Empty is what the settings of the server say. */
    private void auctionFee(String id, IntSupplier read, IntConsumer write) {
        hinted(add(id, Kind.NUMBER)).unit("percent").whenEmpty(FormText.of("role.auction_fee.empty"))
                .bind(() -> read.getAsInt() == AuctioneerRole.SERVER_FEE ? "" : String.valueOf(read.getAsInt()),
                        value -> write.accept(value.isBlank() ? AuctioneerRole.SERVER_FEE : number(value, 0, 100, true).intValue()));
    }

    private void lesson(String id, TrainerRole trainer, int at) {
        Lesson lesson = trainer.getLessons().get(at);
        withOutside(add(id + ".type", Kind.CHOICE), OutsideKind.Use.REWARD, lesson.getCustomType())
                .bind(lesson::getCustomType, value -> {
                    lesson.setCustomType(value);
                    lesson.setAmount(1); // 100 XP is a small lesson, 100 levels are not
                    form.forget(id + ".");
                }).label(FormText.of("role.lesson", at + 1)).remove(() -> {
                    trainer.getLessons().remove(lesson);
                    form.forget("role.lesson.");
                });
        OutsideKind kind = OutsideMod.kind(lesson.getCustomType(), OutsideKind.Use.REWARD).orElse(null);
        if (kind == null) return;
        outsideTarget(id + ".target", kind, lesson::getTarget, lesson::setTarget);
        if (kind.hasAmount()) {
            whole(id + ".amount", 1, 1_000_000, lesson::getAmount, lesson::setAmount)
                    .label(FormText.of(kind.formText() + ".value"));
        }
        lessonRow(whole(id + ".price", 0, 100_000, lesson::getPrice, lesson::setPrice), "price");
        lessonRow(item(id + ".item", lesson::getPriceItem, lesson::setPriceItem).required(), "item");
        List<DialogueCondition> conditions = lesson.getConditions();
        note(conditions.isEmpty() ? "role.lesson_everyone" : "role.lesson_only");
        conditions(id + ".if", conditions, Lesson.MAX_CONDITIONS, lesson::setConditions);
        advanced = true;
        lessonRow(text(id + ".title", Lesson.MAX_TITLE, lesson::getTitle, lesson::setTitle), "title");
        lessonRow(whole(id + ".levels", 0, 1_000, lesson::getPriceLevels, lesson::setPriceLevels), "levels");
        lessonRow(whole(id + ".times", 0, 100_000, lesson::getTimesPerPlayer, lesson::setTimesPerPlayer), "times");
        lessonRow(seconds(id + ".wait", 0, Integer.MAX_VALUE, lesson::getWaitTicks, lesson::setWaitTicks), "wait");
        if (!conditions.isEmpty()) {
            lessonRow(toggle(id + ".hide", lesson::isHideLocked, lesson::setHideLocked), "hide");
            lessonRow(text(id + ".locked", Lesson.MAX_LOCKED_TEXT, lesson::getLockedText, lesson::setLockedText),
                    "locked");
        }
        advanced = false;
    }

    private static void lessonRow(FormField row, String name) {
        row.label(FormText.of("role.lesson_" + name)).hint(FormText.of("role.lesson_" + name + ".hint"));
    }

    private void smith() {
        BlacksmithRole smith = npc.getBlacksmith();
        hinted(toggle("role.smith", () -> smith != null, on -> {
            if (on != (smith != null)) npc.setBlacksmith(on ? new BlacksmithRole() : null);
        }));
        if (smith == null) return;
        hinted(choice("role.smith_takes", "smith_takes", BlacksmithRole.Takes.values(), smith::getTakes, smith::setTakes));
        if (smith.getTakes() == BlacksmithRole.Takes.CHOSEN) smithItems(smith);
        hinted(whole("role.smith_max", 1, BlacksmithRole.MAX_LEVEL, smith::getMaxLevel, smith::setMaxLevel));
        for (int i = 0; i < smith.getSteps().size(); i++) smithStep("role.smith_step." + i, smith, i);
        if (smith.getSteps().size() < BlacksmithRole.MAX_STEPS) {
            hinted(add("role.smith_step_add", Kind.ACTION)).run(() -> smith.getSteps().add(new UpgradeStep(
                    Math.min(smith.getSteps().stream().mapToInt(UpgradeStep::getFrom).max().orElse(0) + 1,
                            BlacksmithRole.MAX_LEVEL), 100, 1)));
        }
        hinted(whole("role.smith_bonus", 0, 100, smith::getFailBonus, smith::setFailBonus)).unit("percent");
        hinted(item("role.smith_protection", () -> smith.getProtection() == null ? null : smith.getProtection().item(),
                kind -> smith.setProtection(kind == null ? null : new UpgradeCost(kind,
                        smith.getProtection() == null ? 1 : smith.getProtection().count()))));
        if (smith.getProtection() != null) {
            whole("role.smith_protection_count", 1, UpgradeCost.MAX_COUNT, () -> smith.getProtection().count(),
                    count -> smith.setProtection(new UpgradeCost(smith.getProtection().item(), count)));
        }
    }

    /** One row for each item or tag, and an empty one to add the next. */
    private void smithItems(BlacksmithRole smith) {
        for (int i = 0; i <= smith.getItems().size() && i < BlacksmithRole.MAX_ITEMS; i++) {
            int at = i;
            boolean isNew = i == smith.getItems().size();
            FormField row = pick("role.smith_item." + i, Source.ITEM,
                    () -> at < smith.getItems().size() ? smith.getItems().get(at) : "",
                    value -> smith.setItems(replaced(smith.getItems(), at, value.isBlank() ? null : value)))
                    .label(i == 0 ? FormText.of("role.smith_item") : FormText.literal(""))
                    .hint(FormText.of("step.tag.hint"))
                    .accepts(typed -> typed.startsWith("#") && QuestTargets.isThing(typed));
            if (smith.getItems().isEmpty()) row.required();
            if (!isNew) {
                row.remove(() -> {
                    smith.setItems(replaced(smith.getItems(), at, null));
                    form.forget("role.smith_item.");
                });
            }
        }
    }

    private void smithStep(String id, BlacksmithRole smith, int at) {
        UpgradeStep step = smith.getSteps().get(at);
        whole(id + ".from", 1, BlacksmithRole.MAX_LEVEL, step::getFrom, step::setFrom)
                .label(FormText.of("role.smith_from", at + 1)).hint(FormText.of("role.smith_from.hint")).remove(() -> {
                    smith.getSteps().remove(step);
                    form.forget("role.smith_step.");
                });
        smithRow(whole(id + ".chance", 1, 100, step::getChance, step::setChance), "chance").unit("percent");
        if (step.getChance() < 100) {
            smithRow(choice(id + ".fail", "smith_fail", UpgradeStep.OnFail.values(), step::getOnFail, step::setOnFail), "fail");
        }
        smithRow(whole(id + ".price", 0, UpgradeCost.MAX_COUNT, step::getPrice, step::setPrice), "price");
        smithRow(item(id + ".item", step::getPriceItem, step::setPriceItem).required(), "paid_in");
        for (int i = 0; i < step.getMaterials().size(); i++) {
            int number = i;
            String row = id + ".material." + i;
            smithRow(item(row, () -> step.getMaterials().get(number).item(), kind -> step.getMaterials().set(number,
                    new UpgradeCost(kind, step.getMaterials().get(number).count()))).required(), "material").remove(() -> {
                step.getMaterials().remove(number);
                form.forget(id + ".material.");
            });
            smithRow(whole(row + ".count", 1, UpgradeCost.MAX_COUNT, () -> step.getMaterials().get(number).count(),
                    count -> step.getMaterials().set(number,
                            new UpgradeCost(step.getMaterials().get(number).item(), count))), "count");
        }
        if (step.getMaterials().size() < UpgradeStep.MAX_MATERIALS) {
            add(id + ".material_add", Kind.ACTION).label(FormText.of("role.smith_material_add"))
                    .run(() -> step.getMaterials().add(UpgradeCost.of("minecraft:iron_ingot", 1)));
        }
        advanced = step.getConditions().isEmpty();
        add(id + ".who", Kind.NOTE).label(FormText.of(advanced ? "role.smith_everyone" : "role.smith_only"));
        conditions(id + ".if", step.getConditions(), UpgradeStep.MAX_CONDITIONS, step::setConditions);
        advanced = false;
    }

    private static FormField smithRow(FormField row, String name) {
        return row.label(FormText.of("role.smith_" + name)).hint(FormText.of("role.smith_" + name + ".hint"));
    }

    private void job() {
        JobConfig job = npc.getJob();
        List<Option> jobs = new ArrayList<>();
        jobs.add(new Option("", FormText.of("option.none")));
        boolean hasPots = !form.catalog().outside(FarmersDelightKinds.COOK.id()).isEmpty();
        for (JobType type : JobType.values()) {
            // Without the mod there is nothing to cook in.
            if (type == JobType.COOK && !hasPots && (job == null || job.getType() != type)) continue;
            jobs.add(option("job", type));
        }
        FormField row = add("role.job", Kind.CHOICE).options(jobs)
                .bind(() -> job == null || job.getType() == null ? "" : job.getType().name(), value -> {
                    form.forget("role.job_");
                    JobConfig chosen = value.isEmpty() ? null : new JobConfig(JobType.valueOf(value));
                    if (chosen != null && chosen.getType() == JobType.FARMER) {
                        chosen.setFarmHarvest(true); // off only for farmers from before there was a choice
                    }
                    npc.setJob(chosen);
                });
        if (job == null || job.getType() == null) return;
        row.hint(FormText.of("role.job_hint." + lower(job.getType())
                + (job.getType() == JobType.COOK && !hasPots ? ".missing" : "")));
        switch (job.getType()) {
            case BARD -> effectRadius(job);
            case HEALER -> {
                effectRadius(job);
                healing(job);
            }
            case GUARD -> {
                effectRadius(job);
                guarding(job);
            }
            case FARMER -> {
                decimal("role.job_radius", 0.5, 64,
                        job::getWorkRadiusBlocks, job::setWorkRadiusBlocks).unit("blocks");
                hinted(toggle("role.job_harvest", job::isFarmHarvest, job::setFarmHarvest));
            }
            case CHUNK_LOADER -> hinted(whole("role.job_chunks", 0, 4, job::getChunkRadius, job::setChunkRadius));
            case SPAWNER -> summoning(job);
            case ITEM_GIVER -> gifts(job);
            case BUILDER -> {
                FormField building = pick("role.job_building", Source.SCHEMATIC, () -> text(job.getBuildSchematicId()),
                        value -> job.setBuildSchematicId(id(value))).hint(FormText.of("role.job_building.hint"));
                if (!job.isWalkToWork()) building.required();
                else if (job.getBuildSchematicId() == null) note("role.job_building.open");
                hinted(toggle("role.job_maintain", job::isBuildMaintain, job::setBuildMaintain));
                if (job.isWalkToWork()) {
                    hinted(whole("role.job_build_speed", 1, 200,
                            job::getBuildBlocksPerSecond, job::setBuildBlocksPerSecond));
                }
            }
            case PUPPET -> puppet(job);
            case CONVERSATION -> pick("role.job_script", Source.SCRIPT, () -> text(job.getScriptId()),
                    value -> job.setScriptId(id(value)));
            case COOK -> cooking(job);
            case FOLLOWER -> { }
        }
        if (job.getType() != JobType.FOLLOWER && job.getType() != JobType.ITEM_GIVER) {
            seconds("role.job_every", 1, 72_000, job::getTickPeriod, job::setTickPeriod)
                    .label(FormText.of(job.getType() == JobType.COOK ? "role.job_stirs" : "role.job_every"));
        }
        advanced = true;
        if (job.getType() == JobType.BUILDER || job.getType() == JobType.FARMER
                || job.getType() == JobType.COOK) {
            hinted(toggle("role.job_walks", job::isWalkToWork, job::setWalkToWork));
        }
        toggle("role.job_enabled", job::isEnabled, job::setEnabled);
        advanced = false;
    }

    private void effectRadius(JobConfig job) {
        decimal("role.job_radius", 0.5, 64, job::getEffectRadiusBlocks, job::setEffectRadiusBlocks).unit("blocks");
    }

    private void cooking(JobConfig job) {
        List<Option> meals = new ArrayList<>();
        meals.add(new Option("", FormText.of("option.none")));
        form.catalog().outside(FarmersDelightKinds.COOK.id()).stream()
                .filter(meal -> !meal.id().equals(FarmersDelightKinds.ANY))
                .forEach(meal -> meals.add(new Option(meal.id(), FormText.literal(meal.label()))));
        idList("role.job_meal", JobConfig.MAX_MEALS, job.getCookMeals(), job::setCookMeals, (id, read, write) ->
                meals.size() == 1 ? pick(id, Source.ITEM, read, write)
                        : add(id, Kind.CHOICE).listed().options(meals).bind(read, write))
                .hint(FormText.of("role.job_meal.hint"));
        choice("role.job_supplies", "job_supplies", JobConfig.CookSupplies.values(),
                job::getCookSupplies, job::setCookSupplies)
                .hint(FormText.of("option.job_supplies." + lower(job.getCookSupplies()) + ".hint"));
        if (npc.getTrader() != null || job.isCookForShop()) {
            hinted(toggle("role.job_for_shop", job::isCookForShop, job::setCookForShop));
        }
        decimal("role.job_radius", 0.5, 64, job::getWorkRadiusBlocks, job::setWorkRadiusBlocks).unit("blocks");
        seconds("role.job_cook_pause", 0, 72_000, job::getCookPauseTicks, job::setCookPauseTicks);
    }

    private void healing(JobConfig job) {
        choice("role.job_heal_who", "job_heal_who", JobConfig.HealWho.values(), job::getHealWho, job::setHealWho)
                .hint(FormText.of("option.job_heal_who." + lower(job.getHealWho()) + ".hint"));
        if (job.getHealWho() != JobConfig.HealWho.ENEMIES) {
            decimal("role.job_heal_amount", 0, 100, job::getHealAmount, job::setHealAmount).unit("health");
        }
        List<JobEffect> effects = job.getHealEffects();
        for (int i = 0; i <= effects.size() && i < JobConfig.MAX_EFFECTS; i++) {
            int at = i;
            JobEffect effect = i < effects.size() ? effects.get(i) : null;
            String id = "role.job_heal_effect." + i;
            FormField row = pick(id, Source.EFFECT, () -> effect == null ? "" : text(effect.effect()), value -> {
                NamespacedId chosen = id(value);
                List<JobEffect> now = job.getHealEffects(); // a level may have been typed since
                job.setHealEffects(replaced(now, at, chosen == null ? null
                        : new JobEffect(chosen, at < now.size() ? now.get(at).amplifier() : 0)));
            }).label(i == 0 ? FormText.of("role.job_heal_effect") : FormText.literal(""));
            if (effect == null) break;
            row.remove(() -> {
                job.setHealEffects(replaced(job.getHealEffects(), at, null));
                form.forget("role.job_heal_effect.");
            });
            whole(id + ".level", 1, JobEffect.MAX_AMPLIFIER + 1, () -> job.getHealEffects().get(at).amplifier() + 1,
                    value -> job.setHealEffects(replaced(job.getHealEffects(), at,
                            new JobEffect(effect.effect(), value - 1))))
                    .label(FormText.of("fight.effect_level"));
        }
        if (!effects.isEmpty()) {
            hinted(seconds("role.job_heal_effect_time", 20, 72_000,
                    job::getHealEffectTicks, job::setHealEffectTicks));
        }
    }

    private void guarding(JobConfig job) {
        choice("role.job_against", "job_against", JobConfig.GuardAgainst.values(),
                job::getGuardAgainst, job::setGuardAgainst);
        idList("role.job_guard_also", Source.ENTITY, JobConfig.MAX_GUARD_MOBS, job.getGuardAlso(), job::setGuardAlso)
                .label(FormText.of(job.getGuardAgainst() == JobConfig.GuardAgainst.LISTED
                        ? "role.job_guard_listed" : "role.job_guard_also"));
        if (job.getGuardAgainst() != JobConfig.GuardAgainst.LISTED) {
            idList("role.job_guard_spares", Source.ENTITY, JobConfig.MAX_GUARD_MOBS,
                    job.getGuardSpares(), job::setGuardSpares);
        }
    }

    private void summoning(JobConfig job) {
        List<NamespacedId> npcs = job.effectiveSpawns();
        FormField first = idList("role.job_spawn", Source.NPC, JobConfig.MAX_SPAWN_KINDS, npcs, ids -> {
            if (npcs.equals(List.copyOf(ids))) return;
            job.setSpawnDefinitionId(null); // the list takes its place
            job.setSpawns(ids);
        });
        idList("role.job_spawn_mob", Source.ENTITY, JobConfig.MAX_SPAWN_KINDS, job.getSpawnMobs(), ids -> {
            if (job.getSpawnMobs().equals(List.copyOf(ids))) return;
            job.setSpawns(npcs); // a single NPC from an older file only counts while there is no list
            job.setSpawnDefinitionId(null);
            job.setSpawnMobs(ids);
        });
        if (npcs.isEmpty() && job.getSpawnMobs().isEmpty()) first.required();
        if (npcs.size() + job.getSpawnMobs().size() > 1) {
            choice("role.job_spawn_order", "job_spawn_order", JobConfig.SpawnOrder.values(),
                    job::getSpawnOrder, job::setSpawnOrder);
        }
        hinted(choice("role.job_spawn_when", "job_spawn_when", JobConfig.SpawnWhen.values(),
                job::getSpawnWhen, job::setSpawnWhen));
        if (job.getSpawnWhen() == JobConfig.SpawnWhen.FIGHTING) {
            hinted(toggle("role.job_spawns_leave", job::isSpawnsLeave, job::setSpawnsLeave));
        }
        whole("role.job_spawn_count", 1, 32, job::getSpawnCount, job::setSpawnCount);
        whole("role.job_spawn_max", 1, 64, job::getMaxSpawnedAlive, job::setMaxSpawnedAlive);
        decimal("role.job_spawn_radius", 2, 32, job::getWorkRadiusBlocks, job::setWorkRadiusBlocks).unit("blocks");
    }

    private void gifts(JobConfig job) {
        List<NpcItemStack> gifts = job.effectiveGifts();
        Consumer<List<NpcItemStack>> change = changed -> {
            if (changed.equals(job.effectiveGifts())) return;
            job.setItemId(null); // the list takes its place
            job.setGifts(changed);
        };
        for (int i = 0; i <= gifts.size() && i < JobConfig.MAX_GIFTS; i++) {
            int at = i;
            NpcItemStack gift = i < gifts.size() ? gifts.get(i) : null;
            String id = "role.job_item." + i;
            FormField row = item(id, () -> gift == null ? null : new ItemKind(gift.itemId(), gift.components()),
                    kind -> {
                        List<NpcItemStack> now = job.effectiveGifts(); // an amount may have been typed since
                        change.accept(replaced(now, at, kind == null ? null : NpcItemStack.of(
                                kind.itemId(), at < now.size() ? now.get(at).count() : 1, kind.data())));
                    })
                    .label(i == 0 ? FormText.of("role.job_item") : FormText.literal(""));
            if (gifts.isEmpty()) row.required();
            if (gift == null) break;
            row.remove(() -> {
                change.accept(replaced(job.effectiveGifts(), at, null));
                form.forget("role.job_item.");
            });
            whole(id + ".count", 1, NpcItemStack.MAX_COUNT, () -> job.effectiveGifts().get(at).count(), value -> change.accept(
                    replaced(job.effectiveGifts(), at, NpcItemStack.of(gift.itemId(), value, gift.components()))))
                    .label(FormText.of("role.job_item_count"));
        }
        if (gifts.size() > 1 || job.getGiftMode() != JobConfig.GiftMode.ALL) {
            choice("role.job_gift_mode", "job_gift_mode", JobConfig.GiftMode.values(), job::getGiftMode, job::setGiftMode)
                    .hint(FormText.of("option.job_gift_mode." + lower(job.getGiftMode()) + ".hint"));
        }
        hinted(choice("role.job_gift_repeat", "job_gift_repeat", JobConfig.GiftRepeat.values(),
                job::getGiftRepeat, job::setGiftRepeat));
        if (job.getGiftRepeat() == JobConfig.GiftRepeat.TIMER) {
            seconds("role.job_item_wait", 0, Integer.MAX_VALUE,
                    job::getInteractionCooldownTicks, job::setInteractionCooldownTicks);
        }
        List<DialogueCondition> conditions = job.getGiftConditions();
        note(conditions.isEmpty() ? "role.job_gift_everyone" : "role.job_gift_only");
        conditions("role.job_gift_if", conditions, JobConfig.MAX_GIFT_CONDITIONS, job::setGiftConditions);
    }

    /** The list with another value at this place; added when the place is the next free one, taken out when null. */
    private static <T> List<T> replaced(List<T> list, int at, T value) {
        List<T> changed = new ArrayList<>(list);
        if (at < changed.size()) changed.remove(at);
        if (value != null) changed.add(at, value);
        return changed;
    }

    /** A puppet plays one animation, or a few in turn. */
    private void puppet(JobConfig job) {
        hinted(pick("role.job_emote", Source.ANIMATION, () -> text(job.getScriptId()),
                value -> job.setScriptId(id(value))));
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
        hinted(choice("items.loot_for", "loot_for", NpcInventory.LootFor.values(),
                inventory::getLootFor, inventory::setLootFor));
        whole("items.min_xp", 0, 100_000, inventory::getMinExp, inventory::setMinExp);
        whole("items.max_xp", 0, 100_000, inventory::getMaxExp, inventory::setMaxExp);
        whole("items.min_coins", 0, ItemKind.MOST_COINS, inventory::getMinCoins, inventory::setMinCoins);
        whole("items.max_coins", 0, ItemKind.MOST_COINS, inventory::getMaxCoins, inventory::setMaxCoins);
        include(new LevelRows(form).drops());
    }

    private void availability() {
        List<DialogueCondition> conditions = form.conditions();
        note(conditions.isEmpty() ? "seen.everyone" : "seen.only");
        conditions("seen.if", conditions, NpcAvailability.MAX_CONDITIONS, this::setConditions);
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
    }

    private void rules() {
        note("rules.summary", npc.getRules() == null ? 0 : npc.getRules().size());
        hinted(add("rules.open", Kind.ACTION).action(Action.OPEN_RULES));
        advanced = true;
        idList("rules.scripts", Source.SCRIPT, 64, new LinkedHashSet<>(npc.getScripts()),
                ids -> npc.setScripts(new ArrayList<>(ids)));
    }
}

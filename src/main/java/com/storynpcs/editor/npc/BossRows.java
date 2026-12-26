package com.storynpcs.editor.npc;

import com.storynpcs.domain.ability.NpcAbility;
import com.storynpcs.domain.boss.BossAim;
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossAttackType;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.boss.BossLook;
import com.storynpcs.domain.boss.BossPhase;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Option;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideMod;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The boss page of the NPC editor: the fight, its attacks and its phases. An attack or a phase is one
 * line; a click opens it. Rows show what counts, also where the file leaves it out, and only what an
 * author changes gets into the file.
 */
final class BossRows extends RowBuilder {

    private static final FormText AS_USUAL = FormText.of("boss.usual");

    private final NpcForm form;
    private final NpcDefinition npc;

    BossRows(NpcForm form) {
        super(form);
        this.form = form;
        this.npc = form.npc();
    }

    List<FormField> build() {
        BossFight boss = npc.getBoss();
        hinted(toggle("boss.enabled", () -> npc.getBoss() != null && npc.getBoss().isEnabled(), this::enable));
        if (boss == null || !boss.isEnabled()) {
            note("boss.about");
            return rows();
        }
        hinted(whole("boss.arena", 0, BossFight.MAX_ARENA, boss::arena, value -> {
            if (value == boss.arena()) return;
            if (value != 0 && value < BossFight.MIN_ARENA) {
                throw new FormField.FormException(FormText.of("error.range", BossFight.MIN_ARENA, BossFight.MAX_ARENA));
            }
            boss.setArenaRadius(value);
        })).unit("blocks");
        hinted(number("boss.starts", 0, BossFight.MAX_ARENA, boss::startsWithin, boss::setStartRadius)).unit("blocks");
        hinted(number("boss.health_per_player", 0, BossPhase.MAX_PERCENT, boss::healthPerPlayer,
                boss::setHealthPerPlayerPercent)).unit("percent");
        hinted(number("boss.damage_per_player", 0, BossPhase.MAX_PERCENT, boss::damagePerPlayer,
                boss::setDamagePerPlayerPercent)).unit("percent");
        hinted(number("boss.reset", 0, 600, () -> boss.resetTicks() / 20, boss::setResetSeconds)).unit("seconds");
        line("boss.start_line", boss::getStartLine, boss::setStartLine);
        hinted(pick("boss.music", Source.SOUND, boss::getMusic, value -> boss.setMusic(blankToNull(value))));
        advanced = true;
        line("boss.reset_line", boss::getResetLine, boss::setResetLine);
        hinted(number("boss.counted_players", 1, BossFight.MAX_PLAYERS, boss::countedPlayers, boss::setMaxCountedPlayers));
        hinted(toggle("boss.every_phase", boss::showsEveryPhase, value -> {
            if (value != boss.showsEveryPhase()) boss.setSkipPhases(value ? null : true);
        }));
        advanced = false;

        hinted(header("boss.header.attacks"));
        attacks("boss.attacks", boss.getAttacks(), boss::setAttacks);

        hinted(header("boss.header.phases"));
        List<BossPhase> phases = boss.getPhases();
        for (int i = 0; i < phases.size(); i++) phase("boss.phases." + i, boss, i);
        if (phases.size() < BossFight.MAX_PHASES) {
            add("boss.phases.add", Kind.ACTION).run(() -> {
                BossPhase added = new BossPhase();
                if (!phases.isEmpty()) added.setBelowHealthPercent(nextStart(phases));
                List<BossPhase> more = new ArrayList<>(phases);
                more.add(added);
                boss.setPhases(more);
                form.openInBoss(added);
            });
        }
        return rows();
    }

    /** Something to fight right away, which the author changes from there. */
    private void enable(boolean on) {
        if (npc.getBoss() != null) {
            npc.getBoss().setEnabled(on);
        } else if (on) {
            BossFight boss = new BossFight();
            boss.setAttacks(List.of(new BossAttack(BossAttackType.CIRCLE), new BossAttack(BossAttackType.CONE)));
            BossPhase second = new BossPhase();
            second.setBelowHealthPercent(50);
            second.setAttacks(List.of(new BossAttack(BossAttackType.CHARGE)));
            boss.setPhases(List.of(new BossPhase(), second));
            npc.setBoss(boss);
            if (npc.getDisplay().getBossBarMode() == 0) npc.getDisplay().setBossBarMode(2);
        }
    }

    /** Half way from the last phase to the end. */
    private static int nextStart(List<BossPhase> phases) {
        int last = 100;
        for (BossPhase phase : phases.subList(1, phases.size())) {
            if (phase.getBelowHealthPercent() != null) last = phase.getBelowHealthPercent();
        }
        return Math.max(1, last / 2);
    }

    // ---- a phase ----

    private void phase(String id, BossFight boss, int at) {
        BossPhase phase = boss.getPhases().get(at);
        entry(id, phase, phaseLine(phase, at), () -> {
            List<BossPhase> fewer = new ArrayList<>(boss.getPhases());
            fewer.remove(at);
            boss.setPhases(fewer);
            form.forget("boss.phases.");
        });
        if (!form.isOpenInBoss(phase)) return;
        text(id + ".name", BossAttack.MAX_TEXT, phase::getName, value -> phase.setName(blankToNull(value)))
                .label(FormText.of("boss.phase.name"));
        if (at == 0) {
            add(id + ".first", Kind.NOTE).label(FormText.of("boss.phase.first"));
        } else {
            optional(id + ".below", 1, 100, phase::getBelowHealthPercent, value -> {
                checkOrder(boss, at, value);
                if (value == null && phase.getAfterSeconds() == null) throw needsStart();
                phase.setBelowHealthPercent(value);
            }).label(FormText.of("boss.phase.below")).hint(FormText.of("boss.phase.below.hint")).unit("percent")
                    .whenEmpty(FormText.of("boss.phase.never"));
            optional(id + ".after", 1, BossPhase.MAX_SECONDS, phase::getAfterSeconds, value -> {
                if (value == null && phase.getBelowHealthPercent() == null) throw needsStart();
                phase.setAfterSeconds(value);
            }).label(FormText.of("boss.phase.after")).hint(FormText.of("boss.phase.after.hint")).unit("seconds")
                    .whenEmpty(FormText.of("boss.phase.never"));
        }
        line(id + ".line", phase::getLine, phase::setLine).label(FormText.of("boss.line"));
        helper(id + ".helper", phase::getHelper, phase::setHelper).label(FormText.of("boss.phase.helper"))
                .hint(FormText.of("boss.phase.helper.hint"));
        if (phase.helpers() > 0) {
            number(id + ".helper_count", 1, BossAttack.MAX_HELPERS, phase::helpers, phase::setHelperCount)
                    .label(FormText.of("boss.many"));
        }
        if (at > 0) {
            number(id + ".shield", 0, BossPhase.MAX_SHIELD_SECONDS, () -> phase.shieldTicks() / 20, phase::setShieldSeconds)
                    .label(FormText.of("boss.phase.shield")).hint(FormText.of("boss.phase.shield.hint")).unit("seconds");
        }
        number(id + ".damage", 0, BossPhase.MAX_PERCENT, () -> (int) Math.round(phase.damageDealt() * 100),
                phase::setDamagePercent).label(FormText.of("boss.phase.damage")).unit("percent");
        ticks(id + ".pause", 0, BossPhase.MAX_PAUSE_TICKS, phase::pause, phase::setPauseTicks)
                .label(FormText.of("boss.phase.pause")).hint(FormText.of("boss.phase.pause.hint"));
        look(id + ".look", phase);
        advanced = true;
        number(id + ".taken", 1, BossPhase.MAX_PERCENT, () -> (int) Math.round(phase.damageTaken() * 100),
                phase::setDamageTakenPercent).label(FormText.of("boss.phase.taken")).unit("percent");
        pick(id + ".animation", Source.ANIMATION, () -> text(phase.getAnimation()), value -> phase.setAnimation(id(value)))
                .label(FormText.of("boss.animation")).whenEmpty(FormText.of("boss.usual"));
        pick(id + ".sound", Source.SOUND, phase::getSound, value -> phase.setSound(blankToNull(value)))
                .label(FormText.of("boss.sound")).whenEmpty(FormText.of("boss.usual"));
        pick(id + ".music", Source.SOUND, phase::getMusic, value -> phase.setMusic(blankToNull(value)))
                .label(FormText.of("boss.music")).whenEmpty(FormText.of("boss.as_before"));
        advanced = false;
        attacks(id + ".attacks", phase.getAttacks(), phase::setAttacks);
    }

    private static FormField.FormException needsStart() {
        return new FormField.FormException(FormText.of("boss.phase.needs_start"));
    }

    /** Later phases begin at less health, or they would come at the same moment. */
    private static void checkOrder(BossFight boss, int at, Integer value) {
        if (value == null) return;
        for (int i = 1; i < boss.getPhases().size(); i++) {
            Integer other = boss.getPhases().get(i).getBelowHealthPercent();
            if (other != null && (i < at && other <= value || i > at && other >= value)) {
                throw new FormField.FormException(FormText.of(i < at ? "boss.phase.before" : "boss.phase.behind", i + 1, other));
            }
        }
    }

    private static FormText phaseLine(BossPhase phase, int at) {
        FormText when = at == 0 ? FormText.of("boss.phase.line.first")
                : phase.getBelowHealthPercent() != null ? FormText.of("boss.phase.line.health", phase.getBelowHealthPercent())
                : FormText.of("boss.phase.line.time", phase.getAfterSeconds());
        return phase.getName() == null || phase.getName().isBlank() ? FormText.of("boss.phase.line", at + 1, when)
                : FormText.of("boss.phase.line.named", at + 1, phase.getName(), when);
    }

    /** What changes about its look; the rest stays as it is on the other pages. */
    private void look(String id, BossPhase phase) {
        Supplier<BossLook> now = () -> phase.getLook() == null ? new BossLook() : phase.getLook();
        optional(id + ".size", 1, 30, () -> now.get().getModelSize(), value -> change(phase, value, BossLook::setModelSize))
                .label(FormText.of("look.size")).whenEmpty(AS_USUAL);
        if (!npc.getDisplay().isMob()) {
            pick(id + ".skin", Source.TEXTURE, () -> now.get().getSkinTexture(),
                    value -> change(phase, blankToNull(value), BossLook::setSkinTexture))
                    .label(FormText.of("look.skin")).whenEmpty(AS_USUAL);
            pick(id + ".weapon", Source.ITEM, () -> {
                NpcItemStack held = now.get().getEquipment().get(ItemSlot.RIGHT_HAND);
                return held == null ? "" : held.itemId().toString();
            }, value -> {
                NamespacedId item = id(value);
                NpcItemStack held = now.get().getEquipment().get(ItemSlot.RIGHT_HAND);
                if (held != null && held.itemId().equals(item)) return;
                change(phase, item, (look, chosen) -> {
                    if (chosen == null) look.getEquipment().remove(ItemSlot.RIGHT_HAND);
                    else look.getEquipment().put(ItemSlot.RIGHT_HAND, NpcItemStack.single(chosen));
                });
            }).label(FormText.of("boss.phase.weapon")).whenEmpty(AS_USUAL);
        }
        advanced = true;
        pick(id + ".mob", Source.MOB, () -> now.get().getModelId(),
                value -> change(phase, blankToNull(value), BossLook::setModelId))
                .label(FormText.of("look.mob")).whenEmpty(AS_USUAL);
        pick(id + ".glow", Source.TEXTURE, () -> now.get().getGlowTexture(),
                value -> change(phase, blankToNull(value), BossLook::setGlowTexture))
                .label(FormText.of("look.glow")).whenEmpty(AS_USUAL);
        List<Option> colors = new ArrayList<>();
        colors.add(new Option("", AS_USUAL));
        for (NpcDisplay.BossBarColor color : NpcDisplay.BossBarColor.values()) colors.add(option("boss_bar_color", color));
        add(id + ".bar", Kind.CHOICE).listed().options(colors).label(FormText.of("look.boss_bar_color")).bind(
                () -> now.get().getBossBarColor() == null ? "" : now.get().getBossBarColor().name(),
                value -> change(phase, value.isEmpty() ? null : NpcDisplay.BossBarColor.valueOf(value),
                        BossLook::setBossBarColor));
        add(id + ".speed", Kind.NUMBER).label(FormText.of("move.speed")).whenEmpty(AS_USUAL).bind(
                () -> now.get().getMovementSpeed() == null ? "" : plain(now.get().getMovementSpeed()),
                value -> change(phase, value.isBlank() ? null : number(value, 0, 5, false).doubleValue(),
                        BossLook::setMovementSpeed));
        advanced = false;
    }

    /** A look that changes nothing is not kept. */
    private static <T> void change(BossPhase phase, T value, BiConsumer<BossLook, T> set) {
        BossLook look = phase.getLook() == null ? new BossLook() : phase.getLook();
        set.accept(look, value);
        phase.setLook(look.changesNothing() ? null : look);
    }

    // ---- attacks ----

    private void attacks(String id, List<BossAttack> attacks, Consumer<List<BossAttack>> set) {
        for (int i = 0; i < attacks.size(); i++) {
            int at = i;
            BossAttack attack = attacks.get(i);
            entry(id + "." + i, attack, attackLine(attack), () -> {
                List<BossAttack> fewer = new ArrayList<>(attacks);
                fewer.remove(at);
                set.accept(fewer);
                form.forget(id + ".");
            });
            if (form.isOpenInBoss(attack)) {
                attack(id + "." + i, attack, other -> {
                    List<BossAttack> changed = new ArrayList<>(attacks);
                    changed.set(at, other);
                    set.accept(changed);
                    form.openInBoss(other);
                    form.forget(id + "." + at + ".");
                });
            }
        }
        if (attacks.size() < BossPhase.MAX_ATTACKS) {
            add(id + ".add", Kind.ACTION).label(FormText.of("boss.attacks.add")).run(() -> {
                BossAttack added = new BossAttack(BossAttackType.CIRCLE);
                List<BossAttack> more = new ArrayList<>(attacks);
                more.add(added);
                set.accept(more);
                form.openInBoss(added);
            });
        }
    }

    private FormText attackLine(BossAttack attack) {
        FormText type = FormText.of("option.boss_attack." + lower(attack.getType()));
        String key = "boss.attack.line." + lower(attack.getType());
        return switch (attack.getType()) {
            case HELPERS -> FormText.of(key, type, attack.many(), readable(attack.getHelper()));
            case SPELL -> FormText.of(key, type, spellName(attack.getSpell()), attack.spellStrength());
            case SHIELD -> FormText.of(key, type, plain(attack.lasts() / 20.0));
            case ROCKS -> FormText.of(key, type, plain(attack.hurts()), attack.many());
            default -> FormText.of(key, type, plain(attack.hurts()));
        };
    }

    private static Optional<OutsideKind> spells() {
        return OutsideMod.allKinds().filter(kind -> kind.canBe(OutsideKind.Use.SPELL)).findFirst();
    }

    /** Whether a mod with spells works on this server. */
    private boolean hasSpells() {
        return spells().filter(kind -> form.catalog().outside().containsKey(kind.id())).isPresent();
    }

    private Object spellName(String id) {
        if (id == null) return "?";
        return FormText.literal(spells().flatMap(kind -> form.catalog().outsideName(kind.id(), id))
                // The list also tells the school and more, for which one line has no room.
                .map(label -> label.replaceFirst(" \\(.*", ""))
                .orElse(id.substring(id.indexOf(':') + 1).replace('_', ' ')));
    }

    private Object readable(String id) {
        if (id == null) return "?";
        return FormText.literal(form.catalog().labelOf(Source.SPAWNABLE, id)
                .orElse(id.substring(id.indexOf(':') + 1).replace('_', ' ')));
    }

    private void attack(String id, BossAttack attack, Consumer<BossAttack> replace) {
        BossAttackType type = attack.getType();
        // Spells only where they can be cast, or where the boss has one already.
        BossAttackType[] types = Arrays.stream(BossAttackType.values())
                .filter(one -> one != BossAttackType.SPELL || type == one || hasSpells()).toArray(BossAttackType[]::new);
        choice(id + ".type", "boss_attack", types, attack::getType, chosen -> {
            // The numbers of one type make no sense for another.
            if (chosen != type) replace.accept(fresh(chosen, attack));
        }).listed().label(FormText.of("boss.attack.type")).hint(FormText.of("boss.attack.type." + lower(type)));
        if (type.uses(BossAttack.Field.HELPER)) {
            helper(id + ".helper", attack::getHelper, attack::setHelper).required()
                    .label(FormText.of("boss.attack.helper"));
        }
        if (type.uses(BossAttack.Field.SPELL)) {
            if (!hasSpells()) add(id + ".no_spells", Kind.NOTE).label(FormText.of("fight.spell.missing"));
            spells().ifPresent(kind -> outsideTarget(id + ".spell", kind, () -> attack.getSpell() == null ? "" : attack.getSpell(), attack::setSpell)
                    .label(FormText.of("boss.attack.spell")));
            number(id + ".spell_level", 1, NpcAbility.MAX_SPELL_LEVEL, attack::spellStrength, attack::setSpellLevel)
                    .label(FormText.of("fight.effect_level"));
        }
        if (type.uses(BossAttack.Field.DAMAGE)) {
            real(id + ".damage", 0, BossAttack.MAX_DAMAGE, attack::hurts, attack::setDamage)
                    .label(FormText.of("boss.attack.damage")).hint(FormText.of("boss.attack.damage.hint"));
        }
        if (type.uses(BossAttack.Field.AIM)) {
            BossAim[] aims = type == BossAttackType.CIRCLE ? BossAim.values()
                    : new BossAim[] {BossAim.TARGET, BossAim.RANDOM, BossAim.FARTHEST};
            choice(id + ".aim", "boss_aim", aims, attack::aimedAt, chosen -> {
                if (chosen != attack.aimedAt()) attack.setAim(chosen);
            }).label(FormText.of("boss.attack.aim"));
        }
        if (type.uses(BossAttack.Field.RADIUS)) {
            real(id + ".radius", BossAttack.MIN_RADIUS, BossAttack.MAX_RADIUS, attack::size, attack::setRadius)
                    .label(FormText.of("boss.attack.radius")).hint(FormText.of("boss.attack.radius.hint")).unit("blocks");
        }
        if (type.uses(BossAttack.Field.ANGLE)) {
            number(id + ".angle", 10, 360, attack::opening, attack::setAngle).label(FormText.of("boss.attack.angle"))
                    .hint(FormText.of("boss.attack.angle.hint")).unit("degrees");
        }
        if (type.uses(BossAttack.Field.LENGTH)) {
            real(id + ".length", 2, BossAttack.MAX_LENGTH, attack::reach, attack::setLength)
                    .label(FormText.of("boss.attack.length")).unit("blocks");
        }
        if (type.uses(BossAttack.Field.WIDTH)) {
            real(id + ".width", 1, BossAttack.MAX_WIDTH, attack::breadth, attack::setWidth)
                    .label(FormText.of("boss.attack.width")).unit("blocks");
        }
        if (type.uses(BossAttack.Field.COUNT)) {
            number(id + ".count", 1, type == BossAttackType.HELPERS ? BossAttack.MAX_HELPERS : BossAttack.MAX_ROCKS,
                    attack::many, attack::setCount).label(FormText.of("boss.many"));
        }
        if (type.uses(BossAttack.Field.HELPER)) {
            number(id + ".alive", 1, BossAttack.MAX_HELPERS_ALIVE, attack::mostAlive, attack::setMaxAlive)
                    .label(FormText.of("boss.attack.alive")).hint(FormText.of("boss.attack.alive.hint"));
        }
        if (type.uses(BossAttack.Field.DURATION)) {
            ticks(id + ".lasts", 1, BossAttack.MAX_DURATION_TICKS, attack::lasts, attack::setDurationTicks)
                    .label(FormText.of("boss.attack.lasts"));
        }
        if (type.uses(BossAttack.Field.SHIELD)) {
            real(id + ".shield", 0, BossAttack.MAX_SHIELD_HEALTH, attack::shieldStrength, attack::setShieldHealth)
                    .label(FormText.of("boss.attack.shield")).hint(FormText.of("boss.attack.shield.hint"));
            toggle(id + ".with_helpers", attack::endsWithHelpers, value -> {
                if (value != attack.endsWithHelpers()) attack.setWhileHelpersLive(value ? true : null);
            }).label(FormText.of("boss.attack.with_helpers")).hint(FormText.of("boss.attack.with_helpers.hint"));
        }
        ticks(id + ".warning", 0, BossAttack.MAX_WARNING_TICKS, attack::warning, attack::setWarningTicks)
                .label(FormText.of("boss.attack.warning")).hint(FormText.of("boss.attack.warning.hint"));
        ticks(id + ".cooldown", 0, BossAttack.MAX_COOLDOWN_TICKS, attack::cooldown, attack::setCooldownTicks)
                .label(FormText.of("boss.attack.cooldown"));
        line(id + ".line", attack::getLine, attack::setLine).label(FormText.of("boss.line"));
        advanced = true;
        attackDetails(id, attack);
        advanced = false;
    }

    private void attackDetails(String id, BossAttack attack) {
        BossAttackType type = attack.getType();
        number(id + ".weight", 1, BossAttack.MAX_WEIGHT, attack::chance, attack::setWeight)
                .label(FormText.of("boss.attack.weight")).hint(FormText.of("boss.attack.weight.hint"));
        if (type.marksGround()) {
            real(id + ".knockback", 0, BossAttack.MAX_KNOCKBACK, attack::pushes, attack::setKnockback)
                    .label(FormText.of("fight.melee_knockback"));
            pick(id + ".effect", Source.EFFECT, attack::getEffect, attack::setEffect).label(FormText.of("fight.effect"));
            if (attack.getEffect() != null) {
                ticks(id + ".effect_time", 1, BossAttack.MAX_DURATION_TICKS, attack::effectFor, attack::setEffectTicks)
                        .label(FormText.of("fight.effect_time"));
                number(id + ".effect_level", 1, BossAttack.MAX_EFFECT_LEVEL, attack::effectStrength, attack::setEffectLevel)
                        .label(FormText.of("fight.effect_level"));
            }
            color(id + ".color", attack::markColor, value -> {
                if (value != attack.markColor()) attack.setColor(value);
            }).label(FormText.of("boss.attack.color"));
        }
        if (type.uses(BossAttack.Field.BLOCK)) {
            pick(id + ".block", Source.BLOCK, attack::getBlock, attack::setBlock).label(FormText.of("boss.attack.block"))
                    .whenEmpty(FormText.of("boss.usual"));
        }
        distance(id + ".from", attack::getMinDistance, attack::setMinDistance).label(FormText.of("boss.attack.from"));
        distance(id + ".to", attack::getMaxDistance, attack::setMaxDistance).label(FormText.of("boss.attack.to"));
        pick(id + ".animation", Source.ANIMATION, () -> text(attack.getAnimation()), value -> attack.setAnimation(id(value)))
                .label(FormText.of("boss.animation")).whenEmpty(FormText.of("boss.usual"));
        pick(id + ".sound", Source.SOUND, attack::getSound, attack::setSound).label(FormText.of("boss.sound"))
                .whenEmpty(FormText.of("boss.usual"));
    }

    /** Works at once; what every type has comes along. */
    private static BossAttack fresh(BossAttackType type, BossAttack before) {
        BossAttack attack = new BossAttack(type);
        attack.setLine(before.getLine());
        attack.setWeight(before.getWeight());
        if (type == BossAttackType.HELPERS) attack.setHelper("minecraft:zombie");
        if (type == BossAttackType.SPELL) attack.setSpell("irons_spellbooks:fireball");
        return attack;
    }

    // ---- kinds of rows ----

    private void entry(String id, Object thing, FormText line, Runnable remove) {
        add(id, Kind.ENTRY).label(line).bind(() -> String.valueOf(form.isOpenInBoss(thing)), value -> {})
                .run(() -> form.toggleInBoss(thing)).remove(remove);
    }

    private FormField line(String id, Supplier<String> read, Consumer<String> write) {
        return text(id, BossAttack.MAX_TEXT, read, value -> write.accept(blankToNull(value)));
    }

    private FormField helper(String id, Supplier<String> read, Consumer<String> write) {
        return pick(id, Source.HELPER, read, value -> {
            id(value);
            write.accept(blankToNull(value));
        });
    }

    /** A number that gets into the file only when it is another one than before. */
    private FormField number(String id, int min, int max, IntSupplier now, Consumer<Integer> set) {
        return whole(id, min, max, now, value -> { if (value != now.getAsInt()) set.accept(value); });
    }

    private FormField ticks(String id, int min, int max, IntSupplier now, Consumer<Integer> set) {
        return seconds(id, min, max, now, value -> { if (value != now.getAsInt()) set.accept(value); });
    }

    private FormField real(String id, double min, double max, DoubleSupplier now, Consumer<Double> set) {
        return decimal(id, min, max, now, value -> { if (value != now.getAsDouble()) set.accept(value); });
    }

    private FormField optional(String id, int min, int max, Supplier<Integer> now, Consumer<Integer> set) {
        return add(id, Kind.NUMBER).bind(() -> now.get() == null ? "" : String.valueOf(now.get()),
                value -> set.accept(value.isBlank() ? null : number(value, min, max, true).intValue()));
    }

    private FormField distance(String id, Supplier<Double> now, Consumer<Double> set) {
        return add(id, Kind.NUMBER).unit("blocks").whenEmpty(FormText.of("boss.usual"))
                .bind(() -> now.get() == null ? "" : plain(now.get()),
                        value -> set.accept(value.isBlank() ? null
                                : number(value, 0, BossAttack.MAX_DISTANCE, false).doubleValue()));
    }

    private static String blankToNull(String text) { return text == null || text.isBlank() ? null : text.trim(); }
}

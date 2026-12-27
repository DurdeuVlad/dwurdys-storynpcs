package com.storynpcs.service;

import com.storynpcs.api.event.DialogueCheckEvent;
import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.check.CheckBonus;
import com.storynpcs.domain.check.CheckRecord;
import com.storynpcs.domain.check.CheckShow;
import com.storynpcs.domain.check.Dice;
import com.storynpcs.domain.check.DialogueCheck;
import com.storynpcs.domain.check.DialogueCheck.AfterPass;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.service.CheckTag.State;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.IntSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.LongSupplier;

/**
 * Skill checks: what helps a player, how likely an answer works, the roll itself, and what the answer does
 * after it was tried. Used on the server thread.
 */
public final class SkillChecks {

    /** What the application service knows about a player. */
    interface Facts {
        /** Empty when there is no such number, or nobody to ask because the player is away. */
        OptionalInt number(DialogueCondition.Type type, String target, String customType, PlayerProgression player);

        /** What that number is called. */
        Component name(DialogueCondition.Type type, String target, String customType);

        boolean meets(List<DialogueCondition> conditions, PlayerProgression player);

        void save(PlayerProgression player);
    }

    /** What a player brings to a check. */
    public record Skill(Component name, int color, Component about, Dice dice, int bonus, List<CheckTag.Part> parts) {}

    private final DefinitionRegistry registry;
    private final Facts facts;
    private final EventPublisher events;
    private IntUnaryOperator random = sides -> ThreadLocalRandom.current().nextInt(sides);
    private LongSupplier clock = System::currentTimeMillis;

    SkillChecks(DefinitionRegistry registry, Facts facts, EventPublisher events) {
        this.registry = registry;
        this.facts = facts;
        this.events = events;
    }

    /** For tests: dice that are known before, and a clock that can be turned. */
    public void setChance(IntUnaryOperator random, LongSupplier clock) {
        this.random = random;
        this.clock = clock;
    }

    // ---- what helps ----

    /** Anybody can try a check that no file describes, without a bonus. */
    public Skill skillOf(PlayerProgression player, NamespacedId checkId) {
        SkillCheck check = checkId == null ? null : registry.getCheck(checkId).orElse(null);
        if (check == null) {
            return new Skill(Component.literal(checkId == null ? "?" : readable(checkId)), SkillCheck.DEFAULT_COLOR,
                    Component.empty(), ServerSettings.checkDice(), 0, List.of());
        }
        List<CheckTag.Part> parts = new ArrayList<>();
        int sum = 0;
        for (CheckBonus bonus : check.getBonuses()) {
            int worth = worthOf(bonus, player);
            if (worth == 0) continue;
            sum += worth;
            parts.add(new CheckTag.Part(nameOf(bonus), worth));
        }
        return new Skill(Component.literal(check.getName()), check.getColor(), Component.literal(check.getAbout()),
                check.diceOr(ServerSettings.checkDice()), sum, parts);
    }

    /** What the player has for this check, or empty when there is no such check. */
    OptionalInt bonusOf(PlayerProgression player, NamespacedId checkId) {
        return registry.getCheck(checkId).isEmpty() ? OptionalInt.empty() : OptionalInt.of(skillOf(player, checkId).bonus());
    }

    private int worthOf(CheckBonus bonus, PlayerProgression player) {
        // Refused when the file is read; a check that asks for itself would never end.
        if (bonus.getConditions().stream().anyMatch(one -> one != null && one.getType() == DialogueCondition.Type.CHECK)
                || !facts.meets(bonus.getConditions(), player)) return 0;
        if (bonus.getFrom() == null) return bonus.worth(0);
        OptionalInt number = facts.number(bonus.getFrom(), bonus.getTarget(), bonus.getCustomType(), player);
        return number.isPresent() ? bonus.worth(number.getAsInt()) : 0;
    }

    /** What a bonus is called for players. */
    public Component nameOf(CheckBonus bonus) {
        if (!bonus.getName().isBlank()) return Component.literal(bonus.getName());
        return bonus.getFrom() == null ? PlayerText.of("message.storynpcs.check.from.other")
                : facts.name(bonus.getFrom(), bonus.getTarget(), bonus.getCustomType());
    }

    private static String readable(NamespacedId id) {
        String name = id.getPath().substring(id.getPath().lastIndexOf('/') + 1).replace('_', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    // ---- answers ----

    /** Names the check of one answer in what is remembered of a player. */
    static String key(NamespacedId dialogueId, DialogueNode line, DialogueEdge answer) {
        NamespacedId id = answer.getCheck().getId();
        int same = 0;
        for (DialogueEdge other : line.getOptions()) {
            if (other == answer) break;
            if (other.getCheck() != null && Objects.equals(id, other.getCheck().getId())) same++;
        }
        return dialogueId + "#" + line.getId() + "#" + id + (same == 0 ? "" : "#" + same);
    }

    /** Whether the player sees the answer at all. */
    boolean isOffered(PlayerProgression player, NamespacedId dialogueId, DialogueNode line, DialogueEdge answer) {
        DialogueCheck check = answer.getCheck();
        if (check == null) return true;
        CheckRecord last = player.getCheck(key(dialogueId, line, answer));
        if (last == null) return true;
        if (last.passed()) return check.getAfterPass() != AfterPass.HIDE;
        return ServerSettings.CHECKS_SHOW_LOCKED.get() || !ServerSettings.CHECKS_ENABLED.get()
                || !stateOf(check, last, () -> skillOf(player, check.getId()).bonus()).isLocked();
    }

    private State stateOf(DialogueCheck check, CheckRecord last, IntSupplier bonus) {
        if (last == null) return State.OPEN;
        if (last.passed()) return check.getAfterPass() == AfterPass.ROLL ? State.OPEN : State.PASSED;
        return switch (check.getAfterFail()) {
            case ROLL -> State.OPEN;
            case NEVER -> State.LOST;
            case BETTER -> bonus.getAsInt() > last.bonus() ? State.OPEN : State.NEEDS_BETTER;
            case WAIT -> waitMillis(check, last) > 0 ? State.WAITING : State.OPEN;
        };
    }

    /** How long until the next try; a clock that was set back does not make it longer. */
    private long waitMillis(DialogueCheck check, CheckRecord last) {
        long wait = 60_000L * (check.getWaitMinutes() != null ? check.getWaitMinutes() : ServerSettings.CHECKS_RETRY_MINUTES.get());
        long since = clock.getAsLong() - last.at();
        return since < 0 ? 0 : wait - since;
    }

    /** What the player sees on the answer; null for one without a check. */
    CheckTag tagOf(PlayerProgression player, NamespacedId dialogueId, DialogueNode line, DialogueEdge answer) {
        DialogueCheck check = answer.getCheck();
        if (check == null || !ServerSettings.CHECKS_ENABLED.get()) return null;
        Skill skill = skillOf(player, check.getId());
        CheckRecord last = player.getCheck(key(dialogueId, line, answer));
        State state = stateOf(check, last, skill::bonus);
        CheckShow show = ServerSettings.CHECKS_SHOW.get();
        boolean all = show != CheckShow.NOTHING;
        return new CheckTag(skill.name(), skill.color(), skill.about(), state, skill.dice().toString(),
                all ? check.getDifficulty() : CheckTag.HIDDEN, all ? skill.bonus() : 0,
                show == CheckShow.CHANCE ? skill.dice().percent(skill.bonus(), check.getDifficulty(),
                        ServerSettings.CHECKS_EXTREMES_DECIDE.get()) : CheckTag.HIDDEN,
                all ? skill.parts() : List.of(),
                state == State.WAITING ? (int) Math.min(Integer.MAX_VALUE, (waitMillis(check, last) + 999) / 1000) : 0);
    }

    /**
     * How an answer went.
     *
     * @param roll null when nothing was rolled
     */
    record Outcome(boolean locked, boolean passed, CheckRoll roll) {
        static final Outcome WORKS = new Outcome(false, true, null);
        static final Outcome LOCKED = new Outcome(true, false, null);
    }

    /** The player chooses an answer: rolls its check, when it has one that is still open. */
    Outcome choose(UUID playerUuid, PlayerProgression player, NamespacedId dialogueId, DialogueNode line, DialogueEdge answer) {
        DialogueCheck check = answer.getCheck();
        if (check == null) return Outcome.WORKS;
        String key = key(dialogueId, line, answer);
        if (!ServerSettings.CHECKS_ENABLED.get()) {
            // Remembered as well, or an answer that is there once would come back for ever.
            if (check.getAfterPass() == AfterPass.HIDE) remember(player, key, new CheckRecord(true, clock.getAsLong(), 0));
            return Outcome.WORKS;
        }
        Skill skill = skillOf(player, check.getId());
        State state = stateOf(check, player.getCheck(key), skill::bonus);
        if (state == State.PASSED) return Outcome.WORKS;
        if (state.isLocked()) return Outcome.LOCKED;
        CheckRoll roll = roll(playerUuid, skill, check.getId(), check.getDifficulty(), dialogueId, line.getId());
        remember(player, key, new CheckRecord(roll.passed(), clock.getAsLong(), skill.bonus()));
        return new Outcome(false, roll.passed(), roll);
    }

    private void remember(PlayerProgression player, String key, CheckRecord record) {
        player.putCheck(key, record);
        facts.save(player);
    }

    /** Rolls a check outside of a conversation; nothing is remembered. */
    public CheckRoll roll(PlayerProgression player, NamespacedId checkId, int difficulty) {
        return roll(player.getPlayerUuid(), skillOf(player, checkId), checkId, difficulty, null, "");
    }

    private CheckRoll roll(UUID playerUuid, Skill skill, NamespacedId checkId, int difficulty, NamespacedId dialogueId, String nodeId) {
        Dice dice = skill.dice();
        int[] faces = dice.roll(random);
        boolean extremes = ServerSettings.CHECKS_EXTREMES_DECIDE.get();
        boolean passed = dice.passes(faces, skill.bonus(), difficulty, extremes);
        List<Integer> shown = Arrays.stream(faces).boxed().toList();
        boolean hidden = ServerSettings.CHECKS_SHOW.get() == CheckShow.NOTHING;
        CheckRoll roll = new CheckRoll(skill.name(), skill.color(), dice.sides(), shown, skill.bonus(), skill.parts(),
                hidden ? CheckTag.HIDDEN : difficulty, passed, extremes && (dice.isBest(faces) || dice.isWorst(faces)));
        events.publish(new DialogueCheckEvent(playerUuid, dialogueId, nodeId, checkId, shown, skill.bonus(), roll.total(),
                difficulty, passed));
        return roll;
    }

    /**
     * Lets a player try answers again as if they had never chosen them.
     *
     * @param dialogueId null for every conversation
     * @return how many
     */
    public int forget(PlayerProgression player, NamespacedId dialogueId) {
        int forgotten = player.forgetChecks(key -> dialogueId == null || key.startsWith(dialogueId + "#"));
        if (forgotten > 0) facts.save(player);
        return forgotten;
    }
}

package com.storynpcs.integration;

import com.mojang.logging.LogUtils;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.integration.OutsideKind.Measure;
import com.storynpcs.integration.OutsideKind.Use;
import com.storynpcs.runtime.quest.QuestWorldTracker;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

import java.util.EnumMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * The one place where StoryNPCs asks other mods. A mod that is missing, switched off or too old
 * answers nothing: its conditions are not met, its steps do not count and its rewards are left out,
 * while everything else goes on.
 *
 * <p>Used on the server thread.
 */
public final class Integrations implements OutsideNames {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** What {@code /storynpcs integrations} tells about a mod. */
    public enum State { WORKS, SWITCHED_OFF, NOT_INSTALLED, DOES_NOT_FIT }

    private final Supplier<QuestWorldTracker> quests;
    private final Map<OutsideMod, Integration> running = new EnumMap<>(OutsideMod.class);
    private final Set<OutsideMod> tried = new HashSet<>();
    /** What the log was already told; without this a broken condition would fill it. */
    private final Set<String> reported = new HashSet<>();

    public Integrations(Supplier<QuestWorldTracker> quests) {
        this.quests = quests;
    }

    /** Starts what is installed, once per game. All mods are complete by the time a server starts. */
    public void start() {
        for (OutsideMod mod : OutsideMod.values()) {
            if (!isInstalled(mod) || !tried.add(mod)) continue;
            try {
                running.put(mod, mod.start(this));
                if (mod != OutsideMod.STORYNPCS) LOGGER.info("StoryNPCs works together with {}", mod.title());
            } catch (LinkageError | RuntimeException doesNotFit) {
                LOGGER.warn("{} is installed, but this version does not work together with StoryNPCs. It needs {} "
                        + "or newer: {}", mod.title(), mod.needs(), doesNotFit.toString());
            }
        }
        reported.clear();
    }

    /** Puts another answer in the place of a mod, which then counts as installed. For tests. */
    public void replace(OutsideMod mod, Integration standIn) {
        tried.add(mod);
        if (standIn == null) running.remove(mod);
        else running.put(mod, standIn);
    }

    private static boolean isInstalled(OutsideMod mod) {
        return ModList.get() != null && ModList.get().isLoaded(mod.modId());
    }

    public State state(OutsideMod mod) {
        if (running.containsKey(mod)) return mod.switchedOn() ? State.WORKS : State.SWITCHED_OFF;
        return isInstalled(mod) ? State.DOES_NOT_FIT : State.NOT_INSTALLED;
    }

    public boolean works(OutsideKind kind) { return state(OutsideMod.of(kind)) == State.WORKS; }

    // ---- questions ----

    /** Whether a CUSTOM condition holds. Nothing that cannot be asked ever does, also not "is not". */
    public boolean meets(ServerPlayer player, DialogueCondition condition) {
        OutsideKind kind = usable(condition.getCustomType(), Use.CONDITION, "condition").orElse(null);
        if (kind == null) return false;
        Integer now = measure(player, kind, condition.getTarget());
        if (now == null) return false;
        if (kind.measure() == Measure.NUMBER) {
            return DialogueCondition.compare(now, condition.getOperator(), Integer.parseInt(condition.getValue().trim()));
        }
        return now > 0 != "!=".equals(condition.getOperator());
    }

    /** How much of a step the player has reached; 0 for steps that are counted by events. */
    public int reached(ServerPlayer player, String kindId, String target, int required) {
        OutsideKind kind = usable(kindId, Use.STEP, "quest step").orElse(null);
        if (kind == null || kind.measure() == Measure.EVENTS) return 0;
        Integer now = measure(player, kind, target);
        if (now == null) return 0;
        return kind.measure() == Measure.NUMBER ? Math.min(now, required) : now > 0 ? required : 0;
    }

    private Integer measure(ServerPlayer player, OutsideKind kind, String target) {
        return ask(kind, mod -> mod.measure(player, kind, target.trim())).orElse(null);
    }

    /**
     * Something happened that quest steps of this kind may ask for, such as a cooked meal. Called by an
     * {@link Integration} from the events of its mod.
     *
     * @param target tells whether the target of a step is what happened
     */
    public void count(ServerPlayer player, OutsideKind kind, Predicate<String> target, int amount) {
        if (works(kind)) quests.get().countOutside(player, kind.id(), target, amount);
    }

    /** Gives a reward, or tells the log why it was left out. */
    public void give(ServerPlayer player, String kindId, String target, int amount) {
        OutsideKind kind = usable(kindId, Use.REWARD, "reward").orElse(null);
        if (kind == null) return;
        String wanted = target.trim();
        if (choices(kind).stream().noneMatch(entry -> entry.id().equals(wanted))) {
            report("target " + kindId + wanted, "The reward {} is left out: there is no {}", kindId, wanted);
            return;
        }
        ask(kind, mod -> {
            mod.give(player, kind, wanted, amount);
            return true;
        });
    }

    // ---- spells of NPCs ----

    /** @return how many ticks it takes to cast, or -1 when it does not come about */
    public int startSpell(StoryNpcEntity npc, LivingEntity target, String spell, int level) {
        OutsideKind kind = usable(IronsSpellsKinds.NPC_SPELL.id(), Use.SPELL, "spell of an NPC").orElse(null);
        return kind == null ? -1 : ask(kind, mod -> mod.spells().start(npc, target, spell, level)).orElse(-1);
    }

    /** @return false when the spell is over, also because the mod was switched off or failed */
    public boolean continueSpell(StoryNpcEntity npc, LivingEntity target) {
        boolean goesOn = works(IronsSpellsKinds.NPC_SPELL)
                && ask(IronsSpellsKinds.NPC_SPELL, mod -> mod.spells().tick(npc, target)).orElse(false);
        if (!goesOn) stopSpell(npc);
        return goesOn;
    }

    public void stopSpell(StoryNpcEntity npc) {
        if (!running.containsKey(OutsideMod.IRONS_SPELLS)) return;
        ask(IronsSpellsKinds.NPC_SPELL, mod -> {
            mod.spells().stop(npc);
            return true;
        });
    }

    @Override
    public Optional<Component> name(OutsideKind kind, String target) {
        return works(kind) ? ask(kind, mod -> mod.name(kind, target.trim())) : Optional.empty();
    }

    public List<EditorCatalog.Entry> choices(OutsideKind kind) {
        return works(kind) ? ask(kind, mod -> mod.choices(kind)).orElse(List.of()) : List.of();
    }

    /** What an editor can offer: the kinds that work here, each with its targets. */
    public Map<String, List<EditorCatalog.Entry>> catalog(int limit) {
        Map<String, List<EditorCatalog.Entry>> all = new LinkedHashMap<>();
        OutsideMod.allKinds().filter(this::works)
                .forEach(kind -> all.put(kind.id(), choices(kind).stream().limit(limit).toList()));
        return all;
    }

    // ---- when something is missing ----

    private Optional<OutsideKind> usable(String kindId, Use use, String what) {
        OutsideKind kind = OutsideMod.kind(kindId, use).orElse(null);
        if (kind == null) {
            report(what + kindId, "Content of this world has a {} of the unknown kind '{}', which does nothing",
                    what, kindId);
            return Optional.empty();
        }
        if (works(kind)) return Optional.of(kind);
        OutsideMod mod = OutsideMod.of(kind);
        report(what + kindId, "Content of this world has a {} of the kind '{}', which does nothing now: {}", what,
                kindId, state(mod) == State.SWITCHED_OFF ? mod.title() + " is switched off in the settings"
                        : mod.title() + " is not installed or too old");
        return Optional.empty();
    }

    /** A mod that fails costs its answer, never the conversation or the server tick. */
    private <T> Optional<T> ask(OutsideKind kind, Function<Integration, T> question) {
        OutsideMod mod = OutsideMod.of(kind);
        try {
            return Optional.ofNullable(question.apply(running.get(mod)));
        } catch (LinkageError changed) {
            running.remove(mod);
            LOGGER.warn("{} works differently than StoryNPCs expects and is ignored from now on", mod.title(), changed);
        } catch (RuntimeException failed) {
            if (reported.add("failed " + kind.id())) LOGGER.warn("{} could not answer for {}", mod.title(), kind.id(), failed);
        }
        return Optional.empty();
    }

    private void report(String once, String message, Object... args) {
        if (reported.add(once)) LOGGER.warn(message, args);
    }
}

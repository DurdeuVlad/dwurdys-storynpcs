package com.storynpcs.runtime.trainer;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.panel.PlayerPanels.LessonRow;
import com.storynpcs.domain.panel.PlayerPanels.TrainerView;
import com.storynpcs.domain.progression.LessonRecord;
import com.storynpcs.domain.role.trainer.Lesson;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.integration.OutsideKind;
import com.storynpcs.integration.OutsideKind.Use;
import com.storynpcs.integration.OutsideMod;
import com.storynpcs.item.Payment;
import com.storynpcs.runtime.NpcGestures;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.quest.QuestText;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;

/** What a trainer teaches one player, for which price, and why not. */
public final class Lessons {

    private static final String KEY = "message.storynpcs.trainer.";
    private static final int TICKS_PER_MINUTE = 1_200;

    private final StoryNpcs mod;
    private final ServerPlayer player;
    private final StoryNpcEntity npc;
    private final NpcDefinition trainer;

    /** @param npc an NPC with a trainer role */
    public Lessons(StoryNpcs mod, ServerPlayer player, StoryNpcEntity npc) {
        this.mod = mod;
        this.player = player;
        this.npc = npc;
        this.trainer = npc.getDefinition().orElseThrow();
    }

    public TrainerView view() { return view(null); }

    /** @param answer what {@link #learn} said, or null */
    public TrainerView view(@Nullable Component answer) {
        return new TrainerView(npc.getName().getString(), answer == null ? "" : json(answer), trainer.getTrainer().getLessons().stream()
                .filter(this::isOffered).map(this::row).toList());
    }

    private LessonRow row(Lesson lesson) {
        return new LessonRow(lesson.getId(), lesson.getTitle(), json(gives(lesson)), lesson.getPriceItem(),
                lesson.getPrice(), lesson.getPriceLevels(), refusal(lesson).map(this::json).orElse(""));
    }

    private String json(Component text) { return Component.Serializer.toJson(text, player.registryAccess()); }

    /** Lessons of a mod that is missing here are left out, and hidden ones while they are locked. */
    private boolean isOffered(Lesson lesson) {
        return kind(lesson).isPresent() && (!lesson.isHideLocked() || meetsConditions(lesson));
    }

    private Optional<OutsideKind> kind(Lesson lesson) {
        return OutsideMod.kind(lesson.getCustomType(), Use.REWARD).filter(mod.getIntegrations()::works);
    }

    private boolean meetsConditions(Lesson lesson) {
        return mod.getApplicationService().meetsConditions(player.getUUID(), lesson.getConditions());
    }

    private Component gives(Lesson lesson) {
        return QuestText.outsideReward(kind(lesson).orElseThrow(), lesson.getTarget(), lesson.getAmount(),
                mod.getIntegrations());
    }

    // ---- why not ----

    /** The first reason why the player can't have an offered lesson now. */
    private Optional<Component> refusal(Lesson lesson) {
        LessonRecord had = mod.getApplicationService().lessonRecord(player.getUUID(), trainer.getId(), lesson.getId());
        if (lesson.getTimesPerPlayer() > 0 && had.times() >= lesson.getTimesPerPlayer()) {
            return Optional.of(PlayerText.of(KEY + "had_all"));
        }
        if (!meetsConditions(lesson)) return Optional.of(needs(lesson));
        if (!mod.getIntegrations().canGive(player, lesson.getCustomType(), lesson.getTarget(), lesson.getAmount())) {
            return Optional.of(PlayerText.of(KEY + "nothing_new"));
        }
        long wait = had.times() == 0 ? 0 : had.last() + lesson.getWaitTicks() - now();
        if (wait > 0 && wait <= lesson.getWaitTicks()) {
            return Optional.of(PlayerText.of(KEY + "wait", (wait + TICKS_PER_MINUTE - 1) / TICKS_PER_MINUTE));
        }
        if (Payment.stack(player.registryAccess(), lesson.getPriceItem(), 1).isEmpty() && lesson.getPrice() > 0) {
            return Optional.of(PlayerText.of(KEY + "no_such_price", lesson.getPriceItem().itemId().toString()));
        }
        Optional<Component> missing = Payment.missing(player, lesson.getPriceItem(), lesson.getPrice())
                .map(text -> text);
        if (missing.isPresent()) return missing;
        return player.experienceLevel < lesson.getPriceLevels()
                ? Optional.of(PlayerText.of(KEY + "levels", lesson.getPriceLevels(), player.experienceLevel))
                : Optional.empty();
    }

    private long now() { return player.server.overworld().getGameTime(); }

    private Component needs(Lesson lesson) {
        if (!lesson.getLockedText().isBlank()) return Component.literal(lesson.getLockedText());
        return lesson.getConditions().stream()
                .filter(one -> !mod.getApplicationService().meetsConditions(player.getUUID(), List.of(one)))
                .findFirst().flatMap(this::needs).orElseGet(() -> PlayerText.of(KEY + "locked"));
    }

    /** What to do about a condition; empty when that is not easily said. */
    private Optional<Component> needs(DialogueCondition condition) {
        String operator = condition.getOperator() == null ? "" : condition.getOperator().trim();
        String target = condition.getTarget().trim();
        return Optional.ofNullable(switch (condition.getType()) {
            case CUSTOM -> operator.equals(">=") || operator.equals("==") || operator.isEmpty()
                    ? OutsideMod.kind(condition.getCustomType(), Use.STEP)
                            .map(kind -> Component.translatable(kind.stepText(), mod.getIntegrations().name(kind, target)
                                    .orElseGet(() -> Component.literal(target)), condition.getValue()))
                            .orElse(null)
                    : null;
            case PLAYER_LEVEL -> operator.equals(">=") ? PlayerText.of(KEY + "needs_level", condition.getValue()) : null;
            case QUEST_STATUS -> "COMPLETED".equalsIgnoreCase(condition.getValue()) && !operator.equals("!=")
                    ? com.storynpcs.domain.common.NamespacedId.parse(target).flatMap(mod.getRegistry()::getQuest)
                            .map(quest -> PlayerText.of(KEY + "needs_quest", QuestText.title(quest))).orElse(null)
                    : null;
            case HAS_ITEM -> PlayerText.of(KEY + "needs_item", condition.getValue(), QuestText.item(target));
            default -> null;
        });
    }

    // ---- teaching ----

    /** Takes the price and gives the lesson, or not. Returns what to tell the player. */
    public Component learn(String lessonId) {
        Lesson lesson = trainer.getTrainer().lesson(lessonId).filter(this::isOffered).orElse(null);
        Optional<Component> refusal = lesson == null ? Optional.of(PlayerText.of(KEY + "locked")) : refusal(lesson);
        if (refusal.isPresent()) return refusal.get().copy().withStyle(ChatFormatting.RED);
        var service = mod.getApplicationService();
        LessonRecord before = service.lessonRecord(player.getUUID(), trainer.getId(), lesson.getId());
        // Remembered before anything is handed over, so that a crash cannot give a lesson twice.
        service.recordLesson(player.getUUID(), trainer.getId(), lesson.getId(),
                new LessonRecord(before.times() + 1, now()));
        Component gives = gives(lesson);
        if (lesson.getPrice() > 0) Payment.take(player, lesson.getPriceItem(), lesson.getPrice());
        player.giveExperienceLevels(-lesson.getPriceLevels());
        if (!mod.getIntegrations().give(player, lesson.getCustomType(), lesson.getTarget(), lesson.getAmount())) {
            if (lesson.getPrice() > 0) Payment.give(player, lesson.getPriceItem(), lesson.getPrice());
            player.giveExperienceLevels(lesson.getPriceLevels());
            service.recordLesson(player.getUUID(), trainer.getId(), lesson.getId(), before);
            return PlayerText.of(KEY + "failed").withStyle(ChatFormatting.RED);
        }
        NpcGestures.teach(npc, player);
        return PlayerText.of(KEY + "learned", gives).withStyle(ChatFormatting.GREEN);
    }
}

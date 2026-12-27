package com.storynpcs.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.worldevent.EventPlace;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.EventStart;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.permission.ContentCommands;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.worldevent.WorldEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;

/** {@code /storynpcs event}: raids, caravans and holidays, by hand and without the editor. */
final class EventCommands {

    private static final String KEY = "command.storynpcs.event.";
    private static final int DAYS_AHEAD = 30;

    private EventCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("event").requires(Right.EVENTS::has)
                .then(Commands.literal("list").executes(EventCommands::list))
                .then(Commands.literal("info").then(event(any -> true).executes(EventCommands::info)))
                .then(Commands.literal("calendar").executes(ctx -> calendar(ctx, DAYS_AHEAD))
                        .then(Commands.argument("days", IntegerArgumentType.integer(1, 366))
                                .executes(ctx -> calendar(ctx, IntegerArgumentType.getInteger(ctx, "days")))))
                .then(Commands.literal("start").then(event(any -> true).executes(ctx -> start(ctx, false))
                        .then(Commands.literal("here").executes(ctx -> start(ctx, true)))))
                .then(Commands.literal("stop").then(event(state -> state.phase != EventState.Phase.NOT_RUNNING)
                        .executes(ctx -> stop(ctx, EventState.Result.NONE))
                        .then(Commands.literal("won").executes(ctx -> stop(ctx, EventState.Result.WON)))
                        .then(Commands.literal("lost").executes(ctx -> stop(ctx, EventState.Result.LOST)))))
                .then(Commands.literal("next").then(event(EventState::isRunning).executes(EventCommands::next)))
                .then(Commands.literal("free").then(event(EventState::isOccupied).executes(EventCommands::free)))
                .then(Commands.literal("create").then(Commands.argument("name", StringArgumentType.greedyString())
                        .executes(EventCommands::createEvent)))
                .then(Commands.literal("enable").then(event(any -> true).executes(ctx -> enable(ctx, true))))
                .then(Commands.literal("disable").then(event(any -> true).executes(ctx -> enable(ctx, false))))
                .then(Commands.literal("delete").then(event(any -> true).executes(EventCommands::delete)))
                .then(Commands.literal("set").then(event(any -> true).then(path().then(value(false)
                        .executes(ctx -> edit(ctx, path(ctx), event -> EventPath.set(event, path(ctx), value(ctx), here(ctx))))))))
                .then(Commands.literal("add").then(event(any -> true).then(path().then(value(true)
                        .executes(ctx -> edit(ctx, path(ctx), event -> EventPath.add(event, path(ctx), value(ctx), here(ctx))))))))
                .then(Commands.literal("remove").then(event(any -> true).then(path()
                        .executes(ctx -> edit(ctx, path(ctx), event -> EventPath.remove(event, path(ctx)))))));
    }

    /** Offers only those events for which the command does something now. */
    private static RequiredArgumentBuilder<CommandSourceStack, ResourceLocation> event(Predicate<EventState> which) {
        return Commands.argument("event_id", ResourceLocationArgument.id()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllEvents().stream().map(WorldEvent::getId)
                        .filter(id -> which.test(state(ctx, id))).map(NamespacedId::toString), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> path() {
        return Commands.argument("path", StringArgumentType.word()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(EventPath.suggest(mod(ctx).getRegistry().getEvent(id(ctx)).orElse(null),
                        builder.getRemaining()), builder));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> value(boolean adding) {
        return Commands.argument("value", StringArgumentType.greedyString()).suggests((ctx, builder) ->
                SharedSuggestionProvider.suggest(EventPath.suggestValues(path(ctx), adding), builder));
    }

    // ---- helpers ----

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) {
        return StoryNpcsAccess.require(ctx.getSource().getLevel());
    }

    private static EventState state(CommandContext<CommandSourceStack> ctx, NamespacedId id) {
        return mod(ctx).getWorldEvents().state(id).orElseGet(EventState::new);
    }

    private static NamespacedId id(CommandContext<CommandSourceStack> ctx) {
        return NamespacedId.of(ResourceLocationArgument.getId(ctx, "event_id").toString());
    }

    private static String path(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "path"); }

    private static String value(CommandContext<CommandSourceStack> ctx) { return StringArgumentType.getString(ctx, "value"); }

    /** In the middle of the block, so that the numbers in the file are readable. */
    private static EventPoint here(CommandContext<CommandSourceStack> ctx) {
        Vec3 at = Vec3.atBottomCenterOf(BlockPos.containing(ctx.getSource().getPosition()));
        return new EventPoint(at.x, at.y, at.z);
    }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }

    private static int done(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), true);
        return 1;
    }

    private static void say(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), false);
    }

    private static WorldEvent find(CommandContext<CommandSourceStack> ctx) {
        WorldEvent found = mod(ctx).getRegistry().getEvent(id(ctx)).orElse(null);
        if (found == null) fail(ctx, "unknown", id(ctx).toString());
        return found;
    }

    private static Component link(NamespacedId id) {
        String command = "/storynpcs event info " + id;
        return Component.literal(id.toString()).withStyle(style -> style.withColor(ChatFormatting.AQUA)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command))));
    }

    /** Seconds in the two largest units that say something. */
    static Component span(long seconds) {
        long minutes = (seconds + 59) / 60;
        return minutes >= 2 * 24 * 60 ? PlayerText.of(KEY + "days", minutes / (24 * 60), minutes / 60 % 24)
                : minutes >= 60 ? PlayerText.of(KEY + "hours", minutes / 60, minutes % 60)
                : PlayerText.of(KEY + "minutes", minutes);
    }

    // ---- looking ----

    private static List<WorldEvent> all(CommandContext<CommandSourceStack> ctx) {
        return mod(ctx).getRegistry().getAllEvents().stream()
                .sorted(Comparator.comparing(event -> event.getId().toString())).toList();
    }

    private static int list(CommandContext<CommandSourceStack> ctx) {
        List<WorldEvent> all = all(ctx);
        if (all.isEmpty()) return fail(ctx, "none");
        all.forEach(event -> say(ctx, "row", event.getName(), link(event.getId()), status(ctx, event)));
        return all.size();
    }

    private static Component status(CommandContext<CommandSourceStack> ctx, WorldEvent event) {
        WorldEvents events = mod(ctx).getWorldEvents();
        EventState state = state(ctx, event.getId());
        if (state.isRunning()) {
            return PlayerText.of(KEY + "status.running", state.stage + 1, event.getStages().size(),
                    events.present(event.getId()).size()).withStyle(ChatFormatting.GREEN);
        }
        if (state.isOccupied()) return PlayerText.of(KEY + "status.occupied", state.left()).withStyle(ChatFormatting.RED);
        if (!event.isEnabled()) return PlayerText.of(KEY + "status.off").withStyle(ChatFormatting.GRAY);
        if (event.getStarts().isEmpty()) return PlayerText.of(KEY + "status.by_hand");
        if (!ServerSettings.EVENTS_BY_THEMSELVES.get()) return PlayerText.of(KEY + "status.not_by_themselves");
        return events.next(ctx.getSource().getServer(), event)
                .<Component>map(next -> PlayerText.of(KEY + "status.next", span(next.seconds())))
                .orElseGet(() -> PlayerText.of(KEY + "status.near"));
    }

    private static int info(CommandContext<CommandSourceStack> ctx) {
        WorldEvent event = find(ctx);
        if (event == null) return 0;
        NamespacedId id = event.getId();
        say(ctx, "row", event.getName(), Component.literal(id.toString()), status(ctx, event));
        mod(ctx).getWorldEvents().task(id).ifPresent(task -> say(ctx, "task", task));
        EventState state = state(ctx, id);
        if (state.phase != EventState.Phase.NOT_RUNNING) {
            mod(ctx).getWorldEvents().spot(id).ifPresent(spot -> say(ctx, "at", (int) Math.floor(spot.x()),
                    (int) Math.floor(spot.y()), (int) Math.floor(spot.z()), spot.dimension()));
        } else {
            EventPlace place = event.getPlace();
            if (place.isNearPlayer()) say(ctx, "near_player", place.getDistance());
            else if (place.getAt() != null) say(ctx, "at", (int) Math.floor(place.getAt().x()),
                    (int) Math.floor(place.getAt().y()), (int) Math.floor(place.getAt().z()), place.getDimension().toString());
            else say(ctx, "in_region", String.valueOf(place.getRegion()));
        }
        for (int i = 0; i < event.getStarts().size(); i++) say(ctx, "start", i + 1, words(event.getStarts().get(i)));
        for (int i = 0; i < event.getStages().size(); i++) {
            EventStage stage = event.getStages().get(i);
            String enemies = String.join(", ", stage.getEnemies().stream()
                    .map(squad -> squad.getCount() + " x " + squad.getId()).toList());
            say(ctx, enemies.isEmpty() ? "stage_alone" : "stage", i + 1, stage.getGoal().name().toLowerCase(Locale.ROOT), enemies);
        }
        if (state.result != EventState.Result.NONE) {
            say(ctx, state.result == EventState.Result.WON ? "last_won" : "last_lost",
                    span((System.currentTimeMillis() - state.endedAt) / 1000));
        }
        return 1;
    }

    private static Component words(EventStart start) {
        String key = "when." + start.getWhen().name().toLowerCase(Locale.ROOT);
        Component when = switch (start.getWhen()) {
            case GAME_TIME -> PlayerText.of(KEY + key, start.getAt());
            case REAL_TIME -> start.getDays().isEmpty() ? PlayerText.of(KEY + key, start.getAt())
                    : PlayerText.of(KEY + key + "_days", start.getAt(), String.join(", ", start.getDays().stream()
                            .map(day -> day.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH)).toList()));
            case EVERY -> PlayerText.of(KEY + key, start.getMinutes());
            case NEAR -> PlayerText.of(KEY + key);
        };
        return start.getChancePercent() == 100 ? when : PlayerText.of(KEY + "when.chance", when, start.getChancePercent());
    }

    /** What is on now, what comes next, and the holidays of the days ahead. */
    private static int calendar(CommandContext<CommandSourceStack> ctx, int days) {
        List<WorldEvent> all = all(ctx).stream().filter(WorldEvent::isEnabled).toList();
        if (all.isEmpty()) return fail(ctx, "none");
        var now = WorldEvents.now();
        say(ctx, "clock", String.format(Locale.ROOT, "%tF %<tH:%<tM", now), now.getZone().getId());
        var events = mod(ctx).getWorldEvents();
        int lines = 0;
        for (WorldEvent event : all) {
            if (!state(ctx, event.getId()).isRunning()) continue;
            say(ctx, "row", event.getName(), link(event.getId()), status(ctx, event));
            lines++;
        }
        var coming = all.stream().flatMap(event -> events.next(ctx.getSource().getServer(), event).stream())
                .filter(next -> next.seconds() <= days * 86_400L)
                .sorted(Comparator.comparingLong(WorldEvents.Upcoming::seconds)).toList();
        for (var next : coming) {
            WorldEvent event = mod(ctx).getRegistry().getEvent(next.id()).orElseThrow();
            say(ctx, "coming", event.getName(), span(next.seconds()), words(next.start()));
            lines++;
        }
        LocalDate today = now.toLocalDate();
        for (WorldEvent event : all) {
            for (var holiday : event.getCalendar()) {
                for (int ahead = 0; ahead <= days; ahead++) {
                    if (!holiday.contains(today.plusDays(ahead))) continue;
                    String name = holiday.name().isBlank() ? event.getName() : holiday.name();
                    say(ctx, ahead == 0 ? "holiday_now" : "holiday", name, holiday.asText(), event.getName(), ahead);
                    lines++;
                    break;
                }
            }
        }
        return lines == 0 ? fail(ctx, "nothing_planned", days) : lines;
    }

    // ---- by hand ----

    private static int start(CommandContext<CommandSourceStack> ctx, boolean here) {
        WorldEvent event = find(ctx);
        if (event == null) return 0;
        var attempt = mod(ctx).getWorldEvents().start(ctx.getSource().getServer(), event.getId(),
                here ? ctx.getSource().getLevel() : null, here ? BlockPos.containing(ctx.getSource().getPosition()) : null);
        return attempt.isStarted() ? done(ctx, "started", event.getName())
                : fail(ctx, "refused." + attempt.outcome().name().toLowerCase(Locale.ROOT), event.getName(), attempt.detail());
    }

    private static int stop(CommandContext<CommandSourceStack> ctx, EventState.Result result) {
        WorldEvent event = find(ctx);
        if (event == null) return 0;
        return mod(ctx).getWorldEvents().end(ctx.getSource().getServer(), event.getId(), result)
                ? done(ctx, "stopped", event.getName()) : fail(ctx, "not_running", event.getName());
    }

    private static int next(CommandContext<CommandSourceStack> ctx) {
        WorldEvent event = find(ctx);
        if (event == null) return 0;
        return mod(ctx).getWorldEvents().skip(ctx.getSource().getServer(), event.getId())
                ? done(ctx, "skipped", event.getName()) : fail(ctx, "not_running", event.getName());
    }

    private static int free(CommandContext<CommandSourceStack> ctx) {
        WorldEvent event = find(ctx);
        if (event == null) return 0;
        return mod(ctx).getWorldEvents().free(ctx.getSource().getServer(), event.getId())
                ? done(ctx, "freed", event.getName()) : fail(ctx, "not_occupied", event.getName());
    }

    // ---- the file ----

    /** A small raid that works at once, to change from there. */
    private static int createEvent(CommandContext<CommandSourceStack> ctx) {
        String name = StringArgumentType.getString(ctx, "name").trim();
        if (name.isEmpty() || name.length() > WorldEvent.MAX_NAME) return fail(ctx, "bad_name", WorldEvent.MAX_NAME);
        WorldEvent event = new WorldEvent(EntryIds.forName(name, "event",
                taken -> mod(ctx).getRegistry().getEvent(taken).isPresent()), name);
        event.getPlace().setDimension(NamespacedId.of(ctx.getSource().getLevel().dimension().location().toString()));
        event.getPlace().setAt(here(ctx));
        EventStage stage = new EventStage();
        EventSquad raiders = new EventSquad();
        raiders.setId(NamespacedId.of("minecraft:husk"));
        raiders.setCount(6);
        stage.setEnemies(List.of(raiders));
        event.setStages(List.of(stage));
        event.setRewards(List.of(new QuestReward(QuestReward.Type.EXPERIENCE, "", 50)));
        return save(ctx, event) ? done(ctx, "created", name, link(event.getId()),
                "/storynpcs event start " + event.getId()) : 0;
    }

    private static int enable(CommandContext<CommandSourceStack> ctx, boolean on) {
        WorldEvent event = find(ctx);
        if (event == null) return 0;
        WorldEvent changed = EventPath.set(event, "enabled", String.valueOf(on), null);
        return save(ctx, changed) ? done(ctx, on ? "enabled" : "disabled", event.getName()) : 0;
    }

    private static int edit(CommandContext<CommandSourceStack> ctx, String path, UnaryOperator<WorldEvent> change) {
        WorldEvent event = find(ctx);
        if (event == null) return 0;
        WorldEvent changed;
        try {
            changed = change.apply(event);
        } catch (IllegalArgumentException wrong) {
            return fail(ctx, "not_saved", String.valueOf(wrong.getMessage()));
        }
        if (!event.getId().equals(changed.getId())) return fail(ctx, "keeps_id");
        return save(ctx, changed) ? done(ctx, "changed", event.getName(), path) : 0;
    }

    private static boolean save(CommandContext<CommandSourceStack> ctx, WorldEvent event) {
        WorldEvent before = mod(ctx).getRegistry().getEvent(event.getId()).orElse(null);
        if (!Right.ADMIN.has(ctx.getSource()) && ContentCommands.addsAny(before, event)) {
            fail(ctx, "commands_need_admin", Right.ADMIN.nodeName());
            return false;
        }
        var service = mod(ctx).getApplicationService();
        var result = service.saveEvent(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "event", "replace", event.getId()), event);
        if (!result.applied()) fail(ctx, "not_saved", result.formatReport(5));
        return result.applied();
    }

    private static int delete(CommandContext<CommandSourceStack> ctx) {
        WorldEvent event = find(ctx);
        if (event == null) return 0;
        var service = mod(ctx).getApplicationService();
        var result = service.deleteEvent(
                StoryNpcsCommands.commandMutationRequest(ctx, service, "event", "delete", event.getId()));
        return result.applied() ? done(ctx, "deleted", event.getName()) : fail(ctx, "not_saved", result.formatReport(5));
    }
}

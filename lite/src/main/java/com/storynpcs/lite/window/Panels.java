package com.storynpcs.lite.window;

import com.storynpcs.domain.panel.PlayerPanels.*;
import com.storynpcs.domain.role.RoleSerde;
import com.storynpcs.network.ClientboundPlayerPanelPayload;
import com.storynpcs.network.ComponentJson;
import com.storynpcs.network.ServerboundMailActionPayload;
import com.storynpcs.network.ServerboundPanelActionPayload;
import com.storynpcs.network.ServerboundTransportSelectPayload;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** What a player opens for themselves or at an NPC: quests, standing, letters, travel, companions, recipes. */
final class Panels {
    private static final String GUI = "gui.storynpcs.";
    private static final int LONGEST_LETTER = 2048;

    private final ServerPlayer player;
    private final Answers answers;
    private final UUID session;
    private final String panel;

    private Panels(ServerPlayer player, Answers answers, ClientboundPlayerPanelPayload payload) {
        this.player = player;
        this.answers = answers;
        session = payload.sessionId();
        panel = payload.panel();
    }

    static void show(ServerPlayer player, Answers answers, ClientboundPlayerPanelPayload payload) {
        Panels panels = new Panels(player, answers, payload);
        String view = payload.viewJson();
        switch (payload.panel()) {
            case PlayerPanelViews.PANEL_QUEST_LOG -> panels.quests(read(view, QuestLogView.class));
            case PlayerPanelViews.PANEL_FACTIONS -> panels.factions(read(view, FactionPanelView.class));
            case PlayerPanelViews.PANEL_MAIL -> panels.mail(read(view, MailView.class));
            case PlayerPanelViews.PANEL_TRANSPORT -> panels.travel(read(view, TransportView.class));
            case PlayerPanelViews.PANEL_COMPANIONS -> panels.companions(read(view, CompanionView.class));
            case PlayerPanelViews.PANEL_FOLLOWER_HIRE -> panels.hire(read(view, HireView.class));
            case PlayerPanelViews.PANEL_ACHIEVEMENTS -> panels.achievements(read(view, AchievementView.class));
            case PlayerPanelViews.PANEL_CARPENTRY -> panels.recipes(read(view, CarpentryView.class));
            default -> throw new IllegalArgumentException("unknown panel " + payload.panel());
        }
    }

    private static <T> T read(String json, Class<T> kind) { return RoleSerde.fromJson(json, kind).orElseThrow(); }

    private static MutableComponent text(String key, Object... with) { return Component.translatable(GUI + key, with); }

    private Window window(String title) { return new Window(player, text(title)); }

    private void act(String action, String target) {
        answers.send(player, new ServerboundPanelActionPayload(session, panel, action, target));
    }

    // ---- quests ----

    private void quests(QuestLogView view) {
        List<QuestRow> rows = view.quests() == null ? List.of() : view.quests().stream()
                .sorted(Comparator.comparing(row -> !"IN_PROGRESS".equals(row.status()))).toList();
        Window window = window("quest_log.title");
        window.say(text(rows.isEmpty() ? "quest_log.empty" : "quest_log.select").withStyle(ChatFormatting.GRAY));
        for (QuestRow row : rows) window.button(questLabel(row), () -> quest(view, row));
        window.open();
    }

    private static Component questLabel(QuestRow row) {
        String status = row.pendingCompletion() ? "pending" : row.status().toLowerCase(Locale.ROOT);
        return Component.literal(row.title()).withStyle(switch (row.status()) {
            case "COMPLETED" -> ChatFormatting.GREEN;
            case "FAILED" -> ChatFormatting.RED;
            default -> ChatFormatting.YELLOW;
        }).append("  ").append(text("quest_log.status." + status).withStyle(ChatFormatting.GRAY));
    }

    private void quest(QuestLogView view, QuestRow row) {
        Window window = new Window(player, Component.literal(row.title()));
        if (!row.details().description().isBlank()) {
            window.say(Component.literal(row.details().description()).withStyle(ChatFormatting.GRAY));
        }
        for (QuestLine line : row.details().lines()) {
            boolean done = line.current() >= line.required();
            Component step = saved(line.text());
            if (line.required() > 1) {
                step = Component.translatable("quest.storynpcs.line", step, line.current(), line.required());
            }
            window.say(Component.literal(done ? "\u2714 " : "\u2022 ").append(step)
                    .withStyle(done ? ChatFormatting.GREEN : ChatFormatting.WHITE));
        }
        if (!row.details().rewards().isEmpty()) {
            window.say(text("quest_log.rewards").withStyle(ChatFormatting.GRAY));
            for (String reward : row.details().rewards()) window.say(saved(reward));
        }
        window.exit(text("player_mail.back"), () -> quests(view)).open();
    }

    private Component saved(String json) {
        try {
            Component parsed = ComponentJson.fromJson(json, player.registryAccess());
            return parsed == null ? Component.empty() : parsed;
        } catch (RuntimeException malformed) {
            return Component.literal(json);
        }
    }

    // ---- standing and achievements ----

    private void factions(FactionPanelView view) {
        Window window = window("player_faction_panel.faction_standing");
        if (view.factions().isEmpty()) window.say(text("player_faction_panel.no_factions_exist_on_this_server"));
        for (FactionRow row : view.factions()) {
            window.say(Component.literal(row.name() + "  ")
                    .append(text("lite.standing." + row.standing().toLowerCase(Locale.ROOT)).withStyle(switch (row.standing()) {
                        case "HOSTILE" -> ChatFormatting.RED;
                        case "FRIENDLY" -> ChatFormatting.GREEN;
                        default -> ChatFormatting.GRAY;
                    })).append(Component.literal("  " + row.points()).withStyle(ChatFormatting.DARK_GRAY)));
        }
        window.open();
    }

    private void achievements(AchievementView view) {
        Window window = window("player_achievements.achievements");
        if (view.rows().isEmpty()) window.say(text("player_achievements.nothing_earned_yet_complete_a_quest"));
        for (AchievementRow row : view.rows()) {
            window.say(Component.literal(row.title()).withStyle(ChatFormatting.GOLD)
                    .append(Component.literal("  " + row.detail()).withStyle(ChatFormatting.GRAY)));
        }
        window.open();
    }

    // ---- letters ----

    private void mail(MailView view) {
        Window window = window("player_mail.mailbox");
        window.say(view.messages().isEmpty() ? text("player_mail.your_mailbox_is_empty")
                : text("player_mail.count", view.messages().size()));
        for (MailRow row : view.messages()) {
            window.button(Component.literal(row.sender() + ": " + row.subject())
                    .withStyle(row.read() ? ChatFormatting.GRAY : ChatFormatting.WHITE), () -> letter(view, row));
        }
        window.button(text("player_mail.compose").withStyle(ChatFormatting.GREEN), () -> write(view, "", ""));
        window.open();
    }

    private void letter(MailView view, MailRow row) {
        new Window(player, text("player_mail.from_subject", row.sender(), row.subject()))
                .say(Component.literal(row.body()))
                .button(text("player_mail.compose"), () -> write(view, row.sender(), row.subject()))
                .button(text("player_mail.delete").withStyle(ChatFormatting.RED),
                        () -> post(ServerboundMailActionPayload.ACTION_DELETE, row.id(), "", ""))
                // Marking it read sends the list anew, which is what comes after a letter.
                .exit(text("player_mail.back"), () -> {
                    if (row.read()) mail(view);
                    else post(ServerboundMailActionPayload.ACTION_MARK_READ, row.id(), "", "");
                }).open();
    }

    private void write(MailView view, String to, String subject) {
        Window window = window("player_mail.compose");
        if (view.fee() > 0) window.say(text("player_mail.price", Items.price(player, view.feeItem(), view.fee())));
        window.line("to", text("player_mail.to"), to, 64)
                .line("subject", text("player_mail.subject"), subject, 128)
                .lines("body", text("player_mail.message"), "", LONGEST_LETTER)
                .button(text("player_mail.send"), null, answer -> {
                    if (answer.getText("to").isBlank()) return; // the letter stays as it is written
                    post(ServerboundMailActionPayload.ACTION_SEND, answer.getText("to").trim(),
                            answer.getText("subject"), answer.getText("body"));
                })
                .exit(text("player_mail.back"), () -> mail(view)).open();
    }

    private void post(String action, String target, String subject, String body) {
        answers.send(player, new ServerboundMailActionPayload(session, UUID.randomUUID(), action, target, subject, body));
    }

    // ---- travel ----

    private void travel(TransportView view) {
        Window window = window("player_transport.transport");
        if (view.destinations().isEmpty()) window.say(text("player_transport.no_transport_destinations_available"));
        for (TransportRow row : view.destinations()) {
            Component price = !row.unlocked() ? text("player_transport.locked")
                    : row.fee() <= 0 ? text("wage.free").withStyle(ChatFormatting.GREEN)
                    : Items.price(player, row.feeItem(), row.fee()).copy().withStyle(ChatFormatting.GREEN);
            window.button(Component.literal(row.name() + "  ")
                    .withStyle(row.unlocked() ? ChatFormatting.WHITE : ChatFormatting.DARK_GRAY).append(price), () -> {
                if (!row.unlocked()) return;
                Window.close(player);
                answers.send(player, new ServerboundTransportSelectPayload(session, UUID.randomUUID(), row.id()));
            });
        }
        window.open();
    }

    // ---- companions ----

    private void companions(CompanionView view) {
        for (CompanionRow row : view.companions()) {
            if (row.entityUuid().equals(view.focusUuid())) {
                companion(view, row);
                return;
            }
        }
        companionList(view);
    }

    private void companionList(CompanionView view) {
        Window window = window("companions.title");
        window.say(view.companions().isEmpty() ? text("companions.empty")
                : text("companions.count", view.companions().size()));
        for (CompanionRow row : view.companions()) window.button(companionLabel(row), () -> companion(view, row));
        window.open();
    }

    private static Component companionLabel(CompanionRow row) {
        String state = row.paused() ? "paused" : row.state().toLowerCase(Locale.ROOT);
        return text("companions.row", row.name(), text("companions.state." + state)
                        .withStyle(row.paused() ? ChatFormatting.YELLOW : ChatFormatting.GREEN),
                (int) Math.ceil(row.health()), (int) row.maxHealth());
    }

    private void companion(CompanionView view, CompanionRow row) {
        Component wage = Items.wage(player, row.wageItem(), row.wageAmount(), row.wageIntervalTicks());
        String stage = row.stageId() == null ? "" : row.stageId();
        new Window(player, Component.literal(row.name()))
                .say(companionLabel(row))
                .say(stage.isEmpty() ? text("companions.detail", wage, row.talentCount())
                        : text("companions.detail_stage", wage, row.talentCount(),
                                stage.substring(stage.indexOf(':') + 1).replace('_', ' ')))
                .columns(2)
                .button(text("companions.follow"), () -> act(ServerboundPanelActionPayload.ACTION_FOLLOW, row.entityUuid()))
                .button(text("companions.stay"), () -> act(ServerboundPanelActionPayload.ACTION_STAY, row.entityUuid()))
                .button(text("companions.guard"), () -> act(ServerboundPanelActionPayload.ACTION_GUARD, row.entityUuid()))
                .button(text("companions.dismiss").withStyle(ChatFormatting.RED), () -> dismiss(view, row))
                .exit(text("player_mail.back"), () -> companionList(view)).open();
    }

    private void dismiss(CompanionView view, CompanionRow row) {
        new Window(player, Component.literal(row.name())).say(text("companions.dismiss_confirm"))
                .button(text("companions.dismiss").withStyle(ChatFormatting.RED),
                        () -> act(ServerboundPanelActionPayload.ACTION_DISMISS, row.entityUuid()))
                .exit(text("player_mail.back"), () -> companion(view, row)).open();
    }

    private void hire(HireView view) {
        Window window = window("hire.title");
        window.say(view.candidates().isEmpty() ? text("hire.empty") : text("hire.count", view.candidates().size()));
        view.candidates().stream().sorted(Comparator.comparing(row -> !row.entityUuid().equals(view.focusUuid())))
                .forEach(row -> window.button(text("hire.button").append(": " + row.name() + "  ")
                                .append(text("hire.wage", Items.wage(player, row.wageItem(), row.wageAmount(),
                                        row.wageIntervalTicks())).withStyle(ChatFormatting.GREEN)),
                        () -> act(ServerboundPanelActionPayload.ACTION_HIRE, row.entityUuid())));
        window.open();
    }

    // ---- recipes ----

    private void recipes(CarpentryView view) {
        Window window = window("player_carpentry.carpentry_bench");
        if (view.recipes().isEmpty()) window.say(text("player_carpentry.no_carpentry_recipes_authored"));
        for (CarpentryRow row : view.recipes()) {
            Component name = row.name() == null || row.name().isBlank()
                    ? com.storynpcs.runtime.quest.QuestText.item(row.outputItemId()) : Component.literal(row.name());
            window.button(text("player_carpentry.craft").append(": ").append(name).append(" x" + row.outputCount()),
                    Component.literal(String.join(", ", row.ingredientSummary())),
                    answer -> act(ServerboundPanelActionPayload.ACTION_CRAFT, row.id()));
        }
        window.open();
    }
}

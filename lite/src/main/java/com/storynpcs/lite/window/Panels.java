package com.storynpcs.lite.window;

import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.panel.PlayerPanels.*;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.role.RoleSerde;
import com.storynpcs.item.Payment;
import com.storynpcs.network.ClientboundPlayerPanelPayload;
import com.storynpcs.network.ComponentJson;
import com.storynpcs.network.ServerboundDungeonPayload;
import com.storynpcs.network.ServerboundMailActionPayload;
import com.storynpcs.network.ServerboundPanelActionPayload;
import com.storynpcs.network.ServerboundTransportSelectPayload;
import com.storynpcs.runtime.quest.QuestGuide;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** What a player opens for themselves or at an NPC: the journal, the party, standing, letters, travel, companions, recipes. */
final class Panels {
    private static final String GUI = "gui.storynpcs.";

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
            case PlayerPanelViews.PANEL_QUEST_LOG -> panels.journal(read(view, QuestLogView.class));
            case PlayerPanelViews.PANEL_PARTY -> panels.party(read(view, PartyView.class));
            case PlayerPanelViews.PANEL_FACTIONS -> panels.factions(read(view, FactionPanelView.class));
            case PlayerPanelViews.PANEL_MAIL -> panels.mail(read(view, MailView.class));
            case PlayerPanelViews.PANEL_TRANSPORT -> panels.travel(read(view, TransportView.class));
            case PlayerPanelViews.PANEL_COMPANIONS -> panels.companions(read(view, CompanionView.class));
            case PlayerPanelViews.PANEL_FOLLOWER_HIRE -> panels.hire(read(view, HireView.class));
            case PlayerPanelViews.PANEL_ACHIEVEMENTS -> panels.achievements(read(view, AchievementView.class));
            case PlayerPanelViews.PANEL_BLACKSMITH -> Smith.show(player, answers, payload.sessionId(), read(view, SmithView.class));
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

    // ---- the journal ----

    private void journal(QuestLogView view) {
        List<QuestRow> own = view.quests() == null ? List.of() : view.quests();
        List<QuestRow> running = own.stream().filter(Panels::isRunning).toList();
        // A quest that can be started again is listed once, where it can be started.
        List<QuestRow> done = own.stream().filter(row -> !isRunning(row)
                && view.offers().stream().noneMatch(offer -> offer.questId().equals(row.questId()))).toList();
        Window window = window("quest_log.title");
        window.say(text(running.isEmpty() && view.offers().isEmpty() ? "quest_log.empty.quests" : "quest_log.select")
                .withStyle(ChatFormatting.GRAY));
        for (QuestRow row : running) {
            window.button(marked(view, QuestGuide.QUEST + row.questId(), Component.literal(row.title()).withStyle(ChatFormatting.YELLOW),
                    row.pendingCompletion() ? "note.pending" : null), () -> quest(view, row));
        }
        for (OfferRow row : view.offers()) {
            window.button(marked(view, QuestGuide.QUEST + row.questId(), Component.literal(row.title()), "lite.new"),
                    () -> offer(view, row));
        }
        if (!view.events().isEmpty()) {
            boolean isOn = view.events().stream().anyMatch(EventRow::now);
            window.button(text("quest_log.page.events", view.events().size()).withStyle(isOn ? ChatFormatting.YELLOW : ChatFormatting.GOLD),
                    () -> events(view));
        }
        if (!view.dungeons().isEmpty()) {
            window.button(text("quest_log.page.dungeons", view.dungeons().size()).withStyle(ChatFormatting.GOLD), () -> dungeons(view));
        }
        if (!view.bosses().isEmpty()) {
            window.button(text("quest_log.page.bosses", view.bosses().size()).withStyle(ChatFormatting.GOLD), () -> bosses(view));
        }
        if (!view.places().isEmpty()) {
            window.button(text("quest_log.page.places", view.places().size()).withStyle(ChatFormatting.GOLD), () -> places(view));
        }
        if (!view.titles().isEmpty()) {
            window.button(text("quest_log.page.titles", view.titles().stream().filter(TitleRow::earned).count())
                    .withStyle(ChatFormatting.GOLD), () -> titles(view));
        }
        if (!done.isEmpty()) {
            window.button(text("quest_log.group.done").append(" (" + done.size() + ")").withStyle(ChatFormatting.GREEN),
                    () -> finished(view, done));
        }
        window.open();
    }

    private static boolean isRunning(QuestRow quest) { return "IN_PROGRESS".equals(quest.status()); }

    /** @param note what to add in gray, or null */
    private static Component marked(QuestLogView view, String key, MutableComponent name, String note) {
        boolean isFollowed = !key.isEmpty() && key.equals(view.following());
        MutableComponent label = isFollowed ? Component.literal("\u25b6 ").withStyle(ChatFormatting.AQUA).append(name) : name;
        if (note == null) return label;
        return label.append("  ").append(text(note.startsWith("lite.") ? note : "quest_log." + note).withStyle(ChatFormatting.GRAY));
    }

    private void finished(QuestLogView view, List<QuestRow> done) {
        Window window = new Window(player, text("quest_log.group.done"));
        for (QuestRow row : done) {
            boolean failed = "FAILED".equals(row.status());
            window.button(marked(view, "", Component.literal(row.title()).withStyle(failed ? ChatFormatting.RED : ChatFormatting.GREEN),
                    failed ? "note.failed" : null), () -> quest(view, row));
        }
        window.exit(text("player_mail.back"), () -> journal(view)).open();
    }

    private void quest(QuestLogView view, QuestRow row) {
        Window window = new Window(player, Component.literal(row.title()));
        sayWay(window, null, row.details().where());
        sayDetails(window, row.details());
        if (isRunning(row)) lead(window, view, QuestGuide.QUEST + row.questId(), "on_top");
        window.exit(text("player_mail.back"), () -> journal(view)).open();
    }

    private void offer(QuestLogView view, OfferRow row) {
        Window window = new Window(player, Component.literal(row.title()));
        sayWay(window, row.giver(), row.details().where());
        sayDetails(window, row.details());
        if (row.details().where() != null) lead(window, view, QuestGuide.QUEST + row.questId(), "show_way");
        window.exit(text("player_mail.back"), () -> journal(view)).open();
    }

    private void events(QuestLogView view) {
        Window window = new Window(player, text("quest_log.page.events", view.events().size()));
        view.events().stream().sorted(Comparator.comparing(row -> !row.now())).forEach(row -> {
            String key = QuestGuide.EVENT + row.eventId();
            Component when = row.when() == null ? Component.empty() : saved(row.when());
            window.button(marked(view, key, Component.literal(row.name()).withStyle(row.now() ? ChatFormatting.YELLOW : ChatFormatting.WHITE), null)
                    .copy().append("  ").append(when.copy().withStyle(ChatFormatting.GRAY)), () -> {
                Window one = new Window(player, Component.literal(row.name())).say(when);
                sayWay(one, null, row.details().where());
                sayDetails(one, row.details());
                if (row.details().where() != null) lead(one, view, key, "show_way");
                one.exit(text("player_mail.back"), () -> events(view)).open();
            });
        });
        window.exit(text("player_mail.back"), () -> journal(view)).open();
    }

    private void dungeons(QuestLogView view) {
        Window window = new Window(player, text("quest_log.page.dungeons", view.dungeons().size()));
        for (DungeonRow row : view.dungeons()) {
            window.button(Component.literal(row.name()).withStyle(row.best() > 0 ? ChatFormatting.GREEN : ChatFormatting.WHITE), () -> {
                Window one = new Window(player, Component.literal(row.name()));
                if (row.players() > 0) one.say(text("quest_log.dungeon.players", row.players()).withStyle(ChatFormatting.AQUA));
                sayDetails(one, row.details());
                if (row.canOpen()) {
                    one.button(text("quest_log.enter").withStyle(ChatFormatting.AQUA), () -> {
                        Window.close(player); // the door is a chest, which opens below a dialog
                        answers.send(player, new ServerboundDungeonPayload(ServerboundDungeonPayload.Action.OPEN, row.dungeonId(), ""));
                    });
                }
                one.exit(text("player_mail.back"), () -> dungeons(view)).open();
            });
        }
        window.exit(text("player_mail.back"), () -> journal(view)).open();
    }

    private void titles(QuestLogView view) {
        Window window = new Window(player, text("quest_log.page.titles", view.titles().stream().filter(TitleRow::earned).count()));
        view.titles().stream().sorted(Comparator.comparing(row -> !row.earned())).forEach(row -> {
            MutableComponent name = Component.literal(row.name());
            Component label = row.earned() ? name.withColor(row.color()) : name.withStyle(ChatFormatting.DARK_GRAY);
            window.button(marked(view, "", label.copy(), row.worn() ? "note.worn" : null), () -> {
                Window one = new Window(player, label);
                if (!row.about().isBlank()) one.say(Component.literal(row.about()));
                if (!row.earned()) one.say(text("quest_log.group.to_earn").withStyle(ChatFormatting.GRAY));
                if (row.earned()) {
                    one.button(text("quest_log." + (row.worn() ? "take_off" : "wear")).withStyle(ChatFormatting.AQUA),
                            () -> act(ServerboundPanelActionPayload.ACTION_WEAR, row.worn() ? "" : row.titleId()));
                }
                one.exit(text("player_mail.back"), () -> titles(view)).open();
            });
        });
        window.exit(text("player_mail.back"), () -> journal(view)).open();
    }

    private void bosses(QuestLogView view) {
        Window window = new Window(player, text("quest_log.page.bosses", view.bosses().size()));
        for (BossRow row : view.bosses()) {
            String key = QuestGuide.NPC + row.npcId();
            Component label = marked(view, key, Component.literal(row.name()),
                    row.present() ? null : row.gone() ? "note.gone" : "note.beaten");
            if (!row.drops().isEmpty()) {
                label = label.copy().append("  ").append(Component.literal(found(row) + "/" + row.drops().size())
                        .withStyle(found(row) == row.drops().size() ? ChatFormatting.GREEN : ChatFormatting.GRAY));
            }
            window.button(label, () -> {
                Window one = new Window(player, Component.literal(row.name()));
                if (row.title() != null && !row.title().isBlank()) one.say(Component.literal(row.title()));
                sayWay(one, null, row.where());
                sayDrops(one, row);
                if (row.where() != null && !row.gone()) lead(one, view, key, "show_way");
                one.exit(text("player_mail.back"), () -> bosses(view)).open();
            });
        }
        window.exit(text("player_mail.back"), () -> journal(view)).open();
    }

    private static long found(BossRow boss) { return boss.drops().stream().filter(drop -> drop.found() > 0).count(); }

    /** How often the player beat it, and everything it drops: a secret until they have it. */
    private void sayDrops(Window window, BossRow boss) {
        if (boss.defeats() > 0) window.say(text("quest_log.defeats", boss.defeats()));
        if (boss.drops().isEmpty()) return;
        long found = found(boss);
        if (boss.defeats() == 0 && found == 0) window.say(text("quest_log.never_beaten").withStyle(ChatFormatting.GRAY));
        window.say(text("quest_log.drops", found, boss.drops().size())
                .withStyle(found == boss.drops().size() ? ChatFormatting.GREEN : ChatFormatting.WHITE));
        for (DropRow drop : boss.drops()) {
            ItemStack item = item(drop.item());
            MutableComponent line = Component.literal(drop.found() > 0 ? "\u2714 " : "\u2022 ").append(item.isEmpty()
                    ? text("quest_log.drop.unknown") : Component.empty().append(item.getHoverName()).withStyle(style -> style
                            .withColor(item.getRarity().color()).withHoverEvent(new HoverEvent.ShowItem(item))));
            line.append("  ").append((drop.found() > 0 ? text("quest_log.drop.found", drop.found()) : text("quest_log.drop.missing"))
                    .withStyle(drop.found() > 0 ? ChatFormatting.GREEN : ChatFormatting.GRAY));
            if (drop.chancePercent() > 0) {
                line.append("  ").append(text("quest_log.drop.chance", drop.chancePercent()).withStyle(ChatFormatting.GRAY));
            }
            window.say(line);
        }
    }

    private ItemStack item(String saved) {
        if (saved.isEmpty()) return ItemStack.EMPTY;
        try {
            return Payment.stack(player.registryAccess(), ItemKind.of(saved), 1).orElse(ItemStack.EMPTY);
        } catch (IllegalArgumentException unreadable) {
            return ItemStack.EMPTY;
        }
    }

    private void places(QuestLogView view) {
        Window window = new Window(player, text("quest_log.page.places", view.places().size()));
        for (PlaceRow row : view.places()) {
            String key = QuestGuide.PLACE + row.locationId();
            window.button(marked(view, key, Component.literal(row.name()), row.open() ? null : "note.not_found"), () -> {
                Window one = new Window(player, Component.literal(row.name()))
                        .say(text("quest_log.place." + (row.open() ? "open" : "closed")));
                sayWay(one, null, row.where());
                if (row.where() != null) lead(one, view, key, "show_way");
                one.exit(text("player_mail.back"), () -> places(view)).open();
            });
        }
        window.exit(text("player_mail.back"), () -> journal(view)).open();
    }

    /** The button that puts it at the top of the quests at the side, with an arrow, or takes it away there. */
    private void lead(Window window, QuestLogView view, String key, String label) {
        boolean led = key.equals(view.following());
        window.button(text("quest_log." + (led ? "stop" : label)).withStyle(ChatFormatting.AQUA), () -> {
            if (!led) Window.close(player); // to see the way
            act(ServerboundPanelActionPayload.ACTION_LEAD, led ? "" : key);
        });
    }

    private void sayWay(Window window, String giver, GuideSpot where) {
        if (where == null) return;
        Component way = Way.text(player, where);
        window.say((giver == null ? way.copy() : text("quest_log.from", giver, way)).withStyle(ChatFormatting.AQUA));
    }

    private void sayDetails(Window window, QuestDetails details) {
        if (details.description() != null && !details.description().isBlank()) {
            window.say(Component.literal(details.description()).withStyle(ChatFormatting.GRAY));
        }
        for (QuestLine line : details.lines()) {
            boolean done = line.current() >= line.required();
            Component step = saved(line.text());
            if (line.required() > 1) {
                step = Component.translatable("quest.storynpcs.line", step, line.current(), line.required());
            }
            window.say(Component.literal(done ? "\u2714 " : "\u2022 ").append(step)
                    .withStyle(done ? ChatFormatting.GREEN : ChatFormatting.WHITE));
        }
        if (!details.rewards().isEmpty()) {
            window.say(text("quest_log.rewards").withStyle(ChatFormatting.GRAY));
            for (String reward : details.rewards()) window.say(saved(reward));
        }
    }

    // ---- the party ----

    private void party(PartyView view) {
        Window window = window("party.title");
        boolean inParty = view.rows().stream().anyMatch(row -> row.kind() == PartyRowKind.SELF);
        if (view.external()) window.say(text("party.external"));
        else if (inParty) window.say(text("party.shares", view.range()));
        if (view.rows().isEmpty()) window.say(text("party.empty", view.range()));
        for (PartyRow row : view.rows()) window.button(partyLabel(row), () -> partyMember(view, row));
        window.open();
        view.rows().stream().filter(row -> row.uuid().equals(view.focusUuid()) && hasActions(view, row)
                && row.kind() == PartyRowKind.NEARBY).findFirst().ifPresent(row -> partyMember(view, row));
    }

    private static Component partyLabel(PartyRow row) {
        String kind = row.kind() == PartyRowKind.MEMBER && !row.online() ? "offline" : row.kind().name().toLowerCase(Locale.ROOT);
        return (row.leader() ? text("party.leader", row.name()).withStyle(ChatFormatting.GOLD)
                : Component.literal(row.name()).withStyle(row.online() ? ChatFormatting.WHITE : ChatFormatting.GRAY))
                .append("  ").append(text("party.row." + kind).withStyle(ChatFormatting.GRAY));
    }

    private static boolean hasActions(PartyView view, PartyRow row) {
        return switch (row.kind()) {
            case INVITES_YOU -> true;
            case NEARBY, INVITED -> view.leads() && !view.external();
            case MEMBER -> view.leads();
            case SELF -> !view.external();
        };
    }

    private void partyMember(PartyView view, PartyRow row) {
        if (!hasActions(view, row)) return;
        Window window = new Window(player, Component.literal(row.name())).say(partyLabel(row));
        switch (row.kind()) {
            case INVITES_YOU -> {
                party(window, "accept", ServerboundPanelActionPayload.ACTION_ACCEPT, row);
                party(window, "decline", ServerboundPanelActionPayload.ACTION_DECLINE, row);
            }
            case NEARBY, INVITED -> party(window, "invite", ServerboundPanelActionPayload.ACTION_INVITE, row);
            case MEMBER -> {
                party(window, "make_leader", ServerboundPanelActionPayload.ACTION_MAKE_LEADER, row);
                party(window, "remove", ServerboundPanelActionPayload.ACTION_REMOVE, row);
            }
            case SELF -> party(window, "leave", ServerboundPanelActionPayload.ACTION_LEAVE, row);
        }
        window.exit(text("player_mail.back"), () -> party(view)).open();
    }

    private void party(Window window, String label, String action, PartyRow row) {
        window.button(text("party." + label), () -> act(action, row.uuid()));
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
        if (view.longestLetter() > 0) {
            window.button(text("player_mail.compose").withStyle(ChatFormatting.GREEN), () -> write(view, "", ""));
        }
        window.open();
    }

    private void letter(MailView view, MailRow row) {
        Window window = new Window(player, text("player_mail.from_subject", row.sender(), row.subject()))
                .say(Component.literal(row.body()));
        if (view.longestLetter() > 0) {
            window.button(text("player_mail.compose"), () -> write(view, row.sender(), row.subject()));
        }
        window.button(text("player_mail.delete").withStyle(ChatFormatting.RED),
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
                .lines("body", text("player_mail.message"), "", view.longestLetter())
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

package com.storynpcs.runtime.board;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.board.BoardBook;
import com.storynpcs.domain.board.BoardBook.Refusal;
import com.storynpcs.domain.board.BoardBook.State;
import com.storynpcs.domain.board.BoardRolls;
import com.storynpcs.domain.board.BoardTask;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.item.Payment;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.network.ClientboundBoardPayload;
import com.storynpcs.network.ServerboundBoardPayload.Action;
import com.storynpcs.runtime.PlayerSound;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.quest.QuestText;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** Shows quest boards to players and does what they press on them. The rules are in {@link BoardBook}. */
public final class QuestBoards {

    /** Somebody who walked away can't use the board any more. */
    private static final double REACH = 16;
    private static final int INVITATION_TICKS = 6_000;
    private static final String KEY = "message.storynpcs.board.";
    private static final String ACCEPT = "/storynpcs board accept";

    private record Opened(NamespacedId board, ResourceKey<Level> level, Vec3 at) {}

    private record Invitation(NamespacedId board, NamespacedId task, UUID from, int until) {}

    private final StoryNpcs mod;
    private final Map<UUID, Opened> opened = new HashMap<>();
    /** The newest one of each player. */
    private final Map<UUID, Invitation> invitations = new HashMap<>();

    public QuestBoards(StoryNpcs mod) { this.mod = mod; }

    public void clear() {
        opened.clear();
        invitations.clear();
    }

    public void forget(UUID player) {
        opened.remove(player);
        invitations.remove(player);
    }

    // ---- looking ----

    /** @return whether the player sees the board now; otherwise they are told why not */
    public boolean open(ServerPlayer player, NamespacedId id) {
        QuestBoard board = usable(player, id);
        if (board == null) return false;
        opened.put(player.getUUID(), new Opened(id, player.level().dimension(), player.position()));
        return show(player, board, true);
    }

    private QuestBoard usable(ServerPlayer player, NamespacedId id) {
        QuestBoard board = id == null ? null : mod.getRegistry().getBoard(id).orElse(null);
        String problem = !ServerSettings.BOARDS_ENABLED.get() ? "off" : board == null ? "gone"
                : !board.isEnabled() ? "closed"
                : !mod.getApplicationService().meetsConditions(player.getUUID(), board.getConditions()) ? "not_for_you" : null;
        if (problem == null) return board;
        refuse(player, problem);
        return null;
    }

    private boolean show(ServerPlayer player, QuestBoard board, boolean opens) {
        BoardView view = view(player, board).orElse(null);
        if (view == null) return refuse(player, "damaged");
        var payload = new ClientboundBoardPayload(view, opens);
        if (player.connection != null && player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
        return true;
    }

    /** What the player sees; new tasks come by looking. */
    public Optional<BoardView> view(ServerPlayer player, QuestBoard board) {
        var now = Instant.now();
        int left = (int) Math.max(1, Duration.between(now, board.getReset()
                .periodAt(now, ServerSettings.daySchedule(), board.getResetHours()).end()).toSeconds());
        boolean canShare = ServerSettings.BOARDS_SHARING.get() && !near(player).isEmpty();
        return use(player, board, (book, allowed) -> new BoardView(board.getId().toString(), board.getName(),
                board.getAbout(), left, book.done(), book.needed(), ServerSettings.BOARDS_CHESTS.get() ? book.chests() : 0,
                book.isChestOpened(), QuestText.promised(board.getChest(), mod.getRegistry(), mod.getIntegrations()),
                ServerSettings.BOARDS_SWAPS.get() ? book.swapsLeft() : 0, price(player, board, book.swapPrice()), canShare,
                book.tasks().stream().map(task -> task(player, task, book.stateOf(task))).toList()));
    }

    private ItemStack price(ServerPlayer player, QuestBoard board, int count) {
        return count == 0 ? ItemStack.EMPTY : Payment.stack(player.registryAccess(),
                ItemKind.orEmerald(board.getSwap().getPriceItem()), count).orElse(ItemStack.EMPTY);
    }

    private BoardView.Task task(ServerPlayer player, NamespacedId id, State state) {
        Quest quest = mod.getRegistry().getQuest(id).orElse(null);
        if (quest == null) { // done, and its owner has taken it off the board since then
            return new BoardView.Task(id.toString(), PlayerText.of(KEY + "old_task"), "", new ItemStack(Items.PAPER),
                    state, 0, List.of(), List.of());
        }
        var progress = mod.getProgressionRepository().getOrCreate(player.getUUID()).peekQuestState(id);
        return new BoardView.Task(id.toString(), QuestText.title(quest), quest.getDescription(), icon(player, quest), state,
                quest.getTimeLimitSeconds(), mod.getQuestWorldTracker().logLines(player, quest, progress).stream()
                        .map(line -> new BoardView.Line(line.text(), line.current(), line.required())).toList(),
                QuestText.rewards(quest, mod.getRegistry(), mod.getIntegrations()));
    }

    /** The thing itself, or something that stands for the work. */
    private static ItemStack icon(ServerPlayer player, Quest quest) {
        if (quest.getObjectives().size() != 1) return new ItemStack(Items.WRITABLE_BOOK);
        QuestObjective step = quest.getObjectives().getFirst();
        Identifier id = Identifier.tryParse(step.getTarget().trim());
        ItemLike thing = id == null ? null : switch (step.getType()) {
            case COLLECT_ITEM, CRAFT_ITEM, FISH_ITEM, UPGRADE_ITEM -> SavedItemData.item(id).orElse(null);
            case USE_BLOCK -> BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
            case KILL_ENTITY -> BuiltInRegistries.ENTITY_TYPE.getOptional(id).flatMap(SpawnEggItem::byId).map(Holder::value).orElse(null);
            default -> null;
        };
        if (thing != null && thing.asItem() != Items.AIR) return new ItemStack(thing);
        return new ItemStack(switch (step.getType()) {
            case KILL_ENTITY -> Items.IRON_SWORD;
            case COLLECT_ITEM -> Items.BUNDLE;
            case VISIT_LOCATION -> Items.COMPASS;
            case TALK_TO_NPC -> Items.OAK_SIGN;
            case CRAFT_ITEM -> Items.CRAFTING_TABLE;
            case FISH_ITEM -> Items.FISHING_ROD;
            case USE_BLOCK -> Items.LEVER;
            case ESCORT_NPC -> Items.LEAD;
            case DEFEND -> Items.SHIELD;
            case UPGRADE_ITEM -> Items.ANVIL;
            case FINISH_DUNGEON -> Items.IRON_DOOR;
            case CUSTOM -> Items.WRITABLE_BOOK;
        });
    }

    // ---- doing ----

    /** What the window sends. Only the board that the player opened last can be used, and only near it. */
    public void act(ServerPlayer player, Action action, String boardId, String taskId) {
        Opened at = opened.get(player.getUUID());
        if (at == null || !at.board().toString().equals(boardId)) return;
        if (!at.level().equals(player.level().dimension()) || player.position().distanceToSqr(at.at()) > REACH * REACH) {
            refuse(player, "too_far");
            return;
        }
        QuestBoard board = usable(player, at.board());
        if (board == null) return;
        NamespacedId task = NamespacedId.parse(taskId).orElse(null);
        if (task == null && action != Action.REFRESH && action != Action.OPEN_CHEST) return;
        switch (action) {
            case REFRESH -> { }
            case BEGIN -> begin(player, board, task);
            case SWAP -> swap(player, board, task);
            case GIVE_UP -> giveUp(player, board, task);
            case SHARE -> share(player, board, task);
            case OPEN_CHEST -> openChest(player, board);
        }
        show(player, board, false);
    }

    public boolean begin(ServerPlayer player, QuestBoard board, NamespacedId task) {
        return did(player, use(player, board, (book, allowed) -> book.checkBegin(task))) && start(player, task);
    }

    private boolean start(ServerPlayer player, NamespacedId task) {
        mod.getApplicationService().startQuest(player.getUUID(), task);
        return true;
    }

    public boolean swap(ServerPlayer player, QuestBoard board, NamespacedId task) {
        if (!ServerSettings.BOARDS_SWAPS.get()) return refuse(player, "no_swaps_left");
        ItemKind kind = ItemKind.orEmerald(board.getSwap().getPriceItem());
        int price = use(player, board, (book, allowed) -> book.swapPrice()).orElse(0);
        if (price > 0) {
            var missing = Payment.missing(player, kind, price);
            if (missing.isPresent()) return say(player, missing.get().withStyle(ChatFormatting.RED));
            if (Payment.held(player, kind) < price) return refuse(player, "no_such_item", kind.itemId().toString());
        }
        if (!did(player, use(player, board, (book, allowed) -> book.swap(task, allowed, ThreadLocalRandom.current().nextLong())))) {
            return false;
        }
        if (price > 0) Payment.take(player, kind, price);
        return true;
    }

    public boolean giveUp(ServerPlayer player, QuestBoard board, NamespacedId task) {
        return did(player, use(player, board, (book, allowed) -> book.giveUp(task)));
    }

    public boolean openChest(ServerPlayer player, QuestBoard board) {
        if (!ServerSettings.BOARDS_CHESTS.get()) return refuse(player, "chest_closed");
        if (!did(player, use(player, board, (book, allowed) -> book.openChest()))) return false;
        PlayerSound.play(player, SoundEvents.CHEST_OPEN, player.getSoundSource(), 0.7F, 1.0F);
        player.sendSystemMessage(PlayerText.of(KEY + "chest_opened", board.getName()).withStyle(ChatFormatting.GOLD));
        mod.getQuestWorldTracker().rewardChoices().give(player, board.getChest(), board.getId(), board.getName());
        return true;
    }

    // ---- together ----

    private List<ServerPlayer> near(ServerPlayer player) {
        return mod.getParties().near(player, player.level(), player.position());
    }

    /** Offers the task to the members of the party who are near. Who shares it has begun it. */
    public boolean share(ServerPlayer player, QuestBoard board, NamespacedId task) {
        if (!ServerSettings.BOARDS_SHARING.get()) return refuse(player, "no_sharing");
        if (use(player, board, (book, allowed) -> book.tasks().contains(task) && book.stateOf(task) == State.BEGUN)
                .orElse(false) != Boolean.TRUE) return refuse(player, "not_begun");
        Quest quest = mod.getRegistry().getQuest(task).orElse(null);
        BoardTask template = BoardRolls.keyOf(task).flatMap(board::task).orElse(null);
        if (quest == null || template == null) return refuse(player, "no_such_task");
        List<Component> asked = new ArrayList<>();
        for (ServerPlayer member : near(player)) {
            var service = mod.getApplicationService();
            if (!service.meetsConditions(member.getUUID(), board.getConditions())
                    || !service.meetsConditions(member.getUUID(), template.getConditions())
                    || use(member, board, (book, allowed) -> book.tasks().contains(task) && book.stateOf(task) != State.OPEN)
                            .orElse(true)) continue;
            invitations.put(member.getUUID(), new Invitation(board.getId(), task, player.getUUID(),
                    member.level().getServer().getTickCount() + INVITATION_TICKS));
            asked.add(member.getDisplayName());
            member.sendSystemMessage(PlayerText.of(KEY + "invitation", player.getDisplayName(), QuestText.title(quest),
                    board.getName()).withStyle(ChatFormatting.GOLD).append(" ")
                    .append(Component.literal("[").append(PlayerText.of(KEY + "accept")).append("]")
                            .withStyle(style -> style.withColor(ChatFormatting.GREEN)
                                    .withClickEvent(new ClickEvent.RunCommand(ACCEPT))
                                    .withHoverEvent(new HoverEvent.ShowText(Component.literal(ACCEPT))))));
            PlayerSound.play(member, SoundEvents.NOTE_BLOCK_CHIME.value(), member.getSoundSource(), 0.7F, 1.4F);
        }
        if (asked.isEmpty()) return refuse(player, "nobody_to_ask");
        MutableComponent names = Component.empty();
        asked.forEach(name -> names.append(names.getSiblings().isEmpty() ? "" : ", ").append(name));
        say(player, PlayerText.of(KEY + "shared", names).withStyle(ChatFormatting.GREEN));
        return true;
    }

    /** The task that a member of the party shared last takes the place of one that is not begun. */
    public boolean accept(ServerPlayer player) {
        Invitation invitation = invitations.remove(player.getUUID());
        if (invitation == null || player.level().getServer().getTickCount() > invitation.until()) return refuse(player, "no_invitation");
        QuestBoard board = usable(player, invitation.board());
        Quest quest = mod.getRegistry().getQuest(invitation.task()).orElse(null);
        if (board == null) return false;
        if (quest == null) return refuse(player, "no_such_task");
        if (!did(player, use(player, board, (book, allowed) -> book.takeOver(invitation.task())))) return false;
        start(player, invitation.task());
        ServerPlayer from = player.level().getServer().getPlayerList().getPlayer(invitation.from());
        if (from != null) say(from, PlayerText.of(KEY + "accepted", player.getDisplayName(), QuestText.title(quest)));
        return true;
    }

    // ---- what is said ----

    /** After a task: how many are left, and that the chest can be opened. */
    public void onCompleted(ServerPlayer player, NamespacedId quest) {
        QuestBoard board = BoardRolls.boardOf(quest).flatMap(mod.getRegistry()::getBoard).orElse(null);
        if (board == null || !ServerSettings.BOARDS_ENABLED.get()) return;
        use(player, board, (book, allowed) -> book.chests() > 0 && book.done() >= book.needed()
                ? PlayerText.of(KEY + "chest_ready", board.getName()).withStyle(ChatFormatting.GOLD)
                : PlayerText.of(KEY + "progress", book.done(), book.tasks().size(), board.getName()).withStyle(ChatFormatting.GRAY))
                .ifPresent(player::sendSystemMessage);
        Opened at = opened.get(player.getUUID());
        if (at != null && at.board().equals(board.getId())) show(player, board, false);
    }

    private <T> Optional<T> use(ServerPlayer player, QuestBoard board, BiFunction<BoardBook, Predicate<BoardTask>, T> use) {
        return mod.getApplicationService().useBoard(player.getUUID(), board, use);
    }

    /** Whether nothing was in the way; otherwise the player is told what. */
    private static boolean did(ServerPlayer player, Optional<Optional<Refusal>> answer) {
        if (answer.isEmpty()) return refuse(player, "damaged");
        return answer.get().isEmpty() || refuse(player, answer.get().get().name().toLowerCase(java.util.Locale.ROOT));
    }

    private static boolean refuse(ServerPlayer player, String key, Object... args) {
        return say(player, PlayerText.of(KEY + key, args).withStyle(ChatFormatting.RED));
    }

    /** @return false, for a refusal */
    private static boolean say(ServerPlayer player, Component text) {
        player.sendSystemMessage(text, true);
        return false;
    }
}

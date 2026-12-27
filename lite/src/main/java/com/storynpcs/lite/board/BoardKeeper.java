package com.storynpcs.lite.board;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.item.CreatorToolAudit;
import com.storynpcs.item.StoryNpcsItems;
import com.storynpcs.network.ClientboundBlockEditorOpenPayload;
import com.storynpcs.network.EditorOpener;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.UUID;

/** Keeps the boards standing where somebody can see them, and opens them on a click. */
public final class BoardKeeper implements Listener {
    private static final int LOOK_TICKS = 20;

    private final StoryNpcs mod;
    private final Map<Board, BoardFigure> figures = new IdentityHashMap<>();
    private final Map<UUID, Board> clickable = new HashMap<>();

    public BoardKeeper(StoryNpcs mod) { this.mod = mod; }

    @EventHandler public void on(com.destroystokyo.paper.event.server.ServerTickEndEvent event) {
        if (event.getTickNumber() % LOOK_TICKS == 0 && mod.getRankings().version() != 0) look(MinecraftServer.getServer());
    }

    private void look(MinecraftServer server) {
        Map<Board, ServerLevel> shown = new IdentityHashMap<>();
        for (Board board : Boards.of(server).all()) {
            for (ServerLevel level : server.getAllLevels()) {
                if (board.isIn(level) && level.isLoaded(board.pos()) && level.areEntitiesLoaded(
                        net.minecraft.world.level.ChunkPos.asLong(board.pos()))) shown.put(board, level);
            }
        }
        // The new one first, so that a board whose numbers change does not blink.
        Map<Board, BoardFigure> before = new IdentityHashMap<>(figures);
        boolean isNew = false;
        for (var one : shown.entrySet()) {
            Board board = one.getKey();
            BoardFigure figure = before.get(board);
            if (figure != null && figure.isCurrent(mod, one.getValue(), board)) {
                before.remove(board);
            } else {
                figures.put(board, BoardFigure.build(mod, one.getValue(), board));
                isNew = true;
            }
        }
        if (before.isEmpty() && !isNew) return;
        before.forEach((board, figure) -> {
            figure.remove();
            figures.remove(board, figure);
        });
        clickable.clear();
        figures.forEach((board, figure) -> figure.clickable().forEach(part -> clickable.put(part, board)));
    }

    public void clear() {
        figures.values().forEach(BoardFigure::remove);
        figures.clear();
        clickable.clear();
    }

    /** Before the tools, which would take the click for one on an NPC. */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true) public void on(PlayerInteractEntityEvent event) {
        Board board = clickable.get(event.getRightClicked().getUniqueId());
        if (board == null) return;
        event.setCancelled(true);
        if (event.getHand() != EquipmentSlot.HAND) return;
        ServerPlayer player = ((CraftPlayer) event.getPlayer()).getHandle();
        if (player.isSpectator()) return;
        if (StoryNpcsItems.NPC_WAND.is(player.getMainHandItem())) edit(player, mod, board);
        else open(player, board);
    }

    private void open(ServerPlayer player, Board board) {
        // For quests that ask for a look at a board, it is a block that was used.
        NeoForge.EVENT_BUS.post(new PlayerInteractEvent.RightClickBlock(player, InteractionHand.MAIN_HAND, board.pos()));
        switch (board.settings()) {
            case RankingSettings ranking -> mod.getRankings().open(player, ranking);
            case BoardSettings tasks when tasks.getBoard().isEmpty() ->
                    player.displayClientMessage(PlayerText.of("message.storynpcs.board.empty_block"), true);
            case BoardSettings tasks -> mod.getQuestBoards().open(player, NamespacedId.parse(tasks.getBoard()).orElse(null));
            default -> throw new IllegalStateException(board.kind().path());
        }
    }

    /** Opens the settings, as the wand does on a block of the mod. */
    static void edit(ServerPlayer player, StoryNpcs mod, Board board) {
        if (!Right.BUILD.has(player)) {
            player.displayClientMessage(Component.translatable("message.storynpcs.you_must_have_operator_level_2_to_edit"), false);
            return;
        }
        PacketDistributor.sendToPlayer(player, new ClientboundBlockEditorOpenPayload(board.pos(), board.kind(),
                BlockKind.write(board.settings()), EditorOpener.catalogJson(player, mod), status(mod, player.level().getServer(), board)));
    }

    /** Tells the scripts and mods that listen what an author did, as for the blocks of the mod. */
    public static void tell(ServerPlayer player, Board board, String action) {
        CreatorToolAudit.publish(StoryNpcsAccess.mod(player), player, board.kind().path(), action,
                board.dimension() + " " + board.pos().toShortString(), "applied");
    }

    /** What is wrong with a board, as the mod's blocks say it; empty when nothing is. */
    public static String status(StoryNpcs mod, MinecraftServer server, Board board) {
        if (board.settings() instanceof RankingSettings ranking) {
            if (ranking.isIncomplete()) return "ranking.incomplete";
            var sheet = mod.getRankings().sheet(server, ranking);
            return switch (sheet.state()) {
                case NOT_SET_UP -> "ranking.gone";
                case TURNED_OFF -> "ranking.turned_off";
                case READY -> sheet.lines().isEmpty() ? "ranking.nobody" : "";
            };
        }
        String id = ((BoardSettings) board.settings()).getBoard();
        if (!ServerSettings.BOARDS_ENABLED.get()) return "quest_board.turned_off";
        if (id.isEmpty()) return "quest_board.none";
        var shown = NamespacedId.parse(id).flatMap(mod.getRegistry()::getBoard).orElse(null);
        return shown == null ? "quest_board.gone" : shown.isEnabled() ? "" : "quest_board.closed";
    }
}

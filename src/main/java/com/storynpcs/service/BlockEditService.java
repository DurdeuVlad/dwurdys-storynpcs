package com.storynpcs.service;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.BuilderBlockEntity;
import com.storynpcs.block.CopyBlockEntity;
import com.storynpcs.block.StoryBlockEntity;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.item.CreatorToolAudit;
import com.storynpcs.item.NpcWandItem;
import com.storynpcs.network.EditorOpener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.function.Consumer;

/** Opens and changes the settings of placed blocks, for operators only. */
public final class BlockEditService {

    /** What an author can do from the editor. Everything saves the settings first. */
    public enum Action { SAVE, COPY, REPLACE_COPY, BUILD, RESET }

    private static final int PERMISSION = 2;
    /** An author may walk on while the editor is open, but not edit blocks across the map. */
    private static final double MAX_DISTANCE = 64;

    private BlockEditService() {}

    /** @return whether the item is the NPC wand, which opens the settings instead of placing an NPC */
    public static boolean useWand(ItemStack stack, Level level, BlockPos pos, Player player) {
        if (!(stack.getItem() instanceof NpcWandItem)) return false;
        if (player instanceof ServerPlayer author) open(author, pos);
        return true;
    }

    public static void open(ServerPlayer player, BlockPos pos) {
        if (!player.hasPermissions(PERMISSION)) {
            player.sendSystemMessage(Component.translatable("message.storynpcs.you_must_have_operator_level_2_to_edit"));
            return;
        }
        StoryNpcs mod = StoryNpcsAccess.mod(player);
        StoryBlockEntity<?> block = at(player, pos);
        if (mod != null && block != null) EditorOpener.openBlock(player, mod, block);
    }

    @Nullable
    private static StoryBlockEntity<?> at(ServerPlayer player, BlockPos pos) {
        return player.level().isLoaded(pos) && pos.closerToCenterThan(player.position(), MAX_DISTANCE)
                && player.level().getBlockEntity(pos) instanceof StoryBlockEntity<?> block ? block : null;
    }

    /** What the block there is doing, see {@link StoryBlockEntity#status}. */
    public static String status(ServerPlayer player, BlockPos pos) {
        StoryBlockEntity<?> block = at(player, pos);
        return block == null ? "" : block.status();
    }

    /** @param whenDone gets the result, for a copy only after the file was written */
    public static void edit(ServerPlayer player, BlockPos pos, BlockKind kind, Action action, String json,
                            Consumer<BlockEditResult> whenDone) {
        if (!player.hasPermissions(PERMISSION)) {
            whenDone.accept(BlockEditResult.failed("no_permission"));
            return;
        }
        StoryBlockEntity<?> block = at(player, pos);
        if (block == null || block.kind() != kind) {
            whenDone.accept(BlockEditResult.failed("gone"));
            return;
        }
        BlockSettings settings;
        try {
            settings = kind.read(json);
        } catch (IllegalArgumentException e) {
            whenDone.accept(BlockEditResult.failed("refused", e.getMessage()));
            return;
        }
        if (block.isUnread() || !json.equals(BlockKind.write(block.settings()))) block.apply(settings);
        CreatorToolAudit.publish(StoryNpcsAccess.mod(player), player, kind.path(),
                action.name().toLowerCase(Locale.ROOT), player.level().dimension().location() + " " + pos.toShortString(),
                "applied");
        if (block instanceof CopyBlockEntity copy && (action == Action.COPY || action == Action.REPLACE_COPY)) {
            BuildingCopier.copy(player.serverLevel(), copy, action == Action.REPLACE_COPY,
                    player.getScoreboardName(), whenDone);
            return;
        }
        if (block instanceof BuilderBlockEntity builder && action == Action.BUILD) {
            builder.start();
            whenDone.accept(builder.problem() == BuilderBlockEntity.Problem.NONE
                    ? BlockEditResult.done("building", "")
                    : BlockEditResult.failed("problem." + builder.problem().name().toLowerCase(Locale.ROOT)));
            return;
        }
        if (block instanceof BuilderBlockEntity builder && action == Action.RESET) builder.reset();
        whenDone.accept(BlockEditResult.done("saved", ""));
    }
}

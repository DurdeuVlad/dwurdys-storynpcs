package com.storynpcs.lite.board;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.lite.ToolItem;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.quest.Whereabouts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;

import java.util.function.Consumer;
import java.util.function.Function;

/** Puts up a board: against a wall it hangs there, on the ground it stands and looks at who puts it there. */
public final class BoardItem extends ToolItem {
    private final BlockKind kind;

    private BoardItem(Properties properties, BlockKind kind) {
        super(properties);
        this.kind = kind;
    }

    public static Function<Properties, BoardItem> of(BlockKind kind) { return properties -> new BoardItem(properties, kind); }

    @Override public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                          Consumer<Component> lines, TooltipFlag flag) {
        lines.accept(Component.translatable("item.storynpcs.lite.board.place").withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable("item.storynpcs.lite.board.edit").withStyle(ChatFormatting.GRAY));
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        if (!(context.getPlayer() instanceof ServerPlayer player)) return InteractionResult.FAIL;
        if (!Right.BUILD.has(player)) {
            player.displayClientMessage(Component.translatable("message.storynpcs.you_must_have_operator_level_2_to_edit"), false);
            return InteractionResult.FAIL;
        }
        Direction side = context.getClickedFace();
        boolean standing = side.getAxis().isVertical();
        BlockPos pos = context.getClickedPos().relative(side).immutable();
        Boards boards = Boards.of(player.level().getServer());
        if (!player.level().getBlockState(pos).canBeReplaced() || boards.at(player.level(), pos) != null) {
            player.displayClientMessage(Component.translatable("message.storynpcs.lite.board.no_room"), true);
            return InteractionResult.FAIL;
        }
        Board board = new Board(Whereabouts.dimension(player.level()), pos,
                standing ? context.getHorizontalDirection().getOpposite() : side, standing, kind, kind.fresh());
        boards.put(board);
        BoardKeeper.tell(player, board, "place");
        BoardKeeper.edit(player, StoryNpcsAccess.mod(player), board);
        return InteractionResult.SUCCESS;
    }
}

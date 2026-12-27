package com.storynpcs.lite;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Consumer;

/** What a tool of the mod does, without being an item: a client would not know it. See {@link Tool}. */
public abstract class ToolItem {
    /** The mod's tools ask for the settings of an item, and there are none. */
    public static final class Properties {}

    /** Stands for the item's own, whose text the client asks the item for; a tool here says it once, in its lore. */
    public interface TooltipContext {}

    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> lines, TooltipFlag flag) {}

    /** What it is called; the name that is written on it already, when nothing else is known. */
    public Component getName(ItemStack stack) { return stack.getItemName(); }

    protected ToolItem(Properties properties) {}

    public InteractionResult use(Level level, Player player, InteractionHand hand) { return InteractionResult.PASS; }

    public InteractionResult useOn(UseOnContext context) { return InteractionResult.PASS; }

    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        return InteractionResult.PASS;
    }

    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) { return false; }

    /** No tool breaks a block here: {@link Tools} cancels the click before the game asks. */
    public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity user) { return false; }
}

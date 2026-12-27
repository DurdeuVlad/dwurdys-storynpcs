package com.storynpcs.item;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Optional;

/**
 * Marks two opposite corners of an area, for a new region or one more area of an old one. What was
 * marked is kept in the item, so that the client can draw it.
 */
public class RegionWandItem extends Item implements CreatorToolItem {

    private static final String KEY = "Region";
    private static final String TEXT = "message.storynpcs.region_wand.";

    /** @param second null until the second corner is marked */
    public record Mark(String dimension, BlockPos first, BlockPos second, boolean wholeHeight) {

        /** The area from here to another corner. */
        public RegionArea to(BlockPos corner) {
            return new RegionArea(first.getX(), wholeHeight ? RegionArea.LOWEST : first.getY(), first.getZ(),
                    corner.getX(), wholeHeight ? RegionArea.HIGHEST : corner.getY(), corner.getZ());
        }

        public Optional<RegionArea> area() { return second == null ? Optional.empty() : Optional.of(to(second)); }
    }

    public RegionWandItem(Properties properties) {
        super(properties);
    }

    // ---- what is marked ----

    public static Optional<Mark> mark(ItemStack stack) {
        if (!(stack.getItem() instanceof RegionWandItem)) return Optional.empty();
        CompoundTag all = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (!all.contains(KEY)) return Optional.empty();
        CompoundTag tag = all.getCompoundOrEmpty(KEY);
        return Optional.of(new Mark(tag.getStringOr("dimension", ""), BlockPos.of(tag.getLongOr("first", 0L)),
                tag.contains("second") ? BlockPos.of(tag.getLongOr("second", 0L)) : null, tag.getBooleanOr("wholeHeight", false)));
    }

    /** The wand in a hand of the player. */
    public static ItemStack held(Player player) {
        return player.getMainHandItem().getItem() instanceof RegionWandItem ? player.getMainHandItem()
                : player.getOffhandItem().getItem() instanceof RegionWandItem ? player.getOffhandItem() : ItemStack.EMPTY;
    }

    /** @param mark null to forget it */
    public static void setMark(ItemStack stack, Mark mark) {
        CustomData.update(DataComponents.CUSTOM_DATA, stack, all -> {
            all.remove(KEY);
            if (mark == null) return;
            CompoundTag tag = new CompoundTag();
            tag.putString("dimension", mark.dimension());
            tag.putLong("first", mark.first().asLong());
            if (mark.second() != null) tag.putLong("second", mark.second().asLong());
            tag.putBoolean("wholeHeight", mark.wholeHeight());
            all.put(KEY, tag);
        });
    }

    /** What was marked is a region now: its own outline takes over. */
    public static void done(Player player) {
        ItemStack wand = held(player);
        if (!wand.isEmpty()) setMark(wand, null);
    }

    // ---- clicks ----

    /** Marking a corner must not cost a block, which one click does in creative mode. */
    @Override
    public boolean canDestroyBlock(ItemStack stack, BlockState state, Level level, BlockPos pos, LivingEntity user) { return false; }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getLevel().isClientSide()) return InteractionResult.SUCCESS;
        if (!(context.getPlayer() instanceof ServerPlayer player) || !mayUse(player)) return InteractionResult.FAIL;
        if (player.isShiftKeyDown()) return forget(player, context.getItemInHand());
        String dimension = context.getLevel().dimension().identifier().toString();
        BlockPos corner = context.getClickedPos();
        Mark before = mark(context.getItemInHand()).orElse(null);
        boolean isSecond = before != null && before.second() == null && before.dimension().equals(dimension);
        boolean wholeHeight = before == null || before.wholeHeight();
        Mark mark = isSecond ? new Mark(dimension, before.first(), corner, wholeHeight)
                : new Mark(dimension, corner, null, wholeHeight);
        setMark(context.getItemInHand(), mark);
        if (isSecond) offer(player, mark);
        else player.sendSystemMessage(PlayerText.of(TEXT + "first", corner.toShortString()), true);
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult use(Level level, Player user, InteractionHand hand) {
        ItemStack stack = user.getItemInHand(hand);
        if (!(user instanceof ServerPlayer player)) return InteractionResult.SUCCESS;
        if (!mayUse(player)) return InteractionResult.FAIL;
        if (player.isShiftKeyDown()) {
            forget(player, stack);
        } else {
            mark(stack).filter(mark -> mark.second() != null).ifPresentOrElse(mark -> offer(player, mark),
                    () -> player.sendSystemMessage(PlayerText.of(TEXT + "how"), true));
        }
        return InteractionResult.SUCCESS;
    }

    private static boolean mayUse(ServerPlayer player) {
        if (Right.REGIONS.has(player)) return true;
        player.sendSystemMessage(PlayerText.of(TEXT + "not_allowed", Right.REGIONS.nodeName())
                .withStyle(ChatFormatting.RED), true);
        return false;
    }

    private static InteractionResult forget(ServerPlayer player, ItemStack stack) {
        setMark(stack, null);
        player.sendSystemMessage(PlayerText.of(TEXT + "forgotten"), true);
        return InteractionResult.SUCCESS;
    }

    /** Says what is marked, and what can be done with it. */
    public static void offer(ServerPlayer player, Mark mark) {
        RegionArea area = mark.area().orElseThrow();
        MutableComponent text = PlayerText.of(TEXT + (mark.wholeHeight() ? "marked" : "marked_exact"),
                area.x2() - area.x1() + 1, area.z2() - area.z1() + 1, (long) area.y2() - area.y1() + 1);
        text.append("\n").append(button("new", "/storynpcs region new"));
        var here = StoryNpcsAccess.require(player).getRegions().at(player.level(), mark.second());
        if (!here.isEmpty()) {
            text.append(" ").append(button("add", "/storynpcs region area " + here.get(0).getId() + " add",
                    here.get(0).getName()));
        }
        text.append(" ").append(mark.wholeHeight() ? button("exact", "/storynpcs region wand height exact")
                : button("whole", "/storynpcs region wand height whole"));
        player.sendSystemMessage(text);
    }

    private static MutableComponent button(String key, String command, Object... names) {
        return Component.literal("[").append(PlayerText.of(TEXT + "button." + key, names)).append("]")
                .withStyle(style -> style.withColor(ChatFormatting.AQUA)
                        .withClickEvent(new ClickEvent.RunCommand(command))
                        .withHoverEvent(new HoverEvent.ShowText(PlayerText.of(TEXT + "button." + key + ".hint", names))));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
                                net.minecraft.world.item.component.TooltipDisplay display,
                                java.util.function.Consumer<Component> tooltip, TooltipFlag flag) {
        for (int line = 1; line <= 3; line++) {
            tooltip.accept(Component.translatable("item.storynpcs.region_wand.tooltip." + line).withStyle(ChatFormatting.GRAY));
        }
        super.appendHoverText(stack, context, display, tooltip, flag);
    }
}

package com.storynpcs.item;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.ClientboundHubOpenPayload;
import com.storynpcs.network.EditorOpener;
import com.storynpcs.permission.Right;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import com.storynpcs.compat.net.PacketDistributor;

import java.util.List;

/**
 * NPC Wand — The foundational authoring tool of CustomNPCs / StoryNPCs.
 * - Right-click block: Spawns a new NPC and immediately opens the NPC Editor GUI.
 * - Right-click NPC: Opens the NPC Editor GUI for that existing NPC.
 * - Right-click the air: Opens the StoryNPCs screen with everything there is.
 * - Left-click NPC (creative): Despawns the NPC.
 */
public class NpcWandItem extends Item implements CreatorToolItem {

    public NpcWandItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, @javax.annotation.Nullable Level context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("item.storynpcs.npc_wand.tooltip.1").withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("item.storynpcs.npc_wand.tooltip.2").withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("item.storynpcs.npc_wand.tooltip.3").withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (!(player instanceof ServerPlayer serverPlayer) || !Right.NPCS.has(serverPlayer)) {
            if (player != null) {
                player.sendSystemMessage(Component.translatable("message.storynpcs.you_must_have_operator_level_2_to_use_the"));
            }
            return InteractionResult.FAIL;
        }

        StoryNpcs mod = StoryNpcsAccess.mod(player);
        if (mod == null) {
            serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.mod_instance_not_initialized"));
            return InteractionResult.FAIL;
        }

        BlockPos clickedPos = context.getClickedPos();
        BlockPos spawnPos = clickedPos.relative(context.getClickedFace());
        Vec3 spawnVec = Vec3.atBottomCenterOf(spawnPos);

        return EditorOpener.createNpc(serverPlayer, mod, spawnVec) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack wand = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            if (!Right.NPCS.has(serverPlayer)) {
                player.sendSystemMessage(Component.translatable("message.storynpcs.you_must_have_operator_level_2_to_use_the"));
                return InteractionResultHolder.fail(wand);
            }
            PacketDistributor.sendToPlayer(serverPlayer, ClientboundHubOpenPayload.of(serverPlayer));
        }
        return InteractionResultHolder.sidedSuccess(wand, level.isClientSide());
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (target instanceof StoryNpcEntity npc) {
            if (player.level().isClientSide()) {
                return InteractionResult.SUCCESS;
            }

            if (player instanceof ServerPlayer serverPlayer) {
                StoryNpcs mod = StoryNpcsAccess.mod(player);
                if (mod == null) return InteractionResult.FAIL;
                if (!Right.NPCS.has(serverPlayer)) {
                    serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.you_must_have_operator_level_2_to_edit"));
                    return InteractionResult.FAIL;
                }

                var defOpt = npc.getDefinition();
                if (defOpt.isPresent()) {
                    EditorOpener.openNpc(serverPlayer, mod, defOpt.get(), false);
                    return InteractionResult.SUCCESS;
                } else {
                    serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.npc_definition_is_not_loaded_2", npc.getDefinitionId()));
                    return InteractionResult.FAIL;
                }
            }
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
        if (entity instanceof StoryNpcEntity npc && Right.NPCS.has(player) && !player.level().isClientSide()) {
            npc.discard();
            player.sendSystemMessage(Component.translatable("message.storynpcs.despawned_npc", npc.getName().getString()));
            return true;
        }
        return super.onLeftClickEntity(stack, player, entity);
    }
}

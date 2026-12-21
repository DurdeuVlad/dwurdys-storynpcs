package com.storynpcs.item;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.network.ClientboundNpcEditorOpenPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * NPC Wand — The foundational authoring tool of CustomNPCs / StoryNPCs.
 * - Right-click block: Spawns a new NPC and immediately opens the NPC Editor GUI.
 * - Right-click NPC: Opens the NPC Editor GUI for that existing NPC.
 * - Left-click NPC (creative): Despawns the NPC.
 */
public class NpcWandItem extends Item implements CreatorToolItem {

    public NpcWandItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltipComponents, TooltipFlag tooltipFlag) {
        tooltipComponents.add(Component.translatable("item.storynpcs.npc_wand.tooltip.1").withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("item.storynpcs.npc_wand.tooltip.2").withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (!(player instanceof ServerPlayer serverPlayer) || !serverPlayer.hasPermissions(2)) {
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

        // Generate unique namespaced ID for this new NPC definition
        String uniqueSuffix = String.valueOf(System.currentTimeMillis() % 100000);
        NamespacedId id = NamespacedId.of("storynpcs", "npc_" + uniqueSuffix);
        String defaultName = "StoryNPC " + uniqueSuffix;

        NpcDefinition def = new NpcDefinition(id, defaultName);
        var service = mod.getApplicationService();
        var result = service.createNpc(new com.storynpcs.service.MutationRequest(
                "npc.create", "player:" + serverPlayer.getUUID(), "npc.mutate", id,
                service.currentRevision("npc", id), java.util.UUID.randomUUID(), 2), def);
        if (!result.applied()) {
            serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.failed_to_scaffold_npc", result.formatReport(3)));
            return InteractionResult.FAIL;
        }

        StoryNpcEntity entity = StoryNpcRegistry.STORY_NPC.get().create(serverPlayer.serverLevel());
        if (entity == null) {
            serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.failed_to_instantiate_npc_entity"));
            return InteractionResult.FAIL;
        }

        entity.setPos(spawnVec.x, spawnVec.y, spawnVec.z);
        entity.setDefinitionId(id.toString());
        entity.setStartPosition(entity.blockPosition());
        serverPlayer.serverLevel().addFreshEntity(entity);

        // Open the in-game editor immediately on the admin's client
        PacketDistributor.sendToPlayer(serverPlayer, new ClientboundNpcEditorOpenPayload(
                id.toString(),
                NpcDefinitionSerde.toJson(def),
                mod.getApplicationService().currentRevision("npc", id)
        ));

        serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.created_and_spawned_opened_editor", defaultName, id));
        return InteractionResult.SUCCESS;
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
                if (!serverPlayer.hasPermissions(2)) {
                    serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.you_must_have_operator_level_2_to_edit"));
                    return InteractionResult.FAIL;
                }

                var defOpt = npc.getDefinition();
                if (defOpt.isPresent()) {
                    PacketDistributor.sendToPlayer(serverPlayer, new ClientboundNpcEditorOpenPayload(
                            defOpt.get().getId().toString(),
                            NpcDefinitionSerde.toJson(defOpt.get()),
                            mod.getApplicationService().currentRevision("npc", defOpt.get().getId())
                    ));
                    return InteractionResult.SUCCESS;
                } else {
                    serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.npc_definition_is_not_loaded_2", npc.getDefinitionId()));
                    return InteractionResult.FAIL;
                }
            }
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
        if (entity instanceof StoryNpcEntity npc && player.hasPermissions(2) && !player.level().isClientSide()) {
            npc.discard();
            player.sendSystemMessage(Component.translatableEscape("message.storynpcs.despawned_npc", npc.getName().getString()));
            return true;
        }
        return super.onLeftClickEntity(stack, player, entity);
    }
}

package com.storynpcs.item;

import com.storynpcs.command.OpLevel;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * NPC Cloner — Captures NPC templates and spawns duplicates in seconds.
 * - Right-click NPC: Captures its definition template into memory.
 * - Right-click ground: Spawns an instance of the captured template.
 */
public class NpcClonerItem extends Item implements CreatorToolItem {

    public NpcClonerItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context,
                                net.minecraft.world.item.component.TooltipDisplay display,
                                java.util.function.Consumer<Component> tooltip, TooltipFlag tooltipFlag) {
        tooltip.accept(Component.translatable("item.storynpcs.npc_cloner.tooltip.1").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable("item.storynpcs.npc_cloner.tooltip.2").withStyle(ChatFormatting.GRAY));
        super.appendHoverText(stack, context, display, tooltip, tooltipFlag);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (target instanceof StoryNpcEntity npc) {
            if (player.level().isClientSide()) {
                return InteractionResult.SUCCESS;
            }

            if (player instanceof ServerPlayer serverPlayer && OpLevel.has(serverPlayer, 2)) {
                var defOpt = npc.getDefinition();
                if (defOpt.isPresent()) {
                    NpcDefinition def = defOpt.get();
                    StoryNpcs mod = StoryNpcsAccess.mod(player);
                    if (mod == null) {
                        return InteractionResult.FAIL;
                    }
                    mod.getRuntimeSessions(serverPlayer.level().getServer()).selectCloneTemplate(serverPlayer.getUUID(), def.getId());
                    String name = def.getDisplay() != null ? def.getDisplay().getName() : def.getId().toString();
                    serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.storynpcs_cloner_captured_template_right_click", name, def.getId()));
                    return InteractionResult.SUCCESS;
                } else {
                    serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.storynpcs_cloner_target_npc_has_no"));
                    return InteractionResult.FAIL;
                }
            }
        }
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();

        if (level.isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (!(player instanceof ServerPlayer serverPlayer) || !OpLevel.has(serverPlayer, 2)) {
            if (player != null) {
                player.sendSystemMessage(Component.translatable("message.storynpcs.you_must_have_operator_level_2"));
            }
            return InteractionResult.FAIL;
        }

        StoryNpcs mod = StoryNpcsAccess.mod(player);
        if (mod == null) {
            return InteractionResult.FAIL;
        }
        NamespacedId templateId = mod.getRuntimeSessions(serverPlayer.level().getServer()).cloneTemplate(serverPlayer.getUUID());
        if (templateId == null) {
            serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.storynpcs_cloner_cloner_is_empty_right"));
            return InteractionResult.FAIL;
        }

        if (mod.getRegistry().getNpc(templateId).isEmpty()) {
            serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.storynpcs_cloner_captured_template_is_no", templateId));
            return InteractionResult.FAIL;
        }

        BlockPos clickedPos = context.getClickedPos();
        BlockPos spawnPos = clickedPos.relative(context.getClickedFace());
        Vec3 spawnVec = Vec3.atBottomCenterOf(spawnPos);

        StoryNpcEntity entity = StoryNpcRegistry.STORY_NPC.get().create(serverPlayer.level(), net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (entity == null) {
            serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.storynpcs_cloner_failed_to_instantiate_npc"));
            return InteractionResult.FAIL;
        }

        entity.setPos(spawnVec.x, spawnVec.y, spawnVec.z);
        entity.setDefinitionId(templateId.toString());
        entity.setStartPosition(entity.blockPosition());
        serverPlayer.level().addFreshEntity(entity);

        serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.storynpcs_cloner_spawned_clone_of_at",
                    templateId, spawnPos.getX(), spawnPos.getY(), spawnPos.getZ()));
        return InteractionResult.SUCCESS;
    }
}

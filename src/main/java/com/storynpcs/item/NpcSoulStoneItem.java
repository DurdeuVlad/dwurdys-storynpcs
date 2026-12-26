package com.storynpcs.item;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.permission.Right;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Soulstone tool (P8-2): binds a live NPC's authored definition id into the
 * stone (two-click confirm — the first click previews, the second captures
 * and despawns the live instance). Right-clicking a block with a charged
 * stone redeploys the NPC there via the entity factory. The authored YAML
 * definition is only read, never mutated.
 */
public class NpcSoulStoneItem extends Item implements CreatorToolItem {

    private static final long CONFIRM_TTL_MILLIS = 10_000;
    private static final String BOUND_NPC_KEY = "storynpcs_soulstone_npc";

    public NpcSoulStoneItem(Properties properties) {
        super(properties);
    }

    private static String boundNpcId(ItemStack stack) {
        var data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) {
            return null;
        }
        var tag = data.copyTag();
        String id = tag.getStringOr(BOUND_NPC_KEY, "");
        return id == null || id.isEmpty() ? null : id;
    }

    private static void bindNpcId(ItemStack stack, String id) {
        CompoundTag tag = new CompoundTag();
        tag.putString(BOUND_NPC_KEY, id);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player,
                                                  LivingEntity target, InteractionHand hand) {
        if (!(player instanceof ServerPlayer serverPlayer) || !Right.NPCS.has(serverPlayer)) {
            return InteractionResult.PASS;
        }
        if (!(target instanceof StoryNpcEntity npc) || !npc.isAlive()) {
            return InteractionResult.PASS;
        }
        var mod = StoryNpcsAccess.mod(serverPlayer);
        var sessions = mod.getRuntimeSessions(serverPlayer.level().getServer());
        long now = System.currentTimeMillis();
        if (sessions.consumeToolConfirmation(serverPlayer.getUUID(), "soulstone",
                npc.getId(), now) == null) {
            sessions.armToolConfirmation(serverPlayer.getUUID(), "soulstone",
                    npc.getId(), CONFIRM_TTL_MILLIS);
            serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.storynpcs_soulstone_click_again_within_seconds",
                    npc.getName().getString(), CONFIRM_TTL_MILLIS / 1000));
            return InteractionResult.SUCCESS;
        }
        String npcId = npc.getDefinitionId();
        if (npcId == null || npcId.isEmpty()) {
            serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.storynpcs_soulstone_this_npc_has_no"));
            return InteractionResult.FAIL;
        }
        // In creative mode {@code stack} is a copy, so the NPC would be gone without a trace.
        bindNpcId(player.getItemInHand(hand), npcId);
        String name = npc.getName().getString();
        npc.discard();
        CreatorToolAudit.publish(mod, serverPlayer, "soulstone", "capture", npcId, "applied");
        serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.storynpcs_soulstone_captured_right_click_a", name, npcId));
        return InteractionResult.SUCCESS;
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        if (!(player instanceof ServerPlayer serverPlayer) || !Right.NPCS.has(serverPlayer)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide()) {
            return InteractionResult.PASS;
        }
        String boundId = boundNpcId(context.getItemInHand());
        var mod = StoryNpcsAccess.mod(serverPlayer);
        if (boundId == null) {
            serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.storynpcs_soulstone_empty_click_an_npc"));
            return InteractionResult.FAIL;
        }
        var pos = context.getClickedPos().relative(context.getClickedFace());
        NamespacedId npcId = NamespacedId.of(boundId);
        if (mod.getRegistry().getNpc(npcId).isEmpty() || !(level instanceof net.minecraft.server.level.ServerLevel serverLevel)) {
            CreatorToolAudit.publish(mod, serverPlayer, "soulstone", "deploy", boundId,
                    "rejected:NO_DEFINITION");
            serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.storynpcs_soulstone_definition_no_longer_exists", boundId));
            return InteractionResult.FAIL;
        }
        var spawned = com.storynpcs.entity.StoryNpcRegistry.STORY_NPC.get().create(serverLevel, net.minecraft.world.entity.EntitySpawnReason.COMMAND);
        if (spawned == null) {
            return InteractionResult.FAIL;
        }
        spawned.setDefinitionId(boundId);
        spawned.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                level.getRandom().nextFloat() * 360.0f, 0.0f);
        if (!serverLevel.addFreshEntity(spawned)) {
            CreatorToolAudit.publish(mod, serverPlayer, "soulstone", "deploy", boundId,
                    "rejected:SPAWN_REJECTED");
            serverPlayer.sendSystemMessage(Component.translatable("message.storynpcs.storynpcs_soulstone_the_world_rejected_the"));
            return InteractionResult.FAIL;
        }
        CreatorToolAudit.publish(mod, serverPlayer, "soulstone", "deploy", boundId, "applied");
        serverPlayer.sendSystemMessage(Component.translatableEscape("message.storynpcs.storynpcs_soulstone_deployed_at", boundId, pos.getX(), pos.getY(), pos.getZ()));
        return InteractionResult.SUCCESS;
    }
}

package com.storynpcs.runtime.job;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.Payment;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.runtime.NpcGestures;
import com.storynpcs.service.StoryNpcsApplicationService.GiftRefusal;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** ITEM_GIVER job: what a player gets when they click the NPC. */
public final class GiverWork {

    private static final long DAY = 24_000L;

    private GiverWork() {}

    /** @param lastGiven game time of each player's last gift, for the pause between two */
    public static void give(StoryNpcEntity npc, ServerPlayer player, NpcDefinition def, Map<UUID, Long> lastGiven) {
        JobConfig job = def.getJob();
        long now = npc.level().getGameTime();
        // Counted like the F3 screen does, so sleeping through the night brings the next one.
        long day = player.server.overworld().getDayTime() / DAY;
        Long last = lastGiven.get(player.getUUID());
        if (job.getGiftRepeat() == JobConfig.GiftRepeat.TIMER
                && last != null && now - last < job.getInteractionCooldownTicks()) {
            tell(player, "message.storynpcs.item_giver.cooldown", npc.getName());
            return;
        }
        var mod = StoryNpcsAccess.mod(npc);
        var service = mod == null ? null : mod.getApplicationService();
        if (service == null) return;
        Optional<GiftRefusal> refusal = service.giftRefusal(player.getUUID(), def.getId(), job, day);
        if (refusal.isPresent()) {
            tell(player, switch (refusal.get()) {
                case CONDITIONS -> "message.storynpcs.item_giver.not_for_you";
                case ALREADY_TAKEN -> job.getGiftRepeat() == JobConfig.GiftRepeat.DAILY
                        ? "message.storynpcs.item_giver.tomorrow" : "message.storynpcs.item_giver.only_once";
            }, npc.getName());
            return;
        }
        List<NpcItemStack> known = job.effectiveGifts().stream().filter(gift -> exists(player, def, gift)).toList();
        if (known.isEmpty()) return;
        List<NpcItemStack> gifts = switch (job.getGiftMode()) {
            case ALL -> known;
            case RANDOM -> List.of(known.get(npc.getRandom().nextInt(known.size())));
            case MISSING -> known.stream().filter(gift -> !carries(player, gift)).toList();
        };
        if (gifts.isEmpty()) {
            tell(player, "message.storynpcs.item_giver.has_all", npc.getName());
            return;
        }
        if (job.getGiftRepeat() == JobConfig.GiftRepeat.TIMER) {
            lastGiven.put(player.getUUID(), now);
        } else {
            service.recordGift(player.getUUID(), def.getId(), day);
        }
        var registries = player.level().registryAccess();
        NpcGestures.handOver(npc, player, Payment.stack(registries, kind(gifts.get(0)), 1).orElseThrow());
        gifts.forEach(gift -> Payment.give(player, kind(gift), gift.count()));
        tell(player, "message.storynpcs.item_giver.gives", npc.getName(), ComponentUtils.formatList(gifts,
                Component.literal(", "), gift -> Payment.amount(registries, kind(gift), gift.count())));
    }

    private static ItemKind kind(NpcItemStack gift) { return new ItemKind(gift.itemId(), gift.components()); }

    private static boolean exists(ServerPlayer player, NpcDefinition def, NpcItemStack gift) {
        boolean exists = Payment.stack(player.level().registryAccess(), kind(gift), 1).filter(s -> !s.isEmpty()).isPresent();
        if (!exists) StoryNpcs.LOGGER.warn("NPC {} cannot give {}: no such item, or its data is wrong",
                def.getId(), gift.itemId());
        return exists;
    }

    /** Anywhere on the player, worn armor and the other hand included. */
    private static boolean carries(ServerPlayer player, NpcItemStack gift) {
        var item = Payment.stack(player.level().registryAccess(), kind(gift), 1).orElseThrow().getItem();
        return java.util.stream.IntStream.range(0, player.getInventory().getContainerSize())
                .mapToObj(player.getInventory()::getItem).anyMatch(slot -> SavedItemData.matches(player.level().registryAccess(), slot, item, gift.components()));
    }

    private static void tell(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(Component.translatable(key, args), true);
    }
}

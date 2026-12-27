package com.storynpcs.runtime.quest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.RewardChoice;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.network.ClientboundRewardChoicePayload;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.UUID;

/** Tells players what they got, and lets them pick where they get one of several rewards. */
public final class RewardChoices {

    private static final String COMMAND = "/storynpcs rewards";

    private final StoryNpcs mod;

    RewardChoices(StoryNpcs mod) { this.mod = mod; }

    /**
     * Gives rewards outside of a quest and tells the player about them; see
     * {@link com.storynpcs.service.StoryNpcsApplicationService#giveRewards}.
     */
    public void give(ServerPlayer player, List<QuestReward> rewards, NamespacedId source, String title) {
        var given = mod.getApplicationService().giveRewards(player.getUUID(), rewards, source, title);
        tell(player, given.received(), given.choices());
    }

    /** A line for each reward, and the window to pick one when there are {@code choices}. */
    void tell(ServerPlayer player, List<QuestReward> received, List<QuestReward> choices) {
        for (Component reward : QuestText.received(received, mod.getRegistry(), mod.getIntegrations())) {
            player.sendSystemMessage(Component.literal("  ").append(reward).withStyle(ChatFormatting.GREEN));
        }
        if (!choices.isEmpty()) {
            remind(player);
            open(player);
        }
    }

    /** Says that a choice waits, with a link to it. Nothing when none does. */
    public void remind(ServerPlayer player) {
        int waiting = mod.getApplicationService().rewardChoices(player.getUUID()).size();
        if (waiting == 0) return;
        player.sendSystemMessage(PlayerText.of("quest.storynpcs.choice.waiting", waiting)
                .withStyle(style -> style.withColor(ChatFormatting.GOLD).withUnderlined(true)
                        .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, COMMAND))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(COMMAND)))));
    }

    /** @return false when nothing waits for the player */
    public boolean open(ServerPlayer player) {
        List<RewardChoice> waiting = mod.getApplicationService().rewardChoices(player.getUUID());
        if (waiting.isEmpty()) return false;
        RewardChoice first = waiting.getFirst();
        var payload = new ClientboundRewardChoicePayload(first.id(), first.title(),
                first.rewards().stream().map(reward -> new ClientboundRewardChoicePayload.Option(
                        text(reward), icon(player, reward),
                        reward.getType() == QuestReward.Type.ITEM)).toList(),
                waiting.size() - 1);
        if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
        return true;
    }

    /** The command behind a reward is not for players to read. */
    private Component text(QuestReward reward) {
        return reward.getType() == QuestReward.Type.COMMAND && reward.getDescription().isBlank()
                ? Component.translatable("quest.storynpcs.reward.surprise")
                : QuestText.reward(reward, mod.getRegistry(), mod.getIntegrations());
    }

    /** The item itself, or one that stands for what it is. */
    public static ItemStack icon(ServerPlayer player, QuestReward reward) {
        switch (reward.getType()) {
            case EXPERIENCE -> { return new ItemStack(Items.EXPERIENCE_BOTTLE); }
            case FACTION_POINTS -> { return new ItemStack(Items.WHITE_BANNER); }
            case COMMAND -> { return new ItemStack(Items.NETHER_STAR); }
            case CUSTOM -> { return new ItemStack(Items.ENCHANTED_BOOK); }
            case TITLE -> { return new ItemStack(Items.NAME_TAG); }
            case ITEM -> { }
        }
        var id = ResourceLocation.tryParse(reward.getTarget().trim());
        try {
            return id == null ? ItemStack.EMPTY : BuiltInRegistries.ITEM.getOptional(id).map(item ->
                    SavedItemData.stack(player.registryAccess(), item, 1, reward.getItemData())).orElse(ItemStack.EMPTY);
        } catch (RuntimeException unreadableData) {
            return ItemStack.EMPTY;
        }
    }

    /** What the window sends. Whatever is not on offer any more is refused. */
    public void pick(ServerPlayer player, UUID choice, int index) {
        var picked = mod.getApplicationService().pickReward(player.getUUID(), choice, index);
        if (picked.isPresent()) {
            tell(player, List.of(picked.get()), List.of());
            open(player);
        } else {
            player.sendSystemMessage(PlayerText.of("quest.storynpcs.choice.refused").withStyle(ChatFormatting.RED));
        }
    }
}

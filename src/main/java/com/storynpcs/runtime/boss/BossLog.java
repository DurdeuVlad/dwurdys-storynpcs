package com.storynpcs.runtime.boss;

import com.storynpcs.StoryNpcs;
import com.storynpcs.api.event.BossDropEvent;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.DropLog;
import com.storynpcs.domain.npc.MissingDrops;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.panel.PlayerPanels.BossRow;
import com.storynpcs.domain.panel.PlayerPanels.DropRow;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.Payment;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps for each player how often they beat every NPC and which drops of bosses they got.
 * An item counts for whoever picks it up first. What a player throws away or trades is a new item on
 * the ground, without the mark of the boss, so it counts for nobody else.
 */
public final class BossLog {

    private static final String KEY = "message.storynpcs.boss_log.";
    private static final String BOSS = "storynpcs_boss";
    private static final String DROP = "storynpcs_boss_drop";

    private final StoryNpcs mod;

    public BossLog(StoryNpcs mod) {
        this.mod = mod;
    }

    // ---- counting ----

    public void onDefeated(ServerPlayer player, LivingEntity victim) {
        if (victim instanceof StoryNpcEntity npc && isKept(player)) {
            NamespacedId.parse(npc.getDefinitionId())
                    .ifPresent(id -> mod.getApplicationService().addNpcDefeats(player.getUUID(), id, 1));
        }
    }

    /** Marks something a boss drops, so that it counts for whoever picks it up. */
    public void mark(ItemEntity entity, StoryNpcEntity npc, NpcItemStack drop) {
        if (npc.getDefinition().filter(DropLog::isBoss).isEmpty()) return;
        CompoundTag data = entity.getPersistentData();
        data.putString(BOSS, npc.getDefinitionId());
        data.putString(DROP, DropLog.key(drop));
    }

    public void onPickup(ItemEntityPickupEvent.Post event) {
        if (event.getPlayer() instanceof ServerPlayer player) {
            pickedUp(player, event.getItemEntity(), event.getOriginalStack().getCount() - event.getCurrentStack().getCount());
        }
    }

    /** Also for what goes into the inventory without lying on the ground. */
    public void pickedUp(ServerPlayer player, ItemEntity entity, int amount) {
        CompoundTag data = entity.getPersistentData();
        if (amount < 1 || !data.contains(BOSS) || !isKept(player)) return;
        NamespacedId.parse(data.getStringOr(BOSS, "")).ifPresent(boss -> found(player, boss, data.getStringOr(DROP, ""), amount));
    }

    /** Writes an item into the log of a player and tells them when it is new there. */
    public void found(ServerPlayer player, NamespacedId bossId, String key, int amount) {
        boolean first = mod.getApplicationService().addBossDrop(player.getUUID(), bossId, key, amount);
        NpcDefinition boss = mod.getRegistry().getNpc(bossId).orElse(null);
        List<DropLog.Slot> slots = boss == null ? List.of() : slots(player, boss);
        int found = DropLog.found(slots, drops(player, bossId));
        boolean complete = !slots.isEmpty() && found == slots.size();
        mod.getEventPublisher().publish(new BossDropEvent(player.getUUID(), bossId, key, amount, first, complete));
        DropLog.Slot slot = slots.stream().filter(one -> one.key().equals(key)).findFirst().orElse(null);
        if (!first || slot == null || !ServerSettings.BOSSES_DROP_LOG.get() || !ServerSettings.BOSSES_DROP_LOG_ANNOUNCE.get()) return;
        Component name = Payment.stack(player.registryAccess(), slot.item(), 1).orElseThrow().getDisplayName();
        player.sendSystemMessage(PlayerText.of(KEY + "new", name, boss.getDisplay().getName(), found, slots.size()));
        if (complete) {
            player.sendSystemMessage(PlayerText.of(KEY + "complete", boss.getDisplay().getName())
                    .withStyle(ChatFormatting.GOLD));
        }
    }

    private boolean isKept(ServerPlayer player) {
        var progressions = mod.getProgressionRepository();
        return progressions != null && !(player instanceof FakePlayer) && !progressions.isUnavailable(player.getUUID());
    }

    // ---- reading ----

    /** The items of a boss, without those of mods that are not there. */
    public static List<DropLog.Slot> slots(ServerPlayer player, NpcDefinition boss) {
        return DropLog.of(boss.getInventory()).stream()
                .filter(slot -> Payment.stack(player.registryAccess(), slot.item(), 1).isPresent()).toList();
    }

    private Map<String, Integer> drops(ServerPlayer player, NamespacedId bossId) {
        return mod.getProgressionRepository().getOrCreate(player.getUUID()).getBossDrops(bossId);
    }

    public int defeats(ServerPlayer player, NamespacedId npcId) {
        return mod.getProgressionRepository().getOrCreate(player.getUUID()).getNpcDefeats(npcId);
    }

    /** What the journal shows of a boss that is somewhere in the world. */
    public BossRow withLog(ServerPlayer player, NpcDefinition boss, BossRow row) {
        if (!ServerSettings.BOSSES_DROP_LOG.get()) return row;
        Map<String, Integer> found = drops(player, boss.getId());
        boolean hide = ServerSettings.BOSSES_DROP_LOG_MISSING.get() == MissingDrops.UNKNOWN;
        boolean chances = ServerSettings.BOSSES_DROP_LOG_CHANCES.get();
        return row.withLog(defeats(player, boss.getId()), slots(player, boss).stream().map(slot -> {
            int amount = found.getOrDefault(slot.key(), 0);
            // What is still a surprise is not even sent.
            return amount == 0 && hide ? new DropRow("", 0, 0)
                    : new DropRow(slot.key(), amount, chances ? slot.chancePercent() : 0);
        }).toList());
    }

    /** Bosses this player has beaten that are nowhere now, such as those of a world event or a scene. */
    public List<BossRow> gone(ServerPlayer player, Set<String> listed) {
        if (!ServerSettings.BOSSES_DROP_LOG.get()) return List.of();
        PlayerProgression progression = mod.getProgressionRepository().getOrCreate(player.getUUID());
        return progression.beatenNpcs().stream().filter(id -> !listed.contains(id.toString()))
                .flatMap(id -> mod.getRegistry().getNpc(id).stream()).filter(DropLog::isBoss)
                .sorted(Comparator.comparing(npc -> npc.getDisplay().getName()))
                .map(npc -> withLog(player, npc, BossRow.gone(npc.getId().toString(), npc.getDisplay().getName(),
                        npc.getDisplay().getTitle())))
                .toList();
    }
}

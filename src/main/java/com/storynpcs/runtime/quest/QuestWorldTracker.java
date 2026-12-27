package com.storynpcs.runtime.quest;

import com.storynpcs.block.BoardPartBlock;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.StoryNpcs;
import com.storynpcs.api.event.NpcDefeatedEvent;
import com.storynpcs.api.event.QuestCompleteEvent;
import com.storynpcs.api.event.QuestFailedEvent;
import com.storynpcs.api.event.QuestObjectiveProgressEvent;
import com.storynpcs.api.event.QuestStartEvent;
import com.storynpcs.api.event.StoryNpcsEvent;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestSteps;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.compat.ItemData;
import com.storynpcs.item.Coins;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.network.ClientboundQuestGuidePayload;
import com.storynpcs.network.ClientboundQuestToastPayload;
import com.storynpcs.network.ClientboundQuestTrackerPayload;
import com.storynpcs.service.QuestProgressionMutationRequest;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stat;
import net.minecraft.stats.Stats;
import net.minecraftforge.eventbus.api.Event;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.ItemFishedEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import com.storynpcs.compat.net.PacketDistributor;
import net.minecraftforge.server.ServerLifecycleHooks;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Turns what players do in the world into quest progress, and tells them
 * about it. Kills, carried items, visited places and conversations advance
 * matching objectives through the canonical quest mutation; quest events come
 * back as toasts, action-bar progress and the on-screen tracker.
 *
 * <p>Runs on the server thread. Inventories and positions are checked once a
 * second per player, spread over ticks.
 */
public final class QuestWorldTracker {

    private static final int SCAN_PERIOD_TICKS = 20;

    private final StoryNpcs mod;
    private final Map<UUID, ClientboundQuestTrackerPayload> lastHud = new HashMap<>();
    /** Quest ids per player, the most recently advanced last. */
    private final Map<UUID, List<NamespacedId>> recent = new HashMap<>();
    private final Map<UUID, QuestHudState.Guide> lastGuide = new HashMap<>();
    private final QuestGuide guide;
    private final RewardChoices rewardChoices;
    private final Encounters encounters;

    public QuestWorldTracker(StoryNpcs mod) {
        this.mod = mod;
        this.rewardChoices = new RewardChoices(mod);
        this.guide = new QuestGuide(mod);
        this.encounters = new Encounters(mod);
    }

    public QuestGuide guide() {
        return guide;
    }

    public RewardChoices rewardChoices() { return rewardChoices; }

    /** Escorts and defences that are going on. */
    public Encounters encounters() { return encounters; }

    /** One quest in progress, with a snapshot of its committed counts. */
    private record Active(Quest quest, Map<String, Integer> counts) {
        int count(QuestObjective o) {
            return counts.getOrDefault(o.getId(), 0);
        }

        boolean done(QuestObjective o) {
            return count(o) >= o.getRequiredCount();
        }
    }

    // ---- world hooks ----

    public void onLivingDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide()) {
            onDefeated(event.getEntity(), event.getSource());
        }
    }

    /** Also called for NPCs whose defeat hides them or makes them flee instead of dying. */
    public void onDefeated(LivingEntity victim, DamageSource source) {
        List<ServerPlayer> credited = mod.getKillCredit().creditedFor(victim, source).stream()
                .filter(player -> player != victim).toList();
        for (ServerPlayer player : credited) {
            mod.getBossLog().onDefeated(player, victim);
            countKill(player, victim);
        }
        mod.getWorldEvents().onDefeated(victim, credited);
        mod.getDungeons().onDefeated(victim);
        encounters.onDefeated(victim);
    }

    /** @param difficulty the key of the one that was played */
    public void onDungeonFinished(ServerPlayer player, com.storynpcs.domain.dungeon.Dungeon dungeon, String difficulty) {
        for (Active active : activeQuests(player)) {
            for (QuestObjective o : active.quest().getObjectives()) {
                if (o.getType() == QuestObjective.Type.FINISH_DUNGEON && !active.done(o)
                        && com.storynpcs.domain.dungeon.DungeonAim.parse(o.getTarget())
                                .filter(aim -> aim.means(dungeon.getId(), dungeon, difficulty)).isPresent()) {
                    advance(player, active.quest(), o, 1);
                }
            }
        }
    }

    private void countKill(ServerPlayer player, LivingEntity victim) {
        List<Active> quests = activeQuests(player);
        if (quests.isEmpty()) return;
        String typeId = BuiltInRegistries.ENTITY_TYPE.getKey(victim.getType()).toString();
        String npcId = victim instanceof StoryNpcEntity npc ? npc.getDefinitionId() : null;
        String factionId = victim instanceof StoryNpcEntity npc
                ? npc.getState().getFactionId(mod.getRegistry()).map(NamespacedId::toString).orElse(null) : null;
        for (Active active : quests) {
            for (QuestObjective o : active.quest().getObjectives()) {
                if (o.getType() == QuestObjective.Type.KILL_ENTITY && !active.done(o)
                        && QuestTargets.matchesKill(o.getTarget(), typeId, tag -> hasTag(victim, tag),
                                npcId, factionId)
                        && mod.getRegions().counts(victim.level(), victim.blockPosition(), o.getRegion())) {
                    advance(player, active.quest(), o, 1);
                }
            }
        }
    }

    /** Everything a player makes: at a crafting table, a furnace, a loom or the workbench of any mod. */
    public void onStat(ServerPlayer player, Stat<?> stat, int amount) {
        // The game also calls it crafting when a villager hands over what was bought.
        if (stat.getType() != Stats.ITEM_CRAFTED || !(stat.getValue() instanceof Item item)
                || !isPlaying(player) || player.containerMenu instanceof MerchantMenu) return;
        countItem(player, QuestObjective.Type.CRAFT_ITEM, item, amount);
    }

    public void onFished(ItemFishedEvent event) {
        if (event.isCanceled() || !isPlaying(event.getEntity())) return;
        for (ItemStack fish : event.getDrops()) {
            countItem((ServerPlayer) event.getEntity(), QuestObjective.Type.FISH_ITEM, fish.getItem(), fish.getCount());
        }
    }

    /** A blacksmith made an item of the player better. */
    public void onUpgraded(ServerPlayer player, Item item) {
        countItem(player, QuestObjective.Type.UPGRADE_ITEM, item, 1);
    }

    private static boolean isPlaying(Player player) {
        return player instanceof ServerPlayer && !(player instanceof FakePlayer);
    }

    private void countItem(ServerPlayer player, QuestObjective.Type type, Item item, int amount) {
        for (Active active : activeQuests(player)) {
            for (QuestObjective o : active.quest().getObjectives()) {
                if (o.getType() == type && !active.done(o)
                        && matches(o.getTarget(), item.builtInRegistryHolder(), Registries.ITEM)
                        && mod.getRegions().counts(player.level(), player.blockPosition(), o.getRegion())) {
                    advance(player, active.quest(), o, Math.min(amount, o.getRequiredCount() - active.count(o)));
                }
            }
        }
    }

    /** A player used a block, and nothing else on the server had anything against it. */
    public void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getUseBlock() == Event.Result.DENY || event.getHand() != InteractionHand.MAIN_HAND
                || !isPlaying(event.getEntity()) || event.getEntity().isSpectator()) return;
        ServerPlayer player = (ServerPlayer) event.getEntity();
        BlockPos pos = BoardPartBlock.meant(player.level(), event.getPos());
        countUse(player, pos);
        for (ServerPlayer member : mod.getParties().near(player, player.level(), player.position())) {
            countUse(member, pos);
        }
    }

    private void countUse(ServerPlayer player, BlockPos pos) {
        var level = player.level();
        for (Active active : activeQuests(player)) {
            for (QuestObjective o : active.quest().getObjectives()) {
                if (o.getType() == QuestObjective.Type.USE_BLOCK && !active.done(o) && isBlock(o.getTarget(), level, pos)
                        && mod.getRegions().counts(level, pos, o.getRegion())
                        // One lever used by name may be pulled as often as asked for; of a kind of block each counts once.
                        && (QuestTargets.blockAt(o.getTarget()).isPresent()
                                || QuestNotes.use(player, active.quest().getId(), o.getId(), level, pos))) {
                    advance(player, active.quest(), o, 1);
                }
            }
        }
    }

    private static boolean isBlock(String target, Level level, BlockPos pos) {
        return QuestTargets.blockAt(target).map(place -> BlockPos.containing(place.x(), place.y(), place.z()).equals(pos)
                        && (place.dimension() == null || place.dimension().equals(level.dimension().location().toString())))
                .orElseGet(() -> matches(target, level.getBlockState(pos).getBlockHolder(), Registries.BLOCK));
    }

    private static <T> boolean matches(String target, Holder<T> thing, ResourceKey<Registry<T>> registry) {
        return QuestTargets.matchesThing(target, thing.unwrapKey().map(key -> key.location().toString()).orElse(""),
                tag -> ResourceLocation.tryParse(tag) != null
                        && thing.is(TagKey.create(registry, new ResourceLocation(tag))));
    }

    /**
     * A conversation starts: hand over requested items and credit the talk.
     * A talk objective counts once everything listed before it is done, so
     * "kill five, then report back" cannot be reported back early.
     * Party members nearby get the talk too, but nobody hands over their items for them.
     */
    public void onNpcInteract(ServerPlayer player, StoryNpcEntity npc) {
        countTalk(player, npc, true);
        for (ServerPlayer member : mod.getParties().near(player, npc.level(), npc.position())) {
            countTalk(member, npc, false);
        }
    }

    private void countTalk(ServerPlayer player, StoryNpcEntity npc, boolean handsOver) {
        String npcId = npc.getDefinitionId();
        for (Active active : activeQuests(player)) {
            List<QuestObjective> before = new ArrayList<>();
            for (QuestObjective o : active.quest().getObjectives()) {
                if (o.getType() == QuestObjective.Type.TALK_TO_NPC && !active.done(o)
                        && npcId.equals(o.getTarget() == null ? null : o.getTarget().trim())) {
                    List<QuestObjective> toHandOver = new ArrayList<>();
                    boolean ready = true;
                    for (QuestObjective earlier : before) {
                        if (active.done(earlier)) continue;
                        if (handsOver && isHandOver(earlier) && held(player, earlier) >= earlier.getRequiredCount()) {
                            toHandOver.add(earlier);
                        } else {
                            ready = false;
                            break;
                        }
                    }
                    if (!ready) break;
                    boolean delivered = true;
                    for (QuestObjective items : toHandOver) {
                        delivered &= handOver(player, active, items);
                    }
                    if (delivered) advance(player, active.quest(), o, 1);
                    break;
                }
                before.add(o);
            }
        }
    }

    /** Something that happened in another mod; see {@link com.storynpcs.integration.Integrations#count}. */
    public void countOutside(ServerPlayer player, String kindId, Predicate<String> target, int amount) {
        for (Active active : activeQuests(player)) {
            for (QuestObjective o : active.quest().getObjectives()) {
                if (o.getType() == QuestObjective.Type.CUSTOM && kindId.equals(o.getCustomType())
                        && !active.done(o) && target.test(o.getTarget().trim())) {
                    advance(player, active.quest(), o, Math.min(amount, o.getRequiredCount() - active.count(o)));
                }
            }
        }
    }

    public void onServerTick(MinecraftServer server) {
        int tick = server.getTickCount();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if ((tick + player.getId()) % SCAN_PERIOD_TICKS == 0 && player.connection != null
                    && !(player instanceof FakePlayer)) {
                scan(player);
            }
        }
        encounters.tick(server);
    }

    public void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        lastHud.remove(event.getEntity().getUUID());
        recent.remove(event.getEntity().getUUID());
        lastGuide.remove(event.getEntity().getUUID());
        guide.forget(event.getEntity().getUUID());
    }

    public void clear() {
        lastHud.clear();
        recent.clear();
        lastGuide.clear();
        guide.clear();
        encounters.clear();
    }

    private void scan(ServerPlayer player) {
        List<Active> quests = activeQuests(player);
        boolean changed = false;
        if (player.isAlive() && !player.isSpectator()) {
            for (Active active : quests) {
                List<QuestObjective> objectives = active.quest().getObjectives();
                for (int i = 0; i < objectives.size(); i++) {
                    QuestObjective o = objectives.get(i);
                    if (active.done(o)) continue;
                    if (o.getType() == QuestObjective.Type.COLLECT_ITEM) {
                        int held = held(player, o);
                        if (!o.isConsume()) {
                            // The most carried at once counts, so a player may
                            // store or use the items after gathering them.
                            if (held > active.count(o)) {
                                changed |= advance(player, active.quest(), o,
                                        Math.min(held, o.getRequiredCount()) - active.count(o));
                            }
                        } else if (held >= o.getRequiredCount() && !hasLaterTalk(objectives, i)) {
                            changed |= handOver(player, active, o);
                        }
                    } else if (o.getType() == QuestObjective.Type.VISIT_LOCATION
                            && isSomebodyAt(player, o.getTarget())) {
                        changed |= advance(player, active.quest(), o, o.getRequiredCount() - active.count(o));
                    } else if (o.getType() == QuestObjective.Type.CUSTOM && !o.getCustomType().isBlank()) {
                        // The most ever reached counts, as with items: a level can go down again.
                        changed |= advance(player, active.quest(), o, mod.getIntegrations().reached(player,
                                o.getCustomType(), o.getTarget(), o.getRequiredCount()) - active.count(o));
                    }
                }
                for (QuestObjective next : nextSteps(player, active)) {
                    if (next.getType().hasEnemies()) encounters.approach(player, active.quest(), next);
                }
            }
        }
        if (changed) quests = activeQuests(player);
        changed = runTimers(player, quests);
        syncHud(player, changed ? activeQuests(player) : quests);
    }

    /** @return whether a quest failed */
    private boolean runTimers(ServerPlayer player, List<Active> quests) {
        QuestNotes.keepOnly(player, quests.stream().map(a -> a.quest().getId().toString())
                .collect(java.util.stream.Collectors.toSet()));
        boolean failed = false;
        for (Active active : quests) {
            int full = active.quest().getTimeLimitSeconds() * SharedConstants.TICKS_PER_SECOND;
            if (full <= 0) continue;
            NamespacedId id = active.quest().getId();
            int left = QuestNotes.timeLeft(player, id, full) - SCAN_PERIOD_TICKS;
            QuestNotes.setTimeLeft(player, id, left);
            if (left < 0) failed |= fail(player, active.quest(), "time");
        }
        return failed;
    }

    /** Ends a running quest without success. {@code why} is the end of the text that says so. */
    private boolean fail(ServerPlayer player, Quest quest, String why) {
        var service = mod.getApplicationService();
        UUID id = player.getUUID();
        if (!service.mutateQuestProgression(QuestProgressionMutationRequest.fail("system", null, id, quest.getId(),
                service.currentQuestProgressionRevision(id), UUID.randomUUID())).applied()) return false;
        player.sendSystemMessage(Component.translatable("quest.storynpcs.failed." + why, QuestText.title(quest))
                .withStyle(ChatFormatting.RED));
        return true;
    }

    /** The game time at which a quest fails, or 0. */
    private static long endOf(ServerPlayer player, Quest quest) {
        int full = quest.getTimeLimitSeconds() * SharedConstants.TICKS_PER_SECOND;
        return full <= 0 ? 0 : player.level().getGameTime() + Math.max(1, QuestNotes.timeLeft(player, quest.getId(), full));
    }

    // ---- matching ----

    /** The player is there, or a party member nearby is. */
    private boolean isSomebodyAt(ServerPlayer player, String target) {
        return isAt(player, target) || mod.getParties().near(player, player.level(), player.position()).stream()
                .anyMatch(member -> member.isAlive() && isAt(member, target));
    }

    private static boolean hasTag(LivingEntity victim, String tag) {
        ResourceLocation id = ResourceLocation.tryParse(tag);
        return id != null && victim.getType().is(TagKey.create(Registries.ENTITY_TYPE, id));
    }

    private static boolean isItem(ItemStack stack, String target) {
        if (stack.isEmpty() || target == null) return false;
        boolean tag = target.startsWith("#");
        ResourceLocation id = ResourceLocation.tryParse(tag ? target.substring(1) : target.trim());
        if (id == null) return false;
        return tag ? stack.is(TagKey.create(Registries.ITEM, id))
                : BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(id);
    }

    private static List<ItemStack> carried(ServerPlayer player) {
        List<ItemStack> stacks = new ArrayList<>(player.getInventory().items);
        stacks.addAll(player.getInventory().offhand);
        return stacks;
    }

    /** Whether the item is the one asked for, with its name and other data when the objective sets them. */
    private static boolean counts(ServerPlayer player, ItemStack stack, QuestObjective objective) {
        if (!isItem(stack, objective.getTarget())) return false;
        try {
            return ItemData.matches(stack, stack.getItem(), objective.getItemData());
        } catch (RuntimeException unreadable) {
            return false;
        }
    }

    private static int held(ServerPlayer player, QuestObjective objective) {
        if (ItemKind.isCoins(objective.getTarget())) return Coins.held(player);
        int total = 0;
        for (ItemStack stack : carried(player)) {
            if (counts(player, stack, objective)) total += stack.getCount();
        }
        return total;
    }

    private static boolean isHandOver(QuestObjective o) {
        return o.getType() == QuestObjective.Type.COLLECT_ITEM && o.isConsume();
    }

    private static boolean hasLaterTalk(List<QuestObjective> objectives, int index) {
        return objectives.stream().skip(index + 1L)
                .anyMatch(o -> o.getType() == QuestObjective.Type.TALK_TO_NPC);
    }

    boolean isAt(ServerPlayer player, String target) {
        var place = QuestTargets.parsePlace(target).orElse(null);
        if (place == null) return false;
        var level = player.serverLevel();
        BlockPos pos = player.blockPosition();
        String dimension = level.dimension().location().toString();
        return switch (place.kind()) {
            case TRANSPORT_LOCATION -> mod.getRegistry().getTransportLocation(NamespacedId.of(place.id()))
                    .map(l -> (l.getDimensionId() == null ? "minecraft:overworld" : l.getDimensionId().toString())
                            .equals(dimension)
                            && player.distanceToSqr(l.getX(), l.getY(), l.getZ()) <= place.radius() * place.radius())
                    .orElse(false);
            case COORDINATES -> (place.dimension() == null || place.dimension().equals(dimension))
                    && player.distanceToSqr(place.x(), place.y(), place.z()) <= place.radius() * place.radius();
            case QUEST_LOCATION -> mod.getStoryBlocks().isAtLocation(player, place.id());
            case REGION -> mod.getRegions().isIn(player, place.id());
            case DIMENSION -> place.id().equals(dimension);
            case BIOME -> matches(level.getBiome(pos), place.id(), Registries.BIOME);
            case STRUCTURE -> insideStructure(level, pos, place.id());
        };
    }

    private static boolean insideStructure(net.minecraft.server.level.ServerLevel level,
                                           net.minecraft.core.BlockPos pos, String idOrTag) {
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var structure : level.structureManager().getAllStructuresAt(pos).keySet()) {
            if (matches(structures.wrapAsHolder(structure), idOrTag, Registries.STRUCTURE)
                    && level.structureManager().getStructureWithPieceAt(pos, structure).isValid()) {
                return true;
            }
        }
        return false;
    }

    private static <T> boolean matches(Holder<T> holder, String idOrTag,
                                       ResourceKey<Registry<T>> registry) {
        if (idOrTag.startsWith("#")) {
            return holder.is(TagKey.create(registry, new ResourceLocation(idOrTag.substring(1))));
        }
        return holder.is(new ResourceLocation(idOrTag));
    }

    // ---- progress ----

    /** Whether a player still has to do this step of a running quest. */
    boolean isOpen(ServerPlayer player, NamespacedId quest, String step) {
        return active(player, quest).map(a -> nextSteps(player, a).stream().anyMatch(o -> o.getId().equals(step)))
                .orElse(false);
    }

    int countOf(ServerPlayer player, NamespacedId quest, String step) {
        return active(player, quest).map(a -> a.counts().getOrDefault(step, 0)).orElse(0);
    }

    void countOne(ServerPlayer player, Quest quest, QuestObjective step) { advance(player, quest, step, 1); }

    void finishStep(ServerPlayer player, Quest quest, QuestObjective step) {
        advance(player, quest, step, step.getRequiredCount() - countOf(player, quest.getId(), step.getId()));
    }

    private java.util.Optional<Active> active(ServerPlayer player, NamespacedId quest) {
        return activeQuests(player).stream().filter(a -> a.quest().getId().equals(quest)).findFirst();
    }

    private List<Active> activeQuests(ServerPlayer player) {
        var progressions = mod.getProgressionRepository();
        if (progressions == null || mod.getApplicationService() == null
                || progressions.isUnavailable(player.getUUID())) {
            return List.of();
        }
        List<Active> out = new ArrayList<>();
        try {
            var progression = progressions.getOrCreate(player.getUUID());
            synchronized (progression) {
                for (var e : progression.getQuests().entrySet()) {
                    if (e.getValue() == null
                            || e.getValue().getStatus() != QuestProgressState.Status.IN_PROGRESS) continue;
                    Quest quest = mod.getRegistry().getQuest(e.getKey()).orElse(null);
                    if (quest != null && quest.getObjectives() != null) {
                        out.add(new Active(quest, Map.copyOf(e.getValue().getObjectiveCounts())));
                    }
                }
            }
        } catch (RuntimeException unreadable) {
            return List.of(); // the repository reports damaged player data itself
        }
        return out;
    }

    private boolean advance(ServerPlayer player, Quest quest, QuestObjective objective, int amount) {
        if (amount <= 0) return false;
        var service = mod.getApplicationService();
        UUID id = player.getUUID();
        var result = service.mutateQuestProgression(QuestProgressionMutationRequest.progress(
                "system", null, id, quest.getId(), objective.getId(), amount,
                service.currentQuestProgressionRevision(id), UUID.randomUUID()));
        return result.applied();
    }

    /** Takes the items first and gives them back if the progress is refused. */
    private boolean handOver(ServerPlayer player, Active active, QuestObjective objective) {
        int missing = objective.getRequiredCount() - active.count(objective);
        if (ItemKind.isCoins(objective.getTarget())) {
            if (missing < 1 || Coins.held(player) < missing) return false;
            Coins.take(player, missing);
            if (advance(player, active.quest(), objective, missing)) return true;
            Coins.give(player, missing);
            return false;
        }
        List<ItemStack> taken = new ArrayList<>();
        for (ItemStack stack : carried(player)) {
            if (missing <= 0) break;
            if (counts(player, stack, objective)) {
                ItemStack part = stack.split(Math.min(missing, stack.getCount()));
                missing -= part.getCount();
                taken.add(part);
            }
        }
        if (missing <= 0 && advance(player, active.quest(), objective,
                objective.getRequiredCount() - active.count(objective))) {
            return true;
        }
        for (ItemStack part : taken) {
            if (!player.getInventory().add(part)) player.drop(part, false);
        }
        return false;
    }

    // ---- feedback ----

    /** Quest event listener: toast, sound and progress line for the player. */
    public void onStoryEvent(StoryNpcsEvent event) {
        if (event instanceof NpcDefeatedEvent defeated) {
            onBossDefeated(defeated);
            return;
        }
        UUID playerId;
        NamespacedId questId;
        if (event instanceof QuestStartEvent e) {
            playerId = e.playerUuid();
            questId = e.questId();
        } else if (event instanceof QuestObjectiveProgressEvent e) {
            playerId = e.playerUuid();
            questId = e.questId();
        } else if (event instanceof QuestCompleteEvent e) {
            playerId = e.playerUuid();
            questId = e.questId();
        } else if (event instanceof QuestFailedEvent e) {
            playerId = e.playerUuid();
            questId = e.questId();
        } else {
            return;
        }
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) return;
        server.executeIfPossible(() -> notifyPlayer(server, playerId, questId, event));
    }

    /** Whoever was led to it and is there has arrived where they wanted to go. */
    private void onBossDefeated(NpcDefeatedEvent event) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || event.definitionId() == null) return;
        server.executeIfPossible(() -> {
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                var npc = player.serverLevel().getEntity(event.entityUuid());
                if (npc != null && npc.distanceToSqr(player) <= 64 * 64) {
                    guide.stopFollowing(player, QuestGuide.NPC + event.definitionId());
                }
            }
        });
    }

    private void notifyPlayer(MinecraftServer server, UUID playerId, NamespacedId questId, StoryNpcsEvent event) {
        ServerPlayer player = server.getPlayerList().getPlayer(playerId);
        Quest quest = mod.getRegistry().getQuest(questId).orElse(null);
        if (player == null || quest == null || player.connection == null || player instanceof FakePlayer) return;
        var order = recent.computeIfAbsent(playerId, k -> new ArrayList<>());
        order.remove(questId);
        guide.forget(playerId); // what is on offer changes with every quest
        if (!(event instanceof QuestObjectiveProgressEvent)) QuestNotes.forget(player, questId);
        if (event instanceof QuestFailedEvent) {
            guide.stopFollowing(player, QuestGuide.QUEST + questId);
            send(player, new ClientboundQuestToastPayload(ClientboundQuestToastPayload.Kind.FAILED, QuestText.title(quest)));
            return;
        }
        if (event instanceof QuestCompleteEvent done) {
            guide.stopFollowing(player, QuestGuide.QUEST + questId);
            send(player, new ClientboundQuestToastPayload(ClientboundQuestToastPayload.Kind.COMPLETED, QuestText.title(quest)));
            player.sendSystemMessage(Component.translatable("quest.storynpcs.completed", QuestText.title(quest))
                    .withStyle(ChatFormatting.GOLD));
            if (!quest.getCompletionText().isBlank()) {
                player.sendSystemMessage(Component.literal(quest.getCompletionText()
                        .replace("@player", player.getName().getString())));
            }
            rewardChoices.tell(player, done.received(), done.choices());
            mod.getQuestBoards().onCompleted(player, questId);
            return;
        }
        order.add(questId);
        if (event instanceof QuestStartEvent) {
            send(player, new ClientboundQuestToastPayload(ClientboundQuestToastPayload.Kind.STARTED, QuestText.title(quest)));
        } else if (event instanceof QuestObjectiveProgressEvent p && p.requiredCount() > 0) {
            quest.getObjectives().stream().filter(o -> p.objectiveId().equals(o.getId())).findFirst()
                    .ifPresent(o -> player.sendSystemMessage(Component.translatable("quest.storynpcs.progress",
                            QuestText.objective(o, mod.getRegistry(), mod.getIntegrations()),
                            Math.min(p.currentCount(), p.requiredCount()), p.requiredCount())
                            .withStyle(p.currentCount() >= p.requiredCount()
                                    ? ChatFormatting.GREEN : ChatFormatting.YELLOW), true));
        }
    }

    /** Skips connections that never negotiated the mod's channels. */
    private static void send(ServerPlayer player, com.storynpcs.compat.net.CustomPacketPayload payload) {
        if (PacketDistributor.canReceive(player)) PacketDistributor.sendToPlayer(player, payload);
    }

    private void syncHud(ServerPlayer player, List<Active> quests) {
        List<NamespacedId> order = recent.getOrDefault(player.getUUID(), List.of());
        String followed = guide.followed(player);
        List<QuestHudState.Entry> entries = new ArrayList<>();
        List<QuestHudState.Arrow> arrows = new ArrayList<>();
        guide.destination(player).ifPresent(there -> {
            entries.add(there.entry());
            arrows.add(new QuestHudState.Arrow(0, 0, there.spot().rounded()));
        });
        quests.stream()
                .sorted(Comparator.<Active, Boolean>comparing(
                                a -> !followed.equals(QuestGuide.QUEST + a.quest().getId()))
                        .thenComparingInt(a -> -order.indexOf(a.quest().getId()))
                        .thenComparing(a -> a.quest().getId().toString()))
                .limit(Math.max(0, ServerSettings.GUIDE_TRACKER_QUESTS.get() - entries.size()))
                .forEach(a -> {
                    List<QuestObjective> shown = shownObjectives(a);
                    guide.nextStep(player, nextSteps(player, a)).ifPresent(step -> {
                        int line = shown.indexOf(step.objective());
                        if (line >= 0) {
                            arrows.add(new QuestHudState.Arrow(entries.size(), line, step.spot().rounded()));
                        }
                    });
                    entries.add(new QuestHudState.Entry(QuestText.title(a.quest()), lines(player, a, shown),
                            endOf(player, a.quest())));
                });
        boolean suggestion = false;
        if (entries.isEmpty() && !player.isSpectator()) {
            var offer = guide.suggestion(player).map(QuestGuide::toStart).orElse(null);
            if (offer != null) {
                entries.add(offer.entry());
                if (guide.rules().arrows()) arrows.add(new QuestHudState.Arrow(0, 0, offer.spot().rounded()));
                suggestion = true;
            }
        }
        var next = new ClientboundQuestTrackerPayload(entries,
                marks(player, quests));
        var previous = lastHud.getOrDefault(player.getUUID(),
                new ClientboundQuestTrackerPayload(List.of(), QuestHudState.Marks.NONE));
        if (!next.equals(previous)) {
            lastHud.put(player.getUUID(), next);
            send(player, next);
        }
        // On its own, since the NPC an arrow leads to may walk around all day.
        var arrowsNow = new QuestHudState.Guide(arrows, suggestion);
        if (!arrowsNow.equals(lastGuide.getOrDefault(player.getUUID(), QuestHudState.Guide.NONE))) {
            lastGuide.put(player.getUUID(), arrowsNow);
            send(player, new ClientboundQuestGuidePayload(arrowsNow));
        }
    }

    /** Shows a change at once instead of within a second. */
    public void refresh(ServerPlayer player) {
        guide.forget(player.getUUID());
        syncHud(player, activeQuests(player));
    }

    public boolean isRunning(ServerPlayer player, String questId) {
        return activeQuests(player).stream().anyMatch(a -> a.quest().getId().toString().equals(questId));
    }

    /** Where the next step of a running quest is, if anybody can tell. */
    public java.util.Optional<GuideSpot> nextSpot(ServerPlayer player, NamespacedId questId) {
        return activeQuests(player).stream().filter(a -> a.quest().getId().equals(questId)).findFirst()
                .flatMap(a -> guide.nextStep(player, nextSteps(player, a))).map(QuestGuide.Step::spot);
    }

    /** What can be done now; items that will be handed over later count once they are carried. */
    private static List<QuestObjective> nextSteps(ServerPlayer player, Active active) {
        return QuestSteps.next(active.quest().getObjectives(), o -> active.done(o)
                || isHandOver(o) && held(player, o) >= o.getRequiredCount());
    }

    /**
     * How far another player is with the newest quest that both have: the first step that is
     * still open for them. Null when they have no quest in common.
     */
    public QuestHudState.Line sharedStep(ServerPlayer viewer, ServerPlayer other) {
        List<Active> theirs = activeQuests(other);
        if (theirs.isEmpty()) return null;
        List<NamespacedId> order = recent.getOrDefault(viewer.getUUID(), List.of());
        return activeQuests(viewer).stream()
                .sorted(Comparator.<Active>comparingInt(a -> -order.indexOf(a.quest().getId()))
                        .thenComparing(a -> a.quest().getId().toString()))
                .flatMap(mine -> theirs.stream().filter(a -> a.quest() == mine.quest()))
                .findFirst()
                .flatMap(shared -> shared.quest().getObjectives().stream()
                        .filter(o -> !shared.done(o)).findFirst()
                        .map(o -> new QuestHudState.Line(QuestText.objective(o, mod.getRegistry(), mod.getIntegrations()),
                                visibleCount(other, shared, o), o.getRequiredCount())))
                .orElse(null);
    }

    /** What the marks above NPCs mean to this player right now. */
    public QuestHudState.Marks marksFor(ServerPlayer player) {
        return marks(player, activeQuests(player));
    }

    private QuestHudState.Marks marks(ServerPlayer player, List<Active> quests) {
        return new QuestHudState.Marks(closedQuests(player), turnIns(player, quests));
    }

    /** Quests announced above an NPC that this player cannot accept now. */
    private List<String> closedQuests(ServerPlayer player) {
        return mod.getRegistry().getAllNpcs().stream()
                .flatMap(npc -> npc.getEffectiveMarks().stream())
                .map(com.storynpcs.domain.npc.NpcMark::getQuest)
                .filter(java.util.Objects::nonNull)
                .distinct()
                .filter(quest -> !mod.getApplicationService().canStartQuest(player.getUUID(), quest))
                .map(NamespacedId::toString)
                .sorted()
                .limit(ClientboundQuestTrackerPayload.MAX_MARKS)
                .toList();
    }

    /** The NPCs a quest sends the player to next, by the same rule as {@link #onNpcInteract}. */
    private static List<String> turnIns(ServerPlayer player, List<Active> quests) {
        List<String> out = new ArrayList<>();
        for (Active active : quests) {
            for (QuestObjective o : nextSteps(player, active)) {
                if (o.getType() == QuestObjective.Type.TALK_TO_NPC && o.getTarget() != null) {
                    out.add(o.getTarget().trim());
                }
            }
        }
        return out.stream().distinct().sorted().limit(ClientboundQuestTrackerPayload.MAX_MARKS).toList();
    }

    /** Open objectives first, otherwise in the order they were written. */
    private static List<QuestObjective> shownObjectives(Active active) {
        return active.quest().getObjectives().stream()
                .sorted(Comparator.comparing(active::done))
                .limit(ServerSettings.GUIDE_TRACKER_STEPS.get())
                .toList();
    }

    private List<QuestHudState.Line> lines(ServerPlayer player, Active active, List<QuestObjective> shown) {
        return shown.stream()
                .map(o -> new QuestHudState.Line(QuestText.objective(o, mod.getRegistry(), mod.getIntegrations()),
                        visibleCount(player, active, o), o.getRequiredCount()))
                .toList();
    }

    /** Hand-over items count as soon as they are carried, although not yet taken. */
    private static int visibleCount(ServerPlayer player, Active active, QuestObjective o) {
        int count = active.done(o) || !isHandOver(o) ? active.count(o) : held(player, o);
        return Math.min(count, o.getRequiredCount());
    }

    /** How far a player is with one step, as the tracker on their screen shows it. */
    public int countFor(ServerPlayer player, Quest quest, QuestProgressState state, QuestObjective objective) {
        return visibleCount(player, new Active(quest, Map.copyOf(state.getObjectiveCounts())), objective);
    }

    /** Quest log lines with readable wording, serialized for the client. */
    public List<QuestHudState.Line> logLines(ServerPlayer player, Quest quest, QuestProgressState state) {
        if (quest.getObjectives() == null) return List.of();
        Active active = new Active(quest, Map.copyOf(state.getObjectiveCounts()));
        boolean finished = state.getStatus() == QuestProgressState.Status.COMPLETED;
        return quest.getObjectives().stream()
                .map(o -> new QuestHudState.Line(QuestText.objective(o, mod.getRegistry(), mod.getIntegrations()),
                        finished ? o.getRequiredCount() : visibleCount(player, active, o), o.getRequiredCount()))
                .toList();
    }
}

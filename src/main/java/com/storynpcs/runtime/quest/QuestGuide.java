package com.storynpcs.runtime.quest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.DungeonAim;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestTargets;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.runtime.worldevent.EventNews;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Finds out where a player can go next: the place of the next step of a quest, and every quest,
 * boss and place that is open to them. Runs on the server thread.
 */
public final class QuestGuide {

    private static final int SUGGEST_PERIOD_TICKS = 60;

    /** What a player follows, as {@code quest:}, {@code npc:}, {@code place:} or {@code event:} and an id. */
    public static final String QUEST = "quest:";
    public static final String NPC = QuestTargets.NPC_PREFIX;
    public static final String PLACE = "place:";
    public static final String EVENT = "event:";
    private static final String FOLLOWS = "StoryNpcsFollows";

    /** The objective to do next, and where. */
    public record Step(QuestObjective objective, GuideSpot spot) {}

    /** A quest that a player can start, and who gives it. */
    public record Offer(Quest quest, NpcDefinition giver, GuideSpot spot) {}

    /** @param present false while it is beaten and has not come back yet */
    public record Boss(NpcDefinition npc, GuideSpot spot, boolean present) {}

    private record Suggestion(int tick, Optional<Offer> offer) {}

    private final StoryNpcs mod;
    private final Whereabouts whereabouts;
    private final QuestOffers offers;
    private final Map<UUID, Suggestion> suggestions = new HashMap<>();

    public QuestGuide(StoryNpcs mod) {
        this.mod = mod;
        this.whereabouts = new Whereabouts(mod::getRegistry);
        this.offers = new QuestOffers(mod::getRegistry);
    }

    public void register(IEventBus events) { whereabouts.register(events); }

    /** What the owner of the server allows. */
    public GuideRules rules() { return GuideRules.now(); }

    public Whereabouts whereabouts() { return whereabouts; }

    public void clear() {
        whereabouts.clear();
        offers.clear();
        suggestions.clear();
    }

    public void forget(UUID player) { suggestions.remove(player); }

    // ---- the next step ----

    /** The first of these objectives that has a place. */
    public Optional<Step> nextStep(ServerPlayer player, List<QuestObjective> steps) {
        if (!rules().arrows()) return Optional.empty();
        for (QuestObjective objective : steps) {
            Optional<GuideSpot> spot = spotOf(player, objective);
            if (spot.isPresent()) return Optional.of(new Step(objective, spot.get()));
        }
        return Optional.empty();
    }

    /** Where to go for an objective; empty when nobody can tell, as for "collect ten logs". */
    public Optional<GuideSpot> spotOf(ServerPlayer player, QuestObjective objective) {
        if (isInsideItsDungeon(player, objective)) return Optional.empty();
        String guide = objective.getGuide();
        if (!guide.isBlank()) {
            if (guide.equals(QuestTargets.NO_GUIDE)) return Optional.empty();
            return guide.startsWith(QuestTargets.NPC_PREFIX)
                    ? npcSpot(player, guide.substring(QuestTargets.NPC_PREFIX.length()).trim())
                    : placeSpot(player, guide);
        }
        // Where it does not count, an enemy or a lake nearby is no help.
        if (objective.getType().canBeInRegion() && !mod.getRegions().counts(player.level(), player.blockPosition(),
                objective.getRegion())) return mod.getRegions().spotOf(player, objective.getRegion());
        String target = objective.getTarget() == null ? "" : objective.getTarget().trim();
        return switch (objective.getType()) {
            case TALK_TO_NPC -> npcSpot(player, target);
            case VISIT_LOCATION -> placeSpot(player, target);
            case KILL_ENTITY -> preySpot(player, target, objective.getRegion());
            case USE_BLOCK -> QuestTargets.blockAt(target).isPresent() ? placeSpot(player, target) : Optional.empty();
            case ESCORT_NPC -> mod.getQuestWorldTracker().encounters().escortOf(player, objective)
                    .map(escort -> escort.takesPart(player) ? placeSpot(player, objective.getDestination())
                            : Optional.of(escort.spot())).orElseGet(() -> npcSpot(player, target));
            case DEFEND -> isNpc(target) ? npcSpot(player, target) : placeSpot(player, target);
            case COLLECT_ITEM, CUSTOM, CRAFT_ITEM, FISH_ITEM, UPGRADE_ITEM, FINISH_DUNGEON -> Optional.empty();
        };
    }

    /** Who has gone in is where the quest wants them: no arrow back to the door. */
    private boolean isInsideItsDungeon(ServerPlayer player, QuestObjective objective) {
        if (objective.getType() != QuestObjective.Type.FINISH_DUNGEON) return false;
        NamespacedId here = mod.getDungeons().dungeonOf(player).orElse(null);
        return here != null && DungeonAim.parse(objective.getTarget())
                .filter(aim -> aim.dungeon() == null || aim.dungeon().equals(here)).isPresent();
    }

    /** Whether this is the id of an NPC of this server. */
    boolean isNpc(String id) { return definition(id).isPresent(); }

    Optional<GuideSpot> npcSpot(ServerPlayer player, String npcId) {
        return isThereFor(player, npcId) ? nearest(player, known(player, npcId)).map(Whereabouts.Known::spot)
                : Optional.empty();
    }

    /** Enemies that are NPCs. Where the other monsters of the world are is for the player to find out. */
    private Optional<GuideSpot> preySpot(ServerPlayer player, String target, String region) {
        List<Whereabouts.Known> prey = new ArrayList<>();
        whereabouts.npcs(player.level().getServer()).forEach((npcId, known) -> {
            String faction = definition(npcId).map(NpcDefinition::getFactionId).map(NamespacedId::toString)
                    .orElse(null);
            if (QuestTargets.matchesKill(target, "", tag -> false, npcId, faction) && isThereFor(player, npcId)) {
                prey.addAll(known);
            }
        });
        if (!region.isBlank()) {
            String here = Whereabouts.dimension(player.level());
            prey.removeIf(known -> !known.spot().isIn(here) || !mod.getRegions().counts(player.level(),
                    BlockPos.containing(known.spot().x(), known.spot().y(), known.spot().z()), region));
        }
        return nearest(player, prey).map(Whereabouts.Known::spot);
    }

    Optional<GuideSpot> placeSpot(ServerPlayer player, String target) {
        var place = QuestTargets.parsePlace(target).orElse(null);
        if (place == null) return Optional.empty();
        return switch (place.kind()) {
            case TRANSPORT_LOCATION -> mod.getRegistry().getTransportLocation(NamespacedId.of(place.id()))
                    .map(location -> spotOf(location, place.radius()));
            case COORDINATES -> Optional.of(new GuideSpot(
                    place.dimension() == null ? Whereabouts.dimension(player.level()) : place.dimension(),
                    place.x(), place.y(), place.z(), place.radius()));
            case QUEST_LOCATION -> nearest(player, whereabouts.locations(player.level().getServer(), place.id()).stream()
                    .map(spot -> new Whereabouts.Known(spot, true)).toList()).map(Whereabouts.Known::spot);
            case REGION -> mod.getRegions().spotOf(player, place.id());
            case BIOME, STRUCTURE, DIMENSION -> Optional.empty(); // finding one can stop the server for seconds
        };
    }

    private static GuideSpot spotOf(TransportLocation location, double radius) {
        return new GuideSpot(location.getDimensionId() == null ? null : location.getDimensionId().toString(),
                location.getX(), location.getY(), location.getZ(), radius);
    }

    private List<Whereabouts.Known> known(ServerPlayer player, String npcId) {
        return whereabouts.npcs(player.level().getServer()).getOrDefault(npcId, List.of());
    }

    /** The one to go to: rather in this dimension, rather one that is there, and then the closest. */
    private static Optional<Whereabouts.Known> nearest(ServerPlayer player, Collection<Whereabouts.Known> known) {
        String here = Whereabouts.dimension(player.level());
        return known.stream().min(Comparator.<Whereabouts.Known, Boolean>comparing(k -> !k.spot().isIn(here))
                .thenComparing(k -> !k.present())
                .thenComparingDouble(k -> distance(player, k.spot())));
    }

    private static double distance(ServerPlayer player, GuideSpot spot) {
        return spot.distanceTo(player.getX(), player.getY(), player.getZ());
    }

    private Optional<NpcDefinition> definition(String npcId) {
        try {
            return mod.getRegistry().getNpc(NamespacedId.of(npcId));
        } catch (RuntimeException notAnId) {
            return Optional.empty();
        }
    }

    private boolean isThereFor(ServerPlayer player, String npcId) {
        return definition(npcId).map(npc -> isThereFor(player, npc)).orElse(false);
    }

    private boolean isThereFor(ServerPlayer player, NpcDefinition npc) {
        return mod.getApplicationService().isNpcAvailableTo(player.getUUID(), npc);
    }

    // ---- what a player can do now ----

    /** Every quest that somebody in the world gives to this player now, the closest first. */
    public List<Offer> offers(ServerPlayer player) {
        return rules().offers() ? offers(player, spot -> true) : List.of();
    }

    private List<Offer> offers(ServerPlayer player, Predicate<GuideSpot> isWanted) {
        var service = mod.getApplicationService();
        Map<NamespacedId, Offer> found = new LinkedHashMap<>();
        for (NamespacedId giverId : offers.givers()) {
            GuideSpot spot = nearest(player, known(player, giverId.toString()))
                    .map(Whereabouts.Known::spot).orElse(null);
            NpcDefinition giver = mod.getRegistry().getNpc(giverId).orElse(null);
            if (spot == null || giver == null || !isWanted.test(spot) || !isThereFor(player, giver)) continue;
            for (NamespacedId questId : offers.offeredBy(giver,
                    conditions -> service.meetsConditions(player.getUUID(), conditions))) {
                Quest quest = mod.getRegistry().getQuest(questId).orElse(null);
                if (quest == null || quest.isSecret() || !service.canStartQuest(player.getUUID(), questId)) continue;
                found.merge(questId, new Offer(quest, giver, spot),
                        (a, b) -> isCloser(player, b.spot(), a.spot()) ? b : a);
            }
        }
        return found.values().stream().sorted(closestFirst(player, Offer::spot)).toList();
    }

    /** Something to do for a player without a quest: the closest one that starts nearby. */
    public Optional<Offer> suggestion(ServerPlayer player) {
        int range = rules().suggestRange();
        if (range == 0) return Optional.empty();
        int now = player.level().getServer().getTickCount();
        Suggestion last = suggestions.get(player.getUUID());
        if (last == null || now - last.tick() >= SUGGEST_PERIOD_TICKS || now < last.tick()) {
            String here = Whereabouts.dimension(player.level());
            last = new Suggestion(now, offers(player, spot -> spot.isIn(here)
                    && distance(player, spot) <= range).stream().findFirst());
            suggestions.put(player.getUUID(), last);
        }
        return last.offer();
    }

    /** NPCs with a boss bar that are somewhere in the world, the closest first; of several with one name the closest. */
    public List<Boss> bosses(ServerPlayer player) {
        if (!rules().bosses()) return List.of();
        Map<String, Boss> found = new LinkedHashMap<>();
        whereabouts.npcs(player.level().getServer()).forEach((npcId, known) -> {
            NpcDefinition npc = definition(npcId).orElse(null);
            if (npc == null || npc.getDisplay().getBossBarMode() == 0 || npc.getDisplay().isSecretBoss()
                    || !isThereFor(player, npc)) return;
            nearest(player, known).ifPresent(k -> found.merge(npc.getDisplay().getName(),
                    new Boss(npc, k.spot(), k.present()),
                    (a, b) -> isCloser(player, b.spot(), a.spot()) ? b : a));
        });
        return found.values().stream().sorted(closestFirst(player, Boss::spot)).toList();
    }

    /** The travel places this player may know about, the closest first. */
    public List<TransportLocation> places(ServerPlayer player) {
        if (!rules().places()) return List.of();
        return mod.getApplicationService().listTransports(player.getUUID()).stream()
                .sorted(closestFirst(player, QuestGuide::spotOf)).toList();
    }

    /** What goes on in the world, and what comes next. */
    public List<EventNews> events(ServerPlayer player) {
        return rules().events() ? EventNews.of(mod, player.level().getServer()) : List.of();
    }

    public static GuideSpot spotOf(TransportLocation location) {
        return spotOf(location, QuestTargets.DEFAULT_RADIUS);
    }

    private static <T> Comparator<T> closestFirst(ServerPlayer player, java.util.function.Function<T, GuideSpot> spot) {
        String here = Whereabouts.dimension(player.level());
        return Comparator.<T, Boolean>comparing(t -> !spot.apply(t).isIn(here))
                .thenComparingDouble(t -> distance(player, spot.apply(t)));
    }

    private static boolean isCloser(ServerPlayer player, GuideSpot a, GuideSpot b) {
        return QuestGuide.<GuideSpot>closestFirst(player, spot -> spot).compare(a, b) < 0;
    }

    // ---- what a player follows ----

    /** What the player asked to be led to, or an empty text. It survives death and logging out. */
    public String followed(ServerPlayer player) {
        return player.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG).getStringOr(FOLLOWS, "");
    }

    /**
     * @param what a quest, an NPC or a place with its prefix; blank stops it
     * @return false when this player cannot be led there
     */
    public boolean follow(ServerPlayer player, String what) {
        if (!what.isBlank() && !canFollow(player, what)) return false;
        CompoundTag kept = player.getPersistentData().getCompoundOrEmpty(Player.PERSISTED_NBT_TAG);
        if (what.isBlank()) kept.remove(FOLLOWS);
        else kept.putString(FOLLOWS, what);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        return true;
    }

    public void stopFollowing(ServerPlayer player, String what) {
        if (Objects.equals(followed(player), what)) follow(player, "");
    }

    /** Only what the journal shows can be followed, or a crafted message could find hidden things. */
    private boolean canFollow(ServerPlayer player, String what) {
        if (what.startsWith(QUEST)) {
            String id = what.substring(QUEST.length());
            return mod.getQuestWorldTracker().isRunning(player, id)
                    || rules().arrows() && offers(player).stream().anyMatch(o -> o.quest().getId().toString().equals(id));
        }
        if (!rules().arrows()) return false;
        if (what.startsWith(NPC)) return boss(player, what).isPresent();
        if (what.startsWith(EVENT)) return event(player, what).isPresent();
        return what.startsWith(PLACE) && place(player, what).isPresent();
    }

    private Optional<Boss> boss(ServerPlayer player, String what) {
        return bosses(player).stream().filter(b -> what.equals(NPC + b.npc().getId())).findFirst();
    }

    /** Only one that has a place. */
    private Optional<EventNews> event(ServerPlayer player, String what) {
        return events(player).stream().filter(news -> news.where() != null
                && what.equals(EVENT + news.event().getId())).findFirst();
    }

    private Optional<TransportLocation> place(ServerPlayer player, String what) {
        return places(player).stream().filter(p -> what.equals(PLACE + p.getId())).findFirst();
    }

    /** A tracker entry for something that is not a running quest, with where it is. */
    public record Destination(QuestHudState.Entry entry, GuideSpot spot) {}

    /**
     * What to show for a player who follows a quest they have not started yet, a boss or a place.
     * Forgets it when there is nothing left to lead to.
     */
    public Optional<Destination> destination(ServerPlayer player) {
        String what = followed(player);
        if (what.isBlank() || !rules().arrows() || what.startsWith(QUEST)
                && mod.getQuestWorldTracker().isRunning(player, what.substring(QUEST.length()))) {
            return Optional.empty();
        }
        Optional<Destination> found = Optional.empty();
        if (what.startsWith(QUEST)) {
            found = offers(player).stream().filter(o -> what.equals(QUEST + o.quest().getId())).findFirst()
                    .map(QuestGuide::toStart);
        } else if (what.startsWith(NPC)) {
            found = boss(player, what).map(b -> new Destination(entry(Component.literal(b.npc().getDisplay().getName()),
                    Component.translatable("quest.storynpcs.guide." + (b.present() ? "boss" : "boss_away"))),
                    b.spot()));
        } else if (what.startsWith(PLACE)) {
            TransportLocation place = place(player, what).orElse(null);
            if (place != null) {
                found = unlessThere(player, place.getName(), Component.translatable("quest.storynpcs.guide.place"),
                        spotOf(place));
            }
        } else if (what.startsWith(EVENT)) {
            EventNews news = event(player, what).orElse(null);
            if (news != null) {
                found = unlessThere(player, news.event().getName(), news.isNow() && news.task() != null ? news.task()
                        : Component.translatable("quest.storynpcs.guide.event", news.when()), news.where());
            }
        }
        if (found.isEmpty()) follow(player, "");
        return found;
    }

    /** Who has arrived is told so, and sees no arrow any more. */
    private static Optional<Destination> unlessThere(ServerPlayer player, String name, Component line, GuideSpot spot) {
        if (!spot.isIn(Whereabouts.dimension(player.level()))
                || !spot.isReached(player.getX(), player.getY(), player.getZ())) {
            return Optional.of(new Destination(entry(Component.literal(name), line), spot));
        }
        player.sendSystemMessage(Component.translatable("quest.storynpcs.guide.arrived", name)
                .withStyle(net.minecraft.ChatFormatting.GREEN), true);
        return Optional.empty();
    }

    /** "Wolf Trouble: Talk to Bram". */
    public static Destination toStart(Offer offer) {
        return new Destination(entry(Component.translatable("quest.storynpcs.guide.new_quest",
                        QuestText.title(offer.quest())),
                Component.translatable("quest.storynpcs.talk", offer.giver().getDisplay().getName())), offer.spot());
    }

    private static QuestHudState.Entry entry(Component title, Component line) {
        return new QuestHudState.Entry(title, List.of(new QuestHudState.Line(line, 0, 1)));
    }
}

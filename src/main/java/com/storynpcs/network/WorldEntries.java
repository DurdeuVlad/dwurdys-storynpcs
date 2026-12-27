package com.storynpcs.network;

import com.storynpcs.StoryNpcs;
import com.storynpcs.creator.recipe.CarpentryRecipe;
import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.spawn.NaturalSpawnRule;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.check.Dice;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.site.Site;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.runtime.worldevent.EventText;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.editor.world.DefinitionForm;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.editor.world.Spot;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.Payment;
import com.storynpcs.item.SavedItemData;
import com.storynpcs.runtime.orchestration.NaturalSpawnRuntime;
import com.storynpcs.runtime.orchestration.SpawnDefinitions;
import com.storynpcs.runtime.spawner.NpcSpawnerRuntime;
import com.storynpcs.service.CanonicalMutationResult;
import com.storynpcs.service.MutationRequest;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * The sections of the StoryNPCs screen whose entries are kept as files: how each
 * kind is listed, read, saved and deleted. The checks and the writing are the
 * application service's.
 */
final class WorldEntries {

    /**
     * One kind of definition.
     *
     * @param kind   the service's name for it, such as "spawner"
     * @param nameOf what a new one is called after
     * @param spot   where it is, or null
     * @param gone   cleans up what it left in the world; also when it now spawns something else
     */
    record Family<T>(String kind, Class<T> type, Collection<T> all, Function<T, NamespacedId> idOf,
                     BiConsumer<T, NamespacedId> setId, Function<T, String> nameOf,
                     Function<T, Component> label, Function<T, Component> detail, Function<T, Spot> spot,
                     Function<T, NamespacedId> spawns, Predicate<T> active,
                     BiFunction<MutationRequest, T, CanonicalMutationResult> save,
                     Function<MutationRequest, CanonicalMutationResult> delete, Consumer<NamespacedId> gone) {

        Optional<T> find(NamespacedId id) {
            return all.stream().filter(one -> id.equals(idOf.apply(one))).findFirst();
        }

        List<ClientboundWorldListPayload.Row> rows() {
            return all.stream().filter(one -> idOf.apply(one) != null)
                    .map(one -> new ClientboundWorldListPayload.Row(idOf.apply(one).toString(), label.apply(one),
                            detail.apply(one), active.test(one)))
                    .sorted((a, b) -> a.label().getString().compareToIgnoreCase(b.label().getString())).toList();
        }

        /** Saves an entry; one without an id gets one from its name. Empty when the text is no such entry. */
        Optional<Saved> save(StoryNpcs mod, UUID player, String id, String json, long revision, UUID requestId) {
            T entry = DefinitionForm.read(type, json).orElse(null);
            if (entry == null) return Optional.empty();
            var service = mod.getApplicationService();
            NamespacedId target = id.isEmpty()
                    ? EntryIds.forName(nameOf.apply(entry), kind, taken -> find(taken).isPresent())
                    : NamespacedId.of(id);
            setId.accept(entry, target);
            T before = find(target).orElse(null);
            var result = save.apply(new MutationRequest(kind + ".replace", "player:" + player, kind + ".mutate",
                    target, id.isEmpty() ? service.currentRevision(kind, target) : revision, requestId, 2), entry);
            if (result.applied() && before != null
                    && !Objects.equals(spawns.apply(before), spawns.apply(entry))) gone.accept(target);
            return Optional.of(new Saved(target, result));
        }

        CanonicalMutationResult delete(StoryNpcs mod, UUID player, NamespacedId id, UUID requestId) {
            var result = delete.apply(new MutationRequest(kind + ".delete", "player:" + player, kind + ".delete", id,
                    mod.getApplicationService().currentRevision(kind, id), requestId, 2));
            if (result.applied()) gone.accept(id);
            return result;
        }
    }

    record Saved(NamespacedId id, CanonicalMutationResult result) {}

    private final MinecraftServer server;
    private final StoryNpcs mod;

    WorldEntries(MinecraftServer server, StoryNpcs mod) {
        this.server = server;
        this.mod = mod;
    }

    /** Null for the sections that are not made of files, or have an editor of their own. */
    Family<?> of(WorldSection section) {
        return switch (section) {
            case TRAVEL -> travel();
            case REGIONS -> regions();
            case BOARDS -> boards();
            case TITLES -> titles();
            case SITES -> sites();
            case CHECKS -> checks();
            case SPAWNERS -> spawners();
            case WILD -> wild();
            case SCENES -> scenes();
            case EVENTS -> events();
            case DUNGEONS -> dungeons();
            case RECIPES -> recipes();
            default -> null;
        };
    }

    private Family<TransportLocation> travel() {
        var service = mod.getApplicationService();
        return new Family<>("transport", TransportLocation.class, mod.getRegistry().getAllTransportLocations(),
                TransportLocation::getId, TransportLocation::setId, TransportLocation::getName,
                place -> Component.literal(place.getName()),
                place -> joined(at(spotOf(place)),
                        place.isLockedUntilFound() ? text("detail.found") : null,
                        place.getUnlockConditions().isEmpty() ? null : text("detail.conditions"),
                        place.getFee() == 0 ? null
                                : Payment.amount(server.registryAccess(), place.getFeeItem(), place.getFee())),
                WorldEntries::spotOf, place -> null, place -> false,
                service::saveTransportLocation, service::deleteTransportLocation, id -> {});
    }

    private static Spot spotOf(TransportLocation place) {
        return new Spot(String.valueOf(place.getDimensionId()), place.getX(), place.getY(), place.getZ(),
                place.getYaw());
    }

    private Family<Region> regions() {
        var service = mod.getApplicationService();
        return new Family<>("region", Region.class, mod.getRegistry().getAllRegions(),
                Region::getId, Region::setId, Region::getName,
                region -> Component.literal(region.getName()),
                region -> joined(region.isEnabled() ? null : text("detail.off"),
                        region.getLevels().<Component>map(levels -> levels.min() == levels.max()
                                ? text("detail.level", levels.min())
                                : text("detail.levels", levels.min(), levels.max())).orElse(null),
                        region.isWholeDimension() ? WorldNames.dimension(region.getDimension().toString())
                                : place(region),
                        region.isRestricted() ? text("detail.closed") : null,
                        region.getRules().isEmpty() ? null : text("detail.rules", region.getRules().size())),
                WorldEntries::spotOf, region -> null, region -> false,
                service::saveRegion, service::deleteRegion, id -> {});
    }

    private Family<QuestBoard> boards() {
        var service = mod.getApplicationService();
        return new Family<>("board", QuestBoard.class, mod.getRegistry().getAllBoards(),
                QuestBoard::getId, QuestBoard::setId, QuestBoard::getName, board -> Component.literal(board.getName()),
                board -> joined(board.isEnabled() ? null : text("detail.off"),
                        text("detail.board_tasks", board.getTasksPerPlayer(), board.getTasks().size()),
                        board.getConditions().isEmpty() ? null : text("detail.conditions")),
                board -> null, board -> null, board -> false,
                service::saveBoard, service::deleteBoard, id -> {});
    }

    private Family<Dungeon> dungeons() {
        var service = mod.getApplicationService();
        return new Family<>("dungeon", Dungeon.class, mod.getRegistry().getAllDungeons(),
                Dungeon::getId, Dungeon::setId, Dungeon::getName, dungeon -> Component.literal(dungeon.getName()),
                dungeon -> joined(dungeon.isEnabled() ? null : text("detail.off"),
                        mod.getDungeons().hasBuilding(dungeon.getId()) ? null : text("detail.no_building"),
                        text("detail.dungeon", dungeon.getRooms().size(), dungeon.getDifficulties().size())),
                dungeon -> null, dungeon -> null, dungeon -> false,
                service::saveDungeon, service::deleteDungeon, id -> {});
    }

    private Family<Site> sites() {
        var service = mod.getApplicationService();
        return new Family<>("site", Site.class, mod.getRegistry().getAllSites(),
                Site::getId, Site::setId, Site::getName, site -> Component.literal(site.getName()),
                site -> joined(site.isEnabled() ? null : text("detail.off"), text("detail.site", site.getLooks().size())),
                site -> new Spot(site.getDimension().toString(), (site.getArea().x1() + site.getArea().x2() + 1) / 2.0,
                        site.getArea().y1(), (site.getArea().z1() + site.getArea().z2() + 1) / 2.0, 0.0F),
                site -> null, site -> false, service::saveSite, service::deleteSite, id -> {});
    }

    private Family<com.storynpcs.domain.title.Title> titles() {
        var service = mod.getApplicationService();
        return new Family<>("title", com.storynpcs.domain.title.Title.class, mod.getRegistry().getAllTitles(),
                com.storynpcs.domain.title.Title::getId, com.storynpcs.domain.title.Title::setId, com.storynpcs.domain.title.Title::getName,
                title -> Component.literal(title.getName()).withStyle(style -> style.withColor(title.getColor())),
                title -> joined(title.isEnabled() ? null : text("detail.off"),
                        text(title.getConditions().isEmpty() ? "detail.title_given" : "detail.title_earned"),
                        title.isHidden() ? text("detail.title_hidden") : null),
                title -> null, title -> null, title -> false,
                service::saveTitle, service::deleteTitle, id -> {});
    }

    private Family<SkillCheck> checks() {
        var service = mod.getApplicationService();
        return new Family<>("check", SkillCheck.class, mod.getRegistry().getAllChecks(),
                SkillCheck::getId, SkillCheck::setId, SkillCheck::getName,
                check -> Component.literal(check.getName()).withStyle(style -> style.withColor(check.getColor())),
                check -> joined(check.getDice().isEmpty() ? null : check.diceOr(Dice.D20).isNone() ? text("detail.check_no_dice")
                        : Component.literal(check.getDice()), text("detail.check_bonuses", check.getBonuses().size())),
                check -> null, check -> null, check -> false,
                service::saveCheck, service::deleteCheck, id -> {});
    }

    /** The middle of the floor of its first area. */
    private static Spot spotOf(Region region) {
        if (region.isWholeDimension() || region.getAreas().isEmpty()) return null;
        var area = region.getAreas().get(0);
        return new Spot(region.getDimension().toString(), Math.floorDiv(area.x1() + area.x2(), 2) + 0.5, area.y1(),
                Math.floorDiv(area.z1() + area.z2(), 2) + 0.5, 0);
    }

    /** Where somebody can stand in the middle of a region; loads that part of the world. */
    static Spot standingSpot(ServerLevel level, Region region) {
        Spot spot = spotOf(region);
        if (spot == null) return null;
        return standingSpot(level, region.getAreas().get(0));
    }

    /** Where somebody can stand in the middle of an area; loads that part of the world. */
    static Spot standingSpot(ServerLevel level, RegionArea area) {
        Spot spot = new Spot(level.dimension().location().toString(), Math.floorDiv(area.x1() + area.x2(), 2) + 0.5, area.y1(),
                Math.floorDiv(area.z1() + area.z2(), 2) + 0.5, 0);
        int x = (int) Math.floor(spot.x());
        int z = (int) Math.floor(spot.z());
        int surface = level.getChunk(x >> 4, z >> 4).getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15) + 1;
        if (!level.dimensionType().hasCeiling() && surface >= area.y1() && surface <= area.y2()) {
            return new Spot(spot.dimension(), spot.x(), surface, spot.z(), 0);
        }
        int bottom = Math.max(area.y1(), level.getMinBuildHeight() + 1);
        int top = Math.min(area.y2(), level.getMaxBuildHeight() - 2);
        for (int y = bottom; y <= top; y++) {
            BlockPos feet = new BlockPos(x, y, z);
            if (level.getBlockState(feet.below()).isSolid() && level.isEmptyBlock(feet) && level.isEmptyBlock(feet.above())) {
                return new Spot(spot.dimension(), spot.x(), y, spot.z(), 0);
            }
        }
        return new Spot(spot.dimension(), spot.x(), bottom, spot.z(), 0);
    }

    private static Component place(Region region) {
        Spot spot = spotOf(region);
        if (spot == null || !region.getAreas().get(0).isWholeHeight()) return at(spot);
        return joined(WorldNames.dimension(spot.dimension()), Component.literal(
                (int) Math.floor(spot.x()) + " " + (int) Math.floor(spot.z())));
    }

    private Family<SpawnerRule> spawners() {
        var service = mod.getApplicationService();
        return new Family<>("spawner", SpawnerRule.class, mod.getRegistry().getAllSpawnerRules(),
                SpawnerRule::getId, SpawnerRule::setId, rule -> WorldNames.leaf(rule.getTemplateId()) + "_spawner",
                rule -> spawnable(rule.getTemplateId()),
                rule -> joined(rule.isEnabled() ? null : text("detail.off"), at(spotOf(rule)),
                        text("detail.quota", rule.getQuota()),
                        text("detail.every", seconds(rule.getSpawnIntervalTicks()))),
                WorldEntries::spotOf, SpawnerRule::getTemplateId, rule -> false,
                service::saveSpawner, service::deleteSpawner,
                id -> forget(NpcSpawnerRuntime.spawnedIdFor(id), npc ->
                        id.toString().equals(npc.getPersistentData().getString(NpcSpawnerRuntime.OWNER_KEY))));
    }

    private static Spot spotOf(SpawnerRule rule) {
        return rule.isAnchored() ? new Spot(rule.getDimension(), rule.getAnchorX() + 0.5, rule.getAnchorY(),
                rule.getAnchorZ() + 0.5, 0) : null;
    }

    private Family<NaturalSpawnRule> wild() {
        var service = mod.getApplicationService();
        return new Family<>("naturalspawn", NaturalSpawnRule.class, mod.getRegistry().getAllNaturalSpawns(),
                NaturalSpawnRule::getId, NaturalSpawnRule::setId, rule -> WorldNames.leaf(rule.getTemplateId()) + "_wild",
                rule -> spawnable(rule.getTemplateId()),
                rule -> joined(rule.isEnabled() ? null : text("detail.off"),
                        rule.getBiomeId() == null ? text("detail.any_biome")
                                : WorldNames.biome(rule.getBiomeId().toString()),
                        rule.getDimensionId() == null ? text("detail.any_dimension")
                                : WorldNames.dimension(rule.getDimensionId().toString()),
                        text("detail.quota", rule.getMaxPerDimension())),
                rule -> null, NaturalSpawnRule::getTemplateId, rule -> false,
                service::saveNaturalSpawn, service::deleteNaturalSpawn,
                id -> forget(SpawnDefinitions.naturalSpawnCopy(id), npc ->
                        npc.getPersistentData().contains(NaturalSpawnRuntime.TAG_PREFIX + id)));
    }

    private Family<SceneDefinition> scenes() {
        var service = mod.getApplicationService();
        return new Family<>("scene", SceneDefinition.class, mod.getRegistry().getAllScenes(),
                SceneDefinition::getId, SceneDefinition::setId, SceneDefinition::getName,
                scene -> Component.literal(scene.getName().isBlank() ? WorldNames.readable(scene.getId()) : scene.getName()),
                scene -> joined(mod.getSceneRuntime().isRunning(scene.getId()) ? text("detail.playing") : null,
                        // Command blocks start it by its id.
                        Component.literal(scene.getId().toString()),
                        text("detail.scene_npcs", java.util.stream.Stream.concat(scene.getParticipantTemplateIds().stream(),
                                scene.getSteps().stream().map(step -> step.npc())).distinct().count()),
                        text("detail.scene_steps", scene.getSteps().size() + scene.getStages().size())),
                scene -> null, scene -> null, scene -> mod.getSceneRuntime().isRunning(scene.getId()),
                service::saveScene, service::deleteScene,
                id -> mod.getSceneRuntime().dismiss(id, server));
    }

    private Family<WorldEvent> events() {
        var service = mod.getApplicationService();
        return new Family<>("event", WorldEvent.class, mod.getRegistry().getAllEvents(),
                WorldEvent::getId, WorldEvent::setId, WorldEvent::getName, event -> Component.literal(event.getName()),
                event -> joined(EventText.status(mod, server, event), event.getPlace().isNearPlayer() ? null : at(spotOf(event))),
                this::spotOf, event -> null, event -> isOn(event),
                service::saveEvent, service::deleteEvent, id -> { });
    }

    private boolean isOn(WorldEvent event) {
        return mod.getWorldEvents().state(event.getId()).filter(state -> state.isRunning() || state.isOccupied()).isPresent();
    }

    /** An event that is not going on has no ground of its own when it is just somewhere in a region. */
    Spot standingSpot(ServerLevel level, WorldEvent event, Spot spot) {
        var place = event.getPlace();
        if (isOn(event) || place.getRegion() == null || place.getAt() != null) return spot;
        return mod.getRegistry().getRegion(place.getRegion()).map(region -> standingSpot(level, region)).orElse(spot);
    }

    /** Where it goes on right now, or where it always happens. */
    private Spot spotOf(WorldEvent event) {
        var now = mod.getWorldEvents().spot(event.getId());
        if (now.isPresent()) return new Spot(now.get().dimension(), now.get().x(), now.get().y(), now.get().z(), 0);
        var place = event.getPlace();
        if (place.isNearPlayer()) return null;
        if (place.getRegion() != null) {
            Region region = mod.getRegistry().getRegion(place.getRegion()).orElse(null);
            if (region == null || place.getAt() == null) return region == null ? null : spotOf(region);
            return new Spot(region.getDimension().toString(), place.getAt().x(), place.getAt().y(), place.getAt().z(), 0);
        }
        return place.getAt() == null ? null : new Spot(place.getDimension().toString(), place.getAt().x(),
                place.getAt().y(), place.getAt().z(), 0);
    }

    private Family<CarpentryRecipe> recipes() {
        var service = mod.getApplicationService();
        return new Family<>("recipe", CarpentryRecipe.class, mod.getRegistry().getAllRecipes(),
                CarpentryRecipe::getId, CarpentryRecipe::setId,
                recipe -> recipe.getName().isBlank() ? output(recipe).getString() : recipe.getName(),
                recipe -> recipe.getName().isBlank() ? output(recipe)
                        : Component.literal(recipe.getName()),
                recipe -> joined(recipe.getOutputCount() == 1 ? null : text("detail.amount", recipe.getOutputCount()),
                        text(recipe.isCraftingTable() ? "detail.crafting_table" : "detail.bench"),
                        ingredients(recipe)),
                recipe -> null, recipe -> null, recipe -> false,
                service::saveRecipe, service::deleteRecipe, id -> {});
    }

    /** What players get, by the name that it carries. */
    private Component output(CarpentryRecipe recipe) {
        ResourceLocation key = ResourceLocation.tryParse(String.valueOf(recipe.getOutputItemId()));
        try {
            return key == null ? item(recipe.getOutputItemId()) : SavedItemData.item(key).map(item -> SavedItemData
                    .stack(server.registryAccess(), item, 1, recipe.getOutputItemData()).getHoverName())
                    .orElseGet(() -> item(recipe.getOutputItemId()));
        } catch (RuntimeException unreadable) {
            return item(recipe.getOutputItemId());
        }
    }

    private static Component ingredients(CarpentryRecipe recipe) {
        MutableComponent names = Component.empty();
        recipe.getGrid().stream().filter(id -> id != null && !id.isBlank()).distinct().forEach(id ->
                names.append(names.getSiblings().isEmpty() ? "" : ", ").append(item(id)));
        return names;
    }

    private static Component item(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id == null ? "" : id);
        return key == null ? Component.literal(String.valueOf(id)) : SavedItemData.item(key)
                .<Component>map(item -> item.getDescription().copy()).orElse(Component.literal(id));
    }

    /**
     * Takes away what a rule put into the world, and its copy of the template, so
     * a deleted spawner leaves nobody behind and a changed one starts over.
     */
    private void forget(NamespacedId copyId, Predicate<StoryNpcEntity> belongs) {
        for (var level : server.getAllLevels()) {
            List<Entity> gone = new ArrayList<>();
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof StoryNpcEntity npc && belongs.test(npc)) gone.add(entity);
            }
            gone.forEach(Entity::discard);
        }
        if (mod.getRegistry().getNpc(copyId).isEmpty()) return;
        var service = mod.getApplicationService();
        service.deleteNpc(new MutationRequest("npc.delete", "system", "npc.delete", copyId,
                service.currentRevision("npc", copyId), UUID.randomUUID()));
    }

    // ---- words ----

    static MutableComponent text(String key, Object... args) {
        return Component.translatable("gui.storynpcs.world." + key, args);
    }

    static Component joined(Component... parts) {
        MutableComponent all = Component.empty();
        List<Component> said = Arrays.stream(parts).filter(Objects::nonNull).toList();
        for (int i = 0; i < said.size(); i++) {
            if (i > 0) all.append(" · ");
            all.append(said.get(i));
        }
        return all;
    }

    private static Component at(Spot spot) {
        if (spot == null) return text("detail.nowhere");
        return joined(WorldNames.dimension(spot.dimension()), Component.literal((int) Math.floor(spot.x()) + " "
                + (int) Math.floor(spot.y()) + " " + (int) Math.floor(spot.z())));
    }

    private Component spawnable(NamespacedId source) {
        NpcDefinition npc = mod.getRegistry().getTemplate(source).map(template -> template.getDefinition())
                .or(() -> mod.getRegistry().getNpc(source)).orElse(null);
        if (npc == null) return text("detail.missing", String.valueOf(source));
        return Component.literal(npc.getDisplay() == null ? WorldNames.readable(source) : npc.getDisplay().getName());
    }

    private static String seconds(int ticks) {
        return BigDecimal.valueOf(ticks / 20.0).stripTrailingZeros().toPlainString();
    }
}

package com.storynpcs.network;

import com.storynpcs.api.event.RemoteAdminAuditEvent;
import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.site.Site;
import com.storynpcs.editor.world.DefinitionForm;
import com.storynpcs.editor.world.EntryIds;
import com.storynpcs.editor.world.PlayerForm;
import com.storynpcs.editor.world.Spot;
import com.storynpcs.editor.world.WorldSection;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.worldevent.EventState;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.item.RegionWandItem;
import com.storynpcs.network.ClientboundWorldListPayload.Row;
import com.storynpcs.network.ServerboundWorldPayload.Action;
import com.storynpcs.permission.ContentCommands;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.actor.NpcRemote;
import com.storynpcs.runtime.worldevent.EventText;
import com.storynpcs.service.AuthorizedActionResult;
import com.storynpcs.service.CanonicalMutationResult;
import com.storynpcs.service.MutationRequest;
import com.storynpcs.service.PlayerProgressionActionRequest;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Function;

/** Answers the StoryNPCs screen: lists what there is, opens it, and does what an operator asks for. */
public final class WorldEditor {

    private static final Logger LOGGER = LoggerFactory.getLogger(WorldEditor.class);
    /** How far around the operator NPCs are listed, in blocks. */
    private static final int NEARBY = 128;
    private static final int STAGE_DISTANCE = 5;
    private static final int OPERATOR = 2;

    /** What came of an action; the id and revision of the entry it was about. */
    private record Outcome(boolean success, Component message, String id, long revision) {
        static Outcome done(Component message) { return new Outcome(true, message, "", 0); }
        static Outcome refused(Component why) { return new Outcome(false, why, "", 0); }
        static Outcome refused(String key, Object... args) { return refused(WorldEntries.text(key, args)); }
    }

    private final ServerPlayer player;
    private final StoryNpcs mod;
    private boolean byItself;
    private final WorldEntries entries;

    private WorldEditor(ServerPlayer player, StoryNpcs mod) {
        this.player = player;
        this.mod = mod;
        this.entries = new WorldEntries(player.level().getServer(), mod);
    }

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(ServerboundWorldPayload.TYPE, ServerboundWorldPayload.STREAM_CODEC,
                (payload, context) -> {
                    if (context.player() instanceof ServerPlayer player) context.enqueueWork(() -> {
                        var answer = answer(player, payload);
                        if (answer != null) PacketDistributor.sendToPlayer(player, answer);
                    });
                });
        registrar.playToClient(ClientboundWorldListPayload.TYPE, ClientboundWorldListPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showWorldList(payload)));
        registrar.playToClient(ClientboundWorldEntryPayload.TYPE, ClientboundWorldEntryPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.openWorldEntry(payload)));
        registrar.playToClient(ClientboundHistoryPayload.TYPE, ClientboundHistoryPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showHistory(payload)));
        registrar.playToClient(ClientboundComparisonPayload.TYPE, ClientboundComparisonPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.showComparison(payload)));
        registrar.playToClient(ClientboundWorldResultPayload.TYPE, ClientboundWorldResultPayload.STREAM_CODEC,
                (payload, context) -> context.enqueueWork(
                        () -> com.storynpcs.client.StoryNpcsClient.handleWorldResult(payload)));
    }

    /** Does what an operator asked for. Null when a list or an editor was the answer. */
    public static ClientboundWorldResultPayload answer(ServerPlayer player, ServerboundWorldPayload payload) {
        StoryNpcs mod = StoryNpcsAccess.mod(player);
        Outcome outcome;
        Right needed = rightFor(payload);
        if (!needed.has(player)) {
            outcome = Outcome.refused("error.permission", needed.nodeName());
        } else if (mod == null || mod.getApplicationService() == null) {
            outcome = Outcome.refused("error.not_running");
        } else {
            try {
                outcome = new WorldEditor(player, mod).run(payload);
            } catch (IllegalArgumentException malformed) {
                // An id or a number that no screen of ours sends.
                outcome = Outcome.refused(Component.literal(String.valueOf(malformed.getMessage())));
            }
        }
        return outcome == null ? null : new ClientboundWorldResultPayload(payload.requestId(), payload.action(),
                outcome.success(), outcome.message(), outcome.id(), outcome.revision());
    }

    /** By what the action does: a client could name any section with it. */
    private static Right rightFor(ServerboundWorldPayload payload) {
        return switch (payload.action()) {
            case LIST, OPEN, CREATE, SAVE, DELETE, GO_THERE -> Right.of(payload.section());
            case BRING, FREEZE, RESET, FOLLOW -> Right.NPCS;
            case PLAY, STOP -> payload.section() == WorldSection.EVENTS ? Right.EVENTS : Right.SCENES;
            case VERSIONS, COMPARE, RESTORE -> Right.ADMIN;
        };
    }

    /** @return null when the answer is a list or an editor that opens */
    private Outcome run(ServerboundWorldPayload payload) {
        WorldSection section = payload.section();
        return switch (payload.action()) {
            case LIST -> {
                PacketDistributor.sendToPlayer(player, new ClientboundWorldListPayload(section, rows(section)));
                yield null;
            }
            case OPEN -> open(section, payload.id());
            case CREATE -> create(section, payload.text(), payload.requestId());
            case SAVE -> save(payload);
            case DELETE -> delete(section, payload.id(), payload.requestId());
            case GO_THERE -> goThere(section, payload.id());
            case BRING, FREEZE, RESET, FOLLOW -> command(payload.action(), payload.id(), payload.text());
            case VERSIONS -> versions(section, payload.id());
            case COMPARE -> compare(payload.id(), Integer.parseInt(payload.text()));
            case RESTORE -> restore(payload.id(), Integer.parseInt(payload.text()));
            case PLAY, STOP -> section == WorldSection.EVENTS
                    ? runEvent(payload.action() == Action.PLAY, NamespacedId.of(payload.id()))
                    : playScene(payload.action() == Action.PLAY, NamespacedId.of(payload.id()));
        };
    }

    // ---- lists ----

    private List<Row> rows(WorldSection section) {
        var registry = mod.getRegistry();
        return switch (section) {
            case NPCS -> npcsNearby();
            case PLAYERS -> players();
            case DIALOGUES -> named(registry.getAllDialogues(), d -> d.getId(), d -> d.getTitle());
            case QUESTS -> named(registry.getAllQuests(), q -> q.getId(), q -> q.getTitle());
            case FACTIONS -> named(registry.getAllFactions(), f -> f.getId(), f -> f.getName());
            case HISTORY -> new WorldHistory(player.level().getServer(), mod).rows();
            default -> entries.of(section).rows();
        };
    }

    private static <T> List<Row> named(Iterable<T> all, Function<T, NamespacedId> id, Function<T, String> name) {
        List<Row> rows = new ArrayList<>();
        for (T one : all) {
            String called = name.apply(one);
            rows.add(new Row(id.apply(one).toString(), Component.literal(called == null || called.isBlank()
                    ? WorldNames.readable(id.apply(one)) : called), Component.literal(id.apply(one).toString()), false));
        }
        rows.sort(Comparator.comparing(row -> row.label().getString(), String.CASE_INSENSITIVE_ORDER));
        return rows;
    }

    private List<Row> npcsNearby() {
        List<StoryNpcEntity> near = new ArrayList<>();
        player.level().getEntities(EntityTypeTest.forClass(StoryNpcEntity.class),
                npc -> npc.distanceToSqr(player) <= NEARBY * NEARBY, near);
        near.sort(Comparator.comparingDouble(npc -> npc.distanceToSqr(player)));
        Map<UUID, UUID> links = mod.getLinkedNpcRuntime().links();
        return near.stream().map(npc -> {
            UUID leader = links.get(npc.getUUID());
            return new Row(npc.getUUID().toString(), nameOf(npc), WorldEntries.joined(
                    WorldEntries.text("detail.distance", Math.round(npc.distanceTo(player))),
                    npc.isNoAi() ? WorldEntries.text("detail.frozen") : null,
                    leader == null ? null : WorldEntries.text("detail.follows",
                            player.level().getEntity(leader) instanceof StoryNpcEntity other
                                    ? nameOf(other) : WorldEntries.text("detail.far_away")),
                    npc.getDefinition().isPresent() ? null : WorldEntries.text("detail.no_definition")),
                    npc.isNoAi());
        }).toList();
    }

    private static Component nameOf(StoryNpcEntity npc) {
        return npc.getDefinition().filter(found -> found.getDisplay() != null)
                .map(found -> (Component) Component.literal(found.getDisplay().getName()))
                .orElse(Component.literal(String.valueOf(npc.getDefinitionId())));
    }

    /** Who is online first, then everybody else with a record in this world. */
    private List<Row> players() {
        List<Row> rows = new ArrayList<>();
        Set<UUID> known;
        try {
            known = mod.getProgressionRepository().knownPlayers();
        } catch (IOException unreadable) {
            LOGGER.warn("Player records cannot be listed: {}", unreadable.getMessage());
            known = new HashSet<>();
        }
        for (ServerPlayer online : player.level().getServer().getPlayerList().getPlayers()) {
            known.remove(online.getUUID());
            rows.add(new Row(online.getUUID().toString(), Component.literal(online.getScoreboardName()),
                    WorldEntries.text("detail.online"), true));
        }
        rows.sort(Comparator.comparing(row -> row.label().getString(), String.CASE_INSENSITIVE_ORDER));
        known.stream().map(id -> new Row(id.toString(), Component.literal(playerName(id)),
                        WorldEntries.text("detail.offline"), false))
                .sorted(Comparator.comparing(row -> row.label().getString(), String.CASE_INSENSITIVE_ORDER))
                .forEach(rows::add);
        return rows;
    }

    private String playerName(UUID id) {
        var online = player.level().getServer().getPlayerList().getPlayer(id);
        if (online != null) return online.getScoreboardName();
        return player.level().getServer().services().nameToIdCache().get(id).map(NameAndId::name).orElse(id.toString());
    }

    // ---- open, save, delete ----

    private Outcome open(WorldSection section, String id) {
        switch (section) {
            case NPCS -> {
                StoryNpcEntity npc = npc(id);
                if (npc == null) return Outcome.refused("error.npc_gone");
                if (npc.getDefinition().isEmpty()) return Outcome.refused("detail.no_definition");
                EditorOpener.openNpc(player, mod, npc.getDefinition().get(), false);
            }
            case PLAYERS -> {
                UUID subject = UUID.fromString(id);
                var seen = mod.getApplicationService().adminViewPlayerData(request("playerdata.read", subject, UUID.randomUUID()));
                unloadIfAway(subject);
                if (!seen.authorization().applied()) return refusal(seen.authorization());
                send(section, id, playerName(subject), PlayerForm.write(seen.record()), 0);
            }
            case DIALOGUES -> {
                var dialogue = mod.getRegistry().getDialogue(NamespacedId.of(id));
                if (dialogue.isEmpty()) return Outcome.refused("error.gone");
                EditorOpener.openDialogue(player, mod, dialogue.get());
            }
            case QUESTS -> EditorOpener.openQuests(player, mod, NamespacedId.of(id));
            case FACTIONS -> EditorOpener.openFactions(player, mod, NamespacedId.of(id));
            case HISTORY -> { return versionsOf(id); }
            default -> {
                NamespacedId target = NamespacedId.of(id);
                var entry = entries.of(section).find(target);
                if (entry.isEmpty()) return Outcome.refused("error.gone");
                send(section, id, "", DefinitionForm.write(entry.get()),
                        mod.getApplicationService().currentRevision(entries.of(section).kind(), target));
            }
        }
        return null;
    }

    private void send(WorldSection section, String id, String name, String json, long revision) {
        PacketDistributor.sendToPlayer(player, new ClientboundWorldEntryPayload(
                section, id, name, json, revision, EditorOpener.catalogJson(player, mod), byItself));
    }

    /** Opens a new entry; only what has an editor of its own is made right away. */
    private Outcome create(WorldSection section, String name, UUID requestId) {
        var service = mod.getApplicationService();
        var registry = mod.getRegistry();
        switch (section) {
            case NPCS -> EditorOpener.createNpc(player, mod, player.position());
            case DIALOGUES -> {
                NamespacedId id = EntryIds.forName("", "conversation", taken -> registry.getDialogue(taken).isPresent());
                var result = service.createDialogue(creation("dialogue", id, requestId), name);
                if (!result.applied()) return refusal(result);
                EditorOpener.openDialogue(player, mod, registry.getDialogue(id).orElseThrow());
            }
            case QUESTS -> {
                NamespacedId id = EntryIds.forName("", "quest", taken -> registry.getQuest(taken).isPresent());
                var result = service.createQuest(creation("quest", id, requestId), name);
                if (!result.applied()) return refusal(result);
                EditorOpener.openQuests(player, mod, id);
            }
            case FACTIONS -> {
                NamespacedId id = EntryIds.forName("", "faction", taken -> registry.getFaction(taken).isPresent());
                var result = service.createFaction(creation("faction", id, requestId), name);
                if (!result.applied()) return refusal(result);
                EditorOpener.openFactions(player, mod, id);
            }
            case PLAYERS, HISTORY -> throw new IllegalArgumentException("cannot be made: " + section);
            case REGIONS -> openNewRegion();
            case SITES -> openNewSite();
            default -> send(section, "", "", "", 0);
        }
        return null;
    }

    /** A new region starts with what is marked with the wand. */
    public static void openNewRegion(ServerPlayer player, StoryNpcs mod) { byItself(player, mod).openNewRegion(); }

    public static void openRegion(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        byItself(player, mod).open(WorldSection.REGIONS, id.toString());
    }

    /** @param id null for a new one */
    public static void openTitle(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        WorldEditor editor = byItself(player, mod);
        if (id == null) editor.send(WorldSection.TITLES, "", "", "", 0);
        else editor.open(WorldSection.TITLES, id.toString());
    }

    /** @param id null for a new one */
    public static void openCheck(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        WorldEditor editor = byItself(player, mod);
        if (id == null) editor.send(WorldSection.CHECKS, "", "", "", 0);
        else editor.open(WorldSection.CHECKS, id.toString());
    }

    /** @param id null for a new one */
    public static void openEvent(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        WorldEditor editor = byItself(player, mod);
        if (id == null) editor.send(WorldSection.EVENTS, "", "", "", 0);
        else editor.open(WorldSection.EVENTS, id.toString());
    }

    /** @param id null for a new one */
    public static void openSite(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        WorldEditor editor = byItself(player, mod);
        if (id == null) editor.openNewSite();
        else editor.open(WorldSection.SITES, id.toString());
    }

    /** @param id null for a new one */
    public static void openDungeon(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        WorldEditor editor = byItself(player, mod);
        if (id == null) editor.send(WorldSection.DUNGEONS, "", "", "", 0);
        else editor.open(WorldSection.DUNGEONS, id.toString());
    }

    /** @param id null for a new one */
    public static void openBoard(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        WorldEditor editor = byItself(player, mod);
        if (id == null) editor.send(WorldSection.BOARDS, "", "", "", 0);
        else editor.open(WorldSection.BOARDS, id.toString());
    }

    /** For commands: the form opens without the StoryNPCs screen behind it. */
    private static WorldEditor byItself(ServerPlayer player, StoryNpcs mod) {
        WorldEditor editor = new WorldEditor(player, mod);
        editor.byItself = true;
        return editor;
    }

    /** Brings the player there; false when it is nowhere. */
    public static boolean goToRegion(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        return new WorldEditor(player, mod).goThere(WorldSection.REGIONS, id.toString()).success();
    }

    /** Brings the player there; false when its dimension is missing. */
    public static boolean goToSite(ServerPlayer player, StoryNpcs mod, NamespacedId id) {
        return new WorldEditor(player, mod).goThere(WorldSection.SITES, id.toString()).success();
    }

    /** It starts with what is marked with the wand, or around the player. */
    private void openNewSite() {
        send(WorldSection.SITES, "", "", com.storynpcs.command.SiteCommands.marked(player).map(DefinitionForm::write).orElse(""), 0);
    }

    private void openNewRegion() {
        var mark = RegionWandItem.mark(RegionWandItem.held(player)).orElse(null);
        if (mark == null || mark.second() == null) {
            send(WorldSection.REGIONS, "", "", "", 0);
            return;
        }
        Region region = new Region();
        region.setDimension(NamespacedId.of(mark.dimension()));
        region.setAreas(List.of(mark.area().orElseThrow()));
        send(WorldSection.REGIONS, "", "", DefinitionForm.write(region), 0);
    }

    private MutationRequest creation(String kind, NamespacedId id, UUID requestId) {
        return new MutationRequest(kind + ".create", "player:" + player.getUUID(), kind + ".mutate", id,
                mod.getApplicationService().currentRevision(kind, id), requestId, OPERATOR);
    }

    private Outcome save(ServerboundWorldPayload payload) {
        if (payload.section() == WorldSection.PLAYERS) return savePlayer(payload);
        var registry = mod.getRegistry();
        boolean addsCommands = switch (payload.section()) {
            case SCENES -> adds(payload, SceneDefinition.class, registry::getScene, ContentCommands::addsAny);
            case EVENTS -> adds(payload, WorldEvent.class, registry::getEvent, ContentCommands::addsAny);
            case BOARDS -> adds(payload, QuestBoard.class, registry::getBoard, ContentCommands::addsAny);
            case DUNGEONS -> adds(payload, Dungeon.class, registry::getDungeon, ContentCommands::addsAny);
            default -> false;
        };
        if (addsCommands && !Right.ADMIN.has(player)) return Outcome.refused("error.permission", Right.ADMIN.nodeName());
        var family = entries.of(payload.section());
        var saved = family.save(mod, player.getUUID(), payload.id(), payload.text(), payload.revision(),
                payload.requestId()).orElse(null);
        if (saved == null) return Outcome.refused("error.unreadable");
        if (!saved.result().applied()) {
            return new Outcome(false, refusal(saved.result()).message(), payload.id(), saved.result().revision());
        }
        boolean isMarked = payload.section() == WorldSection.REGIONS || payload.section() == WorldSection.SITES;
        if (isMarked && payload.id().isEmpty()) RegionWandItem.done(player);
        if (payload.section() == WorldSection.SITES) com.storynpcs.command.SiteCommands.offer(player, mod, saved.id());
        if (payload.section() == WorldSection.DUNGEONS) mod.getDungeons().workshop().buildFirst(saved.id());
        return new Outcome(true, WorldEntries.text("done.saved"), saved.id().toString(), saved.result().revision());
    }

    /** Whether an entry has commands that it did not have before. */
    private static <T> boolean adds(ServerboundWorldPayload payload, Class<T> type,
                                    Function<NamespacedId, Optional<T>> find, BiPredicate<T, T> addsAny) {
        T before = payload.id().isEmpty() ? null : find.apply(NamespacedId.of(payload.id())).orElse(null);
        return DefinitionForm.read(type, payload.text()).filter(after -> addsAny.test(before, after)).isPresent();
    }

    private Outcome savePlayer(ServerboundWorldPayload payload) {
        UUID subject = UUID.fromString(payload.id());
        var changes = PlayerForm.readChanges(payload.text()).orElse(null);
        if (changes == null) return Outcome.refused("error.unreadable");
        var result = mod.getApplicationService().adminEditPlayerData(
                request("playerdata.edit", subject, payload.requestId()), changes);
        unloadIfAway(subject);
        if (!result.applied()) return refusal(result);
        return new Outcome(true, WorldEntries.text("done.saved"), payload.id(), 0);
    }

    private Outcome delete(WorldSection section, String id, UUID requestId) {
        switch (section) {
            case NPCS -> {
                StoryNpcEntity npc = npc(id);
                if (npc == null) return Outcome.refused("error.npc_gone");
                Component name = nameOf(npc);
                npc.discard();
                audit("remote.delete", npc, "discarded");
                return Outcome.done(WorldEntries.text("done.removed", name));
            }
            case PLAYERS -> {
                UUID subject = UUID.fromString(id);
                var result = mod.getApplicationService().adminClearPlayerData(
                        request("playerdata.clear", subject, requestId));
                return result.applied() ? Outcome.done(WorldEntries.text("done.cleared", playerName(subject)))
                        : refusal(result);
            }
            case DIALOGUES, QUESTS, FACTIONS, HISTORY -> throw new IllegalArgumentException("deleted in their own editor");
            default -> {
                var result = entries.of(section).delete(mod, player.getUUID(), NamespacedId.of(id), requestId);
                if (!result.applied()) return refusal(result);
                if (section == WorldSection.DUNGEONS) mod.getDungeons().forget(player.level().getServer(), NamespacedId.of(id));
                return Outcome.done(WorldEntries.text("done.deleted"));
            }
        }
    }

    private PlayerProgressionActionRequest request(String operation, UUID subject, UUID requestId) {
        return new PlayerProgressionActionRequest(operation, "command", player.getUUID(), subject, requestId, OPERATOR);
    }

    /** Records of players who are away do not stay in memory after an operator looked at them. */
    private void unloadIfAway(UUID subject) {
        if (player.level().getServer().getPlayerList().getPlayer(subject) == null) mod.getProgressionRepository().unload(subject);
    }

    private static Outcome refusal(CanonicalMutationResult result) {
        var errors = result.diagnostics().getErrors();
        return errors.stream().anyMatch(error -> "STALE_REVISION".equals(error.code()))
                ? Outcome.refused("error.changed_meanwhile")
                : Outcome.refused(Component.literal(errors.isEmpty() ? result.formatReport(1) : errors.get(0).message()));
    }

    private static Outcome refusal(AuthorizedActionResult result) {
        return Outcome.refused(Component.literal(String.valueOf(result.decision().message())));
    }

    // ---- earlier versions ----

    private Outcome versions(WorldSection section, String id) {
        NamespacedId target;
        if (section == WorldSection.NPCS) {
            StoryNpcEntity npc = npc(id);
            if (npc == null) return Outcome.refused("error.npc_gone");
            // Also of an NPC whose file is gone: that is the one to bring back.
            if (npc.getDefinitionId().isEmpty()) return Outcome.refused("detail.no_definition");
            target = NamespacedId.of(npc.getDefinitionId());
        } else {
            target = NamespacedId.of(id);
        }
        var file = new WorldHistory(player.level().getServer(), mod).fileOf(WorldHistory.typeOf(section), target);
        return file.isEmpty() ? Outcome.refused("history.none") : versionsOf(file.get());
    }

    private Outcome versionsOf(String file) {
        var history = new WorldHistory(player.level().getServer(), mod);
        var entry = history.entry(file);
        if (entry.isEmpty()) return Outcome.refused("history.none");
        if (player.connection.hasChannel(ClientboundHistoryPayload.TYPE)) {
            PacketDistributor.sendToPlayer(player, history.versions(entry.get()));
        }
        return null;
    }

    private Outcome compare(String file, int number) {
        try {
            var found = new WorldHistory(player.level().getServer(), mod).compare(file, number);
            PacketDistributor.sendToPlayer(player, new ClientboundComparisonPayload(
                    file, number, found.difference(), found.lines(), found.problem()));
            return null;
        } catch (IOException gone) {
            return Outcome.refused("history.gone");
        }
    }

    private Outcome restore(String file, int number) {
        var result = new WorldHistory(player.level().getServer(), mod)
                .restore(file, number, "player:" + player.getUUID(), OPERATOR);
        if (result.success()) versionsOf(file);
        return new Outcome(result.success(), result.message(), file, 0);
    }

    // ---- NPCs, places and scenes in the world ----

    private StoryNpcEntity npc(String id) {
        return player.level().getEntity(UUID.fromString(id)) instanceof StoryNpcEntity npc ? npc : null;
    }

    private Outcome goThere(WorldSection section, String id) {
        if (section == WorldSection.NPCS) {
            StoryNpcEntity npc = npc(id);
            if (npc == null) return Outcome.refused("error.npc_gone");
            player.teleportTo(player.level(), npc.getX(), npc.getY(), npc.getZ(), Set.of(), player.getYRot(), player.getXRot(),
                    true);
            return Outcome.done(WorldEntries.text("done.arrived", nameOf(npc)));
        }
        if (section == WorldSection.DUNGEONS) {
            Dungeon dungeon = mod.getRegistry().getDungeon(NamespacedId.of(id)).orElse(null);
            if (dungeon == null) return Outcome.refused("error.gone");
            return mod.getDungeons().workshop().visit(player, dungeon).map(Outcome::refused)
                    .orElseGet(() -> Outcome.done(WorldEntries.text("done.to_building", dungeon.getName())));
        }
        return goTo(entries.of(section), NamespacedId.of(id));
    }

    private <T> Outcome goTo(WorldEntries.Family<T> family, NamespacedId id) {
        T entry = family.find(id).orElse(null);
        if (entry == null) return Outcome.refused("error.gone");
        Spot spot = family.spot().apply(entry);
        if (spot == null) return Outcome.refused("detail.nowhere");
        for (ServerLevel level : player.level().getServer().getAllLevels()) {
            if (level.dimension().identifier().toString().equals(spot.dimension())) {
                if (entry instanceof Region region) spot = WorldEntries.standingSpot(level, region);
                if (entry instanceof Site site) spot = WorldEntries.standingSpot(level, site.getArea());
                if (entry instanceof WorldEvent event) spot = entries.standingSpot(level, event, spot);
                player.teleportTo(level, spot.x(), spot.y(), spot.z(), Set.of(), spot.yaw(), player.getXRot(), true);
                return Outcome.done(WorldEntries.text("done.arrived", family.label().apply(entry)));
            }
        }
        return Outcome.refused("error.no_dimension", spot.dimension());
    }

    private Outcome command(Action action, String id, String text) {
        StoryNpcEntity npc = npc(id);
        if (npc == null) return Outcome.refused("error.npc_gone");
        Component name = nameOf(npc);
        switch (action) {
            case BRING -> {
                npc.teleportTo(player.getX(), player.getY(), player.getZ());
                audit("remote.tp", npc, "teleported to operator");
                return Outcome.done(WorldEntries.text("done.brought", name));
            }
            case FREEZE -> {
                boolean freeze = !npc.isNoAi();
                npc.setNoAi(freeze);
                audit("remote.freeze", npc, freeze ? "frozen" : "unfrozen");
                return Outcome.done(WorldEntries.text(freeze ? "done.frozen" : "done.let_go", name));
            }
            case RESET -> {
                StoryNpcEntity fresh = NpcRemote.reset(mod, npc);
                if (fresh == null) return Outcome.refused("error.not_reset", name);
                audit("remote.reset", fresh, "respawned at start");
                return Outcome.done(WorldEntries.text("done.reset", name));
            }
            default -> { return follow(npc, text, name); }
        }
    }

    private Outcome follow(StoryNpcEntity npc, String leaderId, Component name) {
        if (leaderId.isEmpty()) {
            mod.getLinkedNpcRuntime().unlink(npc.getUUID());
            return Outcome.done(WorldEntries.text("done.follows_nobody", name));
        }
        StoryNpcEntity leader = npc(leaderId);
        if (leader == null) return Outcome.refused("error.npc_gone");
        var refused = NpcRemote.follow(mod, npc.getUUID(), leader.getUUID());
        if (refused != null) return Outcome.refused("error.follow_circle", nameOf(leader), name);
        return Outcome.done(WorldEntries.text("done.follows", name, nameOf(leader)));
    }

    private void audit(String operation, StoryNpcEntity npc, String outcome) {
        mod.getEventPublisher().publish(new RemoteAdminAuditEvent(operation, player.getUUID(),
                npc.getDefinitionId() + "@" + npc.blockPosition().toShortString(), outcome));
    }

    /** A free spot in front of the operator, so the NPCs of a scene do not appear on top of them. */
    private BlockPos stage() {
        for (int away = STAGE_DISTANCE; away > 0; away--) {
            BlockPos spot = player.blockPosition().relative(player.getDirection(), away);
            boolean free = player.level().getBlockState(spot).getCollisionShape(player.level(), spot).isEmpty()
                    && !player.level().getBlockState(spot.below()).getCollisionShape(player.level(), spot.below()).isEmpty();
            if (free) return spot;
        }
        return player.blockPosition();
    }

    private Outcome runEvent(boolean start, NamespacedId id) {
        var events = mod.getWorldEvents();
        WorldEvent event = mod.getRegistry().getEvent(id).orElse(null);
        if (event == null) return Outcome.refused("error.gone");
        if (!start) {
            boolean ended = events.end(player.level().getServer(), id, EventState.Result.NONE)
                    || events.free(player.level().getServer(), id);
            return ended ? Outcome.done(WorldEntries.text("done.event_stopped"))
                    : Outcome.refused("error.event_not_running");
        }
        var attempt = events.start(player.level().getServer(), id);
        return attempt.isStarted() ? Outcome.done(WorldEntries.text("done.event_started"))
                : Outcome.refused(EventText.refusal(event, attempt));
    }

    private Outcome playScene(boolean play, NamespacedId id) {
        var runtime = mod.getSceneRuntime();
        if (!play) {
            return runtime.cancel(id, "cancelled by " + player.getScoreboardName())
                    ? Outcome.done(WorldEntries.text("done.stopped")) : Outcome.refused("error.not_playing");
        }
        var scene = mod.getRegistry().getScene(id).orElse(null);
        if (scene == null) return Outcome.refused("error.gone");
        // Playing it again starts from the beginning, with everybody as they were.
        runtime.cancel(id, "played again by " + player.getScoreboardName());
        runtime.reset(scene, player.level().getServer());
        runtime.dismiss(id, player.level().getServer());
        var result = runtime.start(scene, player.level(), stage(),
                player.level().getGameTime(), player, null);
        return switch (result.outcome()) {
            case STARTED -> Outcome.done(WorldEntries.text("done.playing"));
            case ALREADY_RUNNING -> Outcome.refused("error.already_playing");
            case NOBODY_THERE -> Outcome.refused("error.nobody_there");
            case MISSING_TEMPLATE -> Outcome.refused("detail.missing", String.valueOf(result.missingTemplate()));
            case OVER_BUDGET, SPAWN_FAILED -> Outcome.refused("error.scene_failed");
        };
    }
}

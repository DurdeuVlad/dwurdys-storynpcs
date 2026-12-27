package com.storynpcs.dungeon;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonBook;
import com.storynpcs.domain.dungeon.DungeonDifficulty;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.panel.PlayerPanels.DungeonRow;
import com.storynpcs.domain.panel.PlayerPanels.QuestDetails;
import com.storynpcs.domain.panel.PlayerPanels.QuestLine;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.worldevent.EventSquad;
import com.storynpcs.item.Payment;
import com.storynpcs.network.ClientboundDungeonPayload;
import com.storynpcs.network.ServerboundDungeonPayload.Action;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.ConditionHints;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.runtime.quest.QuestText;
import com.storynpcs.runtime.worldevent.EventForce;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** The window of a dungeon: what it shows, who may go in, and what its buttons do. */
final class Entrance {

    static final String RANDOM = "random";
    private static final String KEY = RunScreen.KEY;
    /** Somebody who walked away from whoever opened it has to come back. */
    private static final double REACH = 16;

    /** @param at null for the journal, which works everywhere */
    private record Opened(String dungeon, @Nullable ResourceKey<Level> level, @Nullable Vec3 at) {}

    private final StoryNpcs mod;
    private final Dungeons dungeons;
    private final Map<UUID, Opened> opened = new HashMap<>();
    /** Windows that are on a screen right now and want to know what changes. */
    private final Map<UUID, String> watching = new HashMap<>();

    Entrance(StoryNpcs mod, Dungeons dungeons) {
        this.mod = mod;
        this.dungeons = dungeons;
    }

    void clear() {
        opened.clear();
        watching.clear();
    }

    void forget(UUID player) {
        opened.remove(player);
        watching.remove(player);
    }

    // ---- who may go in ----

    /** Whether anybody can go into a dungeon at all. */
    boolean isOpen(Dungeon dungeon) { return closed(dungeon).isEmpty(); }

    /** Why nobody can go in. */
    Optional<Component> closed(Dungeon dungeon) {
        if (!ServerSettings.DUNGEONS_ENABLED.get()) return Optional.of(text("off"));
        Dungeon file = mod.getRegistry().getDungeon(dungeon.getId()).orElse(null);
        if (file == null) return Optional.of(text("gone"));
        if (!file.isEnabled()) return Optional.of(text("closed", file.getName()));
        return problem(file);
    }

    /** What its owner still has to do before anybody can play it. */
    Optional<Component> problem(Dungeon file) {
        if (!dungeons.hasBuilding(file.getId()) || file.getArrival() == null) {
            return Optional.of(text("not_built", file.getName()));
        }
        var level = dungeons.level(file);
        if (level == null) return Optional.of(text("no_dimension"));
        for (DungeonRoom room : file.getRooms()) {
            for (EventSquad squad : room.getEnemies()) {
                if (!EventForce.isKnown(mod, squad.getId())) {
                    return Optional.of(text("unknown_enemy", file.getName(), squad.getId().toString()));
                }
                if (level.getDifficulty() == Difficulty.PEACEFUL && EventForce.isMonster(mod, squad.getId())) {
                    return Optional.of(text("peaceful"));
                }
            }
        }
        return Optional.empty();
    }

    /** Why one player can't go in at this difficulty. @param starts whether they pay at once */
    Optional<Component> problem(ServerPlayer player, Dungeon dungeon, int difficulty, boolean starts) {
        if (dungeons.runOf(player.getUUID()) != null) return Optional.of(text("in_another"));
        if (!player.isAlive() || player.isSpectator()) return Optional.of(text("not_now"));
        Optional<Component> unmet = unmet(player, dungeon.getConditions());
        if (unmet.isPresent()) return unmet;
        Optional<Component> closed = closed(player, dungeon, difficulty);
        if (closed.isPresent()) return closed;
        if (!dungeon.isPlayWithoutChests() && dungeons.book(player, dungeon).chestsLeft() == 0) {
            return Optional.of(text("no_chests_left"));
        }
        if (starts && dungeon.getPrice() > 0) {
            return Payment.missing(player, dungeon.getPriceItem(), dungeon.getPrice()).map(Component.class::cast);
        }
        return Optional.empty();
    }

    private Optional<Component> closed(ServerPlayer player, Dungeon dungeon, int number) {
        if (number < 0 || number >= dungeon.getDifficulties().size()) return Optional.of(text("no_difficulty"));
        if (!dungeons.book(player, dungeon).isOpen(number)) {
            return Optional.of(text("first_finish", dungeon.getDifficulties().get(number - 1).shownName()));
        }
        return unmet(player, dungeon.getDifficulties().get(number).getConditions());
    }

    private Optional<Component> unmet(ServerPlayer player, List<DialogueCondition> conditions) {
        for (DialogueCondition condition : conditions) {
            if (mod.getApplicationService().meetsConditions(player.getUUID(), List.of(condition))) continue;
            return Optional.of(ConditionHints.of(mod, condition).orElseGet(() -> text("not_for_you")));
        }
        return Optional.empty();
    }

    private static Component text(String key, Object... args) { return PlayerText.of(KEY + key, args); }

    // ---- looking ----

    /**
     * @param target an id or {@code random}
     * @param tied   whether the player has to stay near, as for an NPC who opened it
     * @return whether the player sees the window now; otherwise they are told why not
     */
    boolean open(ServerPlayer player, String target, boolean tied) {
        String id = target.trim();
        boolean random = id.equals(RANDOM);
        if (random && !(ServerSettings.DUNGEONS_RANDOM.get() && ServerSettings.DUNGEONS_ENABLED.get())) return refuse(player, text("off"));
        if (!random && dungeon(id) == null) return refuse(player, text("gone"));
        opened.put(player.getUUID(), new Opened(id, tied ? player.level().dimension() : null, tied ? player.position() : null));
        watching.put(player.getUUID(), id);
        send(player, id, true);
        return true;
    }

    private @Nullable Dungeon dungeon(String id) {
        return NamespacedId.parse(id).flatMap(mod.getRegistry()::getDungeon).orElse(null);
    }

    /** Once a second: whoever looks at the window sees what the others say. */
    void tick(net.minecraft.server.MinecraftServer server) {
        for (var one : List.copyOf(watching.entrySet())) {
            ServerPlayer player = server.getPlayerList().getPlayer(one.getKey());
            if (player == null) watching.remove(one.getKey());
            else send(player, one.getValue(), false);
        }
    }

    private void send(ServerPlayer player, String id, boolean opens) {
        DungeonView view = view(player, id);
        if (view == null || player.connection == null) return;
        var payload = new ClientboundDungeonPayload(view, opens);
        if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
    }

    @Nullable DungeonView view(ServerPlayer player, String id) {
        Lineup.Group group = dungeons.lineup().of(player.getUUID()).orElse(null);
        boolean random = id.equals(RANDOM);
        Dungeon dungeon = random ? null : dungeon(id);
        if (!random && dungeon == null) return null;
        var state = DungeonView.State.FREE;
        Component news = Component.empty();
        DungeonRun run = dungeons.runOf(player.getUUID());
        if (run != null) {
            boolean inside = run.isHere(player);
            state = run.isGoing() && !inside ? DungeonView.State.RETURN : DungeonView.State.WAITING;
            news = run.phase() == DungeonRun.Phase.BUILDING ? text("news.building", run.percent())
                    : inside ? text("news.inside", run.file.getName()) : text("news.return", run.file.getName());
        } else if (group != null) {
            switch (group.step) {
                case WAITING -> {
                    state = DungeonView.State.WAITING;
                    news = text("news.line", dungeons.lineup().placeOf(group));
                }
                case ASKING, CALLED -> {
                    boolean said = group.ready.contains(player.getUUID());
                    state = said ? DungeonView.State.ASKING : DungeonView.State.ASKED;
                    int left = Math.max(0, group.until - player.level().getServer().getTickCount()) / 20;
                    news = said ? text("news.asking", left)
                            : text(group.step == Lineup.Step.CALLED ? "news.your_turn" : "news.asked", left);
                }
            }
        } else if (dungeon != null) {
            Optional<Component> closed = closed(dungeon).or(() -> unmet(player, dungeon.getConditions()));
            if (closed.isPresent()) {
                state = DungeonView.State.CLOSED;
                news = closed.get();
            }
        } else if (choices(player, List.of()).isEmpty()) {
            state = DungeonView.State.CLOSED;
            news = text("no_random");
        }
        List<DungeonView.Person> people = people(player, group, run, dungeon);
        if (random) return randomView(player, state, news, people);
        DungeonBook book = dungeons.book(player, dungeon);
        return new DungeonView(id, dungeon.getName(), dungeon.getAbout(), dungeon.getMinPlayers(), dungeon.getMaxPlayers(),
                dungeon.getPrice() == 0 ? ItemStack.EMPTY : Payment.stack(player.registryAccess(),
                        ItemKind.orEmerald(dungeon.getPriceItem()), dungeon.getPrice()).orElse(ItemStack.EMPTY),
                book.chestsLeft(), untilReset(dungeon), promised(dungeon.getRewards()),
                difficulties(player, dungeon, book), state, news, people);
    }

    private static int untilReset(Dungeon dungeon) {
        return (int) Math.max(1, Duration.between(Instant.now(), Dungeons.period(dungeon.getReset()).end()).toSeconds());
    }

    private List<Component> promised(List<QuestReward> rewards) {
        return QuestText.promised(rewards, mod.getRegistry(), mod.getIntegrations());
    }

    private DungeonView randomView(ServerPlayer player, DungeonView.State state, Component news, List<DungeonView.Person> people) {
        boolean bonus = dungeons.hasRandomBonus(player);
        List<Component> rewards = new ArrayList<>();
        List<Component> names = new ArrayList<>();
        for (Dungeon one : mod.getRegistry().getAllDungeons()) {
            if (!one.isInRandom() || !isOpen(one)) continue;
            names.add(Component.literal(one.getName()));
            if (!bonus) continue;
            for (Component reward : promised(one.getRandomRewards())) {
                rewards.add(Component.literal(one.getName() + ": ").append(reward));
            }
        }
        var any = new DungeonView.Difficulty("", PlayerText.of(KEY + "any").getString(), names, Component.empty(), 0, 0, List.of());
        return new DungeonView(RANDOM, "", "", 1, 0, ItemStack.EMPTY, bonus ? 1 : 0,
                (int) Math.max(1, Duration.between(Instant.now(), Dungeons.period(com.storynpcs.domain.board.BoardReset.DAILY).end())
                        .toSeconds()), rewards, List.of(any), state, news, people);
    }

    private List<DungeonView.Difficulty> difficulties(ServerPlayer player, Dungeon dungeon, DungeonBook book) {
        List<DungeonView.Difficulty> all = new ArrayList<>();
        for (int i = 0; i < dungeon.getDifficulties().size(); i++) {
            DungeonDifficulty one = dungeon.getDifficulties().get(i);
            all.add(new DungeonView.Difficulty(one.getKey(), one.shownName(), facts(one),
                    closed(player, dungeon, i).orElse(Component.empty()), book.times(one.getKey()), book.best(one.getKey()),
                    promised(one.getRewards())));
        }
        return all;
    }

    private static List<Component> facts(DungeonDifficulty one) {
        List<Component> facts = new ArrayList<>();
        if (one.getLevel() > 0) facts.add(text("fact.level", one.getLevel()));
        if (one.getMinutes() > 0) facts.add(text("fact.minutes", one.getMinutes()));
        if (one.getLives() > 0) facts.add(text("fact.lives", one.getLives()));
        if (one.getHealthPercent() != 100) facts.add(text("fact.health", one.getHealthPercent()));
        if (one.getDamagePercent() != 100) facts.add(text("fact.damage", one.getDamagePercent()));
        if (one.getCountPercent() != 100) facts.add(text("fact.count", one.getCountPercent()));
        return facts;
    }

    private List<DungeonView.Person> people(ServerPlayer player, @Nullable Lineup.Group group, @Nullable DungeonRun run,
                                            @Nullable Dungeon dungeon) {
        List<DungeonView.Person> people = new ArrayList<>();
        if (run != null || group != null) {
            for (UUID one : run != null ? run.members : group.people) {
                ServerPlayer member = player.level().getServer().getPlayerList().getPlayer(one);
                if (member != null) people.add(new DungeonView.Person(member.getDisplayName(), run != null
                        || group.ready.contains(one) || group.step == Lineup.Step.WAITING
                        ? DungeonView.Answer.YES : DungeonView.Answer.NONE));
            }
            return people;
        }
        people.add(new DungeonView.Person(player.getDisplayName(), DungeonView.Answer.YES));
        for (ServerPlayer member : mod.getParties().othersOnline(player)) {
            boolean can = dungeon == null || problem(member, dungeon, 0, true).isEmpty();
            people.add(new DungeonView.Person(member.getDisplayName(), can ? DungeonView.Answer.NONE : DungeonView.Answer.CANNOT));
        }
        return people;
    }

    // ---- the journal ----

    List<DungeonRow> journal(ServerPlayer player) {
        boolean anywhere = ServerSettings.DUNGEONS_OPEN_ANYWHERE.get() || Right.DUNGEONS.has(player);
        List<DungeonRow> rows = new ArrayList<>();
        mod.getRegistry().getAllDungeons().stream().filter(this::isOpen)
                .sorted(Comparator.comparing(Dungeon::getName, String.CASE_INSENSITIVE_ORDER))
                .forEach(dungeon -> rows.add(row(player, dungeon, anywhere)));
        if (anywhere && ServerSettings.DUNGEONS_RANDOM.get() && rows.size() > 1) {
            rows.addFirst(new DungeonRow(RANDOM, text("any").getString(), 0, 0, true,
                    new QuestDetails(text("random_about").getString(), List.of(), List.of(), null)));
        }
        return rows;
    }

    private DungeonRow row(ServerPlayer player, Dungeon dungeon, boolean anywhere) {
        DungeonBook book = dungeons.book(player, dungeon);
        List<QuestLine> lines = new ArrayList<>();
        int best = 0;
        for (DungeonDifficulty one : dungeon.getDifficulties()) {
            int time = book.best(one.getKey());
            if (time > 0 && (best == 0 || time < best)) best = time;
            Component line = time == 0 ? text("journal.not_yet", one.shownName())
                    : text("journal.finished", one.shownName(), book.times(one.getKey()), RunScreen.clock(time));
            lines.add(new QuestLine(json(player, line), time > 0 ? 1 : 0, 1));
        }
        return new DungeonRow(dungeon.getId().toString(), dungeon.getName(), dungeon.getMaxPlayers(), best, anywhere,
                new QuestDetails(dungeon.getAbout(), lines, promised(dungeon.getRewards()).stream()
                        .map(reward -> json(player, reward)).toList(), null));
    }

    private static String json(ServerPlayer player, Component text) {
        return PlayerText.toJson(player.registryAccess(), text);
    }

    // ---- doing ----

    void act(ServerPlayer player, Action action, String id, String difficulty) {
        switch (action) {
            case OPEN -> {
                if (ServerSettings.DUNGEONS_OPEN_ANYWHERE.get() || Right.DUNGEONS.has(player)) open(player, id, false);
                else refuse(player, text("not_from_here"));
            }
            case CLOSE -> watching.remove(player.getUUID());
            case COME, STAY -> {
                if (!dungeons.lineup().answer(player, action == Action.COME)) refuse(player, text("nobody_asked"));
            }
            case RETURN -> dungeons.goBackIn(player);
            case START, ALONE -> {
                Opened at = opened.get(player.getUUID());
                if (at == null || !at.dungeon().equals(id)) return;
                if (at.at() != null && (!player.level().dimension().equals(at.level())
                        || player.position().distanceToSqr(at.at()) > REACH * REACH)) {
                    refuse(player, text("too_far"));
                    return;
                }
                if (id.equals(RANDOM)) startRandom(player, action == Action.ALONE);
                else if (dungeon(id) != null) start(player, dungeon(id), difficulty, action == Action.ALONE);
            }
        }
        if (action != Action.CLOSE && watching.containsKey(player.getUUID())) send(player, watching.get(player.getUUID()), false);
    }

    /** @return whether the others are asked, or the party is on its way */
    boolean start(ServerPlayer player, Dungeon dungeon, String difficulty, boolean alone) {
        return start(player, dungeon, difficulty, alone, false);
    }

    private boolean start(ServerPlayer player, Dungeon dungeon, String difficulty, boolean alone, boolean random) {
        if (dungeons.lineup().of(player.getUUID()).isPresent()) return refuse(player, text("already_waiting"));
        Optional<Component> problem = closed(dungeon).or(() -> problem(player, dungeon, dungeon.numberOf(difficulty), true));
        if (problem.isPresent()) return refuse(player, problem.get());
        List<ServerPlayer> others = new ArrayList<>();
        for (ServerPlayer member : alone ? List.<ServerPlayer>of() : mod.getParties().othersOnline(player)) {
            Optional<Component> why = dungeons.lineup().of(member.getUUID()).isPresent() ? Optional.of(text("already_waiting"))
                    : problem(member, dungeon, dungeon.numberOf(difficulty), true);
            if (why.isEmpty()) {
                others.add(member);
                continue;
            }
            player.sendSystemMessage(PlayerText.of(KEY + "cannot_come", member.getDisplayName(), why.get()).withStyle(ChatFormatting.YELLOW));
            member.sendSystemMessage(PlayerText.of(KEY + "you_cannot_come", player.getDisplayName(), dungeon.getName(), why.get())
                    .withStyle(ChatFormatting.YELLOW));
        }
        if (others.size() + 1 < dungeon.getMinPlayers()) {
            return refuse(player, text("too_few", dungeon.getName(), dungeon.getMinPlayers()));
        }
        dungeons.lineup().ask(player, dungeon, difficulty, random, others);
        return true;
    }

    /** The dungeons that a player could get by chance: those that the whole party can go into, if there are any. */
    private List<Dungeon> choices(ServerPlayer player, List<ServerPlayer> others) {
        List<Dungeon> forAll = new ArrayList<>(), forSome = new ArrayList<>();
        for (Dungeon one : mod.getRegistry().getAllDungeons()) {
            if (!one.isInRandom() || !isOpen(one) || problem(player, one, 0, true).isPresent()) continue;
            int able = 1 + (int) others.stream().filter(member -> problem(member, one, 0, true).isEmpty()).count();
            if (able < one.getMinPlayers()) continue;
            forSome.add(one);
            if (able == others.size() + 1 && able <= one.getMaxPlayers()) forAll.add(one);
        }
        return forAll.isEmpty() ? forSome : forAll;
    }

    boolean startRandom(ServerPlayer player, boolean alone) {
        if (!ServerSettings.DUNGEONS_RANDOM.get()) return refuse(player, text("off"));
        List<Dungeon> choices = choices(player, alone ? List.of() : mod.getParties().othersOnline(player));
        if (choices.isEmpty()) return refuse(player, text("no_random"));
        Dungeon chosen = choices.get(player.getRandom().nextInt(choices.size()));
        return start(player, chosen, chosen.getDifficulties().getFirst().getKey(), alone, true);
    }

    static boolean refuse(ServerPlayer player, Component why) {
        MutableComponent text = why.copy().withStyle(ChatFormatting.RED);
        player.sendSystemMessage(text);
        return false;
    }
}

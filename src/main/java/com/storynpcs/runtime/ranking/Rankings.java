package com.storynpcs.runtime.ranking;

import com.mojang.authlib.GameProfile;
import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.ranking.RankedPlayer;
import com.storynpcs.domain.ranking.Ranking;
import com.storynpcs.domain.ranking.Ranking.Score;
import com.storynpcs.domain.ranking.RankingBy;
import com.storynpcs.domain.ranking.RankingPeriod;
import com.storynpcs.domain.ranking.RankingSheet;
import com.storynpcs.domain.ranking.ScoreFormat;
import com.storynpcs.network.ClientboundRankingPayload;
import com.storynpcs.runtime.ranking.PeriodStarts.Start;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Who is the best at what. It keeps a few numbers of every player this world ever had. They are read from the
 * disk once, beside the game; after that only those who are here can change. Boards ask when {@link #version}
 * changes, and equal questions are answered once.
 */
public final class Rankings {

    /** Days after which nobody seems to need the start of a week any more. */
    private static final long FORGOTTEN_AFTER = 62;

    /** @param target blank for all NPCs */
    public record Question(RankingBy by, String target, RankingPeriod period, boolean lowestFirst) {

        public static Question of(RankingSettings settings) {
            return new Question(settings.getBy(), settings.getTarget(), settings.periodInEffect(),
                    settings.isLowestFirstInEffect());
        }

        private String key() { return period + " " + by + " " + target; }

        private static Question ofKey(String key) {
            String[] parts = key.split(" ", 3);
            try {
                return parts.length < 3 ? null
                        : new Question(RankingBy.valueOf(parts[1]), parts[2], RankingPeriod.valueOf(parts[0]), false);
            } catch (IllegalArgumentException ofNewerVersion) {
                return null;
            }
        }
    }

    /** Somebody with a value; the id outlives a change of the name. */
    private record Entry(String id, String name, long value) {}

    private final StoryNpcs mod;
    private Map<UUID, RankedPlayer> players = new ConcurrentHashMap<>();
    private CompletableFuture<Void> reading;
    private final Map<Question, Ranking> answers = new HashMap<>();
    private int version;
    private int ticksLeft;

    public Rankings(StoryNpcs mod) {
        this.mod = mod;
    }

    public void clear() {
        players = new ConcurrentHashMap<>();
        reading = null;
        answers.clear();
        version = 0;
        ticksLeft = 0;
    }

    // ---- keeping up ----

    /** Changes when there are new numbers; 0 while there are none at all. */
    public int version() { return version; }

    public void onServerTick(MinecraftServer server) {
        if (mod.getProgressionRepository() == null) return;
        if (reading == null) readEverybody();
        if (reading.isDone() && --ticksLeft < 0) refresh(server);
    }

    private void readEverybody() {
        var progressions = mod.getProgressionRepository();
        var levels = mod.getPlayerLevels();
        Map<UUID, RankedPlayer> found = players;
        reading = CompletableFuture.runAsync(() -> {
            try {
                for (UUID id : progressions.knownPlayers()) {
                    if (found.containsKey(id)) continue;
                    progressions.glance(id, progress -> RankedPlayer.of(progress, levels.stored(progress)))
                            .ifPresent(player -> found.putIfAbsent(id, player));
                }
            } catch (IOException | RuntimeException unreadable) {
                StoryNpcs.LOGGER.warn("Ranking boards miss players who are away: {}", unreadable.getMessage());
            }
        }, Util.ioPool());
    }

    /** Brings everything up to date now. */
    public void refresh(MinecraftServer server) {
        ticksLeft = ServerSettings.RANKINGS_REFRESH_SECONDS.get().intValue() * 20;
        Set<UUID> loaded = new HashSet<>(mod.getProgressionRepository().loadedPlayers());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            remember(player);
            loaded.remove(player.getUUID());
        }
        // Records of players who are away get loaded when somebody changes them.
        loaded.forEach(this::reread);
        answers.clear();
        beginPeriods(server);
        version++;
    }

    /** Takes the numbers of somebody who is here. */
    public void remember(ServerPlayer player) {
        var progressions = mod.getProgressionRepository();
        if (progressions == null || player instanceof FakePlayer || progressions.isUnavailable(player.getUUID())) return;
        PlayerProgression progress = progressions.getOrCreate(player.getUUID());
        progress.setLastName(player.getScoreboardName());
        progress.setLastLevel(mod.getPlayerLevels().of(player));
        progress.setLastCoins(com.storynpcs.item.Coins.inWallet(player));
        players.put(player.getUUID(), RankedPlayer.of(progress, progress.getLastLevel()));
    }

    /** Takes the numbers from the record of a player, who may be away. */
    public void reread(UUID id) {
        mod.getProgressionRepository().glance(id,
                progress -> RankedPlayer.of(progress, mod.getPlayerLevels().stored(progress)))
                .ifPresentOrElse(player -> players.put(id, player), () -> players.remove(id));
    }

    // ---- days, weeks and months ----

    /** Also for boards that nobody is near, or their week would only begin when somebody comes by. */
    private void beginPeriods(MinecraftServer server) {
        PeriodStarts starts = PeriodStarts.of(server);
        for (String key : starts.keys()) {
            Question question = Question.ofKey(key);
            if (question == null) continue;
            if (today().toEpochDay() - starts.get(key).asked() > FORGOTTEN_AFTER) starts.forget(key);
            else startOf(server, question, false);
        }
    }

    /** By the same clock as daily quests and boards. */
    private static LocalDate today() { return ServerSettings.daySchedule().boundaryFor(Instant.now()).toLocalDate(); }

    private Map<String, Long> startOf(MinecraftServer server, Question question, boolean asked) {
        PeriodStarts starts = PeriodStarts.of(server);
        Start start = starts.get(question.key());
        long number = question.period().numberOf(today(), ServerSettings.daySchedule().weekStartDay());
        long day = today().toEpochDay();
        if (start == null || start.number() != number) {
            Map<String, Long> values = new HashMap<>();
            for (Entry entry : entries(server, question, true)) {
                if (entry.value() != 0) values.put(entry.id(), entry.value());
            }
            start = new Start(number, asked || start == null ? day : start.asked(), values);
            starts.put(question.key(), start);
        } else if (asked && start.asked() != day) {
            starts.put(question.key(), new Start(number, day, start.values()));
        }
        return start.values();
    }

    // ---- answers ----

    public Ranking ask(MinecraftServer server, Question question) {
        return answers.computeIfAbsent(question, asked -> answer(server, asked));
    }

    private Ranking answer(MinecraftServer server, Question question) {
        Map<String, Long> start = question.period() == RankingPeriod.ALL_TIME ? Map.of()
                : startOf(server, question, true);
        List<Score> scores = new ArrayList<>();
        for (Entry entry : entries(server, question, false)) {
            long before = start.getOrDefault(entry.id(), 0L);
            // An objective that was emptied since then counts from zero.
            boolean emptied = question.by() == RankingBy.SCORE && entry.value() < before;
            scores.add(new Score(entry.name(), emptied ? entry.value() : entry.value() - before));
        }
        return Ranking.of(scores, question.lowestFirst());
    }

    /** @param all also those whom no board shows, since that can change within a week */
    private List<Entry> entries(MinecraftServer server, Question question, boolean all) {
        if (question.by() == RankingBy.SCORE) return scores(server, question.target(), all);
        List<Entry> entries = new ArrayList<>();
        players.forEach((id, player) -> {
            long value = player.value(question.by(), question.target());
            if (value == 0) return;
            String name = player.name().isBlank() ? cachedName(server, id) : player.name();
            if (all || !name.isBlank() && !player.hidden() && isShown(server, id, name)) {
                entries.add(new Entry(id.toString(), name, value));
            }
        });
        return entries;
    }

    private List<Entry> scores(MinecraftServer server, String name, boolean all) {
        var objective = server.getScoreboard().getObjective(name);
        if (objective == null) return List.of();
        Map<String, UUID> known = new HashMap<>();
        players.forEach((id, player) -> { if (!player.name().isBlank()) known.put(lower(player.name()), id); });
        List<Entry> entries = new ArrayList<>();
        for (PlayerScoreEntry score : server.getScoreboard().listPlayerScores(objective)) {
            // Mobs have their id for a name, and commands keep helpers such as "#total" there.
            if (score.isHidden() || score.owner().length() > 32) continue;
            UUID id = known.get(lower(score.owner()));
            if (!all && id != null && (players.get(id).hidden() || !isShown(server, id, score.owner()))) continue;
            entries.add(new Entry(score.owner(), score.owner(), score.value()));
        }
        return entries;
    }

    private static String lower(String name) { return name.toLowerCase(Locale.ROOT); }

    private static String cachedName(MinecraftServer server, UUID id) {
        var names = server.getProfileCache();
        return names == null ? "" : names.get(id).map(GameProfile::getName).orElse("");
    }

    private static boolean isShown(MinecraftServer server, UUID id, String name) {
        GameProfile profile = new GameProfile(id, name);
        return !(ServerSettings.RANKINGS_HIDE_BANNED.get() && server.getPlayerList().getBans().isBanned(profile))
                && !(ServerSettings.RANKINGS_HIDE_OPERATORS.get() && server.getPlayerList().isOp(profile));
    }

    // ---- what is shown ----

    /** The name of what a ranking is about; blank for nothing special, null when it is missing. */
    public String targetName(MinecraftServer server, RankingBy by, String target) {
        if (by.target() == RankingBy.Target.NONE) return "";
        if (target.isBlank()) return by.needsTarget() ? null : "";
        NamespacedId id = NamespacedId.parse(target).orElse(null);
        return switch (by.target()) {
            case NPC -> id == null ? null : mod.getRegistry().getNpc(id).map(npc -> npc.getDisplay().getName()).orElse(null);
            case FACTION -> id == null ? null : mod.getRegistry().getFaction(id).map(Faction::getName).orElse(null);
            case OBJECTIVE -> {
                var objective = server.getScoreboard().getObjective(target);
                yield objective == null ? null : objective.getDisplayName().getString();
            }
            case NONE -> "";
        };
    }

    public RankingSheet sheet(MinecraftServer server, RankingSettings settings) {
        return sheet(server, Question.of(settings), settings.formatInEffect(), settings.getLines());
    }

    public RankingSheet sheet(MinecraftServer server, Question question, ScoreFormat format, int lines) {
        String target = targetName(server, question.by(), question.target());
        RankingSheet.State state = !ServerSettings.RANKINGS_ENABLED.get() ? RankingSheet.State.TURNED_OFF
                : target == null ? RankingSheet.State.NOT_SET_UP : RankingSheet.State.READY;
        List<RankingSheet.Line> written = state != RankingSheet.State.READY ? List.of()
                : ask(server, question).top(lines).stream().map(place -> new RankingSheet.Line(place.place(),
                        place.name(), format.write(place.value()))).toList();
        return new RankingSheet(state, question.by(), target == null ? "" : target, question.period(), written);
    }

    /** Opens the whole list, with the player's own place. */
    public void open(ServerPlayer player, RankingSettings settings) {
        if (player.connection == null || version == 0) return;
        Question question = Question.of(settings);
        RankingSheet sheet = sheet(player.server, question, settings.formatInEffect(),
                ServerSettings.RANKINGS_LIST_PLAYERS.get().intValue());
        if (sheet.state() != RankingSheet.State.READY) {
            player.displayClientMessage(RankingText.instead(sheet.state()), true);
            return;
        }
        Ranking ranking = ask(player.server, question);
        int own = ranking.indexOf(player.getScoreboardName());
        Ranking.Place ownPlace = own < 0 ? null : ranking.places().get(own);
        Ranking.Place ahead = own < 0 ? null : ranking.nextAbove(own);
        var payload = new ClientboundRankingPayload(settings.getTitle(), settings.getTitleColor(), sheet,
                ownPlace == null ? 0 : ownPlace.place(),
                ownPlace == null ? "" : settings.formatInEffect().write(ownPlace.value()),
                ahead == null ? "" : ahead.name(),
                ahead == null ? "" : settings.formatInEffect().write(Math.abs(ahead.value() - ownPlace.value())),
                ranking.places().size());
        if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
    }
}

package com.storynpcs.config;

import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.domain.npc.NpcInventory.LootFor;
import com.storynpcs.history.FileHistory;
import net.neoforged.neoforge.common.ModConfigSpec;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * The rules of a server: {@code config/storynpcs-server.toml}, or the copy in
 * {@code <world>/serverconfig/}, which wins for that world. A new setting is one more constant
 * here; the file and {@code /storynpcs config} follow by themselves, and tests ask for its name
 * in {@code en_us.json} and its row in {@code docs/CONFIGURATION.md}.
 *
 * <p>The game sends this file to every player who joins, so nothing secret may go in here.
 *
 * <p>Read a setting with {@link Setting#get} each time it is needed. Then a change applies at
 * once, whether it came from a command or from an editor on the disk.
 */
public final class ServerSettings {

    /** Texts of the settings screen: {@code <this><name of the setting or section>}. */
    public static final String LANG = "storynpcs.configuration.server.";

    private static final ModConfigSpec.Builder FILE = new ModConfigSpec.Builder();
    private static final Map<String, Setting<?>> ALL = new LinkedHashMap<>();
    /** The numbers of {@link RuntimeTunables}, by the same names. */
    private static final Map<String, Setting<Long>> TUNABLES = new LinkedHashMap<>();

    public static final Setting<Boolean> GUIDE_ENABLED;
    public static final Setting<Boolean> GUIDE_ARROWS;
    public static final Setting<Long> GUIDE_SUGGEST_RANGE_BLOCKS;
    public static final Setting<Boolean> GUIDE_JOURNAL_QUESTS;
    public static final Setting<Boolean> GUIDE_JOURNAL_BOSSES;
    public static final Setting<Boolean> GUIDE_JOURNAL_PLACES;

    public static final Setting<Boolean> PARTY_ENABLED;
    public static final Setting<Long> PARTY_RANGE_BLOCKS;
    public static final Setting<Long> PARTY_MAX_MEMBERS;

    public static final Setting<LootFor> LOOT_DEFAULT_RULE;
    public static final Setting<Long> LOOT_FIGHTER_SECONDS;
    public static final Setting<Long> LOOT_WALK_BLOCKS;

    public static final Setting<Boolean> NATURAL_SPAWN_ENABLED;

    public static final Setting<Long> HISTORY_VERSIONS;

    static {
        section("guide", "The help that players get to find quests, bosses and places.");
        GUIDE_ENABLED = toggle("guide.enabled", true,
                "Whether players are guided at all. Without it the journal lists only their own quests.");
        GUIDE_ARROWS = toggle("guide.arrows", true,
                "Arrows, distances and \"Show the way\" in the journal.");
        GUIDE_SUGGEST_RANGE_BLOCKS = whole("guide.suggestRangeBlocks", 96, 0, 1024,
                "How near a quest must start for a player without a quest to hear of it. 0 is never.");
        GUIDE_JOURNAL_QUESTS = toggle("guide.journalQuests", true,
                "Whether the journal lists quests that the player can start.");
        GUIDE_JOURNAL_BOSSES = toggle("guide.journalBosses", true,
                "Whether the journal lists bosses.");
        GUIDE_JOURNAL_PLACES = toggle("guide.journalPlaces", true,
                "Whether the journal lists travel places.");

        section("party", "Players who do quests together.");
        PARTY_ENABLED = toggle("party.enabled", true,
                "Whether there are parties, also those of FTB Teams. Parties that exist are kept until you turn them on again.");
        PARTY_RANGE_BLOCKS = whole("party.rangeBlocks", 64, 8, 512,
                "How near members share kills, visits and talks.");
        PARTY_MAX_MEMBERS = whole("party.maxMembers", 8, 2, 40, "The largest party made in StoryNPCs.");

        section("loot", "What NPCs drop.");
        LOOT_DEFAULT_RULE = choice("loot.defaultRule", LootFor.ANYONE,
                "Who gets the drops of NPCs that do not say so themselves.",
                LootFor.ANYONE, LootFor.LAST_HIT, LootFor.PARTY, LootFor.FIGHTERS);
        LOOT_FIGHTER_SECONDS = whole("loot.fighterSeconds", 300, 10, 3600,
                "How long a hit or a heal makes somebody a fighter.");
        LOOT_WALK_BLOCKS = whole("loot.walkBlocks", 16, 0, 64,
                "Players farther from the body than this find their own drops at their feet.");

        section("naturalSpawn", "NPCs that appear by themselves near players, as your natural spawn rules say.");
        NATURAL_SPAWN_ENABLED = toggle("naturalSpawn.enabled", true,
                "Whether new ones appear. NPCs that are already there stay until they despawn.");

        section("history", "Earlier versions of content files, painted skins and buildings.");
        HISTORY_VERSIONS = whole("history.versions", FileHistory.KEEP, 0, 500,
                "How many are kept of each file. 0 keeps none.");

        section("dialogue", "Conversations.");
        section("script", "Scripts of NPCs and blocks.");
        section("schematic", "Buildings.");
        section("sim", "How much NPCs do, by the distance to the nearest player. For servers with very many NPCs.");
        section("sim.band", "How far each group of NPCs reaches, in blocks from the nearest player. Each number must be at least as high as the one before it.");
        section("sim.budget", "How often NPCs of each group do something, in ticks (20 are a second). 1 is every tick, -1 is never.");
        RuntimeTunables.keys().forEach((name, tunable) -> {
            if (tunable.about() != null) {
                TUNABLES.put(name, whole(name, tunable.defaultValue(), tunable.min(), tunable.max(), tunable.about()));
            }
        });
    }

    public static final ModConfigSpec SPEC = FILE.build();

    private ServerSettings() {}

    // ---- how a setting is declared ----

    private static void section(String name, String about) {
        FILE.comment(about).translation(LANG + name).push(name);
        FILE.pop(name.split("\\.").length);
    }

    private static Setting<Boolean> toggle(String name, boolean normally, String about) {
        return add(name, about, "true or false", List.of("true", "false"),
                file(name, about, " Default: " + normally).define(name, normally), text -> switch (text) {
                    case "true" -> Optional.of(true);
                    case "false" -> Optional.of(false);
                    default -> Optional.empty();
                });
    }

    private static Setting<Long> whole(String name, long normally, long min, long max, String about) {
        return add(name, about, min + " to " + max, List.of(),
                file(name, about).defineInRange(name, normally, min, max), text -> {
                    try {
                        return Optional.of(Long.parseLong(text)).filter(value -> value >= min && value <= max);
                    } catch (NumberFormatException noNumber) {
                        return Optional.empty();
                    }
                });
    }

    /** One of some words; {@code normally} is among them. */
    @SafeVarargs
    private static <E extends Enum<E>> Setting<E> choice(String name, E normally, String about, E... words) {
        List<String> names = Stream.of(words).map(Enum::name).toList();
        return add(name, about, String.join(", ", names), names,
                file(name, about, " Default: " + normally).defineEnum(name, normally, words),
                text -> Stream.of(words).filter(word -> word.name().equalsIgnoreCase(text)).findFirst());
    }

    private static ModConfigSpec.Builder file(String name, String... comment) {
        return FILE.comment(comment).translation(LANG + name);
    }

    private static <T> Setting<T> add(String name, String about, String allowed, List<String> choices,
                                      ModConfigSpec.ConfigValue<T> value, Function<String, Optional<T>> parser) {
        Setting<T> setting = new Setting<>(name, about, allowed, choices, value, parser);
        ALL.put(name, setting);
        return setting;
    }

    // ---- all of them ----

    /** Every setting, in the order of the file. */
    public static Collection<Setting<?>> all() { return Collections.unmodifiableCollection(ALL.values()); }

    public static Optional<Setting<?>> find(String name) { return Optional.ofNullable(ALL.get(name)); }

    public static List<String> sections() { return ALL.values().stream().map(Setting::section).distinct().toList(); }

    static Map<String, Setting<Long>> tunables() { return Collections.unmodifiableMap(TUNABLES); }

    /** Only while a world is open. */
    public static boolean isLoaded() { return SPEC.isLoaded(); }

    /** Writes the file. The game then reports a changed config, as after a change on the disk. */
    static void save() { SPEC.save(); }
}

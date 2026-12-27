package com.storynpcs.config;

import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.domain.check.CheckShow;
import com.storynpcs.domain.check.Dice;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.domain.level.LevelGrowth;
import com.storynpcs.domain.level.LevelRange;
import com.storynpcs.domain.level.PartyLevel;
import com.storynpcs.domain.level.PlayerLevelSource;
import com.storynpcs.domain.npc.NpcInventory.LootFor;
import com.storynpcs.domain.npc.MissingDrops;
import com.storynpcs.domain.quest.RepeatSchedule;
import com.storynpcs.domain.title.TitleNews;
import com.storynpcs.history.FileHistory;
import com.storynpcs.runtime.orchestration.SkipRule;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.server.ServerLifecycleHooks;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.ZoneId;
import java.time.ZoneOffset;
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
    public static final Setting<Boolean> GUIDE_JOURNAL_EVENTS;
    public static final Setting<Boolean> GUIDE_JOURNAL_DUNGEONS;
    public static final Setting<Long> GUIDE_TRACKER_QUESTS;
    public static final Setting<Long> GUIDE_TRACKER_STEPS;

    public static final Setting<Long> ESCORT_KEEP_UP_BLOCKS;
    public static final Setting<Long> ESCORT_WAIT_SECONDS;
    public static final Setting<Long> ESCORT_READY_SECONDS;
    public static final Setting<Long> ESCORT_BREAK_SECONDS;

    public static final Setting<Boolean> PARTY_ENABLED;
    public static final Setting<Long> PARTY_RANGE_BLOCKS;
    public static final Setting<Long> PARTY_MAX_MEMBERS;

    public static final Setting<LootFor> LOOT_DEFAULT_RULE;
    public static final Setting<Long> LOOT_FIGHTER_SECONDS;
    public static final Setting<Long> LOOT_WALK_BLOCKS;

    public static final Setting<Boolean> BOSSES_ENABLED;
    public static final Setting<Boolean> BOSSES_GROW;
    public static final Setting<Long> BOSSES_HEALTH_PERCENT;
    public static final Setting<Long> BOSSES_DAMAGE_PERCENT;
    public static final Setting<Long> BOSSES_WARNING_PERCENT;
    public static final Setting<Boolean> BOSSES_RESET;
    public static final Setting<Boolean> BOSSES_ONLY_FROM_ARENA;
    public static final Setting<Boolean> BOSSES_DROP_LOG;
    public static final Setting<MissingDrops> BOSSES_DROP_LOG_MISSING;
    public static final Setting<Boolean> BOSSES_DROP_LOG_CHANCES;
    public static final Setting<Boolean> BOSSES_DROP_LOG_ANNOUNCE;

    public static final Setting<Boolean> LEVELS_ENABLED;
    public static final Setting<Long> LEVELS_MAX_LEVEL;
    public static final Setting<Boolean> LEVELS_SHOW_ON_NPCS;
    public static final Setting<Boolean> LEVELS_ANNOUNCE;
    public static final Setting<PlayerLevelSource> LEVELS_PLAYER_LEVEL_FROM;
    public static final Setting<Long> LEVELS_XP_NEEDED_PERCENT;
    public static final Setting<String> LEVELS_SCOREBOARD_OBJECTIVE;
    public static final IdListSetting LEVELS_LIFEPATH_SKILLS;
    public static final Setting<PartyLevel> LEVELS_PARTY_LEVEL;
    public static final Setting<Long> LEVELS_HEALTH_PER_LEVEL;
    public static final Setting<Long> LEVELS_DAMAGE_PER_LEVEL;
    public static final Setting<Long> LEVELS_XP_PER_LEVEL;
    public static final Setting<Long> LEVELS_ELITE_HEALTH;
    public static final Setting<Long> LEVELS_ELITE_DAMAGE;
    public static final Setting<Long> LEVELS_ELITE_XP;
    public static final Setting<Long> LEVELS_BOSS_HEALTH;
    public static final Setting<Long> LEVELS_BOSS_DAMAGE;
    public static final Setting<Long> LEVELS_BOSS_XP;
    public static final Setting<Long> LEVELS_FULL_XP_LEVELS_BELOW;

    public static final Setting<Boolean> REGIONS_ENABLED;
    public static final Setting<Boolean> REGIONS_SHOW_NAMES;
    public static final Setting<Long> REGIONS_ANNOUNCE_AGAIN_SECONDS;
    public static final Setting<Boolean> REGIONS_MUSIC;
    public static final Setting<Boolean> REGIONS_DISCOVERY;
    public static final Setting<Boolean> REGIONS_ENTER_LIMITS;
    public static final Setting<Boolean> REGIONS_RULES;
    public static final Setting<Boolean> REGIONS_STAFF_BYPASS;

    public static final Setting<Boolean> EVENTS_ENABLED;
    public static final Setting<Boolean> EVENTS_BY_THEMSELVES;
    public static final Setting<Long> EVENTS_MAX_RUNNING;
    public static final Setting<Long> EVENTS_MAX_ENEMIES;
    public static final Setting<Boolean> EVENTS_GROW;
    public static final Setting<Long> EVENTS_HEALTH_PERCENT;
    public static final Setting<Long> EVENTS_DAMAGE_PERCENT;
    public static final Setting<Boolean> EVENTS_REWARDS;
    public static final Setting<Boolean> EVENTS_OCCUPATION;
    public static final Setting<Boolean> EVENTS_ANNOUNCE;
    public static final Setting<Boolean> EVENTS_SHOW_BAR;
    public static final Setting<Boolean> EVENTS_SHOW_TITLES;
    public static final Setting<Long> EVENTS_GLOW_LAST;
    public static final Setting<Boolean> EVENTS_PAUSE_WHEN_EMPTY;
    public static final Setting<String> EVENTS_TIME_ZONE;
    /** The longest word that a server can set for its coins. */
    private static final int WORDS_LIMIT = 32;
    /** Means the clock of the machine that the server runs on. */
    private static final String SERVER_ZONE = "server";
    public static final Setting<Boolean> TITLES_ENABLED;
    public static final Setting<Boolean> TITLES_OVER_HEAD;
    public static final Setting<Boolean> TITLES_IN_TAB_LIST;
    public static final Setting<Boolean> TITLES_IN_CHAT;
    public static final Setting<TitleNews> TITLES_ANNOUNCE;

    public static final Setting<Boolean> BOARDS_ENABLED;
    public static final Setting<Boolean> BOARDS_SWAPS;
    public static final Setting<Boolean> BOARDS_CHESTS;
    public static final Setting<Boolean> BOARDS_SHARING;

    public static final Setting<Boolean> SITES_ENABLED;
    public static final Setting<Boolean> SITES_FADE;
    public static final Setting<Boolean> SITES_MESSAGES;

    public static final Setting<Boolean> DUNGEONS_ENABLED;
    public static final Setting<Long> DUNGEONS_MAX_COPIES;
    public static final Setting<Boolean> DUNGEONS_OPEN_ANYWHERE;
    public static final Setting<Boolean> DUNGEONS_RANDOM;
    public static final Setting<Long> DUNGEONS_READY_SECONDS;
    public static final Setting<Long> DUNGEONS_SAFE_SECONDS;
    public static final Setting<Long> DUNGEONS_LEAVE_SECONDS;
    public static final Setting<Long> DUNGEONS_EMPTY_SECONDS;
    public static final Setting<Boolean> DUNGEONS_SHOW_BAR;
    public static final Setting<Boolean> DUNGEONS_SHOW_TITLES;
    public static final Setting<Long> DUNGEONS_BUILD_MILLISECONDS;

    public static final Setting<Boolean> CHECKS_ENABLED;
    public static final Setting<String> CHECKS_DICE;
    public static final Setting<Boolean> CHECKS_EXTREMES_DECIDE;
    public static final Setting<CheckShow> CHECKS_SHOW;
    public static final Setting<Boolean> CHECKS_SHOW_LOCKED;
    public static final Setting<Long> CHECKS_RETRY_MINUTES;
    public static final Setting<String> DAYS_TIME_ZONE;
    public static final Setting<Long> DAYS_START_HOUR;
    public static final Setting<DayOfWeek> DAYS_WEEK_START;
    public static final Setting<Boolean> RANKINGS_ENABLED;
    public static final Setting<Long> RANKINGS_REFRESH_SECONDS;
    public static final Setting<Boolean> RANKINGS_HIDE_OPERATORS;
    public static final Setting<Boolean> RANKINGS_HIDE_BANNED;
    public static final Setting<Long> RANKINGS_LIST_PLAYERS;

    public static final Setting<Boolean> SHOPS_ENABLED;

    public static final Setting<Boolean> BANKS_ENABLED;

    public static final Setting<Boolean> TRAVEL_ENABLED;
    public static final Setting<Boolean> TRAVEL_WITHOUT_NPC;
    public static final Setting<Long> TRAVEL_NOTICE_BLOCKS;

    public static final Setting<Boolean> COMPANIONS_HIRING;

    public static final Setting<Boolean> TRAINERS_ENABLED;

    public static final Setting<Boolean> BLACKSMITHS_ENABLED;
    public static final Setting<Long> BLACKSMITHS_PERCENT_PER_LEVEL;
    public static final IdListSetting BLACKSMITHS_ATTRIBUTES;
    public static final Setting<Boolean> BLACKSMITHS_RANGED_DAMAGE;
    public static final Setting<Boolean> BLACKSMITHS_MINING_SPEED;
    public static final Setting<Long> BLACKSMITHS_ANNOUNCE_FROM;

    public static final Setting<Boolean> AUCTIONS_ENABLED;
    public static final Setting<Long> AUCTIONS_SALE_FEE_PERCENT;
    public static final Setting<Long> AUCTIONS_LISTING_FEE_PERCENT;
    public static final Setting<Long> AUCTIONS_LISTINGS_PER_PLAYER;
    public static final Setting<Long> AUCTIONS_MOST_LISTINGS;
    public static final Setting<Long> AUCTIONS_DEFAULT_HOURS;
    public static final Setting<Long> AUCTIONS_MAX_HOURS;
    public static final Setting<Long> AUCTIONS_MIN_PRICE;
    public static final Setting<Long> AUCTIONS_MAX_PRICE;
    public static final IdListSetting AUCTIONS_BLOCKED_ITEMS;

    public static final Setting<Boolean> ROUTINES_ENABLED;
    public static final Setting<Long> ROUTINES_SPREAD_MINUTES;
    public static final Setting<Long> ROUTINES_CATCH_UP_BLOCKS;
    public static final Setting<Boolean> ROUTINES_FETCH;

    public static final Setting<Boolean> COINS_WALLET;
    public static final Setting<String> COINS_NAME;
    public static final Setting<String> COINS_NAME_ONE;
    public static final Setting<Long> COINS_STARTING;

    public static final Setting<Boolean> SCENES_CAMERA;
    public static final Setting<SkipRule> SCENES_SKIP;
    public static final Setting<Boolean> SCENES_PROTECT;
    public static final Setting<Long> COINS_MOST;
    public static final Setting<Boolean> COINS_PAYING;
    public static final Setting<Boolean> COINS_WITHDRAWING;
    public static final Setting<Long> COINS_DEATH_LOSS_PERCENT;

    public static final Setting<Boolean> MAIL_BETWEEN_PLAYERS;
    public static final Setting<Long> MAIL_MAX_LETTER_LENGTH;
    public static final Setting<Long> MAIL_MAX_FROM_ONE_SENDER;
    public static final Setting<Long> MAIL_MAILBOX_SIZE;
    /** No server can allow longer letters. */
    public static final int MAIL_LETTER_LIMIT = 2048;
    /** More letters of that length do not fit in what the server sends to open a mailbox. */
    public static final int MAIL_MAILBOX_LIMIT = 256;

    public static final Setting<Boolean> STARTER_ENABLED;

    public static final Setting<Boolean> REPORT_BY_PLAYERS;

    public static final Setting<Long> SPEECH_FIGHT_LINE_SECONDS;

    public static final Setting<Boolean> NATURAL_SPAWN_ENABLED;
    public static final Setting<Long> NATURAL_SPAWN_CHECK_SECONDS;
    public static final Setting<Long> NATURAL_SPAWN_MAX_PER_DIMENSION;
    public static final IdListSetting NATURAL_SPAWN_BLOCKED_DIMENSIONS;

    public static final Setting<Boolean> CHUNK_LOADER_ENABLED;
    public static final Setting<Long> CHUNK_LOADER_MAX_RADIUS;
    /** No server can allow more, see {@code chunkRadius} in {@link com.storynpcs.domain.job.JobConfig}. */
    public static final int CHUNK_LOADER_RADIUS_LIMIT = 4;

    public static final Setting<Long> FARMER_MAX_RADIUS;

    public static final Setting<Long> HISTORY_VERSIONS;

    public static final Setting<Boolean> SCRIPT_ENABLED;
    public static final Setting<Long> SCRIPT_COMMAND_PERMISSION;
    public static final Setting<Long> SCRIPT_STOP_AFTER_FAILURES;

    public static final Setting<Boolean> LIFEPATH_ENABLED;
    public static final Setting<Boolean> LIFEPATH_MULTIPLY_XP;

    public static final Setting<Boolean> IRONS_SPELLS_ENABLED;
    public static final Setting<Boolean> IRONS_SPELLS_NPCS_CAST;
    public static final Setting<Long> IRONS_SPELLS_NPC_DAMAGE_PERCENT;
    public static final IdListSetting IRONS_SPELLS_NOT_FOR_NPCS;
    public static final Setting<Boolean> FARMERS_DELIGHT_ENABLED;
    public static final Setting<Long> FARMERS_DELIGHT_COOK_RADIUS;

    public static final Setting<Boolean> BUILD_ENABLED;
    public static final Setting<Long> BUILD_MAX_ACTIVE;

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
        GUIDE_JOURNAL_EVENTS = toggle("guide.journalEvents", true,
                "Whether the journal lists the world events that go on and when the next ones come.");
        GUIDE_JOURNAL_DUNGEONS = toggle("guide.journalDungeons", true,
                "Whether the journal of players lists the dungeons of this world, with their times.");
        GUIDE_TRACKER_QUESTS = whole("guide.trackerQuests", 3, 0, 10,
                "The most quests that a player sees at the edge of the screen. Players can choose fewer for themselves.");
        GUIDE_TRACKER_STEPS = whole("guide.trackerSteps", 5, 1, 16,
                "How many steps of each quest are shown there. Open steps come first.");

        section("escort", "Quest steps in which players escort or defend somebody.");
        ESCORT_KEEP_UP_BLOCKS = whole("escort.keepUpBlocks", 32, 8, 128,
                "How far players can walk ahead of somebody they escort before that one stops and waits.");
        ESCORT_WAIT_SECONDS = whole("escort.waitSeconds", 60, 5, 3600,
                "How long somebody waits for the players who escort them. Then the step begins anew.");
        ESCORT_READY_SECONDS = whole("escort.readySeconds", 10, 0, 300,
                "How long players have to get ready before the first wave comes.");
        ESCORT_BREAK_SECONDS = whole("escort.breakSeconds", 5, 0, 300, "The pause between two waves.");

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

        section("bosses", "NPCs with a boss fight in their file. All others fight as ever.");
        BOSSES_ENABLED = toggle("bosses.enabled", true,
                "Whether there are boss fights. Without them a boss fights like any other NPC, and running fights end.");
        BOSSES_GROW = toggle("bosses.growWithPlayers", true,
                "Whether bosses get stronger with each player who joins the fight, as their files say.");
        BOSSES_HEALTH_PERCENT = whole("bosses.healthPercent", 100, 10, 1000,
                "Health of every boss in a fight, in percent of what its file says. Counts from the next fight on.");
        BOSSES_DAMAGE_PERCENT = whole("bosses.damagePercent", 100, 0, 1000,
                "Damage that every boss does in a fight, in percent.");
        BOSSES_WARNING_PERCENT = whole("bosses.warningPercent", 100, 50, 500,
                "How long bosses warn before an attack lands, in percent of what their files say. More is easier.");
        BOSSES_RESET = toggle("bosses.startOver", true,
                "Whether a boss heals and starts over when no fighter is left, as its file says.");
        BOSSES_ONLY_FROM_ARENA = toggle("bosses.hurtOnlyFromArena", true,
                "Whether only players inside the arena can hurt a boss, so that nobody shoots it from where it can't reach them.");
        BOSSES_DROP_LOG = toggle("bosses.dropLog", true,
                "Whether the journal shows how often a player beat each boss, what it can drop, and what of that they have. When it is off, everything is still counted.");
        BOSSES_DROP_LOG_MISSING = choice("bosses.dropLogMissing", MissingDrops.ITEM,
                "How the log shows a drop that the player has not got yet: the faint ITEM with its name, or UNKNOWN, a question mark.",
                MissingDrops.values());
        BOSSES_DROP_LOG_CHANCES = toggle("bosses.dropLogChances", false,
                "Whether the log tells how likely each drop is.");
        BOSSES_DROP_LOG_ANNOUNCE = toggle("bosses.dropLogAnnounce", true,
                "Whether players read in the chat when a drop is new in their log.");

        section("levels", "Levels of NPCs and players. NPCs without a level in their file never change.");
        LEVELS_ENABLED = toggle("levels.enabled", true,
                "Whether NPCs have the levels of their files. Without them each NPC has exactly the health, damage and drops that are written there.");
        LEVELS_MAX_LEVEL = whole("levels.maxLevel", 100, 1, LevelRange.HIGHEST,
                "The highest level of NPCs and players.");
        LEVELS_SHOW_ON_NPCS = toggle("levels.showOnNpcs", true,
                "Whether players see the level of an NPC next to its name.");
        LEVELS_ANNOUNCE = toggle("levels.announce", true,
                "Whether players are told when they reach a new level. Only in worlds where an NPC or a region has a level.");
        LEVELS_PLAYER_LEVEL_FROM = choice("levels.playerLevelFrom", PlayerLevelSource.EARNED_XP,
                "What the level of a player is. EARNED_XP: all experience ever earned, so that enchanting and dying cost no level. XP_LEVEL: the green number above the hotbar. LIFEPATH: the highest skill level in Lifepath, which is not made for this Minecraft version yet; until then it is the same as EARNED_XP. SCOREBOARD: the score in an objective, which commands and other mods can set.",
                PlayerLevelSource.values());
        LEVELS_XP_NEEDED_PERCENT = whole("levels.xpNeededPercent", 100, 1, 10_000,
                "How much experience a level takes with EARNED_XP, in percent of what the game itself asks for.");
        LEVELS_SCOREBOARD_OBJECTIVE = word("levels.scoreboardObjective", "level",
                "The name of the objective for SCOREBOARD.");
        LEVELS_LIFEPATH_SKILLS = ids("levels.lifepathSkills",
                "The skills that count for LIFEPATH. An empty list is all of them. Lifepath is not made for this Minecraft version yet, so this does nothing.");
        LEVELS_PARTY_LEVEL = choice("levels.partyLevel", PartyLevel.AVERAGE,
                "The level that a party has for NPCs who follow the level of players: that of its members nearby on AVERAGE, or that of the HIGHEST.",
                PartyLevel.values());
        LEVELS_HEALTH_PER_LEVEL = whole("levels.healthPerLevelPercent", 10, 0, 1000,
                "How much health an NPC gains with each level, in percent of its health at level 1.");
        LEVELS_DAMAGE_PER_LEVEL = whole("levels.damagePerLevelPercent", 5, 0, 1000,
                "How much damage an NPC gains with each level, in percent of its damage at level 1.");
        LEVELS_XP_PER_LEVEL = whole("levels.xpPerLevelPercent", 10, 0, 1000,
                "How much more experience an NPC gives with each level, in percent of its experience at level 1.");
        LEVELS_ELITE_HEALTH = whole("levels.eliteHealthPercent", 200, 1, 10_000,
                "The health of an elite, in percent of a normal NPC.");
        LEVELS_ELITE_DAMAGE = whole("levels.eliteDamagePercent", 130, 1, 10_000,
                "The damage of an elite, in percent of a normal NPC.");
        LEVELS_ELITE_XP = whole("levels.eliteXpPercent", 200, 0, 10_000,
                "The experience that an elite gives, in percent of a normal NPC.");
        LEVELS_BOSS_HEALTH = whole("levels.bossHealthPercent", 400, 1, 10_000,
                "The health of a boss, in percent of a normal NPC.");
        LEVELS_BOSS_DAMAGE = whole("levels.bossDamagePercent", 150, 1, 10_000,
                "The damage of a boss, in percent of a normal NPC.");
        LEVELS_BOSS_XP = whole("levels.bossXpPercent", 500, 0, 10_000,
                "The experience that a boss gives, in percent of a normal NPC.");
        LEVELS_FULL_XP_LEVELS_BELOW = whole("levels.fullXpLevelsBelow", 0, 0, LevelRange.HIGHEST,
                "An NPC that is more levels than this below a player gives them 20 percent less experience for each further level. 0 is always all of it.");

        section("regions", "Named parts of the world. Without region files nothing here does anything.");
        REGIONS_ENABLED = toggle("regions.enabled", true,
                "Whether regions do anything. Off, the world is as if there were none; their files stay.");
        REGIONS_SHOW_NAMES = toggle("regions.showNames", true,
                "Whether players see the name of a region when they enter it.");
        REGIONS_ANNOUNCE_AGAIN_SECONDS = whole("regions.announceAgainSeconds", 60, 0, 86_400,
                "How long a player who comes back does not see the name, text and sound of the same region again.");
        REGIONS_MUSIC = toggle("regions.music", true, "Whether players hear the music of a region.");
        REGIONS_DISCOVERY = toggle("regions.discovery", true,
                "Whether players find regions, with the experience for it, the first time they are there.");
        REGIONS_ENTER_LIMITS = toggle("regions.enterLimits", true,
                "Whether regions can turn away players who have too low a level or do not meet the conditions.");
        REGIONS_RULES = toggle("regions.rules", true,
                "Whether regions can forbid building, opening containers, fights between players and more.");
        REGIONS_STAFF_BYPASS = toggle("regions.staffBypass", true,
                "Whether players with the permission storynpcs.regions may enter every region and do everything there.");

        section("events", "Raids, caravans, world bosses and holidays. Without event files nothing here does anything.");
        EVENTS_ENABLED = toggle("events.enabled", true,
                "Whether there are world events. Turning them off ends those that run, without a result, and frees occupied places.");
        EVENTS_BY_THEMSELVES = toggle("events.startByThemselves", true,
                "Whether events begin at the times of their files and when players come near. Otherwise only commands begin them.");
        EVENTS_MAX_RUNNING = whole("events.maxRunning", 5, 1, 100,
                "The most events at the same time. Occupied places do not count.");
        EVENTS_MAX_ENEMIES = whole("events.maxEnemies", 100, 1, 1000,
                "The most enemies of all events in the world at the same time. The others wait until there is room.");
        EVENTS_GROW = toggle("events.growWithPlayers", true,
                "Whether events get stronger with each player who takes part, as their files say.");
        EVENTS_HEALTH_PERCENT = whole("events.healthPercent", 100, 10, 1000,
                "Health of the enemies in events, in percent. NPCs with a boss fight go by bosses.healthPercent.");
        EVENTS_DAMAGE_PERCENT = whole("events.damagePercent", 100, 0, 1000,
                "Damage that the enemies in events do, in percent. NPCs with a boss fight go by bosses.damagePercent.");
        EVENTS_REWARDS = toggle("events.rewards", true,
                "Whether events give the rewards of their files. Those already earned are still given.");
        EVENTS_OCCUPATION = toggle("events.occupation", true,
                "Whether the enemies hold the place after a lost event, as its file says. Off, they leave every place they hold.");
        EVENTS_ANNOUNCE = toggle("events.announce", true,
                "Whether the chat tells players who are not there that an event begins and how it ends.");
        EVENTS_SHOW_BAR = toggle("events.showBar", true,
                "Whether those who take part see a bar with the goal at the top of the screen.");
        EVENTS_SHOW_TITLES = toggle("events.showTitles", true,
                "Whether those who take part see the start of each stage and the result in the middle of the screen.");
        EVENTS_GLOW_LAST = whole("events.glowLastEnemies", 3, 0, 100,
                "When only so many enemies are left, they can be seen through walls. 0 is never.");
        EVENTS_PAUSE_WHEN_EMPTY = toggle("events.pauseWhenNobodyIsOnline", true,
                "Whether running events wait while no player is on the server, so that nobody loses a village overnight.");
        EVENTS_TIME_ZONE = zone("events.timeZone", SERVER_ZONE,
                "The clock for the times and days of events, such as Europe/Bucharest or America/New_York. \"server\" is the clock of the machine.");
        section("titles", "Titles that players earn and wear. Without title files nothing here does anything.");
        TITLES_ENABLED = toggle("titles.enabled", true,
                "Whether players earn and wear titles. When it is off, nobody loses what they have.");
        TITLES_OVER_HEAD = toggle("titles.overHead", true,
                "Whether the title is shown above the name over the head.");
        TITLES_IN_TAB_LIST = toggle("titles.inTabList", true,
                "Whether the title is shown behind the name in the list of players. Prefixes and colors of other mods stay.");
        TITLES_IN_CHAT = toggle("titles.inChat", false,
                "Whether the title is shown behind the name in chat, death messages and other messages. Prefixes and colors of other mods stay.");
        TITLES_ANNOUNCE = choice("titles.announce", TitleNews.PLAYER,
                "Who reads in the chat that a player earned a title.", TitleNews.values());

        section("boards", "Quest boards with new tasks for every player each day. Without board files nothing here does anything.");
        BOARDS_ENABLED = toggle("boards.enabled", true,
                "Whether players can use quest boards. Off, they can still finish the tasks they have begun.");
        BOARDS_SWAPS = toggle("boards.swaps", true,
                "Whether players can swap a task for another one, as the files of the boards say.");
        BOARDS_CHESTS = toggle("boards.chests", true,
                "Whether players can open the chest of a board. Those they have earned wait until it is on again.");
        BOARDS_SHARING = toggle("boards.sharing", true,
                "Whether a player can share a task from a board with the members of their party who are near.");

        section("dungeons", "Dungeons that every party gets its own copy of. Without dungeon files nothing here does anything.");
        DUNGEONS_ENABLED = toggle("dungeons.enabled", true,
                "Whether players can go into dungeons. Turning them off ends those that run and brings everybody back.");
        DUNGEONS_MAX_COPIES = whole("dungeons.maxCopies", 10, 1, 1000,
                "How many copies of dungeons there can be at the same time. Other parties wait in line. Each file can set a lower number for its dungeon.");
        DUNGEONS_OPEN_ANYWHERE = toggle("dungeons.openAnywhere", false,
                "Whether players can go into every dungeon from their journal, wherever they are. Otherwise somebody has to open it for them, such as an NPC or a command block.");
        DUNGEONS_RANDOM = toggle("dungeons.random", true,
                "Whether players can let the server choose a dungeon, for a bonus once a day.");
        DUNGEONS_READY_SECONDS = whole("dungeons.readySeconds", 45, 10, 600,
                "How long the members of a party have to say that they come along. Who does not answer stays where they are.");
        DUNGEONS_SAFE_SECONDS = whole("dungeons.safeSeconds", 4, 0, 60,
                "How long nobody can hurt players after they went into a dungeon or came back to a checkpoint. Slow computers still load the place then.");
        DUNGEONS_LEAVE_SECONDS = whole("dungeons.leaveSeconds", 60, 5, 3600,
                "How long players can stay in a dungeon after they have won, to open the chest and look around.");
        DUNGEONS_EMPTY_SECONDS = whole("dungeons.emptySeconds", 300, 10, 7200,
                "How long a dungeon waits for players who left or lost their connection when nobody is in it any more.");
        DUNGEONS_SHOW_BAR = toggle("dungeons.showBar", true,
                "Whether players see a bar with the goal, the time and the lives at the top of the screen.");
        DUNGEONS_SHOW_TITLES = toggle("dungeons.showTitles", true,
                "Whether players see the start of each room and the result in the middle of the screen.");
        DUNGEONS_BUILD_MILLISECONDS = whole("dungeons.buildMilliseconds", 8, 1, 40,
                "How much of each tick of 50 milliseconds goes into building copies. More is faster, but slows a busy server down.");

        section("sites", "Places that do not look the same to everybody, such as a village that is only rebuilt for those who saved it. Without site files nothing here does anything.");
        SITES_ENABLED = toggle("sites.enabled", true,
                "Whether players see the looks of sites. When it is off, everybody sees the world as it is.");
        SITES_FADE = toggle("sites.fade", true,
                "Whether the screen goes black for a moment when a place changes around a player. Each site can turn it off for itself.");
        SITES_MESSAGES = toggle("sites.messages", true,
                "Whether players read and hear what a look says when a place changes to it.");
        section("checks", "Skill checks in conversations: a roll of the dice, helped by what the player is good at. Without answers that have one nothing here does anything.");
        CHECKS_ENABLED = toggle("checks.enabled", true,
                "Whether answers with a skill check are rolled. Off, they all work without a roll, as if the player had succeeded.");
        CHECKS_DICE = dice("checks.dice", Dice.D20,
                "What is rolled, unless the file of a skill check names its own dice. With none there is no luck: the bonus of the player has to reach the difficulty.");
        CHECKS_EXTREMES_DECIDE = toggle("checks.extremesDecide", true,
                "Whether the best roll always succeeds and the worst one always fails, such as a 20 and a 1 on 1d20.");
        CHECKS_SHOW = choice("checks.show", CheckShow.CHANCE,
                "What players see on an answer before they choose it. CHANCE: how likely it works, with what helps them. DIFFICULTY: the number they need, with what helps them. NOTHING: only the name of the skill.", CheckShow.values());
        CHECKS_SHOW_LOCKED = toggle("checks.showLocked", true,
                "Whether players still see an answer that they can't try again yet, in gray and with the reason. Off, it is gone until then.");
        CHECKS_RETRY_MINUTES = whole("checks.retryMinutes", 20, 0, 525_600,
                "How many minutes of real time players wait before they can try a failed check again, unless the answer says something else.");

        section("days", "When a new day begins for daily and weekly quests, quest boards, dungeons and ranking boards.");
        DAYS_TIME_ZONE = zone("days.timeZone", "UTC",
                "The clock that days go by, such as Europe/Bucharest or America/New_York. \"server\" is the clock of the machine.");
        DAYS_START_HOUR = whole("days.startHour", 0, 0, 23,
                "The hour at which a new day begins. With 4, players who are up late still finish the day before.");
        DAYS_WEEK_START = choice("days.weekStart", DayOfWeek.MONDAY,
                "The day on which a new week begins.", DayOfWeek.values());
        section("rankings", "Ranking boards. Without such a block nothing here does anything.");
        RANKINGS_ENABLED = toggle("rankings.enabled", true,
                "Whether ranking boards show anybody. When it is off, everything is still counted.");
        RANKINGS_REFRESH_SECONDS = whole("rankings.refreshSeconds", 60, 5, 3600,
                "How often boards bring their numbers up to date.");
        RANKINGS_HIDE_OPERATORS = toggle("rankings.hideOperators", false,
                "Whether operators are left out, so that tests and gifts of the staff take nobody's place.");
        RANKINGS_HIDE_BANNED = toggle("rankings.hideBanned", true,
                "Whether banned players are left out.");
        RANKINGS_LIST_PLAYERS = whole("rankings.listPlayers", 100, 10, 500,
                "How many players the list has that opens with a click on a board.");

        section("scenes", "Scenes that players see through a camera. Without a camera in the file of a scene nothing here does anything.");
        SCENES_CAMERA = toggle("scenes.camera", true,
                "Whether scenes with a camera are cutscenes. Without it players see them with their own eyes, like any other scene.");
        SCENES_SKIP = choice("scenes.skip", SkipRule.AS_MADE,
                "Whether players can skip cutscenes. AS_MADE is what the file of each scene says.", SkipRule.values());
        SCENES_PROTECT = toggle("scenes.protect", true,
                "Whether players take no damage while they see a cutscene, and no monster goes after them.");

        section("coins", "Coins, which anything can cost and any quest, chest or NPC can give.");
        COINS_WALLET = toggle("coins.wallet", true,
                "Whether players have a wallet, which coins go into by themselves. Without it coins are items like any other, and what is in the wallets stays there until you turn them on again.");
        COINS_NAME = words("coins.name",
                "What your server calls coins, such as Gold or Crowns. Empty is the usual word.");
        COINS_NAME_ONE = words("coins.nameOne",
                "The same word for a single one, such as Crown. Empty is the same as coins.name.");
        COINS_STARTING = whole("coins.starting", 0, 0, ItemKind.MOST_COINS,
                "How many coins every player finds in the wallet on the first visit.");
        COINS_MOST = whole("coins.mostInWallet", ItemKind.MOST_COINS, 1, ItemKind.MOST_COINS,
                "The most coins a wallet holds. What is more comes as items.");
        COINS_PAYING = toggle("coins.paying", true,
                "Whether players can send each other coins with /storynpcs coins pay.");
        COINS_WITHDRAWING = toggle("coins.withdrawing", true,
                "Whether players can take coins out of the wallet as an item with /storynpcs coins withdraw.");
        COINS_DEATH_LOSS_PERCENT = whole("coins.deathLossPercent", 0, 0, 100,
                "How much of the wallet a player drops when they die, in percent. Nothing with the game rule keepInventory.");

        section("shops", "NPCs that sell and buy.");
        SHOPS_ENABLED = toggle("shops.enabled", true,
                "Whether players can trade with NPCs. An NPC with another service offers that one instead.");

        section("banks", "NPCs that keep items for players.");
        BANKS_ENABLED = toggle("banks.enabled", true,
                "Whether players can open banks. What is inside stays there until you turn them on again.");

        section("travel", "Travel places and the NPCs that bring players there.");
        TRAVEL_ENABLED = toggle("travel.enabled", true, "Whether players can travel to travel places.");
        TRAVEL_WITHOUT_NPC = toggle("travel.withoutNpc", true,
                "Whether players can also travel with a command, to places they have unlocked and no NPC sells.");
        TRAVEL_NOTICE_BLOCKS = whole("travel.noticeBlocks", 10, 1, 64,
                "How near a player must come to discover the place of an NPC that offers travel.");

        section("companions", "NPCs that players hire.");
        COMPANIONS_HIRING = toggle("companions.hiring", true,
                "Whether players can hire companions. Those already hired stay with their player.");

        section("trainers", "NPCs that give lessons.");
        TRAINERS_ENABLED = toggle("trainers.enabled", true,
                "Whether players can take lessons from trainers.");

        section("blacksmiths", "NPCs that upgrade gear, and what the levels of gear are worth.");
        BLACKSMITHS_ENABLED = toggle("blacksmiths.enabled", true,
                "Whether players can have gear upgraded. The levels that gear already has stay and keep working.");
        BLACKSMITHS_PERCENT_PER_LEVEL = whole("blacksmiths.percentPerLevel", 5, 0, 100,
                "How much stronger each level makes an item: 5 means that a sword +4 deals 20 percent more damage. 0 turns the effect off.");
        BLACKSMITHS_ATTRIBUTES = ids("blacksmiths.attributes",
                "Which numbers of weapons, armor and other worn items grow with the level. Attributes of other mods work too, such as irons_spellbooks:spell_power.",
                List.of("minecraft:attack_damage", "minecraft:armor", "minecraft:armor_toughness"));
        BLACKSMITHS_RANGED_DAMAGE = toggle("blacksmiths.rangedDamage", true,
                "Whether shots from upgraded bows, crossbows and tridents deal more damage.");
        BLACKSMITHS_MINING_SPEED = toggle("blacksmiths.miningSpeed", true,
                "Whether upgraded tools dig faster.");
        BLACKSMITHS_ANNOUNCE_FROM = whole("blacksmiths.announceFrom", 9, 0, 99,
                "The whole server is told when a player gets an item to this level or a higher one. 0 = never.");

        section("auctions", "NPCs where players sell to each other.");
        AUCTIONS_ENABLED = toggle("auctions.enabled", true,
                "Whether players can buy and sell at auctioneers. Without it they can still collect what is theirs.");
        AUCTIONS_SALE_FEE_PERCENT = whole("auctions.saleFeePercent", 5, 0, 100,
                "How much of the price the auctioneer keeps when something is sold, in percent. An NPC can have a fee of its own.");
        AUCTIONS_LISTING_FEE_PERCENT = whole("auctions.listingFeePercent", 0, 0, 100,
                "What a player pays to offer something, in percent of the price. Nobody gets it back. An NPC can have a fee of its own.");
        AUCTIONS_LISTINGS_PER_PLAYER = whole("auctions.listingsPerPlayer", 10, 1, 200,
                "How many things a player can offer at the same time. Things that came back count until they are collected.");
        AUCTIONS_MOST_LISTINGS = whole("auctions.mostListings", 2_000, 10, 10_000,
                "The most things on sale on the whole server.");
        AUCTIONS_DEFAULT_HOURS = whole("auctions.defaultHours", 24, 1, 720,
                "How many hours something is on sale when the player does not choose. The time also passes while the server is off.");
        AUCTIONS_MAX_HOURS = whole("auctions.maxHours", 72, 1, 720,
                "The most hours that a player can choose.");
        AUCTIONS_MIN_PRICE = whole("auctions.minPrice", 1, 1, ItemKind.MOST_COINS,
                "The lowest price.");
        AUCTIONS_MAX_PRICE = whole("auctions.maxPrice", ItemKind.MOST_COINS, 1, ItemKind.MOST_COINS,
                "The highest price.");
        AUCTIONS_BLOCKED_ITEMS = items("auctions.blockedItems",
                "Items that nobody can sell to other players, also not inside of a box.", "minecraft:elytra", "#minecraft:swords", "othermod:*");

        section("routines", "What NPCs do at which time of the day. NPCs without a routine in their file never change.");
        ROUTINES_ENABLED = toggle("routines.enabled", true,
                "Whether NPCs live by the daily routines in their files. Off, they go home and do the same all day.");
        ROUTINES_SPREAD_MINUTES = whole("routines.spreadMinutes", 10, 0, 60,
                "Each NPC sets out up to so many minutes of the game later than its file says, so that a village does not move all at once. 0 is on the minute.");
        ROUTINES_CATCH_UP_BLOCKS = whole("routines.catchUpBlocks", 48, 16, 128,
                "When no player is this near to an NPC and to where it goes, it is there at once instead of walking.");
        ROUTINES_FETCH = toggle("routines.fetchFarNpcs", true,
                "Whether NPCs also come to players from parts of the world that are not loaded, such as a home far from the tavern. Loads their chunks for ten seconds.");

        section("mail", "Letters.");
        MAIL_BETWEEN_PLAYERS = toggle("mail.betweenPlayers", true,
                "Whether players can write to each other. Letters from quests and scripts always arrive.");
        MAIL_MAX_LETTER_LENGTH = whole("mail.maxLetterLength", MAIL_LETTER_LIMIT, 16, MAIL_LETTER_LIMIT,
                "The most characters in a letter that a player writes.");
        MAIL_MAX_FROM_ONE_SENDER = whole("mail.maxFromOneSender", 8, 1, MAIL_MAILBOX_LIMIT,
                "How many letters of the same sender a mailbox holds. The receiver must delete some before the sender can write again.");
        MAIL_MAILBOX_SIZE = whole("mail.mailboxSize", MAIL_MAILBOX_LIMIT, 16, MAIL_MAILBOX_LIMIT,
                "How many letters a mailbox holds. When it is full, each new letter removes the oldest one.");

        section("speech", "Lines that NPCs say.");
        SPEECH_FIGHT_LINE_SECONDS = whole("speech.fightLineSeconds", 10, 0, 600,
                "How long an NPC waits after a battle cry before it says another one.");

        section("starterContent", "The NPCs, conversations and quests that come with the mod.");
        STARTER_ENABLED = toggle("starterContent.enabled", true,
                "Whether a world without any content gets them when it starts. /storynpcs quickstart always adds them.");

        section("report", "Problem reports.");
        REPORT_BY_PLAYERS = toggle("report.byPlayers", true,
                "Whether everybody can use /storynpcs report and feedback, which save a file on the server. Otherwise only operators and those with a StoryNPCs permission can.");

        section("naturalSpawn", "NPCs that appear by themselves near players, as your natural spawn rules say.");
        NATURAL_SPAWN_ENABLED = toggle("naturalSpawn.enabled", true,
                "Whether new wild NPCs appear. Those already there stay until they despawn.");
        NATURAL_SPAWN_CHECK_SECONDS = whole("naturalSpawn.checkSeconds", 10, 1, 3600,
                "How often a wild NPC may appear in each dimension.");
        NATURAL_SPAWN_MAX_PER_DIMENSION = whole("naturalSpawn.maxPerDimension", 0, 0, 10_000,
                "The most wild NPCs in one dimension, for all rules together. 0 is no limit besides those of the rules.");
        NATURAL_SPAWN_BLOCKED_DIMENSIONS = ids("naturalSpawn.blockedDimensions",
                "Dimensions where no wild NPCs appear, whatever the rules say.", "minecraft:the_nether", "othermod:*");

        section("chunkLoader", "NPCs with the job of keeping chunks loaded.");
        CHUNK_LOADER_ENABLED = toggle("chunkLoader.enabled", true,
                "Whether NPCs with that job keep chunks loaded. When it is off, they let go of the chunks they hold. On again, one in a chunk that is not loaded starts when a player comes near.");
        CHUNK_LOADER_MAX_RADIUS = whole("chunkLoader.maxRadiusChunks", 3, 0, CHUNK_LOADER_RADIUS_LIMIT,
                "The most chunks in each direction that one NPC keeps loaded. 0 is only the chunk it stands in.");

        section("farmer", "NPCs with the job of a farmer.");
        FARMER_MAX_RADIUS = whole("farmer.maxRadiusBlocks", 16, 1, 32,
                "The largest field of a farmer, in blocks from its middle. A larger radius in the file of an NPC counts as this.");

        section("history", "Earlier versions of content files, painted skins and buildings.");
        HISTORY_VERSIONS = whole("history.versions", FileHistory.KEEP, 0, 500,
                "How many are kept of each file. 0 keeps none.");

        section("dialogue", "Conversations.");
        tunables("dialogue.");

        section("script", "Scripts of NPCs and blocks.");
        SCRIPT_ENABLED = toggle("script.enabled", true,
                "Whether scripts run. Without them their NPCs and blocks do everything else as usual.");
        SCRIPT_COMMAND_PERMISSION = whole("script.commandPermission", 2, 0, 4,
                "Operator level of the commands that scripts and scenes run. 2 is that of a command block. By command, nobody can set it higher than their own level.");
        SCRIPT_STOP_AFTER_FAILURES = whole("script.stopAfterFailures", 3, 1, 1000,
                "A script that fails or is too slow this many times in a row is stopped.");
        tunables("script.");

        section("lifepath", "Lifepath. It is not made for this Minecraft version yet, so these settings do nothing.");
        LIFEPATH_ENABLED = toggle("lifepath.enabled", true,
                "Whether conversations, quests and NPCs work together with Lifepath. Without it their conditions about skills, species and specializations are not met, and skill XP is left out. Lifepath is not made for this Minecraft version yet, so this does nothing.");
        LIFEPATH_MULTIPLY_XP = toggle("lifepath.multiplyXp", false,
                "Whether the XP multipliers of Lifepath count for skill XP that quests and NPCs give. Without them players get exactly the amount that is shown. Lifepath is not made for this Minecraft version yet, so this does nothing.");

        section("irons_spellbooks", "Iron's Spells 'n Spellbooks. It is not made for this Minecraft version yet, so these settings do nothing.");
        IRONS_SPELLS_ENABLED = toggle("irons_spellbooks.enabled", true,
                "Whether conversations, quests and NPCs work together with Iron's Spells 'n Spellbooks. Without it NPCs cast none of its spells, conditions about spells are not met, and scrolls as a reward are left out. The mod is not made for this Minecraft version yet, so this does nothing.");
        IRONS_SPELLS_NPCS_CAST = toggle("irons_spellbooks.npcsCast", true,
                "Whether NPCs cast the spells that their authors gave them. Without it they fight with everything else they have.");
        IRONS_SPELLS_NPC_DAMAGE_PERCENT = whole("irons_spellbooks.npcDamagePercent", 100, 0, 1000,
                "Damage of the spells that NPCs cast, in percent of what the spell does by itself.");
        IRONS_SPELLS_NOT_FOR_NPCS = ids("irons_spellbooks.notForNpcs",
                "Spells that no NPC casts, whatever its author chose.", "irons_spellbooks:fireball", "othermod:*");
        section("farmersdelight", "Farmer's Delight. It is not made for this Minecraft version yet, so these settings do nothing.");
        FARMERS_DELIGHT_ENABLED = toggle("farmersdelight.enabled", true,
                "Whether NPCs and quests work together with Farmer's Delight. Without it cooks rest, and meals do not count for quests. The mod is not made for this Minecraft version yet, so this does nothing.");
        FARMERS_DELIGHT_COOK_RADIUS = whole("farmersdelight.cookRadiusBlocks", 16, 1, 32,
                "How far a cook looks for its cooking pot and its chests, in blocks. A larger radius in the file of an NPC counts as this.");

        section("schematic", "Buildings.");
        BUILD_ENABLED = toggle("schematic.build.enabled", true,
                "Whether anything is built, by commands, blocks, zones and NPCs. What is half done waits until you turn it on again.");
        BUILD_MAX_ACTIVE = whole("schematic.build.maxActive", 4, 1, 64,
                "The most buildings going up at the same time, besides those that NPCs build by hand.");
        tunables("schematic.");

        section("sim", "How much NPCs do, by the distance to the nearest player. For servers with very many NPCs.");
        section("sim.band", "How far each group of NPCs reaches, in blocks from the nearest player. Each number must be at least as high as the one before it.");
        section("sim.budget", "How often NPCs of each group do something, in ticks (20 are a second). 1 is every tick, -1 is never.");
        tunables("sim.");
    }

    public static final ModConfigSpec SPEC = FILE.build();

    private ServerSettings() {}

    // ---- how a setting is declared ----

    private static void section(String name, String about) {
        FILE.comment(about).translation(LANG + name).push(name);
        FILE.pop(name.split("\\.").length);
    }

    private static void tunables(String prefix) {
        RuntimeTunables.keys().forEach((name, tunable) -> {
            if (name.startsWith(prefix) && tunable.about() != null) {
                TUNABLES.put(name, whole(name, tunable.defaultValue(), tunable.min(), tunable.max(), tunable.about()));
            }
        });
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

    /** See {@link Dice}. */
    private static Setting<String> dice(String name, Dice normally, String about) {
        return add(name, about, Dice.ALLOWED, List.of("1d20", "2d6", "1d100", Dice.NONE_WORD),
                file(name, about, " For example: 1d20, 2d6, 1d100 or none. Default: " + normally).define(name, normally.toString(),
                        value -> value instanceof String text && Dice.parse(text).isPresent()),
                text -> Dice.parse(text).map(Dice::toString));
    }

    /** One word, such as the name of an objective. */
    private static Setting<String> word(String name, String normally, String about) {
        java.util.regex.Pattern word = java.util.regex.Pattern.compile("[A-Za-z0-9_.+-]{1,64}");
        return add(name, about, "a word", List.of(),
                file(name, about, " Default: " + normally).define(name, normally,
                        value -> value instanceof String text && word.matcher(text).matches()),
                text -> Optional.of(text).filter(value -> word.matcher(value).matches()));
    }

    /** A name that players read; empty at first, which stands for the usual text. */
    private static Setting<String> words(String name, String about) {
        return add(name, about, "up to " + WORDS_LIMIT + " characters", List.of(),
                file(name, about).define(name, "", value -> value instanceof String text && isWords(text)),
                text -> Optional.of(text).filter(ServerSettings::isWords));
    }

    private static boolean isWords(String text) {
        return text.length() <= WORDS_LIMIT && text.equals(text.strip())
                && text.chars().noneMatch(letter -> Character.isISOControl(letter) || letter == '\u00a7');
    }

    private static Setting<String> zone(String name, String normally, String about) {
        return add(name, about, "server, or a time zone such as Europe/Bucharest", List.of(SERVER_ZONE),
                file(name, about, " Default: " + normally).define(name, normally,
                        value -> value instanceof String text && zone(text).isPresent()),
                text -> zone(text).map(known -> text));
    }

    private static Optional<ZoneId> zone(String text) {
        try {
            return Optional.of(text.equals(SERVER_ZONE) ? ZoneId.systemDefault() : ZoneId.of(text));
        } catch (DateTimeException unknown) {
            return Optional.empty();
        }
    }

    /** What a skill check rolls that names no dice of its own. */
    public static Dice checkDice() { return Dice.parse(CHECKS_DICE.get()).orElse(Dice.D20); }

    /** The clock for the times and days of world events. */
    public static ZoneId eventsZone() {
        return isLoaded() ? zone(EVENTS_TIME_ZONE.get()).orElseGet(ZoneId::systemDefault) : ZoneId.systemDefault();
    }

    /** When days and weeks begin for quests, quest boards, dungeons and ranking boards. */
    public static RepeatSchedule daySchedule() {
        if (!isLoaded()) return RepeatSchedule.utcDefault();
        return new RepeatSchedule(zone(DAYS_TIME_ZONE.get()).orElse(ZoneOffset.UTC),
                DAYS_START_HOUR.get().intValue(), DAYS_WEEK_START.get());
    }

    /** One of some words; {@code normally} is among them. */
    @SafeVarargs
    private static <E extends Enum<E>> Setting<E> choice(String name, E normally, String about, E... words) {
        List<String> names = Stream.of(words).map(Enum::name).toList();
        return add(name, about, String.join(", ", names), names,
                file(name, about, " Default: " + normally).defineEnum(name, normally, words),
                text -> Stream.of(words).filter(word -> word.name().equalsIgnoreCase(text)).findFirst());
    }

    /** A list that is empty at first. */
    private static IdListSetting ids(String name, String about, String... examples) { return ids(name, about, false, examples); }

    /** Ids and tags of items. */
    private static IdListSetting items(String name, String about, String... examples) { return ids(name, about, true, examples); }

    private static IdListSetting ids(String name, String about, boolean items, String... examples) {
        return ids(name, about, items, examples.length == 0 ? "" : " For example: " + inFile(List.of(examples)), List.of(),
                examples.length == 0 ? "othermod:*" : examples[0]);
    }

    private static IdListSetting ids(String name, String about, List<String> normally) {
        return ids(name, about, false, " Default: " + inFile(normally), normally, normally.getFirst());
    }

    private static String inFile(List<String> ids) { return "[\"" + String.join("\", \"", ids) + "\"]"; }

    @SuppressWarnings("unchecked") // the entries are checked to be strings
    private static IdListSetting ids(String name, String about, boolean items, String comment, List<String> normally, String example) {
        var value = (ModConfigSpec.ConfigValue<List<String>>) (ModConfigSpec.ConfigValue<?>)
                file(name, about, comment)
                        .defineListAllowEmpty(name, normally, () -> example,
                                entry -> entry instanceof String id && IdListSetting.isEntry(id, items));
        IdListSetting setting = new IdListSetting(name, about, items, value);
        ALL.put(name, setting);
        return setting;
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

    /** How the NPCs of this server grow with their level. */
    public static LevelGrowth levelGrowth() {
        return new LevelGrowth(curve(LEVELS_HEALTH_PER_LEVEL, LEVELS_ELITE_HEALTH, LEVELS_BOSS_HEALTH),
                curve(LEVELS_DAMAGE_PER_LEVEL, LEVELS_ELITE_DAMAGE, LEVELS_BOSS_DAMAGE),
                curve(LEVELS_XP_PER_LEVEL, LEVELS_ELITE_XP, LEVELS_BOSS_XP));
    }

    private static LevelGrowth.Curve curve(Setting<Long> perLevel, Setting<Long> elite, Setting<Long> boss) {
        return new LevelGrowth.Curve(perLevel.get().intValue(), elite.get().intValue(), boss.get().intValue());
    }

    /** Only while a world is open. */
    public static boolean isLoaded() { return SPEC.isLoaded(); }

    /** NeoForge reads a changed file after half a second; the rest is for a busy machine. */
    static final long RECENT_NANOS = Duration.ofSeconds(2).toNanos();

    /**
     * Call this after the game read the file again. It reads on a thread of its own, so a setting changed in just that
     * moment falls back to the old value, and the next change would write the old value to the file for good.
     *
     * @return whether a change was lost and is back; then {@link #save} writes it, on the thread of the server
     */
    public static boolean keepRecentChanges() { return keepRecentChanges(System.nanoTime()); }

    static boolean keepRecentChanges(long nanoTime) {
        if (!isLoaded()) return false;
        boolean lost = false;
        for (Setting<?> setting : ALL.values()) lost |= setting.keepRecentChange(nanoTime);
        return lost;
    }

    /**
     * In the game of a player: takes over what the server changed since they joined. Nothing is written to a file.
     * In single player both share the same settings already.
     */
    public static <T> void followServer(Setting<T> setting, T value) {
        if (isLoaded() && ServerLifecycleHooks.getCurrentServer() == null && !setting.get().equals(value)) setting.put(value);
    }

    /** Writes the file. The game then reports a changed config, as after a change on the disk. */
    public static void save() { SPEC.save(); }
}

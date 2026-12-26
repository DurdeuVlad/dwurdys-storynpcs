package com.storynpcs.lite;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueSession;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.progression.QuestProgressState.Status;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.persistence.TradeStateRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import com.storynpcs.yaml.YamlDefinitionLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** The mod's own starter pack, played through with Lite's rules. */
class LiteRulesTest {
    private static final NamespacedId FIREWOOD = NamespacedId.of("storynpcs:firewood");
    private static final NamespacedId BOUNTY = NamespacedId.of("storynpcs:bounty_goblins");
    private static final String GOBLIN = "storynpcs:goblin_raider";
    private static final String CAPTAIN = "storynpcs:guard_captain";

    @TempDir Path folder;
    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final Someone player = new Someone();
    private LiteQuests quests;
    private LiteDialogues dialogues;
    private LiteShops shops;
    private NpcDefinition speaker;

    @BeforeEach void load() throws Exception {
        var result = new YamlDefinitionLoader(registry)
                .loadDirectory(Path.of("../src/main/resources/data/storynpcs/definitions"));
        assertTrue(result.isValid(), result.formatReport());
        restart();
    }

    private void restart() {
        quests = new LiteQuests(registry, new ProgressionRepository(folder), Clock.systemUTC(), Logger.getAnonymousLogger());
        shops = new LiteShops(registry, quests, new TradeStateRepository(folder.resolve("shops")));
        dialogues = new LiteDialogues(registry, quests, shops, Logger.getAnonymousLogger());
    }

    private Status status(NamespacedId quest) {
        return quests.progress(player).peekQuestState(quest).getStatus();
    }

    private DialogueSession talk(String npc) {
        quests.talkedTo(player, npc);
        speaker = registry.getNpc(NamespacedId.of(npc)).orElseThrow();
        return dialogues.open(player, speaker, UUID.randomUUID()).orElseThrow();
    }

    private DialogueSession say(DialogueSession session, String text) {
        DialogueEdge edge = dialogues.options(player, speaker, session).stream()
                .filter(e -> e.getText().equals(text)).findFirst().orElseThrow();
        return dialogues.choose(player, speaker, session, edge).orElseThrow();
    }

    private List<String> answers(DialogueSession session) {
        return dialogues.options(player, speaker, session).stream().map(DialogueEdge::getText).toList();
    }

    private void accept() {
        say(say(talk(CAPTAIN), "Looking for work. Any bounties available?"), "I'll handle it right away.");
    }

    private void killGoblin() {
        quests.killed(player, "minecraft:zombie", tag -> false, GOBLIN, "storynpcs:goblins");
    }

    @Test void aQuestFromTheFirstWordToTheReward() {
        accept();
        assertEquals(Status.IN_PROGRESS, status(BOUNTY));
        killGoblin();
        killGoblin();
        assertTrue(answers(talk(CAPTAIN)).contains("About those goblins..."));
        assertEquals(Status.IN_PROGRESS, status(BOUNTY), "reported back too early");
        killGoblin();
        assertEquals(List.of(), player.given, "the reward comes from the captain");
        assertTrue(answers(talk(CAPTAIN)).contains("The goblins are dealt with."));
        assertEquals(Status.COMPLETED, status(BOUNTY));
        assertEquals(List.of("4 minecraft:emerald", "30 xp"), player.given);
        int before = registry.getFaction(NamespacedId.of("storynpcs:town_guard")).orElseThrow().getDefaultPoints();
        assertEquals(before + 100, quests.progress(player).getFactionScore(NamespacedId.of("storynpcs:town_guard"), 0));
    }

    @Test void progressSurvivesARestart() {
        accept();
        killGoblin();
        killGoblin();
        restart();
        assertEquals(2, quests.progress(player).peekQuestState(BOUNTY).getCount("kill_goblins"));
        killGoblin();
        talk(CAPTAIN);
        assertEquals(Status.COMPLETED, status(BOUNTY));
    }

    @Test void handingOverTakesTheItemsOnce() {
        assertTrue(quests.start(player, FIREWOOD));
        player.held = 7;
        talk("storynpcs:merchant");
        assertEquals(7, player.held);
        player.held = 20;
        quests.scan(player);
        assertEquals(20, player.held, "the logs go to Barnaby, not into thin air");
        talk("storynpcs:merchant");
        assertEquals(12, player.held);
        assertEquals(Status.COMPLETED, status(FIREWOOD));
        assertEquals(List.of("2 minecraft:emerald", "10 xp"), player.given);
    }

    @Test void aRewardIsNotGivenTwiceAfterACrash() {
        accept();
        killGoblin();
        killGoblin();
        killGoblin();
        // The server died right after the emeralds: they are marked as given, the quest is not finished.
        quests.change(player, p -> {
            p.getQuestState(BOUNTY).incrementCount("report", 1);
            p.getDeliveredQuestRewards().computeIfAbsent(BOUNTY, k -> new HashSet<>())
                    .add("0|ITEM|minecraft:emerald|4");
        });
        restart();
        quests.resume(player);
        assertEquals(List.of("30 xp"), player.given);
        assertEquals(Status.COMPLETED, status(BOUNTY));
    }

    @Test void anAnswerFromAnOldWindowDoesNothing() {
        DialogueSession old = say(talk(CAPTAIN), "Looking for work. Any bounties available?");
        DialogueEdge accept = dialogues.options(player, speaker, old).getFirst();
        assertTrue(dialogues.choose(player, speaker, old, accept).isPresent());
        assertTrue(dialogues.choose(player, speaker, old, accept).isEmpty());
        assertEquals(1, player.started);
    }

    @Test void whatLiteLeavesOutIsNamed() {
        assertTrue(answers(talk("storynpcs:merchant")).contains("Show me your wares."));
        assertFalse(answers(talk("storynpcs:mercenary")).contains("Let's talk terms."), "hiring needs the mod");
        assertTrue(LiteCheck.missing(registry).stream().anyMatch(s -> s.contains("Let's talk terms.")));
        assertTrue(LiteCheck.missing(registry).stream().noneMatch(s -> s.contains("wares")));
    }

    private LiteShops.Offer swords() throws Exception {
        return shops.offers(player, registry.getNpc(NamespacedId.of("storynpcs:merchant")).orElseThrow(), 0).stream()
                .filter(o -> o.listing().getListingId().equals("iron_sword")).findFirst().orElseThrow();
    }

    @Test void theStockIsOneForAllAndSurvivesARestart() throws Exception {
        LiteShops.Offer seenEarly = swords();
        assertTrue(shops.sell(player, swords(), 0));
        restart();
        assertEquals(1, swords().sold());
        assertTrue(shops.sell(player, seenEarly, 0));
        assertFalse(shops.sell(player, seenEarly, 0), "an old window can't buy a third of two");
        assertTrue(swords().soldOut());
    }

    @Test void anOfferForFriendsIsHiddenAndCannotBeBought() throws Exception {
        LiteShops.Offer seen = swords();
        NamespacedId guard = NamespacedId.of("storynpcs:town_guard");
        seen.listing().setRequiredFaction(guard);
        seen.listing().setRequiredFactionPoints(quests.progress(player).getFactionScore(guard,
                registry.getFaction(guard).orElseThrow().getDefaultPoints()) + 50);
        assertThrows(java.util.NoSuchElementException.class, this::swords);
        assertFalse(shops.sell(player, seen, 0));
        quests.adjustFaction(player, guard, 50);
        assertTrue(shops.sell(player, swords(), 0));
    }

    @Test void anOfferThatIsGoneAfterAReloadCannotBeBought() throws Exception {
        LiteShops.Offer seen = swords();
        registry.clear();
        new YamlDefinitionLoader(registry).loadDirectory(Path.of("../src/main/resources/data/storynpcs/definitions"));
        assertFalse(shops.sell(player, seen, 0));
    }

    @Test void aFileThatCannotBeWrittenChangesNothing() throws Exception {
        accept();
        killGoblin();
        try (var files = Files.walk(folder)) {
            for (Path p : files.filter(Files::isRegularFile).toList()) {
                Files.delete(p);
                Files.createDirectories(p.resolve("in the way"));
            }
        }
        assertThrows(RuntimeException.class, this::killGoblin);
        assertEquals(1, quests.progress(player).peekQuestState(BOUNTY).getCount("kill_goblins"));
    }

    private static final class Someone implements QuestPlayer {
        final UUID id = UUID.randomUUID();
        final List<String> given = new ArrayList<>();
        int held;
        int started;

        @Override public UUID id() { return id; }
        @Override public int held(QuestObjective o) { return held; }
        @Override public boolean take(QuestObjective o, int amount) {
            if (held < amount) return false;
            held -= amount;
            return true;
        }
        @Override public int carried(String itemId) { return 0; }
        @Override public boolean isAt(String target) { return false; }
        @Override public int level() { return 0; }
        @Override public boolean isNight() { return false; }
        @Override public boolean hasPermission(String node) { return false; }
        @Override public OptionalInt score(String objective) { return OptionalInt.empty(); }
        @Override public void giveItem(String itemId, int amount) { given.add(amount + " " + itemId); }
        @Override public void giveExperience(int amount) { given.add(amount + " xp"); }
        @Override public void runCommand(String command) { given.add(command); }
        @Override public void questStarted(Quest quest) { started++; }
        @Override public void questProgress(Quest quest, QuestObjective objective, int count) { }
        @Override public void questCompleted(Quest quest) { }
    }

    /** The file an admin gets and the list the plugin goes by must not drift apart. */
    @Test void configFileHoldsEverySettingWithItsDefault() throws Exception {
        java.util.Map<String, Object> inFile = new java.util.TreeMap<>();
        try (var in = Settings.class.getResourceAsStream("/config.yml")) {
            java.util.Map<String, java.util.Map<String, Object>> sections = new org.yaml.snakeyaml.Yaml().load(in);
            sections.forEach((section, keys) -> keys.forEach((key, value) -> inFile.put(section + "." + key, value)));
        }
        java.util.Map<String, Object> known = new java.util.TreeMap<>();
        Settings.ALL.forEach(key -> known.put(key.path(), key.standard()));
        assertEquals(known, inFile);
    }

    @Test void settingThatDoesNotFitFallsBackWithAWarning() {
        Settings settings = new Settings();
        java.util.List<String> warnings = new java.util.ArrayList<>();
        java.util.Map<String, Object> file = java.util.Map.of("conversations.reachBlocks", 500,
                "sidebar.enabled", "maybe", "sidebar.quests", 7);
        settings.read(file::get, warnings::add);
        assertEquals(8, settings.amount(Settings.REACH));
        assertTrue(settings.on(Settings.SIDEBAR));
        assertEquals(7, settings.amount(Settings.SIDEBAR_QUESTS));
        assertEquals(2, warnings.size());
    }
}

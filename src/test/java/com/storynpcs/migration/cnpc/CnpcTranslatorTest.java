package com.storynpcs.migration.cnpc;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueAction;
import com.storynpcs.domain.dialogue.DialogueEdge;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.dialogue.DialogueNode;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.faction.FactionStanding;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcInventory;
import com.storynpcs.domain.npc.NpcStats;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.migration.ConflictPolicy;
import com.storynpcs.migration.DefinitionImporter;
import com.storynpcs.migration.ImportReport;
import com.storynpcs.migration.ImportSource;
import com.storynpcs.migration.RegistryImportSink;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Small CustomNPCs worlds, saved through the same service as the game uses, so a
 * reference to something missing fails here too.
 */
class CnpcTranslatorTest {

    @TempDir
    Path progress;

    private final DefinitionRegistry registry = new DefinitionRegistry();
    private final Map<String, Map<String, String>> files = new TreeMap<>();

    private ImportReport run() {
        var service = new StoryNpcsApplicationService(registry, new ProgressionRepository(progress),
                new com.storynpcs.api.event.EventPublisher());
        var importer = new DefinitionImporter();
        var sink = new RegistryImportSink(service, registry);
        var source = new ImportSource(ImportSource.Kind.CUSTOMNPCS_TEXT_EXPORT, "test", 1, "test");
        ImportReport report = importer.apply(importer.plan(source, ConflictPolicy.SKIP, files, sink), sink);
        assertThat(report.failureReason()).isEmpty();
        return report;
    }

    private static List<String> losses(ImportReport report) {
        return new CnpcImportSummary(report).losses().stream().map(CnpcImportSummary.Loss::line).toList();
    }

    private void npc(String name, String more) {
        files.computeIfAbsent("clones", f -> new LinkedHashMap<>())
                .put("clones/1/" + name + files.get("clones").size() + ".json", "{\"Name\": \"" + name + "\"" + more + "}");
    }

    private void dialog(int id, String text, String more) {
        files.computeIfAbsent("dialogs", f -> new LinkedHashMap<>()).put("dialogs/Town/" + id + ".json",
                "{\"DialogId\": " + id + ", \"DialogTitle\": \"T" + id + "\", \"DialogText\": \"" + text + "\"" + more + "}");
    }

    private void quest(int id, String more) {
        files.computeIfAbsent("quests", f -> new LinkedHashMap<>()).put("quests/Town/" + id + ".json",
                "{\"Title\": \"Q" + id + "\", \"Text\": \"Do it\"" + more + "}");
    }

    private static String options(int... targets) {
        StringBuilder out = new StringBuilder(", \"Options\": [");
        for (int i = 0; i < targets.length; i++) {
            out.append(i == 0 ? "" : ", ").append("{\"OptionSlot\": ").append(i).append(", \"Option\": {\"Title\": \"to ")
                    .append(targets[i]).append("\", \"OptionType\": 1, \"DialogColor\": 14737632, \"Dialog\": ")
                    .append(targets[i]).append("}}");
        }
        return out.append("]").toString();
    }

    private static String talksAbout(int... dialogs) {
        StringBuilder out = new StringBuilder(", \"NPCDialogOptions\": [");
        for (int i = 0; i < dialogs.length; i++) {
            out.append(i == 0 ? "" : ", ").append("{\"DialogSlot\": ").append(i)
                    .append(", \"NPCDialog\": {\"Dialog\": ").append(dialogs[i]).append(", \"OptionType\": 1}}");
        }
        return out.append("]").toString();
    }

    private static NamespacedId id(String path) {
        return NamespacedId.of("cnpc:" + path);
    }

    private NpcDefinition npc(String path) { return registry.getNpc(id(path)).orElseThrow(); }
    private DialogueGraph dialog(int id) { return registry.getDialogue(id("dialog_" + id)).orElseThrow(); }
    private Quest quest(int id) { return registry.getQuest(id("quest_" + id)).orElseThrow(); }

    private static DialogueEdge answer(DialogueGraph graph, int dialog, int index) {
        return graph.getNodes().get("dialog_" + dialog).getOptions().get(index);
    }

    // ---- dialogs ----

    @Test
    @DisplayName("Dialogs that follow each other become the lines of one conversation, a circle included")
    void oneConversation() {
        npc("Mara", talksAbout(1));
        dialog(1, "Hello @p", options(2, 3));
        dialog(2, "Yes", options(4));
        dialog(3, "No", "");
        dialog(4, "Again?", options(1));
        run();

        assertThat(registry.getAllDialogues()).hasSize(1);
        DialogueGraph graph = dialog(1);
        assertThat(graph.getEntryNodeId()).isEqualTo("dialog_1");
        assertThat(graph.getNodes()).containsOnlyKeys("dialog_1", "dialog_2", "dialog_3", "dialog_4");
        assertThat(graph.getNodes().get("dialog_1").getText()).isEqualTo("Hello @player");
        assertThat(answer(graph, 1, 0).getTargetNodeId()).isEqualTo("dialog_2");
        assertThat(answer(graph, 4, 0).getTargetNodeId()).as("back to the start").isEqualTo("dialog_1");
        assertThat(npc("mara").getDialogueId()).isEqualTo(id("dialog_1"));
        assertThat(npc("mara").getMoreDialogues()).isEmpty();
    }

    @Test
    @DisplayName("A dialog that several conversations lead to is there once, and answers go on with it")
    void sharedDialog() {
        npc("Mara", talksAbout(1, 2));
        dialog(1, "A", options(3));
        dialog(2, "B", options(3));
        dialog(3, "Shared", options(4));
        dialog(4, "After it", "");
        run();

        assertThat(registry.getAllDialogues()).hasSize(3);
        assertThat(dialog(3).getNodes()).containsOnlyKeys("dialog_3", "dialog_4");
        for (int start : new int[] {1, 2}) {
            assertThat(answer(dialog(start), start, 0).getActions()).singleElement().satisfies(action -> {
                assertThat(action.getType()).isEqualTo(DialogueAction.Type.OPEN_DIALOGUE);
                assertThat(action.getTarget()).isEqualTo("cnpc:dialog_3");
            });
        }
        assertThat(npc("mara").getMoreDialogues()).containsExactly(id("dialog_2"));
    }

    @Test
    @DisplayName("Dialogs that only lead to each other are not forgotten")
    void circleWithoutStart() {
        dialog(7, "Tick", options(8));
        dialog(8, "Tock", options(7));
        run();
        assertThat(registry.getAllDialogues()).hasSize(1);
        assertThat(dialog(7).getNodes()).containsOnlyKeys("dialog_7", "dialog_8");
    }

    @Test
    @DisplayName("A dialog that a condition asks about stays a conversation of its own")
    void askedForByCondition() {
        npc("Mara", talksAbout(1));
        dialog(1, "A", options(2, 3));
        dialog(2, "Secret", "");
        dialog(3, "Knows it", ", \"AvailabilityDialog\": 1, \"AvailabilityDialogId\": 2");
        run();
        assertThat(registry.getAllDialogues()).hasSize(2);
        assertThat(answer(dialog(1), 1, 1).getConditions()).singleElement().satisfies(condition -> {
            assertThat(condition.getType().name()).isEqualTo("DIALOGUE_SEEN");
            assertThat(condition.getTarget()).isEqualTo("cnpc:dialog_2");
        });
    }

    @Test
    @DisplayName("What a dialog does happens when its line is said, and each kind of answer ends as it did")
    void effectsAndAnswers() {
        npc("Mara", talksAbout(1));
        quest(5, "");
        dialog(1, "&aHi &z", ", \"DialogQuest\": 5, \"DialogCommand\": \"/give @dp minecraft:apple\", "
                + "\"DialogSound\": \"minecraft:block.bell.use\", "
                + "\"OptionFactions1\": 1, \"OptionFaction1Points\": 40, \"DecreaseFaction1Points\": 1b, "
                + "\"Options\": ["
                + "{\"OptionSlot\": 0, \"Option\": {\"Title\": \"Bye\", \"OptionType\": 0, \"DialogColor\": 16711680}},"
                + "{\"OptionSlot\": 1, \"Option\": {\"Title\": \"Shop\", \"OptionType\": 3}},"
                + "{\"OptionSlot\": 2, \"Option\": {\"Title\": \"Boom\", \"OptionType\": 4, \"DialogCommand\": \"/summon minecraft:pig ~ ~ ~\"}},"
                + "{\"OptionSlot\": 3, \"Option\": {\"Title\": \"Off\", \"OptionType\": 2}},"
                + "{\"OptionSlot\": 4, \"Option\": {\"Title\": \"Gone\", \"OptionType\": 1, \"Dialog\": 99}}]");
        ImportReport report = run();

        DialogueNode line = dialog(1).getNodes().get("dialog_1");
        assertThat(line.getText()).isEqualTo("\u00a7aHi &z");
        assertThat(line.getSound()).isEqualTo("minecraft:block.bell.use");
        assertThat(line.getActions()).extracting(a -> a.getType() + " " + a.getTarget() + " " + a.getValue())
                .containsExactly("START_QUEST cnpc:quest_5 ", "EXECUTE_COMMAND give %player% minecraft:apple ",
                        "ADJUST_FACTION cnpc:faction_1 -40");
        assertThat(line.getOptions()).extracting(DialogueEdge::getText).containsExactly("\u00a74Bye", "Shop", "Boom");
        assertThat(line.getOptions().get(1).getActions()).extracting(DialogueAction::getType)
                .containsExactly(DialogueAction.Type.OPEN_ROLE, DialogueAction.Type.CLOSE_DIALOGUE);
        assertThat(line.getOptions().get(2).getActions().get(0).getTarget())
                .isEqualTo("execute at %player% run summon minecraft:pig ~ ~ ~");
        assertThat(losses(report)).anyMatch(loss -> loss.contains("\"Gone\"") && loss.contains("dialog 99"));
        assertThat(registry.getFaction(id("faction_1")).orElseThrow().getName()).isEqualTo("Neutral");
    }

    @Test
    @DisplayName("Conditions keep their meaning")
    void conditions() {
        npc("Mara", talksAbout(1));
        quest(2, "");
        dialog(1, "Only then", ", \"AvailabilityQuest\": 1, \"AvailabilityQuestId\": 2, "
                + "\"AvailabilityQuest2\": 4, \"AvailabilityQuest2Id\": 2, "
                + "\"AvailabilityFaction\": 1, \"AvailabilityFactionId\": 0, \"AvailabilityFactionStance\": 0, "
                + "\"AvailabilityFaction2\": 2, \"AvailabilityFaction2Id\": 0, \"AvailabilityFaction2Stance\": 2, "
                + "\"AvailabilityDayTime\": 1, \"AvailabilityMinPlayerLevel\": 7, "
                + "\"AvailabilityScoreboardObjective\": \"fame\", \"AvailabilityScoreboardType\": 2, \"AvailabilityScoreboardValue\": 3, "
                + "\"AvailabilityQuest3\": 1, \"AvailabilityQuest3Id\": 77");
        ImportReport report = run();
        assertThat(dialog(1).getAvailability())
                .extracting(c -> c.getType() + " " + c.getTarget() + " " + c.getOperator() + " " + c.getValue())
                .containsExactly("QUEST_STATUS cnpc:quest_2 == COMPLETED", "QUEST_STATUS cnpc:quest_2 != IN_PROGRESS",
                        "FACTION_STANDING cnpc:faction_0 == FRIENDLY", "FACTION_POINTS cnpc:faction_0 >= 500",
                        "SCOREBOARD fame > 3", "TIME_OF_DAY NIGHT == ", "PLAYER_LEVEL LEVEL >= 7");
        assertThat(losses(report)).anyMatch(loss -> loss.contains("quest 77"));
    }

    // ---- quests ----

    @Test
    @DisplayName("A quest asks for the same, is handed in to the same NPC and gives the same")
    void itemQuest() {
        npc("Old Tom", "");
        quest(1, ", \"Type\": 0, \"CompleteText\": \"Thanks, {player}\", \"CompleterNpc\": \"Old Tom\", \"LeaveItems\": 0b, "
                + "\"Items\": {\"NpcMiscInv\": [{\"Slot\": 0b, \"id\": \"minecraft:oak_log\", \"count\": 5}, "
                + "{\"Slot\": 1b, \"id\": \"minecraft:oak_log\", \"Count\": 3b}]}, \"QuestRepeat\": 4, \"RewardExp\": 20, "
                + "\"Rewards\": {\"NpcMiscInv\": [{\"Slot\": 0b, \"id\": \"minecraft:emerald\", \"count\": 2, "
                + "\"components\": {\"minecraft:custom_name\": \"\\\"Gem\\\"\"}}]}, "
                + "\"QuestFactionPoints\": {\"OptionFactions1\": 0, \"OptionFaction1Points\": 10}, "
                + "\"QuestCommand\": \"say hi {player}\", \"NextQuestId\": 2");
        quest(2, ", \"Type\": 2, \"QuestCompletion\": 1, \"QuestDialogs\": [{\"Slot\": \"minecraft:zombie\", \"Value\": 4}, "
                + "{\"Slot\": \"Old Tom\", \"Value\": 1}, {\"Slot\": \"Nobody\", \"Value\": 1}]");
        ImportReport report = run();

        Quest quest = quest(1);
        assertThat(quest.getCompletionText()).isEqualTo("Thanks, @player");
        assertThat(quest.getRepeatType()).isEqualTo(Quest.RepeatType.DAILY);
        assertThat(quest.getObjectives()).extracting(o -> o.getType() + " " + o.getTarget() + " " + o.getRequiredCount())
                .containsExactly("COLLECT_ITEM minecraft:oak_log 8", "TALK_TO_NPC cnpc:old_tom 1");
        assertThat(quest.getObjectives().get(0).isConsume()).isTrue();
        assertThat(quest.getRewards()).extracting(r -> r.getType() + " " + r.getTarget() + " " + r.getAmount())
                .containsExactly("EXPERIENCE xp 20", "ITEM minecraft:emerald 2", "FACTION_POINTS cnpc:faction_0 10",
                        "COMMAND say hi %player% 1", "COMMAND storynpcs quest start cnpc:quest_2 %player% 1");
        assertThat(quest.getRewards().get(1).getType()).isEqualTo(QuestReward.Type.ITEM);
        assertThat(quest.getRewards().get(1).getItemData()).isEqualTo("{\"minecraft:custom_name\":\"\\\"Gem\\\"\"}");
        assertThat(quest(2).getObjectives()).extracting(o -> o.getType() + " " + o.getTarget() + " " + o.getRequiredCount())
                .containsExactly("KILL_ENTITY minecraft:zombie 4", "KILL_ENTITY cnpc:old_tom 1");
        assertThat(losses(report)).anyMatch(loss -> loss.contains("\"Nobody\""));
    }

    @Test
    @DisplayName("A quest to read dialogs is advanced by the lines themselves")
    void dialogQuest() {
        npc("Mara", talksAbout(1));
        quest(3, ", \"Type\": 1, \"QuestCompletion\": 1, \"QuestDialogs\": [{\"Slot\": 0, \"Integer\": 2}]");
        dialog(1, "Hello", ", \"DialogQuest\": 3" + options(2));
        dialog(2, "The story", "");
        run();
        assertThat(quest(3).getObjectives()).singleElement().satisfies(objective -> {
            assertThat(objective.getType()).isEqualTo(QuestObjective.Type.CUSTOM);
            assertThat(objective.getId()).isEqualTo("dialog_2");
        });
        assertThat(dialog(1).getNodes().get("dialog_2").getActions()).singleElement().satisfies(action -> {
            assertThat(action.getType()).isEqualTo(DialogueAction.Type.ADVANCE_QUEST);
            assertThat(action.getValue()).isEqualTo("dialog_2");
        });
    }

    @Test
    @DisplayName("A quest without anything to do still comes over, with a note")
    void emptyQuest() {
        quest(9, ", \"Type\": 0, \"CompleterNpc\": \"Somebody\"");
        assertThat(losses(run())).anyMatch(loss -> loss.startsWith("Quest 9") && loss.contains("add an objective")
                && loss.contains("Somebody"));
        assertThat(quest(9).getObjectives()).hasSize(1);
    }

    // ---- scenes ----

    @Test
    @DisplayName("Scenes with the same name become one, and the losses are named")
    void scenes() {
        npc("Mara", scene("Greet", 0, "0 say Hello {player}\n2 move to 10 64 -5\n5 animate wave\n9 animate sit\n"
                + "10 rotate Old Tom\n11 follow Old Tom\n12 equip main minecraft:apple\n13 command /give @p apple\n"
                + "14 stats walking_speed 10\n15 faction 1\n16 throw minecraft:egg\nnonsense"));
        npc("Old Tom", scene("greet", 3, "3 say Well\n4 attack Nobody\n4 command noppes scene start Other One"));
        ImportReport report = run();

        var scene = registry.getScene(id("scene_greet")).orElseThrow();
        assertThat(scene.getSteps()).extracting(s -> s.atSeconds() + " " + s.npc() + " " + s.action() + " " + s.value())
                .containsExactly("0.0 cnpc:mara SAY Hello @player", "2.0 cnpc:mara WALK 10 64 -5",
                        "5.0 cnpc:mara ANIMATE wave 4", "9.0 cnpc:mara POSE SITTING", "10.0 cnpc:mara LOOK cnpc:old_tom",
                        "11.0 cnpc:mara FOLLOW cnpc:old_tom", "12.0 cnpc:mara EQUIP minecraft:apple",
                        "13.0 cnpc:mara COMMAND give @p apple", "14.0 cnpc:mara SPEED 0.5",
                        "15.0 cnpc:mara FACTION cnpc:faction_1", "3.0 cnpc:old_tom SAY Well",
                        "4.0 cnpc:old_tom COMMAND storynpcs scene start cnpc:scene_other One");
        assertThat(losses(report)).anySatisfy(loss -> assertThat(loss).startsWith("Scene \"Greet\"")
                .contains("16 throw minecraft:egg", "nonsense", "4 attack Nobody", "the key that starts it"));
    }

    private static String scene(String name, int button, String lines) {
        return ", \"NpcScenes\": {\"Scenes\": [{\"Name\": \"" + name + "\", \"Lines\": \"" + lines
                + "\", \"Enabled\": 1b, \"Button\": " + button + ", \"Ticks\": 0}]}";
    }

    // ---- scripts ----

    @Test
    @DisplayName("Scripts come over as they are, with the files they share")
    void scripts() {
        files.put("script_files", Map.of("scripts/ecmascript/lib.js", "function greeting(p) { return 'Hi ' + p.name; }"));
        String own = "function init(e) { e.npc.storeddata.put('a', 1); }\nfunction interact(e) { e.npc.say(greeting(e.player)); }";
        npc("Coder", scripts(1, script(own, "lib.js")));
        npc("Second", scripts(1, script(own, "lib.js"), script("", "lib.js"), script("function tick(e) {", "")));
        npc("Off", scripts(0, script("function died(e) { e.npc.fly(); e.setCanceled(true); print(e.damage); }\n"
                + "function meleeAttack(e) { var File = Java.type('java.io.File'); e.npc.executeCommand('noppes clone x'); }",
                "gone.js")));
        ImportReport report = run();

        var coder = registry.getNpc(id("coder")).orElseThrow().getScripts();
        var second = registry.getNpc(id("second")).orElseThrow().getScripts();
        assertThat(coder).hasSize(1);
        assertThat(second).hasSize(3).startsWith(coder.getFirst());
        var script = registry.getScript(coder.getFirst()).orElseThrow();
        assertThat(script.getId().toString()).startsWith("cnpc:script_coder_");
        assertThat(script.getDialect()).isEqualTo(com.storynpcs.domain.script.ScriptDefinition.Dialect.CUSTOMNPCS);
        assertThat(script.isEnabled()).isTrue();
        assertThat(script.getHooks()).containsExactlyInAnyOrder("init", "interact");
        assertThat(script.getSource()).startsWith("// from lib.js\nfunction greeting").contains(own);
        assertThat(registry.getScript(second.get(1)).orElseThrow().getId().toString()).startsWith("cnpc:script_lib_");
        assertThat(registry.getScript(second.get(2)).orElseThrow().isEnabled()).as("broken").isFalse();
        var off = registry.getScript(registry.getNpc(id("off")).orElseThrow().getScripts().getFirst()).orElseThrow();
        assertThat(off.isEnabled()).isFalse();
        assertThat(off.getHooks()).containsExactly("killed");
        assertThat(losses(report)).noneMatch(loss -> loss.startsWith("Script of Coder"))
                .anyMatch(loss -> loss.startsWith("Script of Second") && loss.contains("cannot read it"))
                .anyMatch(loss -> loss.startsWith("Off") && loss.contains("gone.js"))
                .anySatisfy(loss -> assertThat(loss).startsWith("Script of Off").contains("calls fly,", "setCanceled",
                        "how much damage", "java.io.File", "meleeAttack never runs", "noppes clone x"));
    }

    private static String scripts(int enabled, String... scripts) {
        return ", \"ScriptEnabled\": " + enabled + "b, \"ScriptLanguage\": \"ECMAScript\", \"Scripts\": ["
                + String.join(", ", scripts) + "]";
    }

    private static String script(String text, String file) {
        return "{\"Script\": \"" + text + "\", \"Console\": [], \"ScriptList\": ["
                + (file.isEmpty() ? "" : "{\"Line\": \"" + file + "\"}") + "]}";
    }

    // ---- factions ----

    @Test
    @DisplayName("Two factions can be each other's enemies")
    void enemies() {
        files.put("factions", Map.of("factions.dat", "{NPCFactions: ["
                + "{Slot: 3, Name: \"Town\", Color: 255, NeutralPoints: 100, FriendlyPoints: 900, DefaultPoints: 1000, AttackFactions: [{Integer: 4}]},"
                + "{Slot: 4, Name: \"Raiders\", Color: 16711680, NeutralPoints: 500, FriendlyPoints: 1500, DefaultPoints: 0, HideFaction: 1b, AttackFactions: [{Integer: 3}]}]}"));
        npc("Guard", ", \"FactionID\": 3, \"AttackOtherFactions\": 1b");
        npc("Raider", ", \"FactionID\": 4, \"AttackOtherFactions\": 1b");
        npc("Lost", ", \"FactionID\": 1");
        ImportReport report = run();
        Faction town = registry.getFaction(id("faction_3")).orElseThrow();
        Faction raiders = registry.getFaction(id("faction_4")).orElseThrow();
        assertThat(town.getRelationships()).containsExactly(Map.entry(id("faction_4"), FactionStanding.HOSTILE));
        assertThat(raiders.getRelationships()).containsExactly(Map.entry(id("faction_3"), FactionStanding.HOSTILE));
        assertThat(town.getStandingForPoints(town.getDefaultPoints())).isEqualTo(FactionStanding.FRIENDLY);
        assertThat(raiders.getStandingForPoints(raiders.getDefaultPoints())).isEqualTo(FactionStanding.HOSTILE);
        assertThat(npc("lost").getFactionId()).as("deleted in CustomNPCs").isNull();
        assertThat(losses(report)).anyMatch(loss -> loss.contains("hidden from players"));
    }

    // ---- NPCs ----

    @Test
    @DisplayName("Looks, fighting, behaviour, voice and drops")
    void npcSettings() {
        npc("\u0218tefan", ", \"id\": \"customnpcs:customnpcalex\", \"Size\": 8, \"UsingSkinUrl\": 1b, "
                + "\"SkinUsername\": {name: \"Notch\"}, \"MaxHealth\": 80, \"AttackStrenght\": 9, \"MoveSpeed\": 6, "
                + "\"PotionEffect\": 19, \"PotionDuration\": 4, \"PotionAmp\": 1, \"SpawnCycle\": 0, "
                + "\"MovingState\": 2, \"MovingPatern\": 1, \"MovingPathNew\": [{Array: [I; 1, 64, 2]}, {Array: [I; 5, 64, 2]}], "
                + "\"DoorInteract\": 0, \"OnAttack\": 3, \"MoveState\": 1, \"BossBar\": 1, \"BossColor\": 2, "
                + "\"NpcLines\": {\"Lines\": [{\"Line\": \"Psst @p\", \"Song\": \"\", \"Slot\": 0}]}, "
                + "\"NpcStepSound\": \"minecraft:block.wool.step\", "
                + "\"Weapons\": [{\"Slot\": 0b, \"id\": \"minecraft:bow\", \"count\": 1}, {\"Slot\": 1b, \"id\": \"minecraft:arrow\", \"count\": 1}], "
                + "\"pSpeed\": 20, \"pDamage\": 7, \"BurstCount\": 3, "
                + "\"NpcInv\": [{\"Slot\": 4b, \"id\": \"minecraft:gold_ingot\", \"count\": 3}], "
                + "\"DropChance\": [{\"Slot\": 4, \"Integer\": 0.2f}], \"MinExp\": 2, \"MaxExp\": 6, "
                + "\"Scripts\": [{\"Script\": \"function init(){}\"}]");
        ImportReport report = run();
        NpcDefinition npc = npc("stefan");
        assertThat(npc.getDisplay().getName()).isEqualTo("\u0218tefan");
        assertThat(npc.getDisplay().getModelSize()).isEqualTo(8);
        assertThat(npc.getDisplay().getVariant().wire()).isEqualTo("alex");
        assertThat(npc.getDisplay().getSkinSource()).isEqualTo(NpcDisplay.SkinSource.PLAYER);
        assertThat(npc.getDisplay().getSkinPlayer()).isEqualTo("Notch");
        assertThat(npc.getDisplay().getBossBarColor()).isEqualTo(NpcDisplay.BossBarColor.RED);
        assertThat(npc.getStats().getMaxHealth()).isEqualTo(80);
        assertThat(npc.getStats().getMovementSpeed()).isEqualTo(0.3);
        assertThat(npc.getStats().getDefeat().getMode()).as("comes back, as in CustomNPCs")
                .isEqualTo(NpcStats.Defeat.Mode.HIDE);
        assertThat(npc.getStats().getMelee().getEffectId()).isEqualTo("minecraft:poison");
        assertThat(npc.getStats().getMelee().getEffectDurationTicks()).isEqualTo(80);
        assertThat(npc.getStats().getRanged().isEnabled()).isTrue();
        assertThat(npc.getStats().getRanged().getProjectileSpeed()).isEqualTo(2.0);
        assertThat(npc.getAi().getMovementType()).isEqualTo(NpcAi.MovementType.PATHING);
        assertThat(npc.getAi().getWaypointPath().getWaypoints()).hasSize(2);
        assertThat(npc.getAi().isAttackOnSight()).isFalse();
        assertThat(npc.getAi().isDoorBust()).isTrue();
        assertThat(npc.getAi().getAnimationStance()).isEqualTo(NpcAi.AnimationStance.SITTING);
        assertThat(npc.getVoice().linesFor(NpcVoice.Moment.IDLE)).containsExactly("Psst @player");
        assertThat(npc.getVoice().soundFor(NpcVoice.Cue.STEP)).contains("minecraft:block.wool.step");
        assertThat(npc.getInventory().getEquipment()).containsOnlyKeys(NpcInventory.ItemSlot.RIGHT_HAND,
                NpcInventory.ItemSlot.PROJECTILE);
        assertThat(npc.getInventory().getDrops().get(0).getItem().count()).isEqualTo(3);
        assertThat(npc.getInventory().getDrops().get(0).getChancePercent()).isEqualTo(1);
        assertThat(losses(report)).singleElement().asString()
                .contains("bursts of 3").contains("0.2%");
    }

    @Test
    @DisplayName("Healers, guards, summoners and item givers keep their lists")
    void jobs() {
        npc("Rat", "");
        npc("Nurse", ", \"NpcJob\": 2, \"HealerType\": 0b, \"HealerRange\": 12, \"HealerSpeed\": 40, \"BeaconEffects\": ["
                + "{\"Slot\": 10, \"Integer\": 1}, {\"Slot\": 12, \"Integer\": 0}, {\"Slot\": 99, \"Integer\": 0}]");
        npc("Watch", ", \"NpcJob\": 3, \"GuardTargets\": [{\"Line\": \"entity.minecraft.zombie\"}, "
                + "{\"Line\": \"entity.somemod.cave.ghoul\"}, {\"Line\": \"Zombie\"}]");
        npc("Piper", ", \"NpcJob\": 6, \"SpawnerType\": 1, \"SpawnerDoesntDie\": 1b, \"DespawnOnTargetLost\": 0b, "
                + "\"SpawnerData\": [{\"slot\": 0, \"tab\": 1, \"name\": \"Rat\"}, {\"slot\": 1, \"tab\": 1, \"name\": \"Ghost\"}]");
        npc("Mason", ", \"NpcJob\": 10");
        npc("Baker", ", \"NpcJob\": 4, \"igCooldownType\": 1, \"igGivingMethod\": 1, \"igCooldown\": 10, "
                + "\"igAvailability\": {\"AvailabilityMinPlayerLevel\": 5}, \"igJobInventory\": {\"NpcMiscInv\": ["
                + "{\"Slot\": 0b, \"id\": \"minecraft:bread\", \"count\": 3}, {\"Slot\": 1b, \"id\": \"minecraft:cake\", \"count\": 1}]}");
        ImportReport report = run();

        JobConfig nurse = npc("nurse").getJob();
        assertThat(nurse.getHealEffects()).extracting(effect -> effect.effect() + " " + effect.amplifier())
                .containsExactly("minecraft:regeneration 1", "minecraft:fire_resistance 0");
        assertThat(nurse.getHealWho()).isEqualTo(JobConfig.HealWho.FRIENDS);
        assertThat(nurse.getHealAmount()).isZero();
        assertThat(nurse.getEffectRadiusBlocks()).isEqualTo(12);
        assertThat(nurse.getTickPeriod()).isEqualTo(40);

        JobConfig watch = npc("watch").getJob();
        assertThat(watch.guardsAgainst(NamespacedId.of("minecraft:zombie"), true, false)).isTrue();
        assertThat(watch.guardsAgainst(NamespacedId.of("somemod:cave.ghoul"), true, false)).isTrue();
        assertThat(watch.guardsAgainst(NamespacedId.of("minecraft:creeper"), true, false)).isFalse();

        JobConfig piper = npc("piper").getJob();
        assertThat(piper.getSpawns()).extracting(NamespacedId::toString).containsExactly("cnpc:rat");
        assertThat(piper.getSpawnWhen()).isEqualTo(JobConfig.SpawnWhen.FIGHTING);
        assertThat(piper.isSpawnsLeave()).isFalse();

        JobConfig mason = npc("mason").getJob();
        assertThat(mason.getType()).isEqualTo(JobType.BUILDER);
        assertThat(mason.getBuildSchematicId()).as("works at the Building Sites nearby").isNull();

        JobConfig baker = npc("baker").getJob();
        assertThat(baker.getGifts()).extracting(gift -> gift.count() + " " + gift.itemId())
                .containsExactly("3 minecraft:bread", "1 minecraft:cake");
        assertThat(baker.getGiftMode()).isEqualTo(JobConfig.GiftMode.ALL);
        assertThat(baker.getGiftRepeat()).isEqualTo(JobConfig.GiftRepeat.ONCE);
        assertThat(baker.getGiftConditions()).hasSize(1);
        assertThat(losses(report)).hasSize(3)
                .anyMatch(loss -> loss.contains("number 99")).anyMatch(loss -> loss.contains("\"Zombie\""))
                .anyMatch(loss -> loss.contains("\"Ghost\"")).anyMatch(loss -> loss.contains("replaces those who die"));
    }

    @Test
    @DisplayName("Hiring and room in the bank cost the item they did before")
    void pricesInAnyItem() {
        files.put("banks", Map.of("bank.dat", "{Data:[{BankID:7,Username:\"Mill vault\",StartSlots:1,MaxSlots:3,"
                + "BankCurrency:{NpcMiscInv:[{Slot:1b,id:\"minecraft:gold_ingot\",count:5},"
                + "{Slot:2b,id:\"minecraft:diamond\",count:2}]}}]}"));
        npc("Teller", ", \"Role\": 3, \"RoleBankID\": 7");
        npc("Sellsword", ", \"Role\": 2, \"MercenaryDayRates\": [{\"Slot\": 0, \"Integer\": 2}], "
                + "\"MercenaryInv\": {\"NpcMiscInv\": [{\"Slot\": 0b, \"id\": \"minecraft:gold_ingot\", \"count\": 4}]}");
        ImportReport report = run();
        assertThat(npc("teller").getBanker().getTabUpgradeCost()).isEqualTo(5);
        assertThat(npc("teller").getBanker().getTabUpgradeItem()).hasToString("minecraft:gold_ingot");
        assertThat(npc("sellsword").getCompanion().getWageAmount()).isEqualTo(4);
        assertThat(npc("sellsword").getCompanion().getWageItem()).hasToString("minecraft:gold_ingot");
        assertThat(losses(report)).singleElement().asString().contains("other prices").contains("5 x minecraft:gold_ingot");
    }

    @Test
    @DisplayName("The body of a mob with its texture, and the proportions of a human body")
    void bodies() {
        npc("Rex", ", \"Texture\": \"minecraft:textures/entity/fox/snow_fox.png\", "
                + "\"NpcModelData\": {\"EntityName\": \"minecraft:fox\"}");
        npc("Dwarf", ", \"NpcModelData\": {"
                + "\"HeadConfig\": {\"ScaleX\": 1.5f, \"ScaleY\": 1.5f, \"ScaleZ\": 1.5f}, "
                + "\"LegsConfig\": {\"ScaleX\": 1.0f, \"ScaleY\": 0.5f, \"ScaleZ\": 1.0f, \"TransY\": 0.4f}, "
                + "\"Legs2Config\": {\"ScaleX\": 1.0f, \"ScaleY\": 0.5f, \"ScaleZ\": 1.0f, \"TransY\": 0.4f}}");
        ImportReport report = run();
        NpcDisplay fox = npc("rex").getDisplay();
        assertThat(fox.mobId()).isEqualTo("minecraft:fox");
        assertThat(fox.getMobTexture()).isEqualTo("minecraft:textures/entity/fox/snow_fox.png");
        assertThat(npc("dwarf").getDisplay().isMob()).isFalse();
        assertThat(npc("dwarf").getDisplay().getBodyScale()).containsOnly(
                Map.entry(com.storynpcs.domain.npc.NpcBodyLimb.HEAD, new com.storynpcs.domain.npc.NpcLimbScale(1.5f, 1.5f, 1.5f)),
                Map.entry(com.storynpcs.domain.npc.NpcBodyLimb.LEGS, new com.storynpcs.domain.npc.NpcLimbScale(1, 0.5f, 1)));
        assertThat(losses(report)).isEmpty();
    }

    @Test
    @DisplayName("A shop has its second price, merges a price split over both slots, and names offers it cannot keep")
    void shop() {
        files.put("markets", Map.of("markets/Smith.json", "{\"TraderSold\": {\"NpcMiscInv\": ["
                + "{\"Slot\": 0b, \"id\": \"minecraft:iron_sword\", \"count\": 1}, {\"Slot\": 1b, \"id\": \"minecraft:bread\", \"count\": 4},"
                + "{\"Slot\": 2b, \"id\": \"minecraft:cake\", \"count\": 1}]}, \"TraderCurrency\": {\"NpcMiscInv\": ["
                + "{\"Slot\": 0b, \"id\": \"minecraft:emerald\", \"count\": 5}, {\"Slot\": 18b, \"id\": \"minecraft:coal\", \"count\": 2},"
                + "{\"Slot\": 1b, \"id\": \"minecraft:emerald\", \"count\": 1}, {\"Slot\": 19b, \"id\": \"minecraft:emerald\", \"count\": 2}]}}"));
        npc("Smith", ", \"Role\": 1, \"TraderMarket\": \"Smith\"");
        ImportReport report = run();
        assertThat(npc("smith").getTrader().getListings())
                .extracting(l -> l.getOfferCount() + " " + l.getOfferItemId() + " for " + l.getPriceCount() + " "
                        + l.getPriceItemId() + " + " + l.getSecondaryPriceCount() + " " + l.getSecondaryPriceItemId())
                .containsExactly("1 minecraft:iron_sword for 5 minecraft:emerald + 2 minecraft:coal",
                        "4 minecraft:bread for 3 minecraft:emerald + 0 null");
        assertThat(losses(report)).anyMatch(loss -> loss.contains("minecraft:cake") && loss.contains("no price"));
    }

    @Test
    @DisplayName("The dialog role becomes a conversation, after the NPC's own dialogs")
    void dialogRole() {
        npc("Mara", ", \"Role\": 7, \"RoleDialog\": \"Ask me\", \"RoleOptions\": [{\"Slot\": 1, \"Value\": \"Who are you?\"}], "
                + "\"RoleOptionTexts\": [{\"Slot\": 1, \"Value\": \"Mara.\"}]" + talksAbout(1));
        dialog(1, "Busy", "");
        run();
        assertThat(npc("mara").getDialogueId()).isEqualTo(id("dialog_1"));
        assertThat(npc("mara").getMoreDialogues()).containsExactly(id("mara_talk"));
        DialogueGraph talk = registry.getDialogue(id("mara_talk")).orElseThrow();
        assertThat(talk.getNodes().get("answer_1").getText()).isEqualTo("Mara.");
    }

    @Test
    @DisplayName("Two NPCs with one name both come over")
    void sameName() {
        npc("Guard", "");
        npc("Guard", "");
        run();
        assertThat(registry.getAllNpcs()).extracting(n -> n.getId().toString())
                .containsExactlyInAnyOrder("cnpc:guard", "cnpc:guard_2");
    }

    @Test
    @DisplayName("A damaged file does not stop the others, and is named")
    void damagedFile() {
        npc("Mara", talksAbout(1, 2));
        dialog(1, "Fine", "");
        dialog(2, "Broken", ", \"DialogSound\": ");
        ImportReport report = run();
        assertThat(npc("mara").getDialogueId()).isEqualTo(id("dialog_1"));
        assertThat(losses(report)).anyMatch(loss -> loss.startsWith("dialogs/Town/2.json: not brought over"))
                .anyMatch(loss -> loss.startsWith("Mara: ") && loss.contains("dialog 2"));
    }

    @Test
    @DisplayName("Files are read as the older Minecraft wrote them, although this one reads NBT text more strictly")
    void textOfOlderMinecraft() {
        npc("Mara", ", \"Texture\": \"minecraft:a\", \"Title\": \"a\tb \\\\ \\\"c\\\" \\n\", "
                + "\"Motion\": [0.0d, -0.0784000015258789d, 1.0E-4d], \"UUID\": [I;1,-2,3,-4], \"L\": [L;1L,2L], "
                + "\"B\": [B;1b,2b], \"Bad\": NaNd, \"Far\": Infinityd, \"Empty\": [\n]" + talksAbout(1));
        dialog(1, "two\nlines", "");
        ImportReport report = run();
        assertThat(losses(report)).isEmpty();
        assertThat(npc("mara").getDisplay().getTitle()).isEqualTo("a\tb \\ \"c\"");
        assertThat(dialog(1).getNodes().get("dialog_1").getText()).isEqualTo("two\nlines");
    }

    @Test
    @DisplayName("Importing twice changes nothing the second time")
    void again() {
        npc("Mara", talksAbout(1));
        dialog(1, "Hi", "");
        run();
        npc("mara").getDisplay().setTitle("edited");
        ImportReport second = run();
        assertThat(second.count(ImportReport.StepResult.Outcome.APPLIED)).isZero();
        assertThat(npc("mara").getDisplay().getTitle()).isEqualTo("edited");
    }

    // ---- folder ----

    @Test
    @DisplayName("Files are recognised by what they say, wherever they lie; other files are left alone")
    void folder(@TempDir Path root) throws Exception {
        Files.createDirectories(root.resolve("npcs"));
        Files.createDirectories(root.resolve("playerdata"));
        Files.writeString(root.resolve("npcs/Bram.json"), "{\"Name\": \"Bram\", \"NpcJob\": 0}");
        Files.writeString(root.resolve("3.json"), "{\"DialogTitle\": \"a\", \"DialogText\": \"two\nlines\"}");
        Files.writeString(root.resolve("notes.json"), "{\"hello\": 1}");
        Files.writeString(root.resolve("playerdata/x.json"), "{\"DialogTitle\": 1, \"DialogText\": 1}");
        var factions = new net.minecraft.nbt.CompoundTag();
        factions.put("NPCFactions", new net.minecraft.nbt.ListTag());
        net.minecraft.nbt.NbtIo.writeCompressed(factions, root.resolve("factions.dat"));
        var read = CnpcFolder.read(root);
        assertThat(read).containsOnlyKeys("clones", "dialogs", "factions");
        files.putAll(read);
        run();
        assertThat(dialog(3).getNodes().get("dialog_3").getText()).isEqualTo("two\nlines");
    }

    @Test
    void aLossManyShareIsToldOnce() {
        for (String name : List.of("Ana", "Bo", "Cy", "Di", "Ed")) {
            npc(name, ", \"Texture\": \"customnpcs:textures/entity/humanmale/steve.png\", \"Motion\": [], \"Air\": 300s"
                    + ("Bo".equals(name) ? ", \"LinkedNpcName\": \"Guard\"" : ""));
        }
        ImportReport report = run();
        assertThat(losses(report)).hasSize(2)
                .first().asString().startsWith("Ana, Bo, Cy and 2 more: the skin is part of CustomNPCs");
        assertThat(losses(report).get(1)).isEqualTo("Bo: the link to the NPC \"Guard\"");
        assertThat(new CnpcImportSummary(report).fullText())
                .contains("  left out, only about the living entity: Air, Motion\n");
    }

    // ---- places and recipes ----

    private static final String PLACES = "{lastID:3,NPCTransportCategories:["
            + "{CategoryId:1,CategoryTitle:\"Coast\",CategoryLocations:["
            + "{Id:1,Name:\"Millbrook\",Type:1,PosX:0.5d,PosY:64.0d,PosZ:0.5d,DimensionType:\"minecraft:overworld\"},"
            + "{Id:2,Name:\"Harbour\",Type:0,PosX:100.0d,PosY:64.0d,PosZ:20.0d,DimensionType:\"minecraft:overworld\"},"
            + "{Id:3,Name:\"Nether gate\",Type:2,PosX:5.0d,PosY:70.0d,PosZ:5.0d,DimensionType:\"minecraft:the_nether\"}]},"
            + "{CategoryId:2,CategoryTitle:\"Sky\",CategoryLocations:["
            + "{Id:4,Name:\"Tower\",Type:1,PosX:9.0d,PosY:200.0d,PosZ:9.0d,DimensionType:\"minecraft:overworld\"}]}]}";

    @Test
    @DisplayName("Transporters bring players to the other places of their category")
    void transporters() {
        files.put("transport", Map.of("transport.dat", PLACES));
        npc("Ferryman", ", \"Role\": 4, \"TransporterId\": 2");
        npc("Gatekeeper", ", \"Role\": 4, \"TransporterId\": 3");
        assertThat(losses(run())).isEmpty();

        var ferryman = registry.getNpc(NamespacedId.of("cnpc:ferryman")).orElseThrow().getTransporter();
        assertThat(ferryman.getStationId()).isEqualTo(NamespacedId.of("cnpc:place_2"));
        assertThat(ferryman.getOfferedDestinationIds())
                .containsExactly(NamespacedId.of("cnpc:place_1"), NamespacedId.of("cnpc:place_3"));
        assertThat(ferryman.getDiscovery().name()).isEqualTo("NEARBY");
        assertThat(registry.getNpc(NamespacedId.of("cnpc:gatekeeper")).orElseThrow().getTransporter().getDiscovery()
                .name()).isEqualTo("TALK");
        var gate = registry.getTransportLocation(NamespacedId.of("cnpc:place_3")).orElseThrow();
        assertThat(gate.getName()).isEqualTo("Nether gate");
        assertThat(gate.getDimensionId()).isEqualTo(NamespacedId.of("minecraft:the_nether"));
        assertThat(gate.isLockedUntilFound()).isTrue();
        assertThat(registry.getTransportLocation(NamespacedId.of("cnpc:place_1")).orElseThrow().isOpenToAll()).isTrue();
    }

    @Test
    @DisplayName("A transporter without its places says what is missing")
    void transporterWithoutPlaces() {
        npc("Ferryman", ", \"Role\": 4, \"TransporterId\": 2");
        assertThat(losses(run())).singleElement().asString().contains("transport.dat");
        assertThat(registry.getNpc(NamespacedId.of("cnpc:ferryman")).orElseThrow().getTransporter()).isNull();
    }

    private static String recipe(String name, int width, int height, int global, String item, String... materials) {
        StringBuilder text = new StringBuilder("{Id:\"customnpcs:" + name + "\",Name:\"" + name + "\",Width:" + width
                + ",Height:" + height + ",Global:" + global + "b,IgnoreNBT:0b,IgnoreDamage:0b,Item:" + item + ",Materials:[");
        for (int slot = 0; slot < materials.length; slot++) {
            text.append(slot == 0 ? "" : ",").append("{Slot:").append(slot).append("b")
                    .append(materials[slot].isEmpty() ? "" : ",id:\"" + materials[slot] + "\",Count:1b").append("}");
        }
        return text + "]}";
    }

    @Test
    @DisplayName("Recipes keep their shape: small ones fit a 3x3 grid, the big ones of the bench a 4x4 grid")
    void recipes() {
        String planks = "minecraft:oak_planks";
        files.put("recipes", Map.of("recipes.dat", "{Version:1,LastId:3,Data:["
                + recipe("npc_wand", 2, 3, 1, "{id:\"customnpcs:npcwand\",Count:1b}", "minecraft:bread") + ","
                + recipe("hook", 1, 2, 1, "{id:\"minecraft:tripwire_hook\",Count:2b}", "minecraft:iron_ingot",
                        "minecraft:stick") + ","
                + recipe("big_door", 2, 4, 0, "{id:\"minecraft:oak_door\",Count:8b}", planks, planks, planks, "",
                        planks, planks, planks, planks) + ","
                + recipe("soul", 1, 1, 0, "{id:\"customnpcs:npcsoulstoneempty\",Count:1b}", planks) + "]}"));
        assertThat(losses(run())).singleElement().asString().contains("\"soul\"").contains("an item of CustomNPCs");

        var hook = registry.getRecipe(NamespacedId.of("cnpc:recipe_hook")).orElseThrow();
        assertThat(hook.isCraftingTable()).isTrue();
        assertThat(hook.getOutputCount()).isEqualTo(2);
        assertThat(hook.getGrid()).containsExactly("minecraft:iron_ingot", "", "", "minecraft:stick", "", "", "", "", "");
        var door = registry.getRecipe(NamespacedId.of("cnpc:recipe_big_door")).orElseThrow();
        assertThat(door.isCraftingTable()).isFalse();
        assertThat(door.getGrid()).containsExactly(planks, planks, "", "", planks, "", "", "", planks, planks, "", "",
                planks, planks, "", "");
        assertThat(registry.getAllRecipes()).hasSize(2);
    }

    // ---- NPCs in the world ----

    @Test
    @DisplayName("An NPC in the world uses the clone it is equal to, and gets its own definition otherwise")
    void standing() {
        npc("Guard", "");
        files.put("standing", new LinkedHashMap<>(Map.of("world/overworld 1 64 1", "{Name:\"Guard\"}")));
        files.get("standing").put("world/overworld 5 64 1", "{Name:\"Guard\",Title:\"Captain\"}");
        var importer = new DefinitionImporter();
        var service = new StoryNpcsApplicationService(registry, new ProgressionRepository(progress),
                new com.storynpcs.api.event.EventPublisher());
        var sink = new RegistryImportSink(service, registry);
        var plan = importer.plan(new ImportSource(ImportSource.Kind.CUSTOMNPCS_TEXT_EXPORT, "test", 1, "test"),
                ConflictPolicy.SKIP, files, sink);
        assertThat(importer.apply(plan, sink).failureReason()).isEmpty();

        assertThat(plan.placed()).containsEntry("world/overworld 1 64 1", id("guard"))
                .containsEntry("world/overworld 5 64 1", id("guard_2"));
        assertThat(npc("guard_2").getDisplay().getTitle()).isEqualTo("Captain");

        // A second import finds both again.
        var again = importer.plan(new ImportSource(ImportSource.Kind.CUSTOMNPCS_TEXT_EXPORT, "test", 1, "test"),
                ConflictPolicy.SKIP, files, sink);
        assertThat(again.placed()).isEqualTo(plan.placed());
    }

    // ---- blocks in the world ----

    private void block(int x, String block, String state, String data) {
        files.computeIfAbsent("blocks", f -> new LinkedHashMap<>()).put("world/overworld " + x + " 64 1",
                "{dimension:\"minecraft:overworld\",block:\"" + block + "\",state:{" + state + "},data:{x:" + x
                        + ",y:64,z:1" + (data.isEmpty() ? "" : "," + data) + "}}");
    }

    private CnpcTranslator.PlacedBlock placed(int x) {
        return CnpcTranslator.translate(files, new CnpcItemReader() {
            @Override
            public java.util.Optional<CnpcItem> read(net.minecraft.nbt.CompoundTag stack) { return java.util.Optional.empty(); }

            @Override
            public boolean hasBlock(String name) { return !name.contains("diamond"); }
        }, (family, id) -> false, java.util.Set.of()).blocks().get("world/overworld " + x + " 64 1");
    }

    private static List<String> lost(CnpcTranslator.PlacedBlock block) {
        return block.notes().stream().filter(note -> note.action()
                == com.storynpcs.migration.FieldMappingRegistry.Action.UNSUPPORTED).map(note -> note.note()).toList();
    }

    @SuppressWarnings("unchecked")
    private static <T extends com.storynpcs.domain.block.BlockSettings> T settings(CnpcTranslator.PlacedBlock block, String kind) {
        assertThat(block.block()).startsWith("storynpcs:" + kind.toLowerCase(java.util.Locale.ROOT));
        return (T) com.storynpcs.domain.block.BlockKind.valueOf(kind).read(block.settings());
    }

    @Test
    @DisplayName("Placed blocks keep their settings")
    void blocks() {
        dialog(4, "Hi", "");
        block(1, "npcmailbox2", "rotation:\"1\"", "");
        block(2, "npccarpentybench", "rotation:\"0\"", "");
        block(3, "npcborder", "rotation:\"0\"", "BorderHeight:6,BorderMessage:\"Stop\",BorderAvailability:{AvailabilityDialog:1,AvailabilityDialogId:4}");
        block(4, "npcborder", "rotation:\"0\"", "BorderHeight:900,BorderMessage:\"availability.areaNotAvailble\"");
        block(5, "npcredstoneblock", "", "BlockOnRange:5,BlockOffRange:9,BlockIsDetailed:1b,BlockOnRangeX:1,BlockOnRangeY:2,"
                + "BlockOnRangeZ:3,BlockOffRangeX:4,BlockOffRangeY:5,BlockOffRangeZ:6,AvailabilityDialog:1,AvailabilityDialogId:4");
        block(6, "npcwaypoint", "", "LocationName:\"Old Mill\",LocationRange:7");
        block(7, "npccopyblock", "", "Name:\"My House\",Width:3s,Height:4s,Length:5s");
        block(8, "npcbuilderblock", "rotation:\"2\"", "SchematicName:\"House_small.schematic\",Rotation:3,YOffset:-1,Enabled:1b,Finished:0b");

        assertThat(placed(1).block()).isEqualTo("storynpcs:mailbox[facing=east]");
        assertThat(placed(2).block()).isEqualTo("storynpcs:carpentry_bench[facing=north]");
        com.storynpcs.domain.block.BorderSettings border = settings(placed(3), "BORDER");
        assertThat(border.getHeight()).isEqualTo(6);
        assertThat(border.getMessage()).isEqualTo("Stop");
        assertThat(border.getConditions()).singleElement().extracting(c -> c.getTarget()).isEqualTo("cnpc:dialog_4");
        com.storynpcs.domain.block.BorderSettings open = settings(placed(4), "BORDER");
        assertThat(open.getMessage()).isEmpty();
        assertThat(open.getConditions()).as("everybody may pass").singleElement().extracting(c -> c.getValue()).isEqualTo("0");
        assertThat(lost(placed(4))).singleElement().asString().contains("900");
        com.storynpcs.domain.block.RedstoneSettings signal = settings(placed(5), "REDSTONE_BLOCK");
        assertThat(List.of(signal.getOnX(), signal.getOnY(), signal.getOnZ(), signal.getOffX(), signal.getOffY(),
                signal.getOffZ(), signal.getConditions().size())).containsExactly(1, 2, 3, 4, 5, 6, 1);
        com.storynpcs.domain.block.LocationSettings mill = settings(placed(6), "QUEST_LOCATION");
        assertThat(mill.getName() + mill.getRange()).isEqualTo("Old Mill7");
        com.storynpcs.domain.block.CopySettings copy = settings(placed(7), "COPY_BLOCK");
        assertThat(copy.getName() + copy.getWidth() + copy.getHeight() + copy.getLength()).isEqualTo("my_house345");
        com.storynpcs.domain.block.BuilderSettings site = settings(placed(8), "BUILDER_BLOCK");
        assertThat(site.getBuilding()).hasToString("storynpcs:house_small");
        assertThat(site.getStart() + " " + site.getBuilder() + " " + site.getTurns() + " " + site.getOffsetY())
                .isEqualTo("PLAYER_NEAR NPCS 3 -1");
    }

    @Test
    @DisplayName("Scripted blocks and doors bring their scripts, looks and memory")
    void scriptedBlocks() {
        String script = "Scripts:[{Script:\"function redstone(e) { e.block.setLight(e.power); } function broken(e) {}\"}],"
                + "ScriptLanguage:\"ECMAScript\",ScriptEnabled:1b";
        block(1, "npcscripted", "", script + ",ScriptBlockModelBlock:\"minecraft:oak_planks\",LightValue:7,IsPassible:1b,"
                + "BlockPowering:3,Text1:{Text:\"Shop\"},ScaleX:1.0f,NeoForgeData:{CustomNPCsData:{opened:3,by:\"Tom\"}}");
        block(2, "npcscripteddoor", "half:\"lower\",facing:\"west\",hinge:\"right\",open:\"true\",powered:\"false\"",
                script + ",ScriptDoorBlockModel:\"minecraft:iron_door\"");
        block(4, "npcscripted", "", "ScriptBlockModel:{id:\"minecraft:diamond\",count:1}");

        com.storynpcs.domain.block.ScriptedSettings block = settings(placed(1), "SCRIPTED_BLOCK");
        assertThat(block.getLook() + block.getLight() + block.isSolid() + block.getPower())
                .isEqualTo("minecraft:oak_planks7false3");
        assertThat(placed(1).memory().getDoubleOr("opened", 0.0)).isEqualTo(3);
        assertThat(lost(placed(1))).singleElement().asString().contains("Shop");
        assertThat(placed(2).block()).isEqualTo("storynpcs:scripted_door[half=lower,facing=west,hinge=right,open=true]");
        com.storynpcs.domain.block.DoorSettings door = settings(placed(2), "SCRIPTED_DOOR");
        assertThat(door.getLook()).hasToString("minecraft:iron_door");
        assertThat(door.getScripts()).isEqualTo(block.getScripts()).hasSize(1);
        assertThat(lost(placed(4))).singleElement().asString().contains("minecraft:diamond");

        ImportReport report = run();
        var made = registry.getScript(block.getScripts().getFirst()).orElseThrow();
        assertThat(made.getHooks()).containsExactly("redstone");
        assertThat(made.getCapabilities()).contains("block.change").doesNotContain("npc.walk");
        assertThat(losses(report)).singleElement().asString().contains("broken never runs");
    }

    @Test
    @DisplayName("A quest to find a place looks for the block that marks it")
    void questPlaces() {
        quest(1, ", \"Type\": 3, \"QuestLocation\": \"Mill\", \"QuestLocation2\": \"Cave\", \"QuestCompletion\": 1");
        block(6, "npcwaypoint", "", "LocationName:\"Mill\",LocationRange:7");
        List<String> losses = losses(run());
        assertThat(quest(1).getObjectives()).extracting(objective -> objective.getTarget())
                .containsExactly("place:Mill", "place:Cave");
        assertThat(losses).singleElement().asString().contains("Cave").doesNotContain("Mill");
    }
}

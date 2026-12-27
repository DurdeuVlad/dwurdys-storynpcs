package com.storynpcs.editor.world;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.creator.recipe.CarpentryRecipe;
import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.creator.spawn.NaturalSpawnRule;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.domain.check.SkillCheck;
import com.storynpcs.domain.board.BoardTask;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.dungeon.Dungeon;
import com.storynpcs.domain.dungeon.DungeonDifficulty;
import com.storynpcs.domain.dungeon.DungeonPerson;
import com.storynpcs.domain.dungeon.DungeonRoom;
import com.storynpcs.domain.dungeon.DungeonSpot;
import com.storynpcs.domain.level.LevelRange;
import com.storynpcs.domain.progression.PlayerDataRecord;
import com.storynpcs.domain.progression.PlayerDataRecord.Change;
import com.storynpcs.domain.progression.PlayerDataRecord.Kind;
import com.storynpcs.domain.progression.QuestProgressState.Status;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.quest.QuestReward;
import com.storynpcs.domain.region.Region;
import com.storynpcs.domain.region.RegionArea;
import com.storynpcs.domain.region.RegionRule;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.domain.worldevent.EventPoint;
import com.storynpcs.domain.worldevent.EventStage;
import com.storynpcs.domain.worldevent.WorldEvent;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.FormTexts;
import com.storynpcs.editor.world.RecipeForm.Ingredient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class WorldFormTest {

    private static final NamespacedId QUEST = NamespacedId.of("storynpcs", "rats");
    private static final NamespacedId GUILD = NamespacedId.of("storynpcs", "guild");
    private static final NamespacedId MILL = NamespacedId.of("storynpcs", "mill");
    private static final EditorCatalog CATALOG = new EditorCatalog(Map.of(
            Source.SPAWNABLE, List.of(new EditorCatalog.Entry("storynpcs:goblin", "Goblin")),
            Source.QUEST, List.of(new EditorCatalog.Entry(QUEST.toString(), "Rats!")),
            Source.FACTION, List.of(new EditorCatalog.Entry(GUILD.toString(), "Guild"))), List.of());

    private Spot here = new Spot("minecraft:the_nether", 10.5, 64, -3.5, 90);

    private static FormField row(WorldForm form, String id) {
        return form.fields(true).stream().filter(field -> field.id().equals(id)).findFirst().orElseThrow();
    }

    private static void set(WorldForm form, String id, String value) {
        assertTrue(form.set(row(form, id), value), () -> id + ": " + form.error(row(form, id)));
    }

    // ---- regions ----

    @Test
    @DisplayName("A new region is around the author, from bottom to top, and only lacks a name")
    void newRegion() {
        RegionForm form = new RegionForm("", CATALOG, () -> here);
        assertEquals(List.of("world.region.name"), form.problems().stream().map(p -> p.field().id()).toList());
        set(form, "world.region.name", "Ash Fields");
        assertEquals("-6 -20", form.value(row(form, "world.region.area.0.from")));
        set(form, "world.region.area.0.to", "50 20");
        set(form, "world.region.min_level", "40");
        set(form, "world.region.rule.build", "DENY");

        Region saved = DefinitionForm.read(Region.class, form.toJson()).orElseThrow();
        assertEquals("minecraft:the_nether", saved.getDimension().toString());
        assertEquals(new RegionArea(-6, RegionArea.LOWEST, -20, 50, RegionArea.HIGHEST, 20), saved.getAreas().get(0));
        assertEquals(new LevelRange(40, 40), saved.getLevels().orElseThrow());
        assertEquals(java.util.Optional.of(RegionRule.Decision.DENY), saved.decision(RegionRule.BUILD));
        set(form, "world.region.rule.build", "DEFAULT");
        assertFalse(form.toJson().contains("BUILD"));
    }

    @Test
    @DisplayName("An area of its own height has three numbers for each corner")
    void regionHeight() {
        RegionForm form = new RegionForm("", CATALOG, () -> here);
        set(form, "world.region.area.0.whole_height", "false");
        assertEquals("-6 63 -20", form.value(row(form, "world.region.area.0.from")));
        assertFalse(form.set(row(form, "world.region.area.0.from"), "1 2"));
        set(form, "world.region.area.0.from", "1 2 3");
        row(form, "world.region.area.0.to").sides().get(0).run().run();
        assertEquals(new RegionArea(1, 2, 3, 10, 64, -4), form.definition().getAreas().get(0));
    }

    @Test
    @DisplayName("A region needs an area or the whole dimension")
    void regionWithoutArea() {
        RegionForm form = new RegionForm("", CATALOG, () -> here);
        set(form, "world.region.name", "Nowhere");
        row(form, "world.region.area.0.from").remove().run();
        assertEquals(1, form.problems().size());
        set(form, "world.region.whole_dimension", "true");
        assertTrue(form.problems().isEmpty());
    }

    // ---- travel places ----

    @Test
    @DisplayName("A new travel place is where the author stands and only lacks a name")
    void newTravelPlace() {
        TravelForm form = new TravelForm("", CATALOG, () -> here);
        assertEquals(List.of("world.travel.name"), form.problems().stream().map(p -> p.field().id()).toList());
        set(form, "world.travel.name", " Old Mill ");
        assertTrue(form.problems().isEmpty());
        assertEquals("10.5 64 -3.5", form.value(row(form, "world.place")));

        TransportLocation saved = DefinitionForm.read(TransportLocation.class, form.toJson()).orElseThrow();
        assertEquals("Old Mill", saved.getName());
        assertEquals("minecraft:the_nether", saved.getDimensionId().toString());
        assertEquals(90, saved.getYaw());
        assertTrue(saved.isOpenToAll());
    }

    @Test
    @DisplayName("Here moves the place and forgets what was typed wrong before")
    void hereReplacesTypedText() {
        TravelForm form = new TravelForm("", CATALOG, () -> here);
        FormField place = row(form, "world.place");
        assertFalse(form.set(place, "over there"));
        assertNotNull(form.error(place));
        here = new Spot("minecraft:overworld", 1, 70, 2, 0);
        form.run(place.sides().get(0).run());
        assertNull(form.error(row(form, "world.place")));
        assertEquals("1 70 2", form.value(row(form, "world.place")));
        assertEquals("minecraft:overworld", form.definition().getDimensionId().toString());
        set(form, "world.place", "5, 60, -7.25");
        assertEquals(-7.25, form.definition().getZ());
        assertEquals("minecraft:overworld", form.definition().getDimensionId().toString());
        assertFalse(form.set(row(form, "world.place"), "1 99999 2"));
    }

    @Test
    @DisplayName("What the form does not show survives editing")
    void keepsHiddenValues() {
        TransportLocation place = new TransportLocation(MILL, "Mill", "minecraft:overworld", 1, 2, 3);
        place.setDimensionPolicy(place.getDimensionPolicy());
        String json = DefinitionForm.write(place);
        assertEquals(json, new TravelForm(json, CATALOG, () -> here).toJson());
    }

    // ---- changing places ----

    @Test
    @DisplayName("A new changing place is a box around the author, and only lacks a name")
    void newSite() {
        SiteForm form = new SiteForm("", CATALOG, () -> here);
        assertEquals(List.of("world.site.name"), form.problems().stream().map(p -> p.field().id()).toList());
        set(form, "world.site.name", " Old Mill ");
        assertTrue(form.problems().isEmpty());
        var site = DefinitionForm.read(com.storynpcs.domain.site.Site.class, form.toJson()).orElseThrow();
        assertEquals("Old Mill", site.getName());
        assertEquals("minecraft:the_nether", site.getDimension().toString());
        assertTrue(site.getArea().contains(10, 63, -4));
        assertFalse(site.getArea().isWholeHeight());
    }

    @Test
    @DisplayName("The word of a new look follows its name, until somebody writes one")
    void wordOfALook() {
        SiteForm form = new SiteForm("", CATALOG, () -> here);
        form.run(row(form, "world.site.look.add").run());
        set(form, "world.site.look.0.name", "The Rebuilt Mühle!");
        assertEquals("the_rebuilt_muhle", form.definition().getLooks().get(0).getKey());
        set(form, "world.site.look.0.key", "rebuilt");
        set(form, "world.site.look.0.name", "New mill");
        assertEquals("rebuilt", form.definition().getLooks().get(0).getKey());
        assertFalse(form.set(row(form, "world.site.look.0.key"), "world"));
        SiteForm later = new SiteForm(form.toJson(), CATALOG, () -> here);
        form.definition().getLooks().get(0).setName("x");
        assertEquals("rebuilt", later.definition().getLooks().get(0).getKey());
    }

    @Test
    @DisplayName("The first look that fits is seen, so their order can be changed")
    void orderOfLooks() {
        SiteForm form = new SiteForm("", CATALOG, () -> here);
        form.run(row(form, "world.site.look.add").run());
        form.run(row(form, "world.site.look.add").run());
        form.run(row(form, "world.site.look.1.earlier").run());
        assertEquals(List.of("look_2", "look_1"), form.definition().getLooks().stream().map(one -> one.getKey()).toList());
    }

    @Test
    @DisplayName("A box that is too large says so before it is saved")
    void largeSite() {
        SiteForm form = new SiteForm("", CATALOG, () -> here);
        set(form, "world.site.name", "Mill");
        set(form, "world.site.to", "2000 80 0");
        assertFalse(form.problems().isEmpty());
    }

    // ---- spawners and wild NPCs ----

    @Test
    @DisplayName("A new spawner needs only an NPC")
    void newSpawner() {
        SpawnerForm form = new SpawnerForm("", CATALOG, () -> here);
        assertEquals("", form.title());
        assertEquals(1, form.problems().size());
        set(form, "world.spawner.npc", "storynpcs:goblin");
        assertEquals("Goblin", form.title());
        assertTrue(form.problems().isEmpty());
        set(form, "world.spawner.every", "2.5");
        SpawnerRule rule = DefinitionForm.read(SpawnerRule.class, form.toJson()).orElseThrow();
        assertEquals(50, rule.getSpawnIntervalTicks());
        assertEquals(10, rule.getAnchorX());
        assertEquals(-4, rule.getAnchorZ());
        assertEquals("minecraft:the_nether", rule.getDimension());
        assertFalse(form.set(row(form, "world.spawner.quota"), "65"));
    }

    @Test
    @DisplayName("A spawner from a file without a place asks for one, and typing one is enough")
    void spawnerWithoutPlace() {
        SpawnerRule rule = new SpawnerRule();
        rule.setTemplateId(NamespacedId.of("storynpcs", "goblin"));
        SpawnerForm form = new SpawnerForm(DefinitionForm.write(rule), CATALOG, () -> here);
        assertFalse(form.problems().isEmpty());
        set(form, "world.place", "1 2 3");
        assertTrue(form.problems().isEmpty());
        assertTrue(form.definition().isAnchored());
    }

    @Test
    @DisplayName("A wild NPC can be limited to a biome and freed again")
    void wildNpc() {
        WildForm form = new WildForm("", CATALOG, () -> here);
        set(form, "world.wild.npc", "storynpcs:goblin");
        set(form, "world.wild.biome", "minecraft:plains");
        NaturalSpawnRule rule = DefinitionForm.read(NaturalSpawnRule.class, form.toJson()).orElseThrow();
        assertEquals("minecraft:plains", rule.getBiomeId().toString());
        assertEquals("minecraft:the_nether", rule.getDimensionId().toString());
        set(form, "world.wild.biome", "");
        assertNull(form.definition().getBiomeId());
        assertTrue(form.problems().isEmpty());
    }

    // ---- recipes ----

    @Test
    @DisplayName("A recipe says what it still needs, and works on a crafting table from the start")
    void recipeNeedsBothSides() {
        RecipeForm form = new RecipeForm("", CATALOG);
        assertNull(form.problems().get(0).field());
        form.put(RecipeForm.OUTPUT, new Ingredient("minecraft:cake", ""));
        assertEquals(1, form.problems().size());
        form.put(4, new Ingredient("minecraft:bread", "{\"minecraft:damage\":1}"));
        assertTrue(form.problems().isEmpty());

        CarpentryRecipe recipe = DefinitionForm.read(CarpentryRecipe.class, form.toJson()).orElseThrow();
        assertFalse(recipe.validate().hasErrors());
        assertTrue(recipe.isCraftingTable());
        assertEquals("minecraft:bread", recipe.getGrid().get(4));
        assertEquals("{\"minecraft:damage\":1}", recipe.itemDataAt(4));
        form.put(4, Ingredient.NONE);
        assertTrue(form.definition().getGridItemData().isEmpty());
    }

    @Test
    @DisplayName("Changing the grid keeps every item in its row and column, and never drops one")
    void resizingKeepsItems() {
        RecipeForm form = new RecipeForm("", CATALOG);
        form.put(5, new Ingredient("minecraft:stick", ""));
        set(form, "world.recipe.size", "4");
        assertEquals(4, form.width());
        assertEquals("minecraft:stick", form.at(6).itemId());
        assertFalse(form.definition().isCraftingTable(), "a crafting table has no 4 by 4 grid");
        form.put(15, new Ingredient("minecraft:stone", ""));
        assertFalse(form.set(row(form, "world.recipe.size"), "3"));
        assertEquals(4, form.width());
        form.put(15, Ingredient.NONE);
        set(form, "world.recipe.size", "3");
        assertEquals("minecraft:stick", form.at(5).itemId());
    }

    @Test
    @DisplayName("A recipe can be put into the group of one carpentry bench")
    void recipeGroup() {
        RecipeForm form = new RecipeForm("", CATALOG);
        NamespacedId usual = form.definition().getGroupId();
        assertEquals("", row(form, "world.recipe.group").read());
        set(form, "world.recipe.group", "Village smith");
        assertEquals(NamespacedId.of("storynpcs:village_smith"), form.definition().getGroupId());
        assertEquals("village_smith", row(form, "world.recipe.group").read());
        set(form, "world.recipe.group", "mypack:baker");
        assertEquals(NamespacedId.of("mypack:baker"), form.definition().getGroupId());
        assertEquals("mypack:baker", row(form, "world.recipe.group").read());
        set(form, "world.recipe.group", "");
        assertEquals(usual, form.definition().getGroupId());
    }

    // ---- scenes ----

    @Test
    @DisplayName("A scene is written line by line, and the next line continues with the same NPC")
    void writeAScene() {
        SceneForm form = new SceneForm("", CATALOG, () -> here);
        set(form, "world.scene.name", "Goblin ambush");
        form.run(row(form, "world.scene.add").run());
        assertEquals(0, form.openStep());
        assertEquals(2, form.problems().size(), "who and what");
        set(form, "world.scene.step.0.npc", "storynpcs:goblin");
        set(form, "world.scene.step.0.value", "Boo, @player!");
        form.run(row(form, "world.scene.add").run());
        set(form, "world.scene.step.1.does", "WALK");
        assertEquals("10.5 64 -3.5", form.value(row(form, "world.scene.step.1.value")), "where the author stands");
        assertFalse(form.set(row(form, "world.scene.step.1.value"), "over there"));
        set(form, "world.scene.step.1.value", "~3 ~ ~");
        assertTrue(form.problems().isEmpty());

        SceneDefinition scene = DefinitionForm.read(SceneDefinition.class, form.toJson()).orElseThrow();
        assertFalse(scene.validate().hasErrors());
        NamespacedId goblin = NamespacedId.of("storynpcs", "goblin");
        assertEquals(List.of(new SceneStep(0, goblin, SceneStep.Action.SAY, "Boo, @player!", null, null),
                new SceneStep(3, goblin, SceneStep.Action.WALK, "~3 ~ ~", null, null)), scene.getSteps());
    }

    @Test
    @DisplayName("Lines sort themselves by time once the author is done with one, and the scene lasts long enough")
    void linesSortThemselves() {
        SceneDefinition scene = new SceneDefinition();
        NamespacedId goblin = NamespacedId.of("storynpcs", "goblin");
        scene.setSteps(List.of(new SceneStep(1, goblin, SceneStep.Action.SAY, "one", null, null),
                new SceneStep(2, goblin, SceneStep.Action.SAY, "two", null, null)));
        SceneForm form = new SceneForm(DefinitionForm.write(scene), CATALOG, () -> here);
        form.run(row(form, "world.scene.step.0").run());
        set(form, "world.scene.step.0.time", "900");
        assertEquals("900", form.value(row(form, "world.scene.step.0.time")), "it stays while it is edited");
        form.run(row(form, "world.scene.step.0").run());
        assertEquals("two", form.definition().getSteps().get(0).value());
        assertFalse(form.definition().validate().hasErrors());
    }

    @Test
    @DisplayName("A closed line that is not complete is named instead of being refused by the server")
    void closedLineIsNamed() {
        SceneForm form = new SceneForm("", CATALOG, () -> here);
        set(form, "world.scene.name", "Play");
        form.run(row(form, "world.scene.add").run());
        form.run(row(form, "world.scene.step.0").run());
        assertNull(form.problems().get(0).field());
        form.run(row(form, "world.scene.step.0").run());
        form.run(row(form, "world.scene.step.0").remove());
        assertTrue(form.problems().isEmpty());
    }

    @Test
    @DisplayName("Shots are taken from where the author stands, sort themselves, and stay open while they are edited")
    void shotsOfTheCamera() {
        SceneForm form = new SceneForm("", CATALOG, () -> here);
        set(form, "world.scene.name", "Arrival");
        assertTrue(form.fields(true).stream().noneMatch(field -> field.id().startsWith("world.scene.camera.")));
        form.run(row(form, "world.scene.shot.add").run());
        assertEquals("10.5 65.62 -3.5", form.value(row(form, "world.scene.shot.0.place")), "at the eyes of the author");
        assertEquals("90 0", form.value(row(form, "world.scene.shot.0.direction")));
        here = new Spot("minecraft:the_nether", 20.5, 64, -3.5, 0);
        form.run(row(form, "world.scene.shot.add").run());
        set(form, "world.scene.shot.1.look", "storynpcs:goblin");
        set(form, "world.scene.shot.1.text", "Long ago");
        assertFalse(form.set(row(form, "world.scene.shot.1.direction"), "north"));
        set(form, "world.scene.shot.1.direction", "-90 12.5");
        set(form, "world.scene.camera.watchers", "PARTY");
        form.run(row(form, "world.scene.shot.add").run());
        set(form, "world.scene.shot.2.time", "2");
        set(form, "world.scene.shot.1.move", "LINEAR");
        assertTrue(form.problems().isEmpty(), () -> form.problems().toString());
        var camera = DefinitionForm.read(SceneDefinition.class, form.toJson()).orElseThrow().getCamera();
        assertEquals(List.of(0.0, 2.0, 4.0), camera.getShots().stream().map(com.storynpcs.creator.scene.CameraShot::atSeconds).toList());
        assertEquals("Long ago", camera.getShots().get(2).text());
        assertEquals(-90, camera.getShots().get(2).yaw());
        assertEquals(com.storynpcs.creator.scene.SceneCamera.Watchers.PARTY, camera.getWatchers());
        assertFalse(form.definition().validate().hasErrors());
        set(form, "world.scene.shot.1.time", "4");
        assertFalse(form.problems().isEmpty(), "two shots at once");
        form.run(row(form, "world.scene.shot.1").remove());
        assertTrue(form.problems().isEmpty());
        set(form, "world.scene.camera.seconds", "3");
        assertFalse(form.problems().isEmpty(), "the last shot comes after the end");
    }

    @Test
    @DisplayName("Every action can be chosen and starts out with something that works, or asks for what is missing")
    void everyAction() {
        for (SceneStep.Action action : SceneStep.Action.values()) {
            SceneForm form = new SceneForm("", CATALOG, () -> here);
            set(form, "world.scene.name", "Play");
            form.run(row(form, "world.scene.add").run());
            set(form, "world.scene.step.0.npc", "storynpcs:goblin");
            if (action != SceneStep.Action.SAY) set(form, "world.scene.step.0.does", action.name());
            boolean works = form.definition().getSteps().get(0).problem() == null;
            assertEquals(works, form.problems().isEmpty(), action + ": " + form.problems());
            for (FormField field : form.fields(true)) assertNotNull(form.value(field), field.id());
        }
    }

    @Test
    @DisplayName("An animation keeps how long it lasts, and the same NPC can come twice")
    void animationsAndActors() {
        SceneForm form = new SceneForm("", CATALOG, () -> here);
        form.run(row(form, "world.scene.add").run());
        set(form, "world.scene.step.0.does", "ANIMATE");
        set(form, "world.scene.step.0.value.seconds", "4.5");
        set(form, "world.scene.step.0.value", "mypack:cartwheel");
        assertEquals("mypack:cartwheel 4.5", form.definition().getSteps().get(0).value());
        set(form, "world.scene.step.0.value.seconds", "");
        assertEquals("mypack:cartwheel", form.definition().getSteps().get(0).value(), "as it was made");
        set(form, "world.scene.actors.0", "storynpcs:goblin");
        set(form, "world.scene.actors.1", "storynpcs:goblin");
        assertEquals(2, form.definition().getParticipantTemplateIds().size());
        form.run(row(form, "world.scene.actors.0").remove());
        assertEquals(1, form.definition().getParticipantTemplateIds().size());
    }

    // ---- players ----

    private static PlayerDataRecord record() {
        return new PlayerDataRecord(Map.of(QUEST, Status.IN_PROGRESS), Map.of(GUILD, 20), Set.of(MILL), Set.of(), 2);
    }

    @Test
    @DisplayName("Only what the operator changed is sent, so what the player does meanwhile stays")
    void playerSendsChanges() {
        WorldEditSession session = new WorldEditSession(WorldSection.PLAYERS, UUID.randomUUID().toString(),
                PlayerForm.write(record()), 0, CATALOG, () -> here);
        PlayerForm form = (PlayerForm) session.form();
        assertFalse(session.isDirty());
        set(form, "world.player.quest." + QUEST, "COMPLETED");
        set(form, "world.player.faction." + GUILD, "");
        assertTrue(session.isDirty());
        var save = session.submit();
        assertEquals(List.of(new Change(Kind.QUEST, QUEST, "COMPLETED"), new Change(Kind.FACTION, GUILD, "")),
                PlayerForm.readChanges(save.json()).orElseThrow());
        assertTrue(session.onResult(save.requestId(), true, session.id(), 0));
        assertFalse(session.isDirty());
        form.run(row(form, "world.player.places.0").remove());
        assertEquals(List.of(new Change(Kind.PLACE, MILL, "")),
                PlayerForm.readChanges(session.submit().json()).orElseThrow());
    }

    @Test
    @DisplayName("A quest keeps its row when it is taken away, so that can be undone")
    void questRowStays() {
        PlayerForm form = new PlayerForm(PlayerForm.write(record()), CATALOG);
        set(form, "world.player.quest." + QUEST, "NOT_STARTED");
        assertTrue(form.player().quests().isEmpty());
        assertEquals("NOT_STARTED", form.value(row(form, "world.player.quest." + QUEST)));
        set(form, "world.player.give_quest", "storynpcs:other");
        assertEquals(Status.IN_PROGRESS, form.player().quests().get(NamespacedId.of("storynpcs", "other")));
    }

    // ---- quest boards ----

    private static QuestBoard savedBoard(BoardForm form) {
        assertEquals(List.of(), form.problems().stream().map(WorldForm.Problem::text).toList());
        QuestBoard board = DefinitionForm.read(QuestBoard.class, form.toJson()).orElseThrow();
        board.setId(NamespacedId.of("storynpcs", "town"));
        assertFalse(board.validate().hasErrors(), () -> board.validate().formatReport(5));
        return board;
    }

    private static final String TASK = "world.board.task.4";

    /** A board with a new task that is open. */
    private BoardForm boardWithTask() {
        BoardForm form = new BoardForm("", CATALOG, () -> here);
        set(form, "world.board.name", "Town");
        form.run(row(form, "world.board.task.add").run());
        return form;
    }

    @Test
    @DisplayName("A new board has tasks that work and only lacks a name")
    void newBoard() {
        BoardForm form = new BoardForm("", CATALOG, () -> here);
        assertEquals(List.of("world.board.name"), form.problems().stream().map(p -> p.field().id()).toList());
        set(form, "world.board.name", " Town ");
        assertEquals("Town", savedBoard(form).getName());
        assertEquals(4, savedBoard(form).getTasks().size());
    }

    @Test
    @DisplayName("A task is one step with targets and an amount by chance, or a whole quest")
    void boardTasks() {
        BoardForm form = boardWithTask();
        assertEquals(List.of(TASK + ".step.target"), form.problems().stream().map(p -> p.field().id()).toList());
        set(form, TASK + ".step.target", "storynpcs:goblin");
        set(form, TASK + ".most", "12");
        set(form, TASK + ".other.0", "minecraft:wolf");
        set(form, TASK + ".other.1", "minecraft:fox");
        form.run(row(form, TASK + ".other.0").remove());
        form.run(row(form, TASK + ".rewards.add").run());
        set(form, TASK + ".grow", "true");
        BoardTask task = savedBoard(form).getTasks().get(4);
        assertEquals(List.of("storynpcs:goblin", "minecraft:fox"), task.targets());
        assertEquals(5, task.leastCount());
        assertEquals(12, task.highestCount());
        assertTrue(task.isRewardsGrow());

        set(form, TASK + ".most", "3");
        assertEquals(1, form.problems().size(), "less than the smallest amount");
        set(form, TASK + ".most", "");
        assertEquals(5, savedBoard(form).getTasks().get(4).highestCount());

        set(form, TASK + ".made", "QUEST");
        assertEquals(TASK + ".quest", form.problems().get(0).field().id());
        form.run(row(form, TASK).run());
        assertNull(form.problems().get(0).field(), "a closed line is named");
        form.run(row(form, TASK).run());
        set(form, TASK + ".quest", QUEST.toString());
        assertEquals(QUEST, savedBoard(form).getTasks().get(4).getQuest());
        set(form, TASK + ".made", "STEP");
        assertNull(savedBoard(form).getTasks().get(4).getQuest());
        assertEquals("storynpcs:goblin", savedBoard(form).getTasks().get(4).getStep().getTarget(), "nothing is lost");
    }

    @Test
    @DisplayName("The chest never needs more tasks than a player gets, and a board from a file comes back as it was")
    void boardChest() {
        BoardForm form = new BoardForm("", CATALOG, () -> here);
        set(form, "world.board.name", "Town");
        set(form, "world.board.for_chest", "5");
        assertEquals(1, form.problems().size());
        set(form, "world.board.for_chest", "2");
        set(form, "world.board.swap.item", "minecraft:gold_ingot");
        set(form, "world.board.reset", "HOURS");
        set(form, "world.board.hours", "6");
        savedBoard(form);
        assertEquals(form.toJson(), new BoardForm(form.toJson(), CATALOG, () -> here).toJson());
        set(form, "world.board.swap.most", "0");
        assertTrue(form.fields(true).stream().noneMatch(field -> field.id().equals("world.board.swap.price")));
    }

    private List<WorldForm> openBoards() {
        List<WorldForm> forms = new ArrayList<>();
        for (QuestObjective.Type type : QuestObjective.Type.values()) {
            BoardForm form = boardWithTask();
            if (type != QuestObjective.Type.KILL_ENTITY) set(form, TASK + ".step.type", type.name());
            if (type == QuestObjective.Type.KILL_ENTITY) set(form, TASK + ".step.target", "minecraft:wolf");
            if (type != QuestObjective.Type.ESCORT_NPC) set(form, TASK + ".most", "50");
            form.run(row(form, TASK + ".rewards.add").run());
            set(form, "world.board.reset", "HOURS");
            form.run(row(form, "world.board.condition.add").run());
            forms.add(form);
        }
        BoardForm quest = boardWithTask();
        set(quest, TASK + ".made", "QUEST");
        forms.add(quest);
        return forms;
    }

    // ---- events ----

    private WorldEvent saved(EventForm form) {
        assertEquals(List.of(), form.problems().stream().map(WorldForm.Problem::text).toList());
        WorldEvent event = DefinitionForm.read(WorldEvent.class, form.toJson()).orElseThrow();
        event.setId(NamespacedId.of("storynpcs", "raid"));
        assertFalse(event.validate().hasErrors(), () -> event.validate().formatReport(5));
        return event;
    }

    @Test
    @DisplayName("A new event is a small raid around the author and only lacks a name")
    void newEvent() {
        EventForm form = new EventForm("", CATALOG, () -> here);
        assertEquals(List.of("world.event.name"), form.problems().stream().map(p -> p.field().id()).toList());
        set(form, "world.event.name", "Goblin raid");
        WorldEvent event = saved(form);
        assertEquals("minecraft:the_nether", event.getPlace().getDimension().toString());
        assertEquals(new EventPoint(10.5, 64, -3.5), event.getPlace().getAt());
        assertEquals(6, event.getStages().get(0).getEnemies().get(0).getCount());
    }

    @Test
    @DisplayName("An event can happen in a region or near a player, and then has no spot of its own")
    void eventPlaces() {
        EventForm form = new EventForm("", CATALOG, () -> here);
        set(form, "world.event.name", "Raid");
        set(form, "world.event.where", "REGION");
        assertEquals("world.event.region", form.problems().get(0).field().id());
        set(form, "world.event.region", "storynpcs:village");
        assertNull(saved(form).getPlace().getAt());
        set(form, "world.event.where", "PLAYER");
        WorldEvent anywhere = saved(form);
        assertTrue(anywhere.getPlace().isNearPlayer());
        assertNull(anywhere.getPlace().getRegion());
        form.run(row(form, "world.event.start.add").run());
        assertFalse(row(form, "world.event.start.0.when").options().stream().anyMatch(o -> o.value().equals("NEAR")));
        set(form, "world.event.where", "SPOT");
        assertNotNull(saved(form).getPlace().getAt());
        assertEquals("SPOT", new EventForm(form.toJson(), CATALOG, () -> here).value(row(form, "world.event.where")));
    }

    @Test
    @DisplayName("Weekdays: all are on at first, at least one stays, and all again means every day")
    void eventDays() {
        EventForm form = new EventForm("", CATALOG, () -> here);
        set(form, "world.event.name", "Raid");
        form.run(row(form, "world.event.start.add").run());
        set(form, "world.event.start.0.when", "REAL_TIME");
        assertEquals("20:00", form.value(row(form, "world.event.start.0.at")));
        assertFalse(form.set(row(form, "world.event.start.0.at"), "25:99"));
        set(form, "world.event.start.0.at", "21:30");
        for (DayOfWeek day : DayOfWeek.values()) {
            if (day != DayOfWeek.SATURDAY) set(form, "world.event.start.0." + day.name().toLowerCase(), "false");
        }
        assertFalse(form.set(row(form, "world.event.start.0.saturday"), "false"));
        form.fields(true);
        assertEquals(List.of(DayOfWeek.SATURDAY), form.definition().getStarts().get(0).getDays());
        for (DayOfWeek day : DayOfWeek.values()) set(form, "world.event.start.0." + day.name().toLowerCase(), "true");
        assertEquals(List.of(), saved(form).getStarts().get(0).getDays());
    }

    @Test
    @DisplayName("Every goal works at once or says what it still needs")
    void eventGoals() {
        for (EventStage.Goal goal : EventStage.Goal.values()) {
            EventForm form = new EventForm("", CATALOG, () -> here);
            set(form, "world.event.name", "Raid");
            form.run(row(form, "world.event.stage.0").run());
            set(form, "world.event.stage.0.goal", goal.name());
            switch (goal) {
                case GATHER -> {
                    assertFalse(form.problems().isEmpty());
                    set(form, "world.event.stage.0.item", "minecraft:bread");
                }
                case ESCORT -> {
                    set(form, "world.event.stage.0.caravan.0", "storynpcs:goblin");
                    set(form, "world.event.stage.0.caravan.1", "storynpcs:goblin");
                    form.run(row(form, "world.event.stage.0.route.add").run());
                    assertFalse(form.problems().isEmpty());
                    here = new Spot("minecraft:the_nether", 30.5, 64, 7.5, 0);
                    form.run(row(form, "world.event.stage.0.route.add").run());
                    set(form, "world.event.stage.0.route.0", "1 2 3");
                }
                default -> { }
            }
            EventStage stage = saved(form).getStages().get(0);
            assertEquals(goal, stage.getGoal());
            if (goal == EventStage.Goal.ESCORT) {
                assertEquals(2, stage.getCaravan().size());
                assertEquals(List.of(new EventPoint(1, 2, 3), new EventPoint(30.5, 64, 7.5)), stage.getRoute());
            }
        }
    }

    @Test
    @DisplayName("Rewards of every kind, and enemies that stay after a lost event")
    void eventOutcome() {
        EventForm form = new EventForm("", CATALOG, () -> here);
        set(form, "world.event.name", "Raid");
        form.run(row(form, "world.event.rewards.add").run());
        set(form, "world.event.rewards.1.target", "minecraft:stick{\"minecraft:damage\":1}");
        form.run(row(form, "world.event.rewards.add").run());
        set(form, "world.event.rewards.2.type", "FACTION_POINTS");
        form.run(row(form, "world.event.rewards.2").run());
        assertNull(form.problems().get(0).field(), "a closed line is named");
        form.run(row(form, "world.event.rewards.2").run());
        set(form, "world.event.rewards.2.target", GUILD.toString());
        set(form, "world.event.rewards.2.amount", "-5");
        set(form, "world.event.occupation", "true");
        set(form, "world.event.won.command.0", "say done");
        WorldEvent event = saved(form);
        assertEquals(3, event.getRewards().size());
        assertEquals("minecraft:stick", event.getRewards().get(1).getTarget());
        assertEquals("{\"minecraft:damage\":1}", event.getRewards().get(1).getItemData());
        assertEquals(-5, event.getRewards().get(2).getAmount());
        assertEquals(List.of("say done"), event.getWon().getCommands());
        assertEquals(6, event.getOccupation().getEnemies().get(0).getCount());
        form.run(row(form, "world.event.occupation.enemies.0").remove());
        assertFalse(form.problems().isEmpty());
        set(form, "world.event.occupation", "false");
        assertNull(saved(form).getOccupation());
    }

    /** One form with everything open that can be open, for each kind of stage, start and reward. */
    private List<WorldForm> openEvents() {
        List<WorldForm> all = new ArrayList<>();
        int longest = Math.max(EventStage.Goal.values().length, QuestReward.Type.values().length);
        for (int i = 0; i < longest; i++) {
            EventForm form = new EventForm("", CATALOG, () -> here);
            set(form, "world.event.where", List.of("SPOT", "REGION", "PLAYER").get(i % 3));
            form.run(row(form, "world.event.start.add").run());
            var whens = row(form, "world.event.start.0.when").options();
            set(form, "world.event.start.0.when", whens.get(i % whens.size()).value());
            form.run(row(form, "world.event.calendar.add").run());
            form.run(row(form, "world.event.stage.0").run());
            set(form, "world.event.stage.0.goal", EventStage.Goal.values()[i % EventStage.Goal.values().length].name());
            if (i % 5 == 4) form.run(row(form, "world.event.stage.0.route.add").run());
            form.run(row(form, "world.event.stage.0.enemies.0").run());
            set(form, "world.event.occupation", "true");
            form.run(row(form, "world.event.best.add").run());
            QuestReward.Type type = QuestReward.Type.values()[i % QuestReward.Type.values().length];
            if (type != QuestReward.Type.CUSTOM) set(form, "world.event.best.0.type", type.name());
            all.add(form);
        }
        return all;
    }

    // ---- dungeons ----

    /** The author stands in a building and looks at a block of it. */
    private final WorldForm.Whereabouts inBuilding = new WorldForm.Whereabouts() {
        @Override public Spot now() { return new Spot("storynpcs:dungeons", 256.5, 65, 250.5, 90); }
        @Override public String block() { return "storynpcs:dungeons@256,66,264"; }
    };

    private Dungeon savedDungeon(DungeonForm form) {
        assertEquals(List.of(), form.problems().stream().map(WorldForm.Problem::text).toList());
        Dungeon dungeon = DefinitionForm.read(Dungeon.class, form.toJson()).orElseThrow();
        dungeon.setId(NamespacedId.of("storynpcs", "crypt"));
        assertFalse(dungeon.validate().hasErrors(), () -> dungeon.validate().formatReport(5));
        return dungeon;
    }

    @Test
    @DisplayName("A new dungeon only lacks a name, and harder difficulties come after the first")
    void newDungeon() {
        DungeonForm form = new DungeonForm("", CATALOG, () -> here);
        assertEquals(List.of("world.dungeon.name"), form.problems().stream().map(p -> p.field().id()).toList());
        set(form, "world.dungeon.name", "Crypt");
        form.run(row(form, "world.dungeon.difficulty.add").run());
        form.run(row(form, "world.dungeon.difficulty.add").run());
        Dungeon dungeon = savedDungeon(form);
        assertEquals(List.of("normal", "hard", "level_3"), dungeon.getDifficulties().stream().map(DungeonDifficulty::getKey).toList());
        assertEquals(List.of(100, 150, 225), dungeon.getDifficulties().stream().map(DungeonDifficulty::getHealthPercent).toList());
        assertTrue(dungeon.getDifficulties().get(2).isAfterPrevious());
        form.run(row(form, "world.dungeon.difficulty.0").remove());
        assertFalse(savedDungeon(form).getDifficulties().get(0).isAfterPrevious(), "nothing comes before the first");
    }

    @Test
    @DisplayName("Places are taken in the building, and nowhere else")
    void dungeonPlaces() {
        DungeonForm outside = new DungeonForm("", CATALOG, () -> here);
        var button = row(outside, "world.dungeon.arrival").sides().get(0);
        assertThrows(FormField.FormException.class, () -> button.run().run());

        DungeonForm form = new DungeonForm("", CATALOG, inBuilding);
        set(form, "world.dungeon.name", "Crypt");
        row(form, "world.dungeon.arrival").sides().get(0).run().run();
        form.run(row(form, "world.dungeon.room.add").run());
        set(form, "world.dungeon.room.1.goal", "USE");
        assertFalse(form.problems().isEmpty(), "it needs a block");
        var sides = row(form, "world.dungeon.room.1.block").sides();
        sides.get(sides.size() - 1).run().run();
        set(form, "world.dungeon.room.1.item", "minecraft:tripwire_hook");
        form.run(row(form, "world.dungeon.room.1.opens.add").run());
        Dungeon dungeon = savedDungeon(form);
        assertEquals(new DungeonSpot(256.5, 65, 250.5, 90), dungeon.getArrival());
        DungeonRoom gate = dungeon.getRooms().get(1);
        assertEquals(new EventPoint(256, 66, 264), gate.getBlock());
        assertEquals(List.of(new RegionArea(256, 66, 264, 256, 66, 264)), gate.getOpens());
        assertTrue(gate.getArea().contains(256, 65, 250));
        assertEquals(form.toJson(), new DungeonForm(form.toJson(), CATALOG, inBuilding).toJson());
    }

    /** One for each thing that a bonus can grow with. */
    private List<WorldForm> openChecks() {
        List<WorldForm> all = new ArrayList<>();
        CheckForm first = new CheckForm("", CATALOG);
        row(first, "world.check.bonus.add").run().run();
        for (FormField.Option from : row(first, "world.check.bonus.0.from").options()) {
            CheckForm form = new CheckForm("", CATALOG);
            row(form, "world.check.bonus.add").run().run();
            set(form, "world.check.bonus.0.from", from.value());
            row(form, "world.check.bonus.0.condition.add").run().run();
            all.add(form);
        }
        return all;
    }

    @Test
    @DisplayName("A skill only needs a name, and its bonuses are made in the form")
    void newCheck() {
        CheckForm form = new CheckForm("", CATALOG);
        assertEquals(List.of("world.check.name"), form.problems().stream().map(p -> p.field().id()).toList());
        set(form, "world.check.name", "Charm");
        set(form, "world.check.dice", "2d6");
        row(form, "world.check.bonus.add").run().run();
        set(form, "world.check.bonus.0.from", "FACTION_POINTS");
        assertFalse(form.problems().isEmpty(), "it needs a faction");
        set(form, "world.check.bonus.0.target", GUILD.toString());
        set(form, "world.check.bonus.0.per", "500");
        row(form, "world.check.bonus.add").run().run();
        set(form, "world.check.bonus.1.from", "FIXED");
        set(form, "world.check.bonus.1.amount", "-2");
        assertEquals(List.of(), form.problems().stream().map(WorldForm.Problem::text).toList());
        SkillCheck saved = DefinitionForm.read(SkillCheck.class, form.toJson()).orElseThrow();
        assertFalse(saved.validate().hasErrors(), () -> saved.validate().formatReport(5));
        assertEquals("2d6", saved.getDice());
        assertEquals(DialogueCondition.Type.FACTION_POINTS, saved.getBonuses().get(0).getFrom());
        assertNull(saved.getBonuses().get(1).getFrom());
        assertEquals(-2, saved.getBonuses().get(1).getAmount());
        assertEquals(form.toJson(), new CheckForm(form.toJson(), CATALOG).toJson());
        form.run(row(form, "world.check.bonus.0").remove());
        assertEquals(1, form.definition().getBonuses().size());
    }

    /** One form with everything open that can be open, for each goal and each reward. */
    private List<WorldForm> openDungeons() {
        List<WorldForm> all = new ArrayList<>();
        for (int i = 0; i < QuestReward.Type.values().length; i++) {
            DungeonForm form = new DungeonForm("", CATALOG, inBuilding);
            form.definition().setPeople(List.of(new DungeonPerson(NamespacedId.of("storynpcs", "goblin"), new DungeonSpot(1, 2, 3, 0))));
            set(form, "world.dungeon.price", "5");
            set(form, "world.dungeon.chests", "3");
            switch (i % 3) {
                case 0 -> form.run(row(form, "world.dungeon.person.0").run());
                case 1 -> {
                    form.run(row(form, "world.dungeon.difficulty.add").run());
                }
                default -> form.run(row(form, "world.dungeon.condition.add").run());
            }
            if (i % 3 != 1) form.run(row(form, "world.dungeon.room.add").run());
            if (i % 3 != 1) {
                set(form, "world.dungeon.room.1.goal", DungeonRoom.Goal.values()[i % DungeonRoom.Goal.values().length].name());
                form.run(row(form, "world.dungeon.room.1.opens.add").run());
                if (i % 2 == 0) set(form, "world.dungeon.room.1.area.whole", "true");
                else form.run(row(form, "world.dungeon.room.1.area.from").remove());
            }
            form.run(row(form, "world.dungeon.random_rewards.add").run());
            QuestReward.Type type = QuestReward.Type.values()[i];
            if (type != QuestReward.Type.CUSTOM) set(form, "world.dungeon.random_rewards.0.type", type.name());
            all.add(form);
        }
        return all;
    }

    // ---- sessions and ids ----

    @Test
    @DisplayName("A new entry gets its id from the server and is an old one from then on")
    void newEntryGetsId() {
        WorldEditSession session = new WorldEditSession(WorldSection.TRAVEL, "", "", 0, CATALOG, () -> here);
        assertTrue(session.isNew());
        assertFalse(session.isDirty(), "a form that nobody touched closes at once");
        set(session.form(), "world.travel.name", "Mill");
        assertTrue(session.isDirty());
        var save = session.submit();
        assertEquals("", save.id());
        assertFalse(save.json().contains("\"id\""));
        assertFalse(session.onResult(UUID.randomUUID(), true, "storynpcs:other", 9));
        assertTrue(session.onResult(save.requestId(), true, "storynpcs:mill", 1));
        assertFalse(session.isNew());
        assertFalse(session.isDirty());
        assertEquals("storynpcs:mill", session.submit().id());
    }

    @Test
    @DisplayName("Ids read like the name, in every alphabet and without repeating")
    void readableIds() {
        assertEquals("storynpcs:fantana_veche", EntryIds.forName("Fântâna Veche!", "place", id -> false).toString());
        assertEquals("storynpcs:place", EntryIds.forName("水車", "place", id -> false).toString());
        Set<NamespacedId> taken = Set.of(MILL, NamespacedId.of("storynpcs", "mill_2"));
        assertEquals("storynpcs:mill_3", EntryIds.forName("Mill", "place", taken::contains).toString());
        assertTrue(EntryIds.forName("a ".repeat(200), "place", id -> false).getPath().length() <= 48);
    }

    // ---- texts ----

    @Test
    @DisplayName("Every row, choice and tooltip has an English text")
    void everyTextExists() throws IOException {
        Map<String, String> english = new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
        var texts = new FormTexts(english);
        RecipeForm large = new RecipeForm("", CATALOG);
        set(large, "world.recipe.size", "4");
        List<WorldForm> scenes = new ArrayList<>();
        for (SceneStep.Action action : SceneStep.Action.values()) {
            SceneForm scene = new SceneForm("", CATALOG, () -> here);
            scene.run(row(scene, "world.scene.add").run());
            if (action != SceneStep.Action.SAY) set(scene, "world.scene.step.0.does", action.name());
            scenes.add(scene);
        }
        for (var move : com.storynpcs.creator.scene.CameraShot.Move.values()) {
            SceneForm filmed = new SceneForm("", CATALOG, () -> here);
            filmed.run(row(filmed, "world.scene.shot.add").run());
            set(filmed, "world.scene.shot.0.move", move.name());
            scenes.add(filmed);
        }
        for (String error : List.of("shots_same", "shot_late", "direction")) texts.exists(FormText.of("world.scene.error." + error));
        texts.exists(FormText.of("world.scene.line.follow.stop"));
        texts.exists(FormText.of("world.scene.line.attack.stop"));
        texts.exists(FormText.of("world.scene.error.step"));
        texts.exists(FormText.of("world.scene.error.place"));
        texts.exists(FormText.of("world.scene.error.look"));
        texts.exists(FormText.of("world.scene.nobody"));
        texts.exists(FormText.of("world.scene.stages"));
        texts.exists(FormText.of("world.region.error.no_area"));
        texts.exists(FormText.of("world.region.error.corner_flat"));
        RegionForm closed = new RegionForm("", CATALOG, () -> here);
        set(closed, "world.region.enter_level", "5");
        TitleForm title = new TitleForm("", CATALOG);
        row(title, "world.title.condition.add").run().run();
        SiteForm site = new SiteForm("", CATALOG, () -> here);
        row(site, "world.site.look.add").run().run();
        row(site, "world.site.look.add").run().run();
        row(site, "world.site.look.1.condition.add").run().run();
        for (String text : List.of("look.line.given", "error.key", "error.twice", "error.large")) texts.exists(FormText.of("world.site." + text));
        List<WorldForm> forms = new ArrayList<>(List.of(title, site, closed, new TravelForm("", CATALOG, () -> here), new SpawnerForm("", CATALOG, () -> here),
                new WildForm("", CATALOG, () -> here), new RecipeForm("", CATALOG), large,
                new PlayerForm(PlayerForm.write(record()), CATALOG)));
        forms.addAll(scenes);
        forms.addAll(openEvents());
        forms.addAll(openBoards());
        forms.addAll(openDungeons());
        forms.addAll(openChecks());
        texts.exists(FormText.of("world.check.error.target"));
        texts.exists(FormText.of("world.check.line.of"));
        for (String error : List.of("enemies", "defeat", "reach", "use", "hold", "no_difficulty", "same_key", "players", "key",
                "not_in_building", "no_block")) texts.exists(FormText.of("world.dungeon.error." + error));
        for (String line : List.of("room.line", "room.line.enemies", "no_room")) texts.exists(FormText.of("world.dungeon." + line));
        for (String error : List.of("no_stage", "defeat", "survive", "gather", "escort", "enemies", "start", "escort_anywhere",
                "occupation", "time", "no_day", "days")) texts.exists(FormText.of("world.event.error." + error));
        for (String line : List.of("start.line.real_time_day", "start.line.real_time_days", "start.line.chance",
                "squad.line.later", "squad.line.point", "stage.line", "stage.line.enemies")) {
            texts.exists(FormText.of("world.event." + line));
        }
        for (String text : List.of("reward.line.other", "error.reward", "board.error.task", "board.error.amount",
                "board.error.chest", "board.task.line.new", "board.task.line.quest")) texts.exists(FormText.of("world." + text));
        for (WorldForm form : forms) {
            var ids = new HashSet<String>();
            for (FormField field : form.fields(true)) {
                assertTrue(ids.add(field.id()), "two rows are called " + field.id());
                texts.check(field, 120);
            }
        }
        for (WorldSection section : WorldSection.values()) {
            texts.exists(section.label());
            for (String group : List.of("about.", "new.", "none.")) {
                assertTrue(english.containsKey("gui.storynpcs.world." + group + section.key()), group + section.key());
            }
            if (section.hasForm()) assertTrue(english.containsKey("gui.storynpcs.world.help." + section.key()));
        }
        assertEquals(Set.of(), texts.missing());
        assertEquals(Set.of(), texts.tooWide());
    }
}

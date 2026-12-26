package com.storynpcs.editor.world;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.creator.recipe.CarpentryRecipe;
import com.storynpcs.creator.spawn.NaturalSpawnRule;
import com.storynpcs.creator.template.SpawnerRule;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.PlayerDataRecord;
import com.storynpcs.domain.progression.PlayerDataRecord.Change;
import com.storynpcs.domain.progression.PlayerDataRecord.Kind;
import com.storynpcs.domain.progression.QuestProgressState.Status;
import com.storynpcs.domain.transport.TransportLocation;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormTexts;
import com.storynpcs.editor.world.RecipeForm.Ingredient;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Path;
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
        for (WorldForm form : List.of(new TravelForm("", CATALOG, () -> here), new SpawnerForm("", CATALOG, () -> here),
                new WildForm("", CATALOG, () -> here), new RecipeForm("", CATALOG), large,
                new PlayerForm(PlayerForm.write(record()), CATALOG))) {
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

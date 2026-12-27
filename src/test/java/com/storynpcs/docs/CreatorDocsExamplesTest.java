package com.storynpcs.docs;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.yaml.YamlDefinitionLoader;

/**
 * P10-3 gate: every example shipped in docs/creator/examples must parse through
 * the production YAML loader — docs can never drift from the real schema.
 */
class CreatorDocsExamplesTest {

    private static final Path EXAMPLES = Path.of("docs/creator/examples");

    private static String read(String file) throws Exception {
        return Files.readString(EXAMPLES.resolve(file));
    }

    @Test
    void examplesDirectoryExistsWithContent() throws Exception {
        try (var stream = Files.list(EXAMPLES)) {
            assertThat(stream.filter(p -> p.toString().endsWith(".yaml")).count())
                    .isGreaterThanOrEqualTo(3);
        }
    }

    @Test
    void guardNpcExampleParses() throws Exception {
        var loader = new YamlDefinitionLoader(new com.storynpcs.yaml.DefinitionRegistry());
        ValidationResult result = new ValidationResult();
        var npc = loader.loadNpc(read("guard_npc.yaml"), "guard_npc.yaml", result);
        assertThat(result.hasErrors()).as(result.formatReport()).isFalse();
        assertThat(npc).isNotNull();
        assertThat(npc.getInventory()).isNotNull();
        assertThat(npc.getInventory().getDrops()).hasSize(21);
    }

    @Test
    void bossExampleIsTheStarterOfTheEditor() throws Exception {
        var registry = new com.storynpcs.yaml.DefinitionRegistry();
        ValidationResult result = new ValidationResult();
        var npc = new YamlDefinitionLoader(registry).loadNpc(read("bandit_chief.yaml"), "bandit_chief.yaml", result);
        assertThat(result.getDiagnostics()).isEmpty();
        registry.registerNpc(npc);
        assertThat(com.storynpcs.yaml.CrossReferenceValidator.validate(registry).getDiagnostics()).isEmpty();
        var starter = new com.storynpcs.domain.npc.NpcDefinition(npc.getId(), "Gorm");
        com.storynpcs.editor.npc.NpcStarter.BOSS.applyTo(starter, com.storynpcs.editor.form.EditorCatalog.EMPTY,
                text -> "text", null);
        for (int phase = 0; phase < 3; phase++) {
            var written = npc.getBoss().phase(phase);
            var made = starter.getBoss().phase(phase);
            assertThat(written.getBelowHealthPercent()).isEqualTo(made.getBelowHealthPercent());
            assertThat(npc.getBoss().attacksIn(phase)).extracting(attack -> attack.getType() + " " + attack.aimedAt())
                    .isEqualTo(starter.getBoss().attacksIn(phase).stream()
                            .map(attack -> attack.getType() + " " + attack.aimedAt()).toList());
        }
        assertThat(npc.getStats().getMaxHealth()).isEqualTo(starter.getStats().getMaxHealth());
        assertThat(npc.getInventory().getLootFor()).isEqualTo(starter.getInventory().getLootFor());
    }

    @Test
    void eventExamplesAreValid() throws Exception {
        var registry = new com.storynpcs.yaml.DefinitionRegistry();
        var loader = new YamlDefinitionLoader(registry);
        ValidationResult result = new ValidationResult();
        for (String file : java.util.List.of("village_raid.yaml", "winter_caravan.yaml")) {
            registry.registerEvent(loader.loadEvent(read(file), file, result));
        }
        assertThat(result.getDiagnostics()).isEmpty();
        registry.registerNpc(new com.storynpcs.domain.npc.NpcDefinition(
                com.storynpcs.domain.common.NamespacedId.of("storynpcs:caravan_leader"), "Leader"));
        assertThat(com.storynpcs.yaml.CrossReferenceValidator.validate(registry).getDiagnostics()).isEmpty();
        assertThat(registry.getAllEvents()).allMatch(event -> !event.validate().hasErrors());
    }

    @Test
    void dungeonExampleIsValidAndFitsTheFirstHall() throws Exception {
        var registry = new com.storynpcs.yaml.DefinitionRegistry();
        ValidationResult result = new ValidationResult();
        var crypt = new YamlDefinitionLoader(registry).loadDungeon(read("sunken_crypt.yaml"), "sunken_crypt.yaml", result);
        registry.registerDungeon(crypt);
        assertThat(result.getDiagnostics()).isEmpty();
        assertThat(crypt.validate().getDiagnostics()).isEmpty();
        assertThat(com.storynpcs.yaml.CrossReferenceValidator.validate(registry).getDiagnostics()).isEmpty();
        var small = new com.storynpcs.domain.dungeon.Dungeon(crypt.getId(), "Small");
        var building = com.storynpcs.dungeon.Workshop.startSmall(small);
        assertThat(small.validate().getDiagnostics()).isEmpty();
        assertThat(crypt.getCorner()).isEqualTo(small.getCorner());
        assertThat(crypt.getArrival()).isEqualTo(small.getArrival());
        assertThat(crypt.getChest()).isEqualTo(small.getChest());
        assertThat(building.blocks().paletteNameAt(8, 0, 8)).isPresent();
    }

    @Test
    void boardExampleIsValid() throws Exception {
        var registry = new com.storynpcs.yaml.DefinitionRegistry();
        ValidationResult result = new ValidationResult();
        var board = new YamlDefinitionLoader(registry).loadBoard(read("town_board.yaml"), "town_board.yaml", result);
        registry.registerBoard(board);
        assertThat(result.getDiagnostics()).isEmpty();
        assertThat(board.validate().getDiagnostics()).isEmpty();
        assertThat(com.storynpcs.yaml.CrossReferenceValidator.validate(registry).getDiagnostics()).isEmpty();
        assertThat(board.getTasks()).allMatch(com.storynpcs.domain.board.BoardTask::isUsable);
    }

    @Test
    void siteExampleIsValidAndTheSameAsInTheGuide() throws Exception {
        var registry = new com.storynpcs.yaml.DefinitionRegistry();
        ValidationResult result = new ValidationResult();
        var mill = new YamlDefinitionLoader(registry).loadSite(read("burned_mill.yaml"), "burned_mill.yaml", result);
        registry.registerSite(mill);
        assertThat(result.getDiagnostics()).isEmpty();
        assertThat(mill.validate().getDiagnostics()).isEmpty();
        assertThat(mill.look("rebuilt")).isPresent();
        assertThat(java.nio.file.Files.readString(java.nio.file.Path.of("docs/creator/SITES.md"))).contains(read("burned_mill.yaml").trim());
    }

    @Test
    void dailyQuestExampleParses() throws Exception {
        var loader = new YamlDefinitionLoader(new com.storynpcs.yaml.DefinitionRegistry());
        ValidationResult result = new ValidationResult();
        var quest = loader.loadQuest(read("shopkeeper_quest.yaml"), "shopkeeper_quest.yaml", result);
        assertThat(result.hasErrors()).as(result.formatReport()).isFalse();
        assertThat(quest).isNotNull();
        assertThat(quest.getRepeatType().name()).isEqualTo("DAILY");
    }

    @Test
    void lifepathQuestExampleIsValid() throws Exception {
        var registry = new com.storynpcs.yaml.DefinitionRegistry();
        ValidationResult result = new ValidationResult();
        var quest = new YamlDefinitionLoader(registry)
                .loadQuest(read("lifepath_quest.yaml"), "lifepath_quest.yaml", result);
        assertThat(result.getDiagnostics()).isEmpty();
        registry.registerQuest(quest);
        assertThat(com.storynpcs.yaml.CrossReferenceValidator.validate(registry).getDiagnostics()).isEmpty();
        assertThat(quest.getObjectives().get(0).getCustomType()).isEqualTo("lifepath:skill_level");
    }

    @Test
    void ironsSpellsExamplesAreValid() throws Exception {
        var registry = new com.storynpcs.yaml.DefinitionRegistry();
        ValidationResult result = new ValidationResult();
        var loader = new YamlDefinitionLoader(registry);
        var quest = loader.loadQuest(read("spell_quest.yaml"), "spell_quest.yaml", result);
        var mage = loader.loadNpc(read("mage_npc.yaml"), "mage_npc.yaml", result);
        assertThat(result.getDiagnostics()).isEmpty();
        registry.registerQuest(quest);
        registry.registerNpc(mage);
        assertThat(com.storynpcs.yaml.CrossReferenceValidator.validate(registry).getDiagnostics()).isEmpty();
        assertThat(mage.getAbilities()).extracting(com.storynpcs.domain.ability.NpcAbility::getSpell)
                .containsExactly("irons_spellbooks:firebolt", "irons_spellbooks:fireball", "irons_spellbooks:heal");
        assertThat(mage.getTrader().getListings().get(0).getOfferItemData()).contains("irons_spellbooks:spell_container");
    }

    @Test
    void farmersDelightExamplesAreValid() throws Exception {
        var registry = new com.storynpcs.yaml.DefinitionRegistry();
        var loader = new YamlDefinitionLoader(registry);
        ValidationResult result = new ValidationResult();
        var quest = loader.loadQuest(read("farmers_delight_quest.yaml"), "farmers_delight_quest.yaml", result);
        var npc = loader.loadNpc(read("farmers_delight_innkeeper.yaml"), "farmers_delight_innkeeper.yaml", result);
        assertThat(result.getDiagnostics()).isEmpty();
        registry.registerQuest(quest);
        registry.registerNpc(npc);
        assertThat(com.storynpcs.yaml.CrossReferenceValidator.validate(registry).getDiagnostics()).isEmpty();
        assertThat(quest.getObjectives().get(0).getCustomType()).isEqualTo("farmersdelight:cook");
        assertThat(npc.getJob().isCookForShop()).isTrue();
        assertThat(npc.getTrader().getListings()).allMatch(offer -> offer.getMaxUses() == 8);
    }

    @Test
    void multiRoleNpcExampleParses() throws Exception {
        var loader = new YamlDefinitionLoader(new com.storynpcs.yaml.DefinitionRegistry());
        ValidationResult result = new ValidationResult();
        var npc = loader.loadNpc(read("merchant_guard.yaml"), "merchant_guard.yaml", result);
        assertThat(result.hasErrors()).as(result.formatReport()).isFalse();
        assertThat(npc).isNotNull();
        // Multi-role: combat AI + trader market in one definition.
        assertThat(npc.getTrader()).isNotNull();
        assertThat(npc.getTrader().getListings()).hasSize(2);
        assertThat(npc.getTrader().getListings().get(1).getSecondaryPriceItemId())
                .isEqualTo("minecraft:flint");
    }

    @Test
    void theAnimationInTheQuickstartParses() throws Exception {
        String page = Files.readString(Path.of("docs/creator/QUICKSTART.md"));
        int start = page.indexOf("```yaml", page.indexOf("## 6. Animations")) + "```yaml".length();
        var loader = new YamlDefinitionLoader(new com.storynpcs.yaml.DefinitionRegistry());
        ValidationResult result = new ValidationResult();
        var animation = loader.loadAnimation(page.substring(start, page.indexOf("```", start)),
                "hail_a_cart.yaml", result);
        assertThat(result.getDiagnostics()).isEmpty();
        assertThat(animation.getPoses()).hasSize(2);
    }

    @Test
    void patchPlanExampleParsesAndDryRunsClean() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper(
                new com.fasterxml.jackson.dataformat.yaml.YAMLFactory());
        var plan = mapper.readValue(read("guard_patchplan.yaml"),
                com.storynpcs.authoring.ai.PatchPlan.class);
        assertThat(plan.ops()).hasSize(2);
        var report = new com.storynpcs.authoring.ai.PatchPlanValidator().dryRun(
                plan, com.storynpcs.authoring.ai.SchemaBundle.current(),
                java.util.Set.of(), 0);
        assertThat(report.diagnostics().hasErrors())
                .as(report.diagnostics().formatReport()).isFalse();
        // apply order: the create runs before the set on the same target.
        var ordered = plan.applicationOrder();
        assertThat(ordered.get(0).op()).isEqualTo("create");
        assertThat(ordered.get(1).op()).isEqualTo("set");
    }

    @Test
    void guardDialogueExampleParsesAndValidates() throws Exception {
        var loader = new YamlDefinitionLoader(new com.storynpcs.yaml.DefinitionRegistry());
        ValidationResult result = new ValidationResult();
        var graph = loader.loadDialogue(read("guard_dialogue.yaml"), "guard_dialogue.yaml", result);
        assertThat(result.hasErrors()).as(result.formatReport()).isFalse();
        assertThat(graph).isNotNull();
        // Full graph diagnostics: reachable, no dangling edges, no cycles.
        var validation = new com.storynpcs.domain.dialogue.DialogueGraphValidator().validate(graph);
        assertThat(validation.hasErrors()).as(validation.formatReport()).isFalse();
    }

    @Test
    void guideAndItsScriptExampleParse() throws Exception {
        var registry = new com.storynpcs.yaml.DefinitionRegistry();
        var loader = new YamlDefinitionLoader(registry);
        ValidationResult result = new ValidationResult();
        var script = loader.loadScript(read("guide_script.yaml"), "guide_script.yaml", result);
        var npc = loader.loadNpc(read("guide_npc.yaml"), "guide_npc.yaml", result);
        assertThat(result.hasErrors()).as(result.formatReport()).isFalse();
        assertThat(npc.getScripts()).containsExactly(script.getId());
        var host = new com.storynpcs.script.ScriptHost();
        for (String hook : script.getHooks()) {
            assertThat(host.implementsHook(script, com.storynpcs.script.ScriptHook.fromName(hook),
                    new com.storynpcs.script.ScriptBudget.Meter(com.storynpcs.script.ScriptBudget.standard())))
                    .as(hook).isTrue();
        }
    }
}

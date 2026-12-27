package com.storynpcs.editor.npc;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.storynpcs.domain.ability.AbilityTrigger;
import com.storynpcs.domain.ability.AbilityType;
import com.storynpcs.domain.ability.NpcAbility;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.domain.job.JobEffect;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcAvailability;
import com.storynpcs.domain.npc.NpcBodyPart;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.npc.NpcMark;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.domain.role.smith.BlacksmithRole;
import com.storynpcs.domain.role.smith.UpgradeCost;
import com.storynpcs.domain.role.trainer.Lesson;
import com.storynpcs.domain.role.trainer.TrainerRole;
import com.storynpcs.editor.form.FormTexts;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcFormTest {

    private final NpcDefinition npc = new NpcDefinition(NamespacedId.of("storynpcs", "mira"), "Mira");
    private NpcForm form = new NpcForm(npc, EditorCatalog.EMPTY);

    private FormField row(String id) { return row(form, id); }

    private static FormField row(NpcForm form, String id) {
        for (FormSection section : FormSection.values()) {
            for (FormField field : form.fields(section, true)) {
                if (field.id().equals(id)) return field;
            }
        }
        return null;
    }

    private boolean set(String id, String value) {
        FormField field = row(id);
        assertNotNull(field, id);
        return form.set(field, value);
    }

    /** The abilities that are switched on one by one; spells have a list. */
    private static final Set<AbilityType> SWITCHES = EnumSet.complementOf(EnumSet.of(AbilityType.SPELL));

    /** An NPC with every optional block switched on, so that every row exists. */
    private static NpcDefinition everything() {
        var npc = new NpcDefinition(NamespacedId.of("storynpcs", "all"), "All");
        var form = new NpcForm(npc, EditorCatalog.EMPTY);
        npc.getDisplay().setBossBarMode(1);
        npc.getDisplay().setGlowTexture("storynpcs:textures/entity/glow.png");
        npc.setMarks(List.of(new NpcMark(1, 0xFFFFFF, "")));
        for (NpcBodyPart part : NpcBodyPart.values()) form.set(row(form, "look.part." + part.name().toLowerCase()), "0");
        npc.getStats().getRanged().setEnabled(true);
        npc.getStats().getRanged().setTrail(true);
        for (String switched : List.of("role.travel", "role.hire", "role.mail", "role.healer", "role.bard")) {
            form.set(row(form, switched), "true");
        }
        for (AbilityType type : SWITCHES) {
            form.set(row(form, "fight.ability." + type.name().toLowerCase()), "true");
        }
        var spell = new NpcAbility(AbilityType.SPELL, AbilityTrigger.UPDATE);
        spell.setSpell("irons_spellbooks:fireball");
        spell.setLevel(1);
        spell.setRange(16.0);
        npc.getAbilities().add(0, spell);
        form.set(row(form, "fight.melee_effect"), "minecraft:poison");
        form.set(row(form, "fight.ranged_effect"), "minecraft:poison");
        var lesson = new Lesson("pick", "lifepath:skill_xp", "lifepath:mining", 100);
        lesson.setConditions(List.of(DialogueCondition.outside("lifepath:skill_level", "lifepath:mining", ">=", "20")));
        npc.setTrainer(new TrainerRole());
        npc.getTrainer().setLessons(List.of(lesson));
        npc.setBlacksmith(new BlacksmithRole());
        npc.getBlacksmith().setTakes(BlacksmithRole.Takes.CHOSEN);
        npc.getBlacksmith().setItems(List.of("#minecraft:swords"));
        npc.getBlacksmith().setProtection(UpgradeCost.of("minecraft:nether_star", 1));
        npc.getBlacksmith().getSteps().get(0).setConditions(
                List.of(new DialogueCondition(DialogueCondition.Type.GEAR_LEVEL, "*", ">=", "1")));
        npc.setAvailability(new NpcAvailability());
        npc.getAvailability().setOtherwise(NpcAvailability.Otherwise.REFUSE);
        return npc;
    }

    /** A job with something in every list, so that the rows for more of them exist too. */
    private static JobConfig fullJob(JobType type) {
        var job = new JobConfig(type);
        job.setGifts(List.of(NpcItemStack.of(NamespacedId.of("minecraft:bread"), 3, ""),
                NpcItemStack.of(NamespacedId.of("minecraft:paper"), 1, "{\"minecraft:max_stack_size\":1}")));
        job.setGiftConditions(List.of(new DialogueCondition(DialogueCondition.Type.TIME_OF_DAY, "DAY", "==", "")));
        job.setHealEffects(List.of(new JobEffect(NamespacedId.of("minecraft:speed"), 1)));
        job.setGuardAgainst(JobConfig.GuardAgainst.LISTED);
        job.setGuardAlso(List.of(NamespacedId.of("minecraft:wolf")));
        job.setSpawns(List.of(NamespacedId.of("storynpcs:a"), NamespacedId.of("storynpcs:b")));
        job.setSpawnMobs(List.of(NamespacedId.of("minecraft:zombie")));
        job.setSpawnWhen(JobConfig.SpawnWhen.FIGHTING);
        job.setCookMeals(List.of(NamespacedId.of("farmersdelight:beef_stew")));
        job.setCookSupplies(JobConfig.CookSupplies.CHEST);
        job.setCookForShop(true);
        return job;
    }

    @Test
    @DisplayName("A conversation that was just made or renamed shows by its name")
    void knowsNewConversations() {
        NpcForm form = new NpcForm(new NpcDefinition(NamespacedId.of("storynpcs", "anna"), "Anna"), EditorCatalog.EMPTY);
        form.knowDialogue("storynpcs:anna_dialogue", "Anna");
        form.knowDialogue("storynpcs:anna_dialogue", "Anna's day");
        assertEquals(List.of(new EditorCatalog.Entry("storynpcs:anna_dialogue", "Anna's day")),
                form.catalog().of(FormField.Source.DIALOGUE));
    }

    @Test
    @DisplayName("Every row, choice, tooltip and starter has an English text")
    void everyTextExists() throws IOException {
        Map<String, String> english = new ObjectMapper().readValue(
                Path.of("src/main/resources/assets/storynpcs/lang/en_us.json").toFile(), new TypeReference<>() {});
        var texts = new FormTexts(english);
        List<NpcDefinition> npcs = new ArrayList<>();
        npcs.add(new NpcDefinition(NamespacedId.of("storynpcs", "plain"), "Plain"));
        npcs.add(everything());
        for (JobType job : JobType.values()) {
            var npc = everything();
            npc.setJob(new JobConfig(job));
            npcs.add(npc);
            var busy = everything();
            busy.setJob(fullJob(job));
            npcs.add(busy);
        }
        for (var who : JobConfig.HealWho.values()) {
            var npc = everything();
            npc.setJob(new JobConfig(JobType.HEALER));
            npc.getJob().setHealWho(who);
            npcs.add(npc);
        }
        for (var mode : JobConfig.GiftMode.values()) {
            var npc = everything();
            npc.setJob(fullJob(JobType.ITEM_GIVER));
            npc.getJob().setGiftMode(mode);
            npcs.add(npc);
        }
        for (var type : DialogueCondition.Type.values()) {
            var npc = everything();
            npc.getAvailability().setConditions(List.of(new DialogueCondition(type, "DAY", "==", "")));
            npcs.add(npc);
        }
        for (var source : NpcDisplay.SkinSource.values()) {
            var npc = everything();
            npc.getDisplay().setSkinSource(source);
            npcs.add(npc);
        }
        for (String mob : List.of("cat", "chicken", "cow", "pig", "wolf", "frog", "fox", "mooshroom", "panda", "parrot", "axolotl", "llama",
                "rabbit", "horse", "sheep", "shulker", "villager", "creeper", "armor_stand", "blaze")) {
            var npc = everything();
            npc.getDisplay().becomeMob("minecraft:" + mob);
            npcs.add(npc);
        }
        for (var defeat : com.storynpcs.domain.npc.NpcStats.Defeat.Mode.values()) {
            var npc = everything();
            npc.getStats().getDefeat().setMode(defeat);
            npc.getAi().setAttackOnSight(true);
            npc.getAi().setMovementType(com.storynpcs.domain.npc.NpcAi.MovementType.values()[defeat.ordinal()]);
            npc.getAi().setTacticalBehavior(com.storynpcs.domain.npc.NpcAi.TacticalBehavior.CIRCLE);
            npc.setDialogueId(NamespacedId.of("storynpcs", "talk"));
            npc.setTrader(defeat.ordinal() == 1 ? null : new com.storynpcs.domain.role.trader.TraderRole("Shop"));
            npc.setBanker(defeat.ordinal() == 0 ? null : new com.storynpcs.domain.role.banker.BankerRole("Bank"));
            var voice = new NpcVoice();
            voice.setLinesFor(NpcVoice.Moment.INTERACT, List.of("Hi"));
            npc.setVoice(voice);
            npcs.add(npc);
        }
        for (NpcDefinition one : npcs) {
            var rows = new NpcForm(one, EditorCatalog.EMPTY);
            for (FormSection section : FormSection.values()) {
                texts.exists(section.label());
                var ids = new HashSet<String>();
                for (FormField field : rows.fields(section, true)) {
                    assertTrue(ids.add(field.id()), "two rows are called " + field.id());
                    texts.check(field, 88);
                }
            }
        }
        for (NpcStarter starter : NpcStarter.values()) {
            texts.exists(starter.label());
            texts.exists(starter.description());
            starter.applyTo(new NpcDefinition(NamespacedId.of("storynpcs", "new"), "New"), EditorCatalog.EMPTY, text -> {
                texts.exists(text);
                return "text";
            }, null);
        }
        assertThat(texts.missing()).isEmpty();
        assertThat(texts.tooWide()).as("texts that would be cut off in the editor").isEmpty();
    }

    /** Labels have 88 pixels beside the value, notes the whole row of 208, units 48 behind the number. */
    @Test
    @DisplayName("Showing a value and writing it back changes nothing in the definition")
    void writingWhatIsShownChangesNothing() {
        for (JobConfig job : Arrays.stream(JobType.values()).flatMap(type -> {
            var old = new JobConfig(type);
            old.setSpawnDefinitionId(NamespacedId.of("storynpcs", "a"));
            old.setItemId(NamespacedId.of("minecraft", "bread"));
            return Stream.of(old, fullJob(type));
        }).toList()) {
            var npc = everything();
            npc.setJob(job);
            npc.getAvailability().setConditions(List.of(
                    new DialogueCondition(DialogueCondition.Type.SCOREBOARD, "kills", ">=", "3")));
            var rows = new NpcForm(npc, EditorCatalog.EMPTY);
            String before = NpcDefinitionSerde.toJson(npc);
            for (FormSection section : FormSection.values()) {
                for (FormField field : rows.fields(section, true)) {
                    if (!field.holdsValue() || field.id().equals("role.job") || field.id().endsWith(".type")) continue;
                    assertTrue(rows.set(field, rows.value(field)), field.id() + " refuses its own value");
                }
            }
            rows.tidy();
            var after = NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(npc)).orElseThrow();
            assertEquals(before, NpcDefinitionSerde.toJson(after));
        }
    }

    @Test
    @DisplayName("Simple mode shows a short part of every section, All shows the rest")
    void simpleIsShort() {
        for (FormSection section : FormSection.values()) {
            int simple = form.fields(section, false).size();
            int all = form.fields(section, true).size();
            assertTrue(simple <= 24, section + " has " + simple + " simple rows");
            assertTrue(simple >= 2, section + " is empty in Simple mode");
            assertTrue(all >= simple);
        }
    }

    @Test
    @DisplayName("Text that is not usable stays as typed, names the reason, and leaves the old value")
    void unusableTextIsKept() {
        assertFalse(set("fight.health", "lots"));
        assertEquals("lots", form.value(row("fight.health")));
        assertEquals("gui.storynpcs.npc_form.error.number", form.error(row("fight.health")).key());
        assertEquals(20.0, npc.getStats().getMaxHealth());

        var problems = form.problems();
        assertEquals(1, problems.size());
        assertEquals(FormSection.FIGHT, problems.get(0).section());

        assertTrue(set("fight.health", "30"));
        assertNull(form.error(row("fight.health")));
        assertEquals(30.0, npc.getStats().getMaxHealth());
        assertTrue(form.problems().isEmpty());
    }

    @Test
    @DisplayName("Numbers accept a comma, keep to their range, and refuse fractions where they make no sense")
    void numbers() {
        assertTrue(set("fight.damage", "2,5"));
        assertEquals(2.5, npc.getStats().getAttackDamage());
        assertFalse(set("look.size", "31"));
        assertEquals("gui.storynpcs.npc_form.error.range", form.error(row("look.size")).key());
        assertEquals(List.of("1", "30"), form.error(row("look.size")).args());
        assertFalse(set("look.size", "4.5"));
        assertEquals("gui.storynpcs.npc_form.error.whole_number", form.error(row("look.size")).key());
    }

    @Test
    @DisplayName("Times are seconds on screen and ticks in the file")
    void seconds() {
        assertEquals("1", form.value(row("fight.melee_delay")));
        assertTrue(set("fight.melee_delay", "2.5"));
        assertEquals(50, npc.getStats().getMelee().getAttackDelayTicks());
    }

    @Test
    @DisplayName("Colors are typed as #RRGGBB, with or without the #")
    void colors() {
        assertEquals("#FFFFFF", form.value(row("look.tint")));
        assertTrue(set("look.tint", "ff8800"));
        assertEquals(0xFF8800, npc.getDisplay().getTint());
        assertFalse(set("look.tint", "orange"));
        assertEquals(0xFF8800, npc.getDisplay().getTint());
    }

    @Test
    @DisplayName("Changing two values of a body part in a row keeps both")
    void bodyPartKeepsBothChanges() {
        set("look.part.horns", "2");
        // The same row objects, as the screen holds them while someone types.
        FormField color = row("look.part.horns.color");
        FormField motion = row("look.part.horns.motion");
        form.set(color, "#112233");
        form.set(motion, "FOLLOW_HEAD");
        var horns = npc.getDisplay().getParts().get(NpcBodyPart.HORNS);
        assertEquals(0x112233, horns.color());
        assertEquals("FOLLOW_HEAD", horns.behavior().name());
        set("look.part.horns", "");
        assertTrue(npc.getDisplay().getParts().isEmpty());
    }

    @Test
    @DisplayName("Lines can be added, cleared while typing, and removed")
    void lines() {
        assertTrue(set("talk.line.idle.0", "One"));
        row("talk.line.idle.0").more().run();
        assertTrue(set("talk.line.idle.1", "Two"));
        assertEquals(List.of("One", "Two"), npc.getVoice().linesFor(NpcVoice.Moment.IDLE));

        set("talk.line.idle.0", "");
        assertNotNull(row("talk.line.idle.1"), "an empty row must stay while its author types");
        assertEquals(List.of("Two"), npc.getVoice().linesFor(NpcVoice.Moment.IDLE));

        row("talk.line.idle.0").remove().run();
        assertEquals("Two", form.value(row("talk.line.idle.0")));
        assertNull(row("talk.line.idle.1"));
    }

    @Test
    @DisplayName("An NPC that says nothing gets no voice block")
    void silentNpcStaysShort() {
        set("talk.line.idle.0", "Hm");
        set("talk.line.idle.0", "");
        form.tidy();
        assertNull(npc.getVoice());
    }

    @Test
    @DisplayName("Picking a sound for the voice is checked and stored")
    void sounds() {
        assertTrue(set("talk.sound.hurt", "minecraft:entity.villager.hurt"));
        assertFalse(set("talk.sound.death", "not a sound"));
        assertEquals("minecraft:entity.villager.hurt", npc.getVoice().soundFor(NpcVoice.Cue.HURT).orElseThrow());
        assertTrue(npc.getVoice().soundFor(NpcVoice.Cue.DEATH).isEmpty());
    }

    @Test
    @DisplayName("A condition needs its target before the NPC can be saved")
    void conditions() {
        row("seen.if.add").run().run();
        assertEquals(1, npc.getAvailability().getConditions().size());
        assertEquals("seen.if.0.target", form.problems().get(0).field().id());
        assertTrue(set("seen.if.0.target", "storynpcs:firewood"));
        assertTrue(form.problems().isEmpty());

        assertTrue(set("seen.if.0.type", "PLAYER_LEVEL"));
        assertTrue(set("seen.if.0.value", "7"));
        var condition = npc.getAvailability().getConditions().get(0);
        assertEquals("LEVEL", condition.getTarget());
        assertEquals("7", condition.getValue());

        row("seen.if.0.type").remove().run();
        form.tidy();
        assertNull(npc.getAvailability());
    }

    @Test
    @DisplayName("Every condition the form starts with is one the server accepts, once its target is chosen")
    void freshConditionsAreValid() {
        var types = java.util.stream.Stream.concat(
                java.util.Arrays.stream(DialogueCondition.Type.values())
                        .filter(type -> type != DialogueCondition.Type.CUSTOM).map(Enum::name),
                java.util.stream.Stream.of("storynpcs:mod")).toList();
        for (String type : types) {
            var one = new NpcDefinition(NamespacedId.of("storynpcs", "x"), "X");
            var rows = new NpcForm(one, EditorCatalog.EMPTY);
            row(rows, "seen.if.add").run().run();
            rows.set(row(rows, "seen.if.0.type"), type);
            var target = row(rows, "seen.if.0.target");
            if (target != null && rows.value(target).isBlank()) rows.set(target, "storynpcs:thing");
            var result = new com.storynpcs.domain.common.ValidationResult();
            com.storynpcs.domain.dialogue.DialogueGraphValidator.checkCondition(result, type,
                    one.getAvailability().getConditions().get(0), "CODE");
            assertTrue(result.isValid(), type + ": " + result.formatReport(3));
            assertThat(rows.problems()).as(type).isEmpty();
        }
    }

    @Test
    @DisplayName("A level brings its rows, and lets every drop have levels too")
    void levels() {
        var drop = new com.storynpcs.domain.npc.NpcInventory.DropEntry();
        drop.setItem(new com.storynpcs.domain.npc.NpcItemStack(NamespacedId.of("minecraft:iron_ingot"), 3, ""));
        npc.getInventory().setDrops(new ArrayList<>(Arrays.asList(null, drop)));
        assertNull(row("level.min"));
        assertNull(row("level.drop.0"), "an NPC without a level drops as before");

        assertTrue(set("level.has", "true"));
        set("level.min", "3");
        set("level.max", "7");
        set("level.rank", "ELITE");
        assertEquals("3 7 ELITE", npc.getLevel().getMin() + " " + npc.getLevel().getMax() + " " + npc.getLevel().getRank());
        assertEquals("3 x iron ingot", row("level.drop.0").label().literal());
        for (var one : Map.of("5", "5 5", "5-10", "5 10", "5-", "5 0", "-10", "0 10", "", "0 0").entrySet()) {
            assertTrue(set("level.drop.0", one.getKey()), one.getKey());
            assertEquals(one.getValue(), drop.getMinLevel() + " " + drop.getMaxLevel(), one.getKey());
            assertEquals(one.getKey(), form.value(row("level.drop.0")));
        }
        assertFalse(set("level.drop.0", "10-5"));
        assertFalse(set("level.drop.0", "many"));

        set("level.has", "false");
        assertNull(npc.getLevel());
    }

    @Test
    @DisplayName("A trainer gets its lessons from the mods that work here")
    void lessons() {
        assertTrue(set("role.train", "true"));
        assertNotNull(row("role.lesson_nothing"), "without a mod there is nothing to teach");
        assertNull(row("role.lesson_add"));

        var skills = List.of(new EditorCatalog.Entry("lifepath:mining", "Mining"));
        var form = new NpcForm(npc, new EditorCatalog(Map.of(), List.of(), Map.of("lifepath:skill_xp", skills,
                "lifepath:skill_levels", skills, "lifepath:skill_level", skills)));
        row(form, "role.lesson_add").run().run();
        assertEquals("role.lesson.0.target", form.problems().get(0).field().id());
        assertTrue(form.set(row(form, "role.lesson.0.target"), "lifepath:mining"));
        assertTrue(form.problems().isEmpty());
        form.set(row(form, "role.lesson.0.type"), "lifepath:skill_levels");
        form.set(row(form, "role.lesson.0.amount"), "2");
        form.set(row(form, "role.lesson.0.item"), "minecraft:diamond");
        form.set(row(form, "role.lesson.0.price"), "5");
        form.set(row(form, "role.lesson.0.wait"), "60");
        assertNull(row(form, "role.lesson.0.hide"), "nothing to hide while everybody can have it");
        row(form, "role.lesson.0.if.add").run().run();
        form.set(row(form, "role.lesson.0.if.0.type"), "lifepath:skill_level");
        assertTrue(form.set(row(form, "role.lesson.0.if.0.target"), "lifepath:mining"));
        form.set(row(form, "role.lesson.0.hide"), "true");

        Lesson lesson = npc.getTrainer().getLessons().get(0);
        assertEquals("lifepath:skill_levels lifepath:mining 2 for 5 x minecraft:diamond", lesson.getCustomType() + " "
                + lesson.getTarget() + " " + lesson.getAmount() + " for " + lesson.getPrice() + " x " + lesson.getPriceItem());
        assertEquals(1200, lesson.getWaitTicks());
        assertTrue(lesson.isHideLocked());
        row(form, "role.lesson_add").run().run();
        assertThat(npc.getTrainer().getLessons()).extracting(Lesson::getId).doesNotHaveDuplicates().hasSize(2);
        row(form, "role.lesson.0.type").remove().run();
        assertThat(npc.getTrainer().getLessons()).hasSize(1).doesNotContain(lesson);
    }

    @Test
    @DisplayName("A blacksmith is set up without a file")
    void blacksmith() {
        NpcForm form = new NpcForm(npc, EditorCatalog.EMPTY);
        form.set(row(form, "role.smith"), "true");
        assertThat(form.problems()).isEmpty();
        form.set(row(form, "role.smith_takes"), "CHOSEN");
        assertEquals("role.smith_item.0", form.problems().get(0).field().id());
        assertTrue(form.set(row(form, "role.smith_item.0"), "#minecraft:swords"));
        assertTrue(form.set(row(form, "role.smith_item.1"), "minecraft:bow"));
        row(form, "role.smith_item.0").remove().run();
        form.set(row(form, "role.smith_max"), "12");
        assertNull(row(form, "role.smith_step.0.fail"), "what always works needs no answer to that");
        row(form, "role.smith_step_add").run().run();
        form.set(row(form, "role.smith_step.3.from"), "10");
        form.set(row(form, "role.smith_step.3.chance"), "20");
        form.set(row(form, "role.smith_step.3.fail"), "BREAKS");
        form.set(row(form, "role.smith_step.3.price"), "0");
        row(form, "role.smith_step.3.material_add").run().run();
        row(form, "role.smith_step.3.material_add").run().run();
        form.set(row(form, "role.smith_step.3.material.1"), "minecraft:diamond");
        form.set(row(form, "role.smith_step.3.material.1.count"), "3");
        row(form, "role.smith_step.3.material.0").remove().run();
        assertNull(row(form, "role.smith_protection_count"));
        form.set(row(form, "role.smith_protection"), "minecraft:nether_star");
        form.set(row(form, "role.smith_protection_count"), "2");
        assertThat(form.problems()).isEmpty();

        BlacksmithRole smith = npc.getBlacksmith();
        assertThat(smith.getItems()).containsExactly("minecraft:bow");
        assertEquals(UpgradeCost.of("minecraft:nether_star", 2), smith.getProtection());
        var step = smith.stepTo(12).orElseThrow();
        assertEquals("10 20 BREAKS", step.getFrom() + " " + step.getChance() + " " + step.getOnFail());
        assertThat(smith.costs(step, false)).containsExactly(UpgradeCost.of("minecraft:diamond", 3));
        row(form, "role.smith_step.0.from").remove().run();
        assertThat(smith.stepTo(1)).isEmpty();
        form.set(row(form, "role.smith_protection"), "");
        assertNull(smith.getProtection());
        form.set(row(form, "role.smith"), "false");
        assertNull(npc.getBlacksmith());
    }

    @Test
    @DisplayName("A job asks for what it cannot work without")
    void jobNeeds() {
        set("role.job", "SPAWNER");
        assertEquals("role.job_spawn.0", form.problems().get(0).field().id());
        set("role.job_spawn.0", "storynpcs:goblin_raider");
        assertTrue(form.problems().isEmpty());
        npc.getJob().validate();
        set("role.job", "");
        assertNull(npc.getJob());
    }

    @Test
    @DisplayName("Gifts: one row each with its amount, and amounts typed one after another are all kept")
    void gifts() {
        set("role.job", "ITEM_GIVER");
        assertEquals("role.job_item.0", form.problems().get(0).field().id());
        set("role.job_item.0", "bread");
        set("role.job_item.1", "minecraft:paper{\"minecraft:max_stack_size\":1}");
        // The same row objects, as the screen holds them while someone types.
        FormField first = row("role.job_item.0.count");
        FormField second = row("role.job_item.1.count");
        form.set(first, "5");
        form.set(second, "2");
        assertEquals(List.of(NpcItemStack.of(NamespacedId.of("minecraft:bread"), 5, ""),
                NpcItemStack.of(NamespacedId.of("minecraft:paper"), 2, "{\"minecraft:max_stack_size\":1}")),
                npc.getJob().getGifts());
        set("role.job_item.0", "minecraft:cake");
        assertEquals(5, npc.getJob().getGifts().get(0).count(), "another item keeps the amount");
        assertFalse(set("role.job_item.0", "not an item"));
        row("role.job_item.0").remove().run();
        assertEquals("minecraft:paper", npc.getJob().getGifts().get(0).itemId().toString());
        assertTrue(form.problems().isEmpty());
    }

    @Test
    @DisplayName("Editing an older file that names one item or one NPC turns it into the list")
    void olderJobsBecomeLists() {
        npc.setJob(new JobConfig(JobType.ITEM_GIVER));
        npc.getJob().setItemId(NamespacedId.of("minecraft:bread"));
        npc.getJob().setItemCount(4);
        assertEquals("4", form.value(row("role.job_item.0.count")));
        set("role.job_item.1", "minecraft:apple");
        assertNull(npc.getJob().getItemId());
        assertEquals(List.of(4, 1), npc.getJob().getGifts().stream().map(NpcItemStack::count).toList());

        npc.setJob(new JobConfig(JobType.SPAWNER));
        npc.getJob().setSpawnDefinitionId(NamespacedId.of("storynpcs:goblin"));
        set("role.job_spawn_mob.0", "minecraft:wolf");
        assertNull(npc.getJob().getSpawnDefinitionId());
        assertEquals("[storynpcs:goblin]", npc.getJob().getSpawns().toString());
        assertEquals("[minecraft:wolf]", npc.getJob().getSpawnMobs().toString());
        row("role.job_spawn.0").remove().run();
        assertTrue(npc.getJob().effectiveSpawns().isEmpty());
        assertTrue(form.problems().isEmpty(), "a mob alone is enough");
    }

    @Test
    @DisplayName("Healer effects show levels from I on")
    void healerEffects() {
        set("role.job", "HEALER");
        set("role.job_heal_effect.0", "minecraft:speed");
        set("role.job_heal_effect.0.level", "2");
        assertEquals(List.of(new JobEffect(NamespacedId.of("minecraft:speed"), 1)), npc.getJob().getHealEffects());
        set("role.job_heal_who", "ENEMIES");
        assertNull(row("role.job_heal_amount"), "enemies are never healed");
    }

    @Test
    @DisplayName("Prices are an amount and an item; without an item it is emeralds")
    void prices() {
        set("role.mail", "true");
        assertEquals("minecraft:emerald", form.value(row("role.mail_item")));
        set("role.mail_item", "minecraft:gold_nugget");
        assertEquals("minecraft:gold_nugget", npc.getPostman().getFeeItem().toString());
        set("role.mail_item", "");
        assertEquals("minecraft:emerald", npc.getPostman().getFeeItem().toString());
    }

    @Test
    @DisplayName("An NPC shares the shop of another one, never its own, and has none when it stops")
    void sharedShop() {
        assertFalse(set("role.same_shop", "storynpcs:mira"));
        assertTrue(set("role.same_shop", "storynpcs:anna"));
        assertEquals("storynpcs:anna", npc.getTrader().getSameShopAs().toString());
        assertTrue(set("role.same_shop", ""));
        assertNull(npc.getTrader());
    }

    @Test
    @DisplayName("Every ability the form switches on is valid; several of one type are left alone")
    void abilities() {
        for (AbilityType type : SWITCHES) set("fight.ability." + type.name().toLowerCase(), "true");
        assertEquals(SWITCHES.size(), npc.getAbilities().size());
        npc.getAbilities().forEach(NpcAbility::validate);

        List<NpcAbility> twice = new ArrayList<>(npc.getAbilities());
        twice.add(new NpcAbility(AbilityType.SMASH, AbilityTrigger.ATTACK));
        npc.setAbilities(twice);
        assertNull(row("fight.ability.smash.chance"), "which of the two would it change?");
        assertEquals("gui.storynpcs.npc_form.fight.ability.several", row("fight.ability.smash").label().key());
    }

    @Test
    @DisplayName("Spells are a list that is there only with the mod, and one that is there already is kept")
    void spells() {
        assertNull(row("fight.spell.add"), "without the mod there is nothing about spells");
        form = new NpcForm(npc, new EditorCatalog(Map.of(), List.of(), Map.of("irons_spellbooks:npc_spell", List.of(
                new EditorCatalog.Entry("irons_spellbooks:fireball", "Fireball"),
                new EditorCatalog.Entry("irons_spellbooks:heal", "Heal")))));
        form.run(row("fight.spell.add").run());
        assertThat(form.problems()).as("a spell has to be chosen").isNotEmpty();
        assertTrue(set("fight.spell.0.spell", "irons_spellbooks:fireball"));
        assertTrue(set("fight.spell.0.level", "4"));
        assertFalse(set("fight.spell.0.level", "0"));
        form.run(row("fight.spell.add").run());
        assertTrue(set("fight.spell.1.spell", "irons_spellbooks:heal"));
        assertTrue(set("fight.spell.1.health", "40"));
        npc.getAbilities().forEach(NpcAbility::validate);
        assertEquals(List.of("irons_spellbooks:fireball", "irons_spellbooks:heal"),
                npc.getAbilities().stream().map(NpcAbility::getSpell).toList());
        assertEquals(4, npc.getAbilities().get(0).effectiveLevel());
        assertEquals(40, npc.getAbilities().get(1).getBelowHealthPercent());
        set("fight.spell.1.health", "100");
        assertNull(npc.getAbilities().get(1).getBelowHealthPercent());
        form.run(row("fight.spell.0.spell").remove());
        assertEquals("irons_spellbooks:heal", npc.getAbilities().get(0).getSpell());

        form = new NpcForm(npc, EditorCatalog.EMPTY);
        assertNotNull(row("fight.spell.missing"));
        assertNotNull(row("fight.spell.0.spell"));
        assertNull(row("fight.spell.add"));
    }

    @Test
    @DisplayName("The mark row changes the first mark and leaves the others")
    void marks() {
        npc.setMarks(List.of(new NpcMark(1, 0x00FF00, ""), new NpcMark(2, 0xFF0000, "")));
        set("look.mark", "3");
        assertEquals(List.of(3, 2), npc.getMarks().stream().map(NpcMark::getType).toList());
        set("look.mark", "0");
        assertEquals(List.of(2), npc.getMarks().stream().map(NpcMark::getType).toList());
    }

    @Test
    @DisplayName("A set of factions grows by its empty row and shrinks by its remove button")
    void idLists() {
        set("fight.enemies.0", "storynpcs:goblins");
        set("fight.enemies.1", "storynpcs:bandits");
        assertEquals(2, npc.getAi().getTargetFactionIds().size());
        row("fight.enemies.0").remove().run();
        assertEquals("[storynpcs:bandits]", npc.getAi().getTargetFactionIds().toString());
        assertFalse(set("fight.enemies.1", "no good"));
    }

    @ParameterizedTest
    @EnumSource(NpcStarter.class)
    @DisplayName("Every starter gives an NPC that can be saved as it is")
    void startersAreReady(NpcStarter starter) {
        starter.applyTo(npc, EditorCatalog.EMPTY, text -> "A text", "Elara");
        assertThat(new NpcForm(npc, EditorCatalog.EMPTY).problems()).isEmpty();
        var again = NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(npc)).orElseThrow();
        assertEquals(NpcDefinitionSerde.toJson(npc), NpcDefinitionSerde.toJson(again));
        assertEquals(starter == NpcStarter.BLANK ? "Mira" : "Elara", npc.getDisplay().getName());
        if (npc.getJob() != null) npc.getJob().validate();
        if (npc.getTrader() != null) npc.getTrader().getListings().forEach(l -> l.validate());
    }

    @Test
    @DisplayName("Cooks and innkeepers are offered where there are pots, and an NPC that cooks stays one without them")
    void cooks() {
        assertThat(NpcStarter.offered(EditorCatalog.EMPTY)).doesNotContain(NpcStarter.INNKEEPER);
        assertThat(row("role.job").options()).noneMatch(option -> option.value().equals("COOK"));
        var catalog = new EditorCatalog(Map.of(), List.of(), Map.of("farmersdelight:cook", List.of(
                new EditorCatalog.Entry("*", "any meal"),
                new EditorCatalog.Entry("farmersdelight:beef_stew", "Beef Stew"))));
        assertThat(NpcStarter.offered(catalog)).contains(NpcStarter.INNKEEPER);
        var withPots = new NpcForm(npc, catalog);
        withPots.set(row(withPots, "role.job"), "COOK");
        assertThat(row(withPots, "role.job_meal.0").options()).extracting(FormField.Option::value)
                .containsExactly("", "farmersdelight:beef_stew");
        withPots.set(row(withPots, "role.job_meal.0"), "farmersdelight:beef_stew");
        assertEquals(List.of(NamespacedId.of("farmersdelight:beef_stew")), npc.getJob().getCookMeals());
        var without = new NpcForm(npc, EditorCatalog.EMPTY);
        assertThat(row(without, "role.job").options()).anyMatch(option -> option.value().equals("COOK"));
        assertEquals("farmersdelight:beef_stew", without.value(row(without, "role.job_meal.0")));
    }

    @Test
    @DisplayName("Starters join a faction only when the world has it")
    void starterFactions() {
        NpcStarter.ENEMY.applyTo(npc, EditorCatalog.EMPTY, text -> "x", null);
        assertNull(npc.getFactionId());
        assertNotNull(row("fight.no_enemies"), "the author must learn why it attacks nobody");
        var catalog = new EditorCatalog(Map.of(FormField.Source.FACTION,
                List.of(new EditorCatalog.Entry("storynpcs:goblins", "Goblins"))), List.of());
        NpcStarter.ENEMY.applyTo(npc, catalog, text -> "x", null);
        assertEquals("storynpcs:goblins", npc.getFactionId().toString());
        assertNull(row("fight.no_enemies"));
    }

    @Test
    @DisplayName("The catalog survives its trip to the client, and damage to it does not stop the editor")
    void catalog() {
        var catalog = new EditorCatalog(Map.of(FormField.Source.QUEST,
                List.of(new EditorCatalog.Entry("storynpcs:firewood", "Firewood"))), List.of("Elara"));
        assertEquals(catalog, EditorCatalog.fromJson(catalog.toJson()));
        assertEquals(EditorCatalog.EMPTY, EditorCatalog.fromJson("{broken"));
        assertEquals(EditorCatalog.EMPTY, EditorCatalog.fromJson(""));
    }

    @Test
    @DisplayName("A mob brings its own rows, keeps the human look for later, and starts anew when it changes")
    void mobs() {
        set("look.skin", "storynpcs:textures/entity/captain.png");
        assertNull(row("look.mob_trait.breed"));
        set("look.mob", "minecraft:cat");
        assertNull(row("look.skin"), "a cat has no human skin");
        assertNull(row("look.limb.head.width"));
        assertTrue(set("look.mob_trait.breed", "siamese"));
        assertTrue(set("look.mob_young", "true"));
        assertEquals("{Age:-24000,variant:\"minecraft:siamese\"}", npc.getDisplay().getMobData());
        assertEquals("siamese", form.value(row("look.mob_trait.breed")));
        assertFalse(set("look.mob_data", "{oops"));
        assertEquals("gui.storynpcs.npc_form.error.mob_data", form.error(row("look.mob_data")).key());

        set("look.mob", "minecraft:horse");
        assertEquals("", npc.getDisplay().getMobData());
        set("look.mob_trait.markings", "white_dots");
        set("look.mob_trait.color", "black");
        assertEquals("{Variant:" + (3 << 8 | 4) + "}", npc.getDisplay().getMobData());
        assertEquals("white_dots", form.value(row("look.mob_trait.markings")));

        set("look.mob", "");
        assertFalse(npc.getDisplay().isMob());
        assertEquals("storynpcs:textures/entity/captain.png", form.value(row("look.skin")));
    }

    @Test
    @DisplayName("The mob bodies of earlier versions show as the mob and can become human again")
    void earlierMobBodies() {
        npc.getDisplay().setVariant(com.storynpcs.domain.npc.NpcVariant.GOLEM);
        assertEquals("minecraft:iron_golem", form.value(row("look.mob")));
        set("look.mob", "");
        assertEquals(com.storynpcs.domain.npc.NpcVariant.HUMANOID, npc.getDisplay().getVariant());
    }

    @Test
    @DisplayName("Each part of the body has a width, height and depth of its own")
    void proportions() {
        assertTrue(set("look.limb.legs.height", "0.5"));
        assertTrue(set("look.limb.legs.width", "1.25"));
        assertFalse(set("look.limb.head.depth", "9"));
        assertEquals("{LEGS=NpcLimbScale[width=1.25, height=0.5, depth=1.0]}", npc.getDisplay().getBodyScale().toString());
        set("look.limb.legs.height", "1");
        set("look.limb.legs.width", "1");
        assertTrue(npc.getDisplay().getBodyScale().isEmpty());
    }
}

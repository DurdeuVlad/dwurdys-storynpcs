package com.storynpcs.yaml;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.exc.UnrecognizedPropertyException;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.common.ValidationResult;
import com.storynpcs.domain.dialogue.DialogueGraph;
import com.storynpcs.domain.faction.Faction;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.quest.Quest;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Loads, parses, and validates YAML content definitions.
 */
public class YamlDefinitionLoader {
    private final ObjectMapper mapper;
    private final DefinitionRegistry registry;
    /** Source paths indexed during loading so saves can update existing YAML without rescanning it all. */
    private final Map<String, Map<NamespacedId, List<Path>>> definitionFilesByTypeAndId = new HashMap<>();
    private final List<Path> filesSeen = new ArrayList<>();
    /** Shared by this loader's delete path and application-service writers bound to it. */
    private final DefinitionWriteCoordinator definitionWriteCoordinator;
    /** Root path of the last loaded definitions directory — used to delete files on /npc delete (VULN-57 fix). */
    private Path lastLoadedRootPath;

    public YamlDefinitionLoader(DefinitionRegistry registry) {
        this(registry, new DefinitionWriteCoordinator());
    }

    /** Creates a loader that shares write coordination with other owners of the same definitions root. */
    public YamlDefinitionLoader(DefinitionRegistry registry,
                                DefinitionWriteCoordinator definitionWriteCoordinator) {
        this.registry = registry;
        this.definitionWriteCoordinator = Objects.requireNonNull(
                definitionWriteCoordinator, "definitionWriteCoordinator");
        this.mapper = new ObjectMapper(new YAMLFactory()
                .enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION));
        this.mapper.configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, true);
    }

    public DefinitionRegistry getRegistry() {
        return registry;
    }

    /** Returns the lifecycle-owned lock coordinator used for writes and deletes under this loader. */
    public DefinitionWriteCoordinator getDefinitionWriteCoordinator() {
        return definitionWriteCoordinator;
    }

    private boolean isEmptyOrCommentOnly(String yamlContent) {
        if (yamlContent == null || yamlContent.isBlank()) return true;
        return yamlContent.lines().allMatch(l -> l.trim().isEmpty() || l.trim().startsWith("#"));
    }

    public NpcDefinition loadNpc(String yamlContent, String sourceName, ValidationResult result) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            NpcDefinition npc = readDefinition(yamlContent, sourceName, result, NpcDefinition.class);
            if (npc == null) return null;
            if (npc == null || npc.getId() == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID", "NPC definition must declare an 'id'");
                return null;
            }
            if (npc.getJob() != null) {
                try {
                    npc.getJob().validate();
                } catch (RuntimeException jobFailure) {
                    result.addError(sourceName, 1, 1, "JOB_CONFIG_INVALID",
                            "Invalid job configuration: " + jobFailure.getMessage());
                    return null;
                }
            }
            if (npc.getTrader() != null) {
                // Every authored listing must be a coherent transaction BEFORE
                // it can be loaded — a malformed two-input listing that reaches
                // the registry would silently undercharge players at execute.
                boolean valid = true;
                var listings = npc.getTrader().getListings();
                for (int i = 0; i < listings.size(); i++) {
                    var listing = listings.get(i);
                    try {
                        if (listing == null) {
                            throw new IllegalStateException("null listing");
                        }
                        listing.validate();
                    } catch (RuntimeException listingFailure) {
                        String label = listing != null && !listing.getListingId().isBlank()
                                ? listing.getListingId() : "?";
                        result.addError(sourceName, 1, 1, "TRADE_LISTING_INVALID",
                                "Invalid trade listing #" + i + " (" + label
                                        + "): " + listingFailure.getMessage());
                        valid = false;
                    }
                }
                if (!valid) return null;
            }
            {
                // #147: abilities are bounded effects — reject out-of-range
                // parameters and trigger combinations before they reach the
                // registry, mirroring the job/listing checks above.
                boolean abilitiesValid = true;
                var abilities = npc.getAbilities();
                for (int i = 0; i < abilities.size(); i++) {
                    var ability = abilities.get(i);
                    try {
                        if (ability == null) {
                            throw new IllegalStateException("null ability");
                        }
                        ability.validate();
                    } catch (RuntimeException abilityFailure) {
                        result.addError(sourceName, 1, 1, "ABILITY_INVALID",
                                "Invalid ability #" + i + ": " + abilityFailure.getMessage());
                        abilitiesValid = false;
                    }
                }
                if (!abilitiesValid) return null;
            }
            if (npc.getRoutine() != null) {
                try {
                    npc.getRoutine().validate();
                } catch (RuntimeException routineFailure) {
                    result.addError(sourceName, 1, 1, "ROUTINE_INVALID", "Invalid daily routine: " + routineFailure.getMessage());
                    return null;
                }
            }
            if (npc.getBoss() != null) {
                try {
                    npc.getBoss().validate();
                } catch (RuntimeException bossFailure) {
                    result.addError(sourceName, 1, 1, "BOSS_INVALID", "Invalid boss fight: " + bossFailure.getMessage());
                    return null;
                }
            }
            if (registry.getNpc(npc.getId()).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate NPC ID '" + npc.getId() + "' is already defined in another file");
                return null;
            }
            registry.registerNpc(npc);
            return npc;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    public DialogueGraph loadDialogue(String yamlContent, String sourceName, ValidationResult result) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            DialogueGraph dialogue = readDefinition(yamlContent, sourceName, result, DialogueGraph.class);
            if (dialogue == null) return null;
            if (dialogue == null || dialogue.getId() == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID", "Dialogue definition must declare an 'id'");
                return null;
            }
            if (registry.getDialogue(dialogue.getId()).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate Dialogue ID '" + dialogue.getId() + "' is already defined in another file");
                return null;
            }
            // Structural validation: cycles/unreachable nodes/dangling edges
            // are definition errors — the graph must fail closed at load.
            var graphValidation = new com.storynpcs.domain.dialogue.DialogueGraphValidator()
                    .validate(dialogue);
            if (graphValidation.hasErrors()) {
                for (var err : graphValidation.getErrors()) {
                    result.addError(sourceName, 1, 1, err.code(), err.message());
                }
                return null;
            }
            registry.registerDialogue(dialogue);
            return dialogue;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    public Faction loadFaction(String yamlContent, String sourceName, ValidationResult result) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            Faction faction = readDefinition(yamlContent, sourceName, result, Faction.class);
            if (faction == null) return null;
            if (faction == null || faction.getId() == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID", "Faction definition must declare an 'id'");
                return null;
            }
            if (registry.getFaction(faction.getId()).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate Faction ID '" + faction.getId() + "' is already defined in another file");
                return null;
            }
            registry.registerFaction(faction);
            return faction;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    public Quest loadQuest(String yamlContent, String sourceName, ValidationResult result) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            Quest quest = readDefinition(yamlContent, sourceName, result, Quest.class);
            if (quest == null) return null;
            if (quest == null || quest.getId() == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID", "Quest definition must declare an 'id'");
                return null;
            }
            if (com.storynpcs.domain.board.BoardRolls.isRoll(quest.getId())) {
                result.addError(sourceName, 1, 1, "QUEST_ID_RESERVED", "The ids of namespace '"
                        + com.storynpcs.domain.board.BoardRolls.NAMESPACE + "' are for the tasks of quest boards");
                return null;
            }
            if (registry.getQuest(quest.getId()).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate Quest ID '" + quest.getId() + "' is already defined in another file");
                return null;
            }
            registry.registerQuest(quest);
            return quest;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    public com.storynpcs.domain.transport.TransportLocation loadTransport(
            String yamlContent, String sourceName, ValidationResult result) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            var location = readDefinition(yamlContent, sourceName, result,
                    com.storynpcs.domain.transport.TransportLocation.class);
            if (location == null) return null;
            if (location.getId() == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID",
                        "Transport definition must declare an 'id'");
                return null;
            }
            var contractErrors = location.validateDestinationContract();
            for (String contractError : contractErrors) {
                result.addError(sourceName, 1, 1, "TRANSPORT_CONTRACT_INVALID", contractError);
            }
            if (!contractErrors.isEmpty()) return null;
            if (registry.getTransportLocation(location.getId()).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate Transport ID '" + location.getId() + "' is already defined in another file");
                return null;
            }
            registry.registerTransportLocation(location);
            return location;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    public com.storynpcs.creator.template.NpcTemplate loadTemplate(
            String yamlContent, String sourceName, ValidationResult result) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            var template = readDefinition(yamlContent, sourceName, result,
                    com.storynpcs.creator.template.NpcTemplate.class);
            if (template == null) return null;
            if (template.getId() == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID",
                        "Template definition must declare an 'id'");
                return null;
            }
            if (template.getSchemaVersion() != com.storynpcs.creator.template.NpcTemplate.SCHEMA_VERSION) {
                result.addError(sourceName, 1, 1, "SCHEMA_VERSION_UNSUPPORTED",
                        "Template schemaVersion " + template.getSchemaVersion()
                                + " is not supported (expected "
                                + com.storynpcs.creator.template.NpcTemplate.SCHEMA_VERSION + ")");
                return null;
            }
            if (template.getDefinition() == null) {
                result.addError(sourceName, 1, 1, "TEMPLATE_MISSING_DEFINITION",
                        "Template must embed an NPC 'definition'");
                return null;
            }
            if (registry.getTemplate(template.getId()).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate Template ID '" + template.getId() + "' is already defined in another file");
                return null;
            }
            registry.registerTemplate(template);
            return template;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    /**
     * P8-1 spawner family: an anchored rule points at a template and drives the
     * bounded spawner runtime. Anchor fields are all-or-none — a partial anchor
     * fails closed rather than spawning at an ambiguous origin.
     */
    public com.storynpcs.creator.template.SpawnerRule loadSpawner(
            String yamlContent, String sourceName, ValidationResult result) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            var rule = readDefinition(yamlContent, sourceName, result,
                    com.storynpcs.creator.template.SpawnerRule.class);
            if (rule == null) return null;
            if (rule.getId() == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID",
                        "Spawner definition must declare an 'id'");
                return null;
            }
            if (rule.getSchemaVersion() != com.storynpcs.creator.template.SpawnerRule.SCHEMA_VERSION) {
                result.addError(sourceName, 1, 1, "SCHEMA_VERSION_UNSUPPORTED",
                        "Spawner schemaVersion " + rule.getSchemaVersion()
                                + " is not supported (expected "
                                + com.storynpcs.creator.template.SpawnerRule.SCHEMA_VERSION + ")");
                return null;
            }
            if (rule.getTemplateId() == null) {
                result.addError(sourceName, 1, 1, "SPAWNER_MISSING_TEMPLATE",
                        "Spawner must declare a 'templateId'");
                return null;
            }
            if (rule.hasPartialAnchor()) {
                result.addError(sourceName, 1, 1, "SPAWNER_PARTIAL_ANCHOR",
                        "Spawner anchor is all-or-none - set 'dimension', 'anchorX',"
                                + " 'anchorY' and 'anchorZ' together or none");
                return null;
            }
            if (registry.getSpawnerRule(rule.getId()).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate Spawner ID '" + rule.getId() + "' is already defined in another file");
                return null;
            }
            registry.registerSpawnerRule(rule);
            if (registry.getTemplate(rule.getTemplateId()).isEmpty()
                    && registry.getNpc(rule.getTemplateId()).isEmpty()) {
                result.addWarning(sourceName, 1, 1, "SPAWNER_TEMPLATE_UNKNOWN",
                        "Spawner '" + rule.getId() + "' references template '" + rule.getTemplateId()
                                + "' which is not loaded - it stays inert until the template registers");
            }
            return rule;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    /**
     * P8-3 world-tool family: typed tool defs with a family, optional dimension
     * binding, a bounded mutation budget, and inert typed hook bindings. Block-
     * placing families must declare {@code blockId}; the catalog supplies the
     * reversible/irreversible op contract at activation time.
     */
    public com.storynpcs.creator.world.WorldToolDefinition loadWorldTool(
            String yamlContent, String sourceName, ValidationResult result) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            var tool = readDefinition(yamlContent, sourceName, result,
                    com.storynpcs.creator.world.WorldToolDefinition.class);
            if (tool == null) return null;
            if (tool.getId() == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID",
                        "World-tool definition must declare an 'id'");
                return null;
            }
            if (tool.getSchemaVersion() != com.storynpcs.creator.world.WorldToolDefinition.SCHEMA_VERSION) {
                result.addError(sourceName, 1, 1, "SCHEMA_VERSION_UNSUPPORTED",
                        "World-tool schemaVersion " + tool.getSchemaVersion()
                                + " is not supported (expected "
                                + com.storynpcs.creator.world.WorldToolDefinition.SCHEMA_VERSION + ")");
                return null;
            }
            if (tool.getFamily() == null) {
                result.addError(sourceName, 1, 1, "WORLDTOOL_MISSING_FAMILY",
                        "World tool must declare a 'family' (scripter|scene|scripted_block|"
                                + "scripted_door|mailbox|redstone|banner)");
                return null;
            }
            if (com.storynpcs.creator.world.WorldToolDefinition.placesBlock(tool.getFamily())
                    && tool.getBlockId() == null) {
                result.addError(sourceName, 1, 1, "WORLDTOOL_MISSING_BLOCK",
                        "World tool '" + tool.getId() + "' of family '" + tool.getFamily()
                                + "' places a block and must declare 'blockId'");
                return null;
            }
            for (var hook : tool.getHooks()) {
                if (hook.getHookId() == null || hook.getEvent() == null) {
                    result.addError(sourceName, 1, 1, "WORLDTOOL_HOOK_INCOMPLETE",
                            "World tool '" + tool.getId()
                                    + "' has a hook binding missing 'hookId' or 'event'");
                    return null;
                }
            }
            if (registry.getWorldTool(tool.getId()).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate world-tool ID '" + tool.getId() + "' is already defined in another file");
                return null;
            }
            registry.registerWorldTool(tool);
            return tool;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    /**
     * P8-4 recipe family: carpentry-bench recipes — a namespaced id, a group,
     * an exact 3x3 grid (or shapeless multiset), and an output stack. The
     * model's {@link com.storynpcs.creator.recipe.CarpentryRecipe#validate()}
     * supplies slot-accurate diagnostics; duplicates fail deterministically.
     */
    public com.storynpcs.creator.recipe.CarpentryRecipe loadRecipe(
            String yamlContent, String sourceName, ValidationResult result) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            var recipe = readDefinition(yamlContent, sourceName, result,
                    com.storynpcs.creator.recipe.CarpentryRecipe.class);
            if (recipe == null) return null;
            if (recipe.getId() == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID",
                        "Recipe definition must declare an 'id'");
                return null;
            }
            if (recipe.getSchemaVersion() != com.storynpcs.creator.recipe.CarpentryRecipe.SCHEMA_VERSION) {
                result.addError(sourceName, 1, 1, "SCHEMA_VERSION_UNSUPPORTED",
                        "Recipe schemaVersion " + recipe.getSchemaVersion()
                                + " is not supported (expected "
                                + com.storynpcs.creator.recipe.CarpentryRecipe.SCHEMA_VERSION + ")");
                return null;
            }
            if (recipe.getGroupId() == null) {
                result.addError(sourceName, 1, 1, "RECIPE_MISSING_GROUP",
                        "Recipe '" + recipe.getId() + "' must declare a 'groupId'");
                return null;
            }
            var modelValidation = recipe.validate();
            for (var error : modelValidation.getErrors()) {
                result.addError(sourceName, 1, 1, error.code(), error.message());
            }
            if (!modelValidation.getErrors().isEmpty()) {
                return null;
            }
            if (registry.getRecipe(recipe.getId()).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate recipe ID '" + recipe.getId() + "' is already defined in another file");
                return null;
            }
            registry.registerRecipe(recipe);
            return recipe;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    /** P8-5 scene family: bounded scripted scenes — entity/duration budgets + cancel recovery. */
    public com.storynpcs.creator.scene.SceneDefinition loadScene(
            String yamlContent, String sourceName, ValidationResult result) {
        var scene = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.creator.scene.SceneDefinition.class, "scene",
                com.storynpcs.creator.scene.SceneDefinition.SCHEMA_VERSION,
                com.storynpcs.creator.scene.SceneDefinition::getId,
                com.storynpcs.creator.scene.SceneDefinition::getSchemaVersion,
                registry::getScene, registry::registerScene);
        if (scene != null) {
            result.merge(scene.validate());
            if (!result.getErrors().isEmpty()) {
                registry.removeScene(scene.getId());
                return null;
            }
        }
        return scene;
    }

    /** P8-5 transform family: data-driven actor transformations. */
    public com.storynpcs.creator.transform.TransformRule loadTransform(
            String yamlContent, String sourceName, ValidationResult result) {
        var rule = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.creator.transform.TransformRule.class, "transform",
                com.storynpcs.creator.transform.TransformRule.SCHEMA_VERSION,
                com.storynpcs.creator.transform.TransformRule::getId,
                com.storynpcs.creator.transform.TransformRule::getSchemaVersion,
                registry::getTransform, registry::registerTransform);
        if (rule != null && rule.getTargetTemplateId() == null) {
            result.addError(sourceName, 1, 1, "TRANSFORM_MISSING_TARGET",
                    "Transform '" + rule.getId() + "' must declare a 'targetTemplateId'");
            registry.removeTransform(rule.getId());
            return null;
        }
        return rule;
    }

    /** P8-5 natural-spawn family: bounded template spawning without a placed spawner. */
    public com.storynpcs.creator.spawn.NaturalSpawnRule loadNaturalSpawn(
            String yamlContent, String sourceName, ValidationResult result) {
        var rule = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.creator.spawn.NaturalSpawnRule.class, "natural spawn",
                com.storynpcs.creator.spawn.NaturalSpawnRule.SCHEMA_VERSION,
                com.storynpcs.creator.spawn.NaturalSpawnRule::getId,
                com.storynpcs.creator.spawn.NaturalSpawnRule::getSchemaVersion,
                registry::getNaturalSpawn, registry::registerNaturalSpawn);
        if (rule != null && rule.getTemplateId() == null) {
            result.addError(sourceName, 1, 1, "NATURALSPAWN_MISSING_TEMPLATE",
                    "Natural-spawn rule '" + rule.getId() + "' must declare a 'templateId'");
            registry.removeNaturalSpawn(rule.getId());
            return null;
        }
        return rule;
    }

    /** Named parts of the world with their levels and rules. */
    public com.storynpcs.domain.region.Region loadRegion(
            String yamlContent, String sourceName, ValidationResult result) {
        var region = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.domain.region.Region.class, "region",
                com.storynpcs.domain.region.Region.SCHEMA_VERSION,
                com.storynpcs.domain.region.Region::getId,
                com.storynpcs.domain.region.Region::getSchemaVersion,
                registry::getRegion, registry::registerRegion);
        if (region != null) {
            var problems = region.validate();
            result.merge(problems);
            if (problems.hasErrors()) {
                registry.removeRegion(region.getId());
                return null;
            }
        }
        return region;
    }

    /** What players can earn and wear above their name. */
    public com.storynpcs.domain.title.Title loadTitle(
            String yamlContent, String sourceName, ValidationResult result) {
        var title = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.domain.title.Title.class, "title",
                com.storynpcs.domain.title.Title.SCHEMA_VERSION,
                com.storynpcs.domain.title.Title::getId,
                com.storynpcs.domain.title.Title::getSchemaVersion,
                registry::getTitle, registry::registerTitle);
        if (title != null) {
            var problems = title.validate();
            result.merge(problems);
            if (problems.hasErrors()) {
                registry.removeTitle(title.getId());
                return null;
            }
        }
        return title;
    }

    /** What players can be good at, for the answers in conversations that ask for it. */
    public com.storynpcs.domain.check.SkillCheck loadCheck(
            String yamlContent, String sourceName, ValidationResult result) {
        var check = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.domain.check.SkillCheck.class, "check",
                com.storynpcs.domain.check.SkillCheck.SCHEMA_VERSION,
                com.storynpcs.domain.check.SkillCheck::getId,
                com.storynpcs.domain.check.SkillCheck::getSchemaVersion,
                registry::getCheck, registry::registerCheck);
        if (check != null) {
            var problems = check.validate();
            result.merge(problems);
            if (problems.hasErrors()) {
                registry.removeCheck(check.getId());
                return null;
            }
        }
        return check;
    }

    /** Boards with new tasks for every player each day. */
    public com.storynpcs.domain.board.QuestBoard loadBoard(
            String yamlContent, String sourceName, ValidationResult result) {
        var board = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.domain.board.QuestBoard.class, "board",
                com.storynpcs.domain.board.QuestBoard.SCHEMA_VERSION,
                com.storynpcs.domain.board.QuestBoard::getId,
                com.storynpcs.domain.board.QuestBoard::getSchemaVersion,
                registry::getBoard, registry::registerBoard);
        if (board != null) {
            var problems = board.validate();
            result.merge(problems);
            if (problems.hasErrors()) {
                registry.removeBoard(board.getId());
                return null;
            }
        }
        return board;
    }

    /** Dungeons that every party gets its own copy of. */
    public com.storynpcs.domain.dungeon.Dungeon loadDungeon(
            String yamlContent, String sourceName, ValidationResult result) {
        var dungeon = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.domain.dungeon.Dungeon.class, "dungeon",
                com.storynpcs.domain.dungeon.Dungeon.SCHEMA_VERSION,
                com.storynpcs.domain.dungeon.Dungeon::getId,
                com.storynpcs.domain.dungeon.Dungeon::getSchemaVersion,
                registry::getDungeon, registry::registerDungeon);
        if (dungeon != null) {
            var problems = dungeon.validate();
            result.merge(problems);
            if (problems.hasErrors()) {
                registry.removeDungeon(dungeon.getId());
                return null;
            }
        }
        return dungeon;
    }

    /** Places that do not look the same to everybody. */
    public com.storynpcs.domain.site.Site loadSite(String yamlContent, String sourceName, ValidationResult result) {
        var site = loadBoundedDefinition(yamlContent, sourceName, result, com.storynpcs.domain.site.Site.class, "site",
                com.storynpcs.domain.site.Site.SCHEMA_VERSION, com.storynpcs.domain.site.Site::getId,
                com.storynpcs.domain.site.Site::getSchemaVersion, registry::getSite, registry::registerSite);
        if (site != null) {
            var problems = site.validate();
            result.merge(problems);
            if (problems.hasErrors()) {
                registry.removeSite(site.getId());
                return null;
            }
        }
        return site;
    }

    /** Raids, invasions, caravans and other things that happen in the world. */
    public com.storynpcs.domain.worldevent.WorldEvent loadEvent(
            String yamlContent, String sourceName, ValidationResult result) {
        var event = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.domain.worldevent.WorldEvent.class, "event",
                com.storynpcs.domain.worldevent.WorldEvent.SCHEMA_VERSION,
                com.storynpcs.domain.worldevent.WorldEvent::getId,
                com.storynpcs.domain.worldevent.WorldEvent::getSchemaVersion,
                registry::getEvent, registry::registerEvent);
        if (event != null) {
            var problems = event.validate();
            result.merge(problems);
            if (problems.hasErrors()) {
                registry.removeEvent(event.getId());
                return null;
            }
        }
        return event;
    }

    /** P8-6 custom-GUI family: bounded layout trees with element-path diagnostics. */
    public com.storynpcs.creator.gui.CustomGuiLayout loadGuiLayout(
            String yamlContent, String sourceName, ValidationResult result) {
        var layout = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.creator.gui.CustomGuiLayout.class, "gui layout",
                com.storynpcs.creator.gui.CustomGuiLayout.SCHEMA_VERSION,
                com.storynpcs.creator.gui.CustomGuiLayout::getId,
                com.storynpcs.creator.gui.CustomGuiLayout::getSchemaVersion,
                registry::getGuiLayout, registry::registerGuiLayout);
        if (layout != null) {
            result.merge(layout.validate());
            if (!result.getErrors().isEmpty()) {
                registry.removeGuiLayout(layout.getId());
                return null;
            }
        }
        return layout;
    }

    /**
     * P9-2 script family: authored ECMAScript sources with declared hooks and
     * canonical capability grants. Validation enforces the source bound,
     * known hook names, a supported language tag, and that every grant is a
     * registered PLAYER_SCOPED or SCRIPT_NPC capability, scripts never reach definition
     * writes.
     */
    public com.storynpcs.domain.script.ScriptDefinition loadScript(
            String yamlContent, String sourceName, ValidationResult result) {
        var script = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.domain.script.ScriptDefinition.class, "script",
                com.storynpcs.domain.script.ScriptDefinition.SCHEMA_VERSION,
                com.storynpcs.domain.script.ScriptDefinition::getId,
                com.storynpcs.domain.script.ScriptDefinition::getSchemaVersion,
                registry::getScript, registry::registerScript);
        if (script == null) {
            return null;
        }
        int errorsBefore = result.getErrors().size();
        if (!"javascript".equalsIgnoreCase(script.getLanguage() == null
                ? "" : script.getLanguage().trim())) {
            result.addError(sourceName, 1, 1, "SCRIPT_UNSUPPORTED_LANGUAGE",
                    "Script '" + script.getId() + "' language '" + script.getLanguage()
                            + "' is not supported - only 'javascript' executes on Rhino.");
        }
        String source = script.getSource() == null ? "" : script.getSource();
        if (source.getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                > com.storynpcs.domain.script.ScriptDefinition.MAX_SOURCE_BYTES) {
            result.addError(sourceName, 1, 1, "SCRIPT_SOURCE_OVER_BUDGET",
                    "Script '" + script.getId() + "' source exceeds "
                            + com.storynpcs.domain.script.ScriptDefinition.MAX_SOURCE_BYTES + " bytes.");
        }
        if (script.getHooks().size() > com.storynpcs.domain.script.ScriptDefinition.MAX_HOOKS) {
            result.addError(sourceName, 1, 1, "SCRIPT_HOOKS_OVER_BUDGET",
                    "Script '" + script.getId() + "' declares too many hooks.");
        }
        for (String hook : script.getHooks()) {
            boolean known = false;
            for (com.storynpcs.script.ScriptHook knownHook : com.storynpcs.script.ScriptHook.values()) {
                if (knownHook.name().equalsIgnoreCase(hook == null ? "" : hook.trim())) {
                    known = true;
                    break;
                }
            }
            if (!known) {
                result.addError(sourceName, 1, 1, "SCRIPT_UNKNOWN_HOOK",
                        "Script '" + script.getId() + "' declares unknown hook '" + hook + "'.");
            }
        }
        if (script.getCapabilities().size()
                > com.storynpcs.domain.script.ScriptDefinition.MAX_CAPABILITIES) {
            result.addError(sourceName, 1, 1, "SCRIPT_CAPS_OVER_BUDGET",
                    "Script '" + script.getId() + "' declares too many capability grants.");
        }
        for (String capability : script.getCapabilities()) {
            var policy = com.storynpcs.service.CapabilityRegistry.policyOf(capability);
            if (policy == null) {
                result.addError(sourceName, 1, 1, "SCRIPT_UNKNOWN_CAPABILITY",
                        "Script '" + script.getId() + "' grants unregistered capability '"
                                + capability + "'.");
            } else if (!com.storynpcs.service.CapabilityRegistry.isForScripts(capability)) {
                result.addError(sourceName, 1, 1, "SCRIPT_CAPABILITY_FORBIDDEN",
                        "Script '" + script.getId() + "' may only grant player-scoped "
                                + "and NPC action capabilities, not '" + capability + "'.");
            }
        }
        if (result.getErrors().size() > errorsBefore) {
            registry.removeScript(script.getId());
            return null;
        }
        return script;
    }

    /** P8-6 preset family: versioned model/color presets. */
    public com.storynpcs.creator.gui.ModelPreset loadModelPreset(
            String yamlContent, String sourceName, ValidationResult result) {
        var preset = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.creator.gui.ModelPreset.class, "model preset",
                com.storynpcs.creator.gui.ModelPreset.SCHEMA_VERSION,
                com.storynpcs.creator.gui.ModelPreset::getId,
                com.storynpcs.creator.gui.ModelPreset::getSchemaVersion,
                registry::getModelPreset, registry::registerModelPreset);
        if (preset != null) {
            result.merge(preset.validate());
            if (!result.getErrors().isEmpty()) {
                registry.removeModelPreset(preset.getId());
                return null;
            }
        }
        return preset;
    }

    /** An animation for human-shaped NPCs: {@code animations/*.yaml}. */
    public com.storynpcs.domain.animation.NpcAnimation loadAnimation(
            String yamlContent, String sourceName, ValidationResult result) {
        var animation = loadBoundedDefinition(yamlContent, sourceName, result,
                com.storynpcs.domain.animation.NpcAnimation.class, "animation",
                com.storynpcs.domain.animation.NpcAnimation.SCHEMA_VERSION,
                com.storynpcs.domain.animation.NpcAnimation::getId,
                com.storynpcs.domain.animation.NpcAnimation::getSchemaVersion,
                registry::getAnimation, registry::registerAnimation);
        if (animation == null) return null;
        ValidationResult own = animation.validate();
        for (var error : own.getErrors()) {
            result.addError(sourceName, 1, 1, error.code(), error.message());
        }
        if (own.hasErrors()) {
            registry.removeAnimation(animation.getId());
            return null;
        }
        return animation;
    }

    /** Shared bounded-definition load: parse, id/schema checks, duplicate rejection, register. */
    private <T> T loadBoundedDefinition(String yamlContent, String sourceName,
            ValidationResult result, Class<T> type, String family, int expectedSchema,
            java.util.function.Function<T, NamespacedId> idGetter,
            java.util.function.ToIntFunction<T> schemaGetter,
            java.util.function.Function<NamespacedId, java.util.Optional<T>> lookup,
            java.util.function.Consumer<T> register) {
        if (isEmptyOrCommentOnly(yamlContent)) {
            result.addError(sourceName, 1, 1, "SCHEMA_EMPTY_FILE", "File is empty or contains no valid YAML definitions");
            return null;
        }
        try {
            T def = readDefinition(yamlContent, sourceName, result, type);
            if (def == null) return null;
            NamespacedId id = idGetter.apply(def);
            int schemaVersion = schemaGetter.applyAsInt(def);
            if (id == null) {
                result.addError(sourceName, 1, 1, "SCHEMA_MISSING_ID",
                        family.substring(0, 1).toUpperCase() + family.substring(1)
                                + " definition must declare an 'id'");
                return null;
            }
            if (schemaVersion != expectedSchema) {
                result.addError(sourceName, 1, 1, "SCHEMA_VERSION_UNSUPPORTED",
                        family + " schemaVersion " + schemaVersion
                                + " is not supported (expected " + expectedSchema + ")");
                return null;
            }
            if (lookup.apply(id).isPresent()) {
                result.addError(sourceName, 1, 1, "DUPLICATE_DEFINITION_ID",
                        "Duplicate " + family + " ID '" + id + "' is already defined in another file");
                return null;
            }
            register.accept(def);
            return def;
        } catch (JsonParseException e) {
            result.addError(sourceName, e.getLocation().getLineNr(), e.getLocation().getColumnNr(),
                    "YAML_PARSE_ERROR", e.getOriginalMessage());
        } catch (UnrecognizedPropertyException e) {
            addUnknownFieldError(yamlContent, sourceName, e, result);
        } catch (JsonMappingException e) {
            result.addError(sourceName, e.getLocation() != null ? e.getLocation().getLineNr() : 1,
                    e.getLocation() != null ? e.getLocation().getColumnNr() : 1,
                    "YAML_MAPPING_ERROR", e.getOriginalMessage());
        } catch (Exception e) {
            result.addError(sourceName, 1, 1, "LOAD_ERROR", e.getMessage());
        }
        return null;
    }

    private <T> T readDefinition(String yamlContent, String sourceName,
                                 ValidationResult result, Class<T> type) throws IOException {
        JsonNode normalized = DefinitionSchema.normalize(mapper, yamlContent, sourceName, result);
        if (normalized == null) return null;
        T definition = mapper.treeToValue(normalized, type);
        if (definition instanceof NpcDefinition npc) {
            NpcDefinitionSerde.restoreSkinSourceAfterDeserialization(npc, normalized);
        }
        return definition;
    }

    private void addUnknownFieldError(String yamlContent, String sourceName,
                                      UnrecognizedPropertyException exception,
                                      ValidationResult result) {
        int line = DefinitionSchema.lineOfField(yamlContent, exception.getPropertyName());
        int column = DefinitionSchema.columnOfField(yamlContent, exception.getPropertyName());
        result.addError(sourceName, line, column, "SCHEMA_UNKNOWN_FIELD",
                "Unknown field '" + exception.getPropertyName() + "'"
                        + (exception.getPathReference() != null ? " at " + exception.getPathReference() : ""));
    }

    /** Returns the definitions root path that was passed to the last {@code loadDirectory} call. */
    public synchronized Path getLastLoadedRootPath() {
        return lastLoadedRootPath;
    }

    /** Returns all loaded YAML source paths for a definition type and ID. */
    public synchronized List<Path> getDefinitionFiles(String type, NamespacedId id) {
        if (type == null || id == null) {
            return List.of();
        }
        return List.copyOf(definitionFilesByTypeAndId
                .getOrDefault(normalizeDefinitionType(type), Map.of())
                .getOrDefault(id, List.of()));
    }

    /** What each loaded file defines. */
    public synchronized Map<Path, Single> definitionsByFile() {
        Map<Path, Single> found = new HashMap<>();
        definitionFilesByTypeAndId.forEach((type, files) -> files.forEach((id, paths) ->
                paths.forEach(path -> found.put(path, new Single(type, id)))));
        return found;
    }

    /** Replaces the indexed source path after a successful application-service save. */
    public synchronized void recordDefinitionFile(String type, NamespacedId id, Path file) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(file, "file");
        String normalizedType = normalizeDefinitionType(type);
        if (normalizedType == null || lastLoadedRootPath == null) {
            return;
        }
        Path normalizedRoot = lastLoadedRootPath.toAbsolutePath().normalize();
        Path normalizedFile = file.toAbsolutePath().normalize();
        if (!normalizedFile.startsWith(normalizedRoot)) {
            throw new IllegalArgumentException("Definition source path is outside the loaded root: " + file);
        }
        List<Path> files = definitionFilesByTypeAndId
                .computeIfAbsent(normalizedType, ignored -> new HashMap<>())
                .computeIfAbsent(id, ignored -> new ArrayList<>());
        files.clear();
        files.add(normalizedFile);
    }

    /**
     * Deletes the YAML definition file that defines {@code id}.
     * File must be located somewhere under {@link #lastLoadedRootPath}.
     * VULN-57: Without this, deleting an NPC from the registry leaves the file on disk and it
     * resurrects the next time the server reloads definitions.
     *
     * @return true when at least one matching source file was deleted, false when no source file
     *         is known for this ID. A stale indexed path or an I/O/security failure is reported
     *         as {@link IOException}; callers must not remove the live definition in that case.
     */
    public synchronized boolean deleteDefinitionFile(String type, NamespacedId id) throws IOException {
        if (lastLoadedRootPath == null || id == null) return false;
        String normalizedType = normalizeDefinitionType(type);
        if (normalizedType == null) {
            throw new IOException("Unsupported definition type for deletion: " + type);
        }
        if (!Files.isDirectory(lastLoadedRootPath)) {
            throw new IOException("Loaded definitions root is no longer available: " + lastLoadedRootPath);
        }

        Path root = lastLoadedRootPath;
        Path normalizedRoot = root.toAbsolutePath().normalize();
        Path typeDirectory = normalizedRoot.resolve(normalizedType).normalize();
        if (!typeDirectory.startsWith(normalizedRoot) || Files.isSymbolicLink(typeDirectory)) {
            throw new IOException("Refusing to delete from unsafe definition directory: " + typeDirectory);
        }

        Files.createDirectories(typeDirectory);
        Path realRoot = root.toRealPath();
        Path realTypeDirectory = typeDirectory.toRealPath();
        if (!realTypeDirectory.startsWith(realRoot)) {
            throw new IOException("Definition directory resolves outside the loaded root");
        }

        DefinitionWriteLock writeLock = definitionWriteCoordinator.acquire(typeDirectory);
        boolean deletionCommitted = false;
        try {
            List<Path> sourceFiles = new ArrayList<>(getDefinitionFiles(normalizedType, id));
            boolean hasIndexedSource = !sourceFiles.isEmpty();
            if (!hasIndexedSource) {
                sourceFiles.addAll(fallbackDefinitionPaths(root, normalizedType, id));
            }
            if (sourceFiles.isEmpty()) {
                return false;
            }

            List<Path> verifiedSources = new ArrayList<>();
            for (Path sourceFile : sourceFiles) {
                Path normalizedFile = sourceFile.toAbsolutePath().normalize();
                if (!normalizedFile.startsWith(normalizedRoot)) {
                    throw new IOException("Definition source is outside the loaded root: " + sourceFile);
                }
                if (!Files.exists(normalizedFile, java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    if (hasIndexedSource) {
                        throw new IOException("Indexed definition source no longer exists for " + id
                                + "; reload definitions before deleting: " + normalizedFile);
                    }
                    continue;
                }
                if (Files.isSymbolicLink(normalizedFile)) {
                    throw new IOException("Refusing to delete symbolic-link definition file: " + normalizedFile);
                }
                Path realParent = normalizedFile.getParent().toRealPath();
                if (!realParent.equals(realRoot) && !realParent.startsWith(realTypeDirectory)) {
                    throw new IOException("Definition source is outside the flat or typed directory: " + normalizedFile);
                }
                if (!id.equals(readDefinitionId(normalizedFile))) {
                    throw new IOException("Definition source no longer defines " + id + ": " + normalizedFile);
                }
                verifiedSources.add(normalizedFile);
            }
            if (verifiedSources.isEmpty()) {
                return false;
            }
            if (verifiedSources.size() > 1) {
                throw new IOException("Refusing to delete " + id + ": multiple definition files must be resolved first: "
                        + verifiedSources);
            }

            // A single delete is the only durable mutation; duplicate sources fail closed above.
            var history = definitionWriteCoordinator.history();
            if (history != null) history.before(verifiedSources.get(0));
            Files.delete(verifiedSources.get(0));
            if (history != null) history.deleted(verifiedSources.get(0));
            removeDefinitionFiles(normalizedType, id);
            deletionCommitted = true;
            return true;
        } finally {
            try {
                writeLock.close();
            } catch (IOException closeFailure) {
                if (!deletionCommitted) {
                    throw closeFailure;
                }
                System.err.println("[StoryNPCs] Definition was deleted but its writer lock did not close cleanly: "
                        + closeFailure.getMessage());
            }
        }
    }

    private List<Path> fallbackDefinitionPaths(Path root, String type, NamespacedId id) {
        List<Path> candidates = new ArrayList<>();
        for (String name : YamlDefinitionWriter.fileNameCandidatesFor(id)) {
            candidates.add(root.resolve(name + ".yaml"));
            candidates.add(root.resolve(type).resolve(name + ".yaml"));
        }
        List<Path> matches = new ArrayList<>();
        for (Path candidate : candidates) {
            if (!Files.exists(candidate, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                    || Files.isSymbolicLink(candidate)) {
                continue;
            }
            try {
                if (id.equals(readDefinitionId(candidate))) {
                    matches.add(candidate);
                }
            } catch (IOException e) {
                System.err.println("[StoryNPCs] Skipping unreadable fallback definition " + candidate + ": "
                        + e.getMessage());
            }
        }
        return matches;
    }

    private NamespacedId readDefinitionId(Path file) throws IOException {
        JsonNode definition = mapper.readTree(file.toFile());
        JsonNode idNode = definition == null ? null : definition.get("id");
        if (idNode != null && idNode.isTextual()) {
            try {
                return NamespacedId.of(idNode.asText());
            } catch (IllegalArgumentException e) {
                throw new IOException("Invalid definition ID in " + file, e);
            }
        }
        throw new IOException("Missing textual definition ID in " + file);
    }

    private void removeDefinitionFiles(String type, NamespacedId id) {
        Map<NamespacedId, List<Path>> filesById = definitionFilesByTypeAndId.get(type);
        if (filesById != null) {
            filesById.remove(id);
            if (filesById.isEmpty()) {
                definitionFilesByTypeAndId.remove(type);
            }
        }
    }

    private String normalizeDefinitionType(String type) {
        if (type == null) return null;
        return switch (type.toLowerCase(Locale.ROOT)) {
            case "npc", "npcs" -> "npcs";
            case "dialogue", "dialogues" -> "dialogues";
            case "faction", "factions" -> "factions";
            case "quest", "quests" -> "quests";
            case "transport", "transports" -> "transports";
            case "template", "templates" -> "templates";
            case "spawner", "spawners" -> "spawners";
            case "worldtool", "worldtools" -> "worldtools";
            case "recipe", "recipes" -> "recipes";
            case "scene", "scenes" -> "scenes";
            case "transform", "transforms" -> "transforms";
            case "naturalspawn", "naturalspawns" -> "naturalspawns";
            case "region", "regions" -> "regions";
            case "title", "titles" -> "titles";
            case "check", "checks" -> "checks";
            case "board", "boards" -> "boards";
            case "dungeon", "dungeons" -> "dungeons";
            case "site", "sites" -> "sites";
            case "event", "events" -> "events";
            case "guilayout", "guilayouts", "guis" -> "guilayouts";
            case "preset", "presets" -> "presets";
            case "script", "scripts" -> "scripts";
            case "animation", "animations" -> "animations";
            default -> null;
        };
    }

    public synchronized ValidationResult loadDirectory(Path rootPath) throws IOException {
        this.lastLoadedRootPath = rootPath; // VULN-57: remember for later file deletion
        definitionFilesByTypeAndId.clear();
        filesSeen.clear();
        ValidationResult result = ValidationResult.valid();
        if (!Files.exists(rootPath) || !Files.isDirectory(rootPath)) {
            result.addWarning(rootPath.toString(), 0, 0, "DIR_NOT_FOUND", "Directory does not exist: " + rootPath);
            return result;
        }

        try (Stream<Path> stream = Files.walk(rootPath)) {
            stream.filter(Files::isRegularFile)
                  .filter(p -> p.toString().endsWith(".yaml") || p.toString().endsWith(".yml"))
                  .forEach(p -> {
                      filesSeen.add(p);
                      loadFile(p, rootPath, result);
                  });
        }

        // Run cross reference validation after all files are registered
        result.merge(CrossReferenceValidator.validate(registry));
        result.merge(new com.storynpcs.domain.quest.QuestDependencyValidator()
                .validate(new java.util.ArrayList<>(registry.getAllQuests())));
        return result;
    }

    /**
     * Definition families recognized by the roadmap but not yet loadable. A file
     * under one of these directories must fail closed with an explicit diagnostic
     * instead of being bound to the wrong domain model.
     */
    /**
     * Definition families recognized by the roadmap but not yet loadable. A file
     * under one of these directories must fail closed with an explicit diagnostic
     * instead of being bound to the wrong domain model. Jobs, companions, and
     * social roles are NPC-attached ({@code job:}, {@code companion:},
     * {@code bard:}/{@code healer:}/{@code postman:} inside npcs/*.yaml), never
     * standalone files — those directory names stay reserved on purpose.
     */
    private static final java.util.Set<String> RESERVED_UNSUPPORTED_FAMILIES = java.util.Set.of(
            "role", "roles", "job", "jobs", "tool", "tools",
            "world", "worlds", "companion", "companions", "trade", "trades",
            "bank", "banks", "follower", "followers",
            "linked_npc", "linked_npcs");

    private void loadFile(Path file, Path rootPath, ValidationResult result) {
        try {
            loadText(Files.readString(file), file, rootPath, result);
        } catch (IOException e) {
            result.addError(file.toString(), 1, 1, "IO_ERROR", "Could not read file: " + e.getMessage());
        }
    }

    private void loadText(String content, Path file, Path rootPath, ValidationResult result) {
        Path parent = file.getParent();
        String parentName = parent != null ? parent.getFileName().toString().toLowerCase() : "";
        String fileName = file.getFileName().toString().toLowerCase();
        // Reserved families fail closed at ANY depth below the definitions
        // root — a nested subdirectory cannot launder a reserved family doc
        // into another domain by hiding it one level deeper.
        Path relativeParent = parent != null && parent.startsWith(rootPath)
                ? rootPath.relativize(parent) : parent;
        if (relativeParent != null) {
            for (Path component : relativeParent) {
                String dirName = component.getFileName().toString().toLowerCase();
                if (RESERVED_UNSUPPORTED_FAMILIES.contains(dirName)) {
                    result.addError(file.toString(), 1, 1, "SCHEMA_FAMILY_UNSUPPORTED",
                            "Definition family '" + dirName + "' is recognized but not yet loadable;"
                                    + " remove the file or move it to a supported family directory"
                                    + " (npcs/, dialogues/, factions/, quests/, transports/, templates/, spawners/, worldtools/, recipes/, scenes/, transforms/, naturalspawns/, guilayouts/, presets/, scripts/, animations/)");
                    return;
                }
            }
        }
        String type = definitionType(relativeParent, parentName, fileName, content);

        switch (type) {
            case "npcs" -> loadNpc(content, file.toString(), result);
            case "dialogues" -> loadDialogue(content, file.toString(), result);
            case "factions" -> loadFaction(content, file.toString(), result);
            case "quests" -> loadQuest(content, file.toString(), result);
            case "transports" -> loadTransport(content, file.toString(), result);
            case "templates" -> loadTemplate(content, file.toString(), result);
            case "spawners" -> loadSpawner(content, file.toString(), result);
            case "worldtools" -> loadWorldTool(content, file.toString(), result);
            case "recipes" -> loadRecipe(content, file.toString(), result);
            case "scenes" -> loadScene(content, file.toString(), result);
            case "transforms" -> loadTransform(content, file.toString(), result);
            case "naturalspawns" -> loadNaturalSpawn(content, file.toString(), result);
            case "regions" -> loadRegion(content, file.toString(), result);
            case "titles" -> loadTitle(content, file.toString(), result);
            case "checks" -> loadCheck(content, file.toString(), result);
            case "boards" -> loadBoard(content, file.toString(), result);
            case "dungeons" -> loadDungeon(content, file.toString(), result);
            case "sites" -> loadSite(content, file.toString(), result);
            case "events" -> loadEvent(content, file.toString(), result);
            case "guilayouts" -> loadGuiLayout(content, file.toString(), result);
            case "presets" -> loadModelPreset(content, file.toString(), result);
            case "scripts" -> loadScript(content, file.toString(), result);
            case "animations" -> loadAnimation(content, file.toString(), result);
            default -> throw new IllegalStateException("Unsupported definition type: " + type);
        }
        indexDefinitionFile(type, file, content, result);
    }

    /** One definition that was read on its own. */
    public record Single(String type, NamespacedId id) {}

    /**
     * Reads one text into the registry of this loader, as if it stood in {@code file}.
     *
     * @return null when it cannot be used; the reasons are in {@code result}
     */
    public synchronized Single loadSingle(String content, Path file, Path rootPath, ValidationResult result) {
        definitionFilesByTypeAndId.clear();
        loadText(content, file, rootPath, result);
        if (result.hasErrors() || definitionFilesByTypeAndId.isEmpty()) return null;
        var found = definitionFilesByTypeAndId.entrySet().iterator().next();
        return new Single(found.getKey(), found.getValue().keySet().iterator().next());
    }

    /** Knows from now on where the definitions lie that another loader has read from the same folder. */
    public synchronized void takeOver(YamlDefinitionLoader other) {
        lastLoadedRootPath = other.lastLoadedRootPath;
        definitionFilesByTypeAndId.clear();
        definitionFilesByTypeAndId.putAll(other.definitionFilesByTypeAndId);
        filesSeen.clear();
        filesSeen.addAll(other.filesSeen);
    }

    /** Every file that was there at the last load, also those with an error. */
    public synchronized List<Path> filesSeen() { return List.copyOf(filesSeen); }

    /** Every kind of definition, with the folder and file name words that stand for it. */
    private static final java.util.Map<String, String> FAMILIES = familyNames();

    private static java.util.Map<String, String> familyNames() {
        var names = new java.util.LinkedHashMap<String, String>();
        for (String family : java.util.List.of("npc", "dialogue", "faction", "quest", "transport", "template",
                "spawner", "worldtool", "recipe", "scene", "transform", "naturalspawn", "region", "title", "event", "board", "dungeon", "site", "check",
                "guilayout", "preset", "script", "animation")) {
            names.put(family, family + "s");
        }
        return java.util.Collections.unmodifiableMap(names);
    }

    private static String familyOfFolder(String folder) {
        if (FAMILIES.containsValue(folder)) return folder;
        // "scene" was never a folder name, and there it may hold anything.
        return folder.equals("scene") ? null : FAMILIES.get(folder);
    }

    /**
     * What a file defines. The folder it lies in decides. Only outside of these folders does the
     * start of the file name count: the editors write the conversation of an NPC called
     * {@code npc_12345} to {@code dialogues/npc_12345_dialogue.yaml}.
     */
    private static String definitionType(Path relativeParent, String parentName, String fileName, String content) {
        String folder = familyOfFolder(parentName);
        if (folder != null) {
            return folder;
        }
        String looksLike = typeByContent(content);
        // In a folder of its own, such as dialogues/village/.
        for (Path up = relativeParent; up != null && up.getFileName() != null; up = up.getParent()) {
            if (looksLike.equals(familyOfFolder(up.getFileName().toString().toLowerCase(java.util.Locale.ROOT)))) {
                return looksLike;
            }
        }
        for (var family : FAMILIES.entrySet()) {
            if (fileName.startsWith(family.getKey() + "_")) {
                return family.getValue();
            }
        }
        return looksLike;
    }

    private static String typeByContent(String content) {
        if (content.contains("entryNodeId:") || content.contains("nodes:")) {
            return "dialogues";
        }
        if (content.contains("hostileThreshold:") || content.contains("friendlyThreshold:")) {
            return "factions";
        }
        if (content.contains("objectives:") || content.contains("rewards:")) {
            return "quests";
        }
        return "npcs";
    }

    private synchronized void indexDefinitionFile(String type, Path file, String content, ValidationResult result) {
        try {
            JsonNode definition = mapper.readTree(content);
            JsonNode idNode = definition == null ? null : definition.get("id");
            if (idNode == null || !idNode.isTextual()) {
                return;
            }
            NamespacedId id = NamespacedId.of(idNode.asText());
            definitionFilesByTypeAndId
                    .computeIfAbsent(type, ignored -> new HashMap<>())
                    .computeIfAbsent(id, ignored -> new ArrayList<>())
                    .add(file.toAbsolutePath().normalize());
        } catch (IOException | IllegalArgumentException e) {
            // The typed loader reports the invalid record; surface that its source path could not be indexed.
            result.addWarning(file.toString(), 1, 1, "DEFINITION_SOURCE_INDEX_FAILED",
                    "Could not index the definition ID for safe future saves: " + e.getMessage());
        }
    }
}

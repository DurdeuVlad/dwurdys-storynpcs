package com.storynpcs.migration.cnpc;

import com.storynpcs.domain.common.NamespacedId;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiPredicate;

/** Everything one import brings along, so that NPCs, dialogs, quests and factions can refer to each other. */
final class CnpcExport {

    /** A file: where it lies in the package, and what it says. */
    record Document(String path, CompoundTag tag) {

        /** The folder it lies in, which is the category in CustomNPCs. */
        String category() {
            String[] parts = path.replace('\\', '/').split("/");
            return parts.length > 1 ? parts[parts.length - 2] : "";
        }

        /** CustomNPCs uses the file name as the id. */
        int id(String key) {
            String name = path.substring(Math.max(path.lastIndexOf('/'), path.lastIndexOf('\\')) + 1)
                    .replaceFirst("\\.[A-Za-z]+$", "");
            return name.matches("\\d{1,9}") ? Integer.parseInt(name) : CnpcNbt.number(tag, key, -1);
        }
    }

    record Faction(int id, String path, CompoundTag tag) {
        int neutral() { return CnpcNbt.number(tag, "NeutralPoints", 500); }
        int friendly() { return CnpcNbt.number(tag, "FriendlyPoints", 1500); }
    }

    final Map<Integer, Document> dialogs = new TreeMap<>();
    final Map<Integer, Document> quests = new TreeMap<>();
    final Map<Integer, Faction> factions = new TreeMap<>();
    /** Id of the NPC to its file, in file order. */
    final Map<String, Document> npcs = new LinkedHashMap<>();
    final Map<String, CompoundTag> markets = new TreeMap<>();
    final Map<Integer, CompoundTag> banks = new TreeMap<>();
    final Map<Integer, CnpcPlaces.Place> places = new TreeMap<>();
    final List<Document> recipes = new ArrayList<>();
    /** Files with scripts that several NPCs share: path to text. */
    private final Map<String, String> scriptFiles = new TreeMap<>();
    final CnpcScripts scripts = new CnpcScripts(this);
    final CnpcItemReader items;
    /** Parts of files that cannot be used. */
    final List<CnpcTranslator.Refused> refused = new ArrayList<>();
    /** Files that cannot be read: path to reason. */
    final Map<String, String> unreadable = new TreeMap<>();
    final Map<String, String> unreadableFamily = new TreeMap<>();
    /** Files that hold nothing StoryNPCs can use: path to what they are. */
    final Map<String, String> unused = new TreeMap<>();

    /** Characters found in the world. */
    final List<Document> standing = new ArrayList<>();
    /** Blocks found in the world, by their place. */
    final Map<String, CnpcBlock> blocks = new TreeMap<>();
    /** Where a character stands, and the id of its NPC. */
    final Map<String, String> placed = new TreeMap<>();

    /** Id of each NPC that gets a definition, to what CustomNPCs saved of it. */
    final Map<String, CompoundTag> characters = new LinkedHashMap<>();

    private final Set<String> npcIds = new LinkedHashSet<>();
    private final BiPredicate<NamespacedId, String> same;
    private final Map<String, String> npcByName = new LinkedHashMap<>();
    private final Set<String> without;
    private boolean factionsListed;
    private final BiPredicate<String, NamespacedId> present;

    CnpcExport(Map<String, Map<String, String>> files, CnpcItemReader items,
               BiPredicate<String, NamespacedId> present, Set<String> without,
               BiPredicate<NamespacedId, String> same) {
        this.items = items;
        this.same = same;
        this.present = present;
        this.without = without;
        files.forEach((family, documents) -> new TreeMap<>(documents).forEach((path, text) -> {
            if (without.contains(path)) return;
            if (family.equals(CnpcFolder.SHARED_SCRIPTS)) {
                scriptFiles.put(path.toLowerCase(Locale.ROOT), text);
                return;
            }
            CompoundTag tag;
            try {
                tag = TagParser.parseCompoundFully(text == null ? "" : text);
                if (tag.isEmpty()) throw new IllegalArgumentException("the file is empty");
            } catch (Exception malformed) {
                unreadable.put(path, malformed.getMessage());
                unreadableFamily.put(path, family);
                return;
            }
            add(family, new Document(path, tag));
        }));
        factions.values().removeIf(faction -> without.contains(faction.path()));
        places.values().removeIf(place -> without.contains(place.path()));
        List<Document> clones = new ArrayList<>(npcs.values());
        npcs.clear();
        for (Document clone : clones) {
            String id = CnpcText.id(CnpcText.unique(CnpcText.slug(clone.tag().getStringOr("Name", "")), npcIds));
            npcs.put(id, clone);
            characters.put(id, clone.tag());
            npcByName.putIfAbsent(clone.tag().getStringOr("Name", "").trim(), id);
        }
    }

    /** The ids that are left for an NPC with this name: guard, guard_2, guard_3 and so on. */
    Iterable<String> freeNpcIds(String name) {
        String slug = CnpcText.slug(name);
        return () -> java.util.stream.IntStream.iterate(1, n -> n + 1)
                .mapToObj(n -> n == 1 ? slug : slug + "_" + n).filter(path -> !npcIds.contains(path))
                .map(CnpcText::id).iterator();
    }

    /** Not when the server has another NPC with this id, for example one that was changed after an earlier import. */
    boolean mayUse(String id, CnpcTranslator.Output npc) {
        NamespacedId existing = NamespacedId.of(id);
        return !present.test("npc", existing) || same.test(existing, CnpcTranslator.yaml(npc.document()));
    }

    void addNpc(String id, CompoundTag tag) {
        characters.put(id, tag);
        npcIds.add(id.substring(id.indexOf(':') + 1));
        npcByName.putIfAbsent(tag.getStringOr("Name", "").trim(), id);
    }

    private void add(String family, Document document) {
        CompoundTag tag = document.tag();
        switch (family) {
            case "clones" -> npcs.put(document.path(), document);
            case "dialogs" -> put(dialogs, document, "DialogId", "dialog");
            case "quests" -> put(quests, document, "Id", "quest");
            case "markets" -> markets.put(CnpcFolder.baseName(document.path()), tag);
            case "factions" -> {
                factionsListed = true;
                for (CompoundTag faction : CnpcNbt.compounds(tag, "NPCFactions")) {
                    int id = faction.getIntOr("Slot", 0);
                    factions.put(id, new Faction(id, document.path() + "#" + id, faction));
                }
            }
            case "banks" -> CnpcNbt.compounds(tag, "Data").forEach(bank -> banks.put(bank.getIntOr("BankID", 0), bank));
            case "standing" -> standing.add(document);
            case "blocks" -> blocks.put(document.path(), CnpcBlock.load(tag));
            case "transport" -> CnpcPlaces.read(document, places);
            case "recipes" -> recipes.add(document);
            case CnpcFolder.GLOBAL_SCRIPTS -> {
                if (CnpcNbt.compounds(tag, "Scripts").stream().anyMatch(script -> !script.getStringOr("Script", "").isBlank()
                        || !script.getListOrEmpty("ScriptList").isEmpty())) {
                    refuse("script", document.path(), "these scripts are about all players or the whole world: "
                            + "StoryNPCs runs the scripts of NPCs only");
                }
            }
            default -> unused.put(document.path(), family);
        }
    }

    private void put(Map<Integer, Document> known, Document document, String key, String what) {
        int id = document.id(key);
        if (id < 0) {
            unreadable.put(document.path(), "the file name is not the number of a " + what);
            unreadableFamily.put(document.path(), what + "s");
        } else if (known.putIfAbsent(id, document) != null) {
            unreadable.put(document.path(), "there is another " + what + " with the number " + id);
            unreadableFamily.put(document.path(), what + "s");
        }
    }

    /** Whether an earlier try showed that this source gives nothing usable. */
    boolean isLeftOut(String source) {
        return without.contains(source);
    }

    /** What a shared script says, or null. */
    String scriptFile(String name) {
        String end = "/" + name.toLowerCase(Locale.ROOT).replace('\\', '/');
        return scriptFiles.entrySet().stream().filter(file -> ("/" + file.getKey()).endsWith(end))
                .map(Map.Entry::getValue).findFirst().orElse(null);
    }

    void refuse(String family, String source, String reason) {
        refused.add(new CnpcTranslator.Refused(family, source, reason));
    }

    boolean hasDialog(int id) {
        return dialogs.containsKey(id) || present.test("dialogue", NamespacedId.of(CnpcText.dialogId(id)));
    }

    /** Whether a block in the world marks this place for quests. */
    boolean hasPlace(String name) {
        return blocks.values().stream().anyMatch(block -> block.block().equals("npcwaypoint")
                && block.data().getStringOr("LocationName", "").trim().equalsIgnoreCase(name));
    }

    boolean hasQuest(int id) {
        return quests.containsKey(id) || present.test("quest", NamespacedId.of(CnpcText.questId(id)));
    }

    /** CustomNPCs starts every world with the factions 0 to 2, so files may use them without a list. */
    boolean hasFaction(int id) {
        if (factions.containsKey(id)) return true;
        if (id < 0) return false;
        if (present.test("faction", NamespacedId.of(CnpcText.factionId(id)))) return true;
        if (id > 2 || factionsListed) return false;
        CompoundTag tag = new CompoundTag();
        tag.putInt("Slot", id);
        tag.putString("Name", List.of("Friendly", "Neutral", "Aggressive").get(id));
        tag.putInt("Color", List.of(0x00DD00, 0xF2DD00, 0xDD0000).get(id));
        tag.putInt("DefaultPoints", List.of(2000, 1000, 0).get(id));
        factions.put(id, new Faction(id, "standard faction " + tag.getStringOr("Name", ""), tag));
        return true;
    }

    Faction faction(int id) {
        return hasFaction(id) ? factions.get(id) : null;
    }

    /** The imported NPC with this name, or null. */
    String npcNamed(String name) {
        return name == null ? null : npcByName.get(name.trim());
    }

    /** "Dialog 12 (Hello)": what the player sees in the CustomNPCs editor. */
    static String title(String what, int id, CompoundTag tag, String key) {
        String title = tag == null ? "" : tag.getStringOr(key, "").trim();
        return what + " " + id + (title.isEmpty() ? "" : " \"" + title + "\"");
    }
}

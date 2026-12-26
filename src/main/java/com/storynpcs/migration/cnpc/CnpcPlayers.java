package com.storynpcs.migration.cnpc;

import com.storynpcs.entity.SavedTags;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.MailMessage;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.domain.role.banker.BankVault;
import com.storynpcs.domain.role.banker.BankVault.VaultItem;
import com.storynpcs.yaml.DefinitionRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * What CustomNPCs saved about one player: quests, faction points, dialogs that
 * were read, places that were found, mail and the contents of the bank.
 */
public final class CnpcPlayers {

    private static final int MAX_TEXT = 2048;
    private static final int MAX_NAME = 128;
    /** Slots of one tab of a bank vault. */
    private static final int TAB_SLOTS = 54;

    private final UUID uuid;
    private final CompoundTag tag;
    private final CnpcItemReader items;
    private final DefinitionRegistry registry;
    private final List<String> lost = new ArrayList<>();
    private final List<String> lostItems = new ArrayList<>();
    private final PlayerProgression progress;
    /** Bank tab of CustomNPCs, counted through all its banks, to the items in it. */
    private final Map<Integer, List<VaultItem>> bank = new TreeMap<>();
    /** What came with letters; a letter here is only text. */
    private final List<VaultItem> parcels = new ArrayList<>();
    private int tabsPaidFor;

    /** @param registry with the quests, dialogs and factions of the same import already in it */
    public static CnpcPlayers read(String text, CnpcItemReader items, DefinitionRegistry registry) throws Exception {
        return new CnpcPlayers(TagParser.parseCompoundFully(text), items, registry);
    }

    private CnpcPlayers(CompoundTag tag, CnpcItemReader items, DefinitionRegistry registry) {
        this.tag = tag;
        this.uuid = SavedTags.uuid(tag, "UUID").orElseGet(() -> UUID.fromString(tag.getStringOr("UUID", "")));
        this.items = items;
        this.registry = registry;
        this.progress = new PlayerProgression(uuid);
        quests();
        dialogs();
        factions();
        places();
        bank();
        mail();
    }

    public UUID uuid() { return uuid; }

    public String name() {
        String name = tag.getStringOr("PlayerName", "").trim();
        return name.isEmpty() ? uuid.toString() : name;
    }

    /** Only what the old mod knew; to be added to what the player did since. */
    public PlayerProgression progress() { return progress; }

    /** What scripts have saved about the player. */
    public CompoundTag memory() { return CnpcNbt.scriptData(tag.getCompoundOrEmpty("ScriptStoreddata")); }

    public List<String> lost() {
        List<String> all = new ArrayList<>(lostItems);
        all.addAll(lost);
        return all;
    }

    /** Known before the quests and dialogs are there. */
    public List<String> lostItems() { return List.copyOf(lostItems); }

    public int itemCount() {
        return bank.values().stream().mapToInt(List::size).sum() + parcels.size();
    }

    public boolean hasProgress() {
        return !progress.getQuests().isEmpty() || !progress.getFactionPoints().isEmpty()
                || !progress.getVisitedDialogueNodes().isEmpty() || !progress.getMailbox().isEmpty()
                || !progress.getUnlockedTransportLocations().isEmpty() || !memory().isEmpty();
    }

    // ---- what the player did ----

    private void quests() {
        CompoundTag quests = tag.getCompoundOrEmpty("QuestData");
        for (CompoundTag done : CnpcNbt.compounds(quests, "CompletedQuests")) {
            NamespacedId id = NamespacedId.of(CnpcText.questId(done.getIntOr("Quest", 0)));
            if (registry.getQuest(id).isEmpty()) continue;
            QuestProgressState state = progress.getQuestState(id);
            state.setStatus(QuestProgressState.Status.COMPLETED);
            state.setLastCompletedAtEpochMillis(Math.max(0, done.getLongOr("Date", 0L)));
        }
        for (CompoundTag active : CnpcNbt.compounds(quests, "ActiveQuests")) {
            NamespacedId id = NamespacedId.of(CnpcText.questId(active.getIntOr("Quest", 0)));
            Quest quest = registry.getQuest(id).orElse(null);
            if (quest == null) {
                lost.add("the started quest " + active.getIntOr("Quest", 0) + ", which was not found");
                continue;
            }
            QuestProgressState state = progress.getQuestState(id);
            state.setStatus(QuestProgressState.Status.IN_PROGRESS);
            state.setLastCompletedAtEpochMillis(0);
            for (QuestObjective objective : quest.getObjectives()) {
                int count = Math.min(objective.getRequiredCount(), active.getBooleanOr("QuestCompleted", false)
                        && objective.getType() != QuestObjective.Type.TALK_TO_NPC ? objective.getRequiredCount()
                        : doneSoFar(objective, active.getCompoundOrEmpty("ExtraData")));
                if (count > 0) state.getObjectiveCounts().put(objective.getId(), count);
            }
        }
    }

    private int doneSoFar(QuestObjective objective, CompoundTag extra) {
        return switch (objective.getType()) {
            case KILL_ENTITY -> CnpcNbt.compounds(extra, "Killed").stream()
                    .filter(kill -> kills(kill.getStringOr("Slot", "").trim(), objective.getTarget()))
                    .mapToInt(kill -> kill.getIntOr("Value", 0)).sum();
            case CUSTOM -> {
                int read = readDialog(objective.getId());
                yield read > 0 ? read : CnpcNbt.compounds(extra, "Manual").stream()
                        .filter(task -> task.getStringOr("Slot", "").trim().equals(objective.getTarget()))
                        .mapToInt(task -> task.getIntOr("Value", 0)).sum();
            }
            case VISIT_LOCATION -> extra.getBooleanOr(switch (objective.getId()) {
                case "place_2" -> "Location2Found";
                case "place_3" -> "Location3Found";
                default -> "LocationFound";
            }, false) ? 1 : 0;
            default -> 0; // items are counted in the inventory
        };
    }

    private boolean kills(String name, String target) {
        String type = CnpcText.entityType(name);
        return type != null ? type.equals(target) : CnpcText.isId(target) && registry.getNpc(NamespacedId.of(target))
                .filter(npc -> npc.getDisplay().getName().equals(CnpcText.said(name))).isPresent();
    }

    private int readDialog(String task) {
        return CnpcNbt.compounds(tag, "DialogData").stream()
                .anyMatch(seen -> CnpcQuests.dialogTask(seen.getIntOr("Dialog", 0)).equals(task)) ? 1 : 0;
    }

    private void dialogs() {
        for (CompoundTag seen : CnpcNbt.compounds(tag, "DialogData")) {
            NamespacedId id = NamespacedId.of(CnpcText.dialogId(seen.getIntOr("Dialog", 0)));
            registry.getDialogue(id).ifPresent(dialog -> progress.recordDialogueNodeVisit(id, dialog.getEntryNodeId()));
        }
    }

    private void factions() {
        for (CompoundTag faction : CnpcNbt.compounds(tag, "FactionData")) {
            NamespacedId id = NamespacedId.of(CnpcText.factionId(faction.getIntOr("Faction", 0)));
            if (registry.getFaction(id).isPresent()) progress.setFactionScore(id, faction.getIntOr("Points", 0));
        }
    }

    private void places() {
        for (CompoundTag place : CnpcNbt.compounds(tag, "TransportData")) {
            NamespacedId id = NamespacedId.of(CnpcText.placeId(place.getIntOr("Transport", 0)));
            if (registry.getTransportLocation(id).isPresent()) progress.getUnlockedTransportLocations().add(id);
        }
    }

    private void mail() {
        List<CompoundTag> letters = CnpcNbt.compounds(tag, "MailData");
        for (int n = 0; n < letters.size(); n++) {
            CompoundTag letter = letters.get(n);
            StringBuilder body = new StringBuilder();
            for (Tag page : letter.getCompoundOrEmpty("Message").getListOrEmpty("pages")) {
                body.append(body.isEmpty() ? "" : "\n").append(CnpcText.said(page.asString().orElse("")));
            }
            int before = parcels.size();
            for (CompoundTag stack : CnpcNbt.compounds(letter, "MailItems")) {
                store(stack, 0, "with a letter").ifPresent(parcels::add);
            }
            if (parcels.size() > before) body.append(body.isEmpty() ? "" : "\n").append("(What came with it is in your bank.)");
            if (letter.getIntOr("MailQuest", 0) > 0) {
                lost.add("the quest that starts with the letter \"" + letter.getStringOr("Subject", "") + "\"");
            }
            long time = Math.max(0, letter.getLongOr("Time", 0L));
            // The same letter keeps its id, so that a second import does not deliver it again.
            MailMessage message = new MailMessage(UUID.nameUUIDFromBytes(("cnpc-mail:" + uuid + ":" + time + ":"
                    + letter.getStringOr("Subject", "") + ":" + body).getBytes(StandardCharsets.UTF_8)),
                    cut(letter.getStringOr("Sender", ""), MAX_NAME), cut(CnpcText.said(letter.getStringOr("Subject", "")), MAX_NAME),
                    cut(body.toString(), MAX_TEXT), time);
            message.setRead(letter.getBooleanOr("BeenRead", false));
            progress.getMailbox().add(message);
        }
    }

    private static String cut(String text, int most) {
        return text.length() <= most ? text : text.substring(0, most - 3) + "...";
    }

    // ---- what the player owns ----

    private void bank() {
        int tabsBefore = 0;
        for (CompoundTag account : CnpcNbt.compounds(tag, "BankData").stream()
                .sorted(java.util.Comparator.comparingInt(account -> account.getIntOr("DataBankId", 0))).toList()) {
            int tabs = 0;
            for (CompoundTag tab : CnpcNbt.compounds(account, "BankInv")) {
                List<VaultItem> stored = new ArrayList<>();
                for (CompoundTag stack : CnpcNbt.compounds(tab.getCompoundOrEmpty("BankItems"), "NpcMiscInv")) {
                    store(stack, stack.getByteOr("Slot", (byte) 0) & 0xFF, "in the bank").ifPresent(stored::add);
                }
                if (stored.isEmpty()) continue;
                bank.put(tabsBefore + tab.getIntOr("Slot", 0), stored);
                tabs = Math.max(tabs, tab.getIntOr("Slot", 0) + 1);
            }
            tabsPaidFor = Math.max(tabsPaidFor, account.getIntOr("UnlockedSlots", 0));
            tabsBefore += tabs;
        }
    }

    private java.util.Optional<VaultItem> store(CompoundTag stack, int slot, String where) {
        CnpcItem item = items.read(withoutSlot(stack)).orElse(null);
        if (item == null) return java.util.Optional.empty();
        java.util.Optional<String> data = item.known() ? items.saved(withoutSlot(stack)) : java.util.Optional.empty();
        if (data.isEmpty()) {
            lostItems.add(item.count() + " x " + item.id() + " " + where + ", which no installed mod has");
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(new VaultItem(slot, item.id(), item.count(), data.get().isEmpty() ? null : data.get()));
    }

    private static CompoundTag withoutSlot(CompoundTag stack) {
        CompoundTag alone = stack.copy();
        alone.remove("Slot");
        return alone;
    }

    /**
     * Puts everything into the player's vault, which is one for all banks here. A tab
     * keeps its number and the places in it as long as nothing else is there.
     *
     * @return what did not fit
     */
    public List<VaultItem> fill(BankVault vault) {
        int needed = Math.max(tabsPaidFor, bank.isEmpty() ? parcels.isEmpty() ? 0 : 1
                : ((TreeMap<Integer, List<VaultItem>>) bank).lastKey() + 1);
        vault.setUnlockedTabs(Math.max(vault.getUnlockedTabs(), Math.min(BankVault.MAX_TABS, needed)));
        List<VaultItem> homeless = new ArrayList<>();
        bank.forEach((tab, stored) -> {
            for (VaultItem item : stored) {
                boolean free = tab < BankVault.MAX_TABS && item.getSlot() < TAB_SLOTS && vault.getTabItems(tab).stream()
                        .noneMatch(there -> there.getSlot() == item.getSlot());
                if (!free || !vault.deposit(tab, item.getSlot(), item.getItemId(), item.getCount(), item.getTag())) {
                    homeless.add(item);
                }
            }
        });
        homeless.addAll(parcels);
        homeless.removeIf(item -> anywhere(vault, item));
        return homeless;
    }

    private static boolean anywhere(BankVault vault, VaultItem item) {
        for (int tab = 0; tab < BankVault.MAX_TABS; tab++) {
            if (tab >= vault.getUnlockedTabs()) vault.setUnlockedTabs(tab + 1);
            if (vault.depositAuto(tab, item.getItemId(), item.getCount(), item.getTag()) >= 0) return true;
        }
        return false;
    }
}

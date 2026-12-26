package com.storynpcs.migration.cnpc;

import static org.assertj.core.api.Assertions.assertThat;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.progression.PlayerProgression;
import com.storynpcs.domain.progression.QuestProgressState;
import com.storynpcs.domain.role.banker.BankVault;
import com.storynpcs.migration.ConflictPolicy;
import com.storynpcs.migration.DefinitionImporter;
import com.storynpcs.migration.ImportSource;
import com.storynpcs.migration.RegistryImportSink;
import com.storynpcs.persistence.BankRepository;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.service.StoryNpcsApplicationService;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

class CnpcPlayersTest {

    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @TempDir
    Path saved;

    private final DefinitionRegistry registry = new DefinitionRegistry();
    private ProgressionRepository progress;
    private StoryNpcsApplicationService service;

    @BeforeEach
    void world() {
        progress = new ProgressionRepository(saved.resolve("progress"));
        service = new StoryNpcsApplicationService(registry, progress, new EventPublisher());
        Map<String, Map<String, String>> files = new HashMap<>();
        files.put("quests", Map.of("quests/Town/1.json", "{Title:\"Old\",Text:\"Do it\",Type:2,"
                        + "QuestDialogs:[]}",
                "quests/Town/2.json", "{Title:\"Hunt\",Text:\"Do it\",Type:2,QuestDialogs:[{Slot:\"minecraft:zombie\",Value:5}]}"));
        files.put("dialogs", Map.of("dialogs/Town/1.json", "{DialogId:1,DialogTitle:\"Hi\",DialogText:\"Hi\"}"));
        var importer = new DefinitionImporter();
        var sink = new RegistryImportSink(service, registry);
        var report = importer.apply(importer.plan(new ImportSource(ImportSource.Kind.CUSTOMNPCS_TEXT_EXPORT, "test", 1,
                "test"), ConflictPolicy.SKIP, files, sink), sink);
        assertThat(report.failureReason()).isEmpty();
    }

    private static NamespacedId id(String path) { return NamespacedId.of("cnpc:" + path); }

    private CnpcPlayers player(String more) throws Exception {
        return CnpcPlayers.read("{UUID:\"" + PLAYER + "\",PlayerName:\"Ann\"" + more + "}",
                CnpcItemReader.unchecked(), registry);
    }

    private static final String LETTER = ",MailData:[{Sender:\"Mara\",Subject:\"Pay\",Time:77L,BeenRead:1b,"
            + "Message:{pages:[\"One\",\"Two\"]},MailItems:[{Slot:0b,id:\"minecraft:emerald\",count:4}]}]";

    @Test
    @DisplayName("Quests, dialogs and letters come over once, and what the player did here since then stays")
    void progress() throws Exception {
        String old = ",QuestData:{CompletedQuests:[{Quest:1,Date:5000L}],ActiveQuests:[{Quest:2,"
                + "ExtraData:{Killed:[{Slot:\"minecraft:zombie\",Value:3}]}}]},DialogData:[{Dialog:1}]" + LETTER;
        CnpcPlayers ann = player(old);
        assertThat(ann.hasProgress()).isTrue();
        assertThat(service.importProgression(ann.progress())).isTrue();

        PlayerProgression here = progress.getOrCreate(PLAYER);
        assertThat(here.getQuestState(id("quest_1")).getStatus()).isEqualTo(QuestProgressState.Status.COMPLETED);
        assertThat(here.getQuestState(id("quest_1")).getLastCompletedAtEpochMillis()).isEqualTo(5000);
        assertThat(here.getQuestState(id("quest_2")).getStatus()).isEqualTo(QuestProgressState.Status.IN_PROGRESS);
        assertThat(here.getQuestState(id("quest_2")).getObjectiveCounts()).containsValue(3);
        assertThat(here.getVisitedDialogueNodes()).hasSize(1);
        assertThat(here.getMailbox()).singleElement().satisfies(letter -> {
            assertThat(letter.getBody()).isEqualTo("One\nTwo\n(What came with it is in your bank.)");
            assertThat(letter.isRead()).isTrue();
        });

        here.getQuestState(id("quest_2")).setStatus(QuestProgressState.Status.COMPLETED);
        assertThat(service.importProgression(player(old).progress())).as("nothing new").isFalse();
        assertThat(progress.getOrCreate(PLAYER).getQuestState(id("quest_2")).getStatus())
                .isEqualTo(QuestProgressState.Status.COMPLETED);
    }

    @Test
    @DisplayName("Bank items keep their tab and slot, move when it is taken, and arrive only once")
    void bank() throws Exception {
        BankRepository banks = new BankRepository(saved.resolve("bank"));
        assertThat(banks.transact(PLAYER, vault -> {
            vault.setUnlockedTabs(1);
            vault.deposit(0, 3, "minecraft:dirt", 1);
            return BankRepository.BankMutation.changed(true);
        }).committed()).isTrue();
        String bank = ",BankData:[{DataBankId:0,UnlockedSlots:2,BankInv:[{Slot:0,BankItems:{NpcMiscInv:["
                + "{Slot:3b,id:\"minecraft:gold_ingot\",count:9},{Slot:7b,id:\"minecraft:iron_ingot\",count:64}]}},"
                + "{Slot:1,BankItems:{NpcMiscInv:[{Slot:0b,id:\"minecraft:diamond\",count:2}]}}]}]" + LETTER;
        CnpcPlayers ann = player(bank);
        assertThat(ann.itemCount()).isEqualTo(4);
        assertThat(service.hasImportedVault(banks, PLAYER, "customnpcs")).isFalse();
        assertThat(service.importVault(banks, PLAYER, "customnpcs", ann::fill)).isEmpty();
        assertThat(service.hasImportedVault(banks, PLAYER, "customnpcs")).isTrue();
        assertThat(service.importVault(banks, PLAYER, "customnpcs", player(bank)::fill)).isEmpty();

        BankVault vault = new BankRepository(saved.resolve("bank")).getOrCreate(PLAYER);
        assertThat(vault.getUnlockedTabs()).isEqualTo(2);
        assertThat(slots(vault, 0)).contains("3 minecraft:dirt 1", "7 minecraft:iron_ingot 64",
                "0 minecraft:gold_ingot 9", "1 minecraft:emerald 4").hasSize(4);
        assertThat(slots(vault, 1)).containsExactly("0 minecraft:diamond 2");
    }

    private static List<String> slots(BankVault vault, int tab) {
        return vault.getTabItems(tab).stream()
                .map(item -> item.getSlot() + " " + item.getItemId() + " " + item.getCount()).toList();
    }

    @Test
    @DisplayName("What finds no room is named, and an item of a missing mod too")
    void noRoom() throws Exception {
        BankVault vault = new BankVault(PLAYER);
        vault.setUnlockedTabs(BankVault.MAX_TABS);
        for (int tab = 0; tab < BankVault.MAX_TABS; tab++) {
            for (int slot = 0; slot < 54; slot++) vault.deposit(tab, slot, "minecraft:dirt", 1, "{n:" + tab + "}");
        }
        assertThat(player(LETTER).fill(vault)).extracting(BankVault.VaultItem::getItemId)
                .containsExactly("minecraft:emerald");

        CnpcItemReader nothingInstalled = stack -> CnpcItemReader.unchecked().read(stack)
                .map(item -> new CnpcItem(item.id(), item.count(), item.data(), false));
        CnpcPlayers ann = CnpcPlayers.read("{UUID:\"" + PLAYER + "\",PlayerName:\"Ann\"" + LETTER + "}",
                nothingInstalled, registry);
        assertThat(ann.itemCount()).isZero();
        assertThat(ann.lostItems()).containsExactly("4 x minecraft:emerald with a letter, which no installed mod has");
    }
}

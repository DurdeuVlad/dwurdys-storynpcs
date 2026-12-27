package com.storynpcs.service;

import com.storynpcs.api.event.EventPublisher;
import com.storynpcs.domain.board.BoardBook;
import com.storynpcs.domain.board.BoardTask;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.persistence.ProgressionRepository;
import com.storynpcs.yaml.DefinitionRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class BoardMutationTest {

    private static final NamespacedId ID = NamespacedId.of("storynpcs:town");
    private static final UUID PLAYER = UUID.randomUUID();

    @TempDir
    private Path folder;
    private final DefinitionRegistry registry = new DefinitionRegistry();
    private StoryNpcsApplicationService service;

    @BeforeEach
    void setUp() {
        service = new StoryNpcsApplicationService(registry, new ProgressionRepository(folder), new EventPublisher());
    }

    private static QuestBoard board(String... animals) {
        QuestBoard board = new QuestBoard(ID, "Town");
        List<BoardTask> tasks = new ArrayList<>();
        for (String animal : animals) {
            tasks.add(new BoardTask(animal, new QuestObjective("task", QuestObjective.Type.KILL_ENTITY, "minecraft:" + animal, 3)));
        }
        board.setTasks(tasks);
        return board;
    }

    private MutationRequest request(String action) {
        String capability = action.equals("delete") ? "board.delete" : "board.mutate";
        return new MutationRequest("board." + action, "command", capability, ID, service.currentRevision("board", ID),
                UUID.randomUUID(), 2);
    }

    private List<NamespacedId> tasks() {
        return service.useBoard(PLAYER, registry.getBoard(ID).orElseThrow(), (book, allowed) -> book.tasks()).orElseThrow();
    }

    @Test
    @DisplayName("A board is saved, does not change with the object it came from, and is deleted")
    void savedAndDeleted() {
        QuestBoard mine = board("wolf", "fox", "bear");
        var saved = service.saveBoard(request("replace"), mine);
        assertThat(saved.newlyApplied()).as(saved.formatReport(5)).isTrue();
        mine.setTasksPerPlayer(1);
        assertThat(registry.getBoard(ID).orElseThrow().getTasksPerPlayer()).isEqualTo(3);
        assertThat(service.saveBoard(request("replace"), board("wolf", "wolf")).applied()).as("the same key twice").isFalse();
        assertThat(service.deleteBoard(request("delete")).applied()).isTrue();
        assertThat(registry.getAllBoards()).isEmpty();
    }

    @Test
    @DisplayName("A player keeps their tasks over a restart until they are taken away")
    void forgotten() {
        service.saveBoard(request("replace"), board("wolf", "fox", "bear"));
        List<NamespacedId> first = tasks();
        assertThat(first).hasSize(3);
        service.startQuest(PLAYER, first.getFirst());

        service = new StoryNpcsApplicationService(registry, new ProgressionRepository(folder), new EventPublisher());
        assertThat(tasks()).isEqualTo(first);
        assertThat(service.useBoard(PLAYER, registry.getBoard(ID).orElseThrow(), (book, allowed) -> book.stateOf(first.getFirst())))
                .contains(BoardBook.State.BEGUN);
        assertThat(service.forgetBoard(PLAYER, ID)).isTrue();
        assertThat(service.forgetBoard(PLAYER, ID)).as("nothing left").isFalse();
        assertThat(service.useBoard(PLAYER, registry.getBoard(ID).orElseThrow(), (book, allowed) ->
                book.tasks().stream().map(book::stateOf).distinct().toList()).orElseThrow()).containsExactly(BoardBook.State.OPEN);
    }
}

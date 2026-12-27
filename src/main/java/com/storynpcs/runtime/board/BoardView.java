package com.storynpcs.runtime.board;

import com.storynpcs.domain.board.BoardBook;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * A board as one player sees it.
 *
 * @param secondsLeft until new tasks come
 * @param done        how many of the tasks are done, of the {@code needed} that open the chest
 * @param chests      how many chests can be opened now
 * @param chest       what is in it, empty without a chest
 * @param swapsLeft   how often the player can swap a task, for {@code price}
 * @param canShare    whether members of the party are near
 */
public record BoardView(String id, String name, String about, int secondsLeft, int done, int needed, int chests,
                        boolean chestOpened, List<Component> chest, int swapsLeft, ItemStack price, boolean canShare,
                        List<Task> tasks) {

    public record Line(Component text, int current, int required) {}

    /** @param icon stands for what there is to do */
    public record Task(String id, Component title, String about, ItemStack icon, BoardBook.State state,
                       int timeLimitSeconds, List<Line> steps, List<Component> rewards) {}

    private static final int MAX_LINES = 64;
    private static final StreamCodec<ByteBuf, List<Component>> TEXTS =
            ByteBufCodecs.COMPONENT.apply(ByteBufCodecs.list(MAX_LINES));
    private static final StreamCodec<ByteBuf, List<Line>> LINES = StreamCodec.composite(
            ByteBufCodecs.COMPONENT, Line::text,
            ByteBufCodecs.VAR_INT, Line::current,
            ByteBufCodecs.VAR_INT, Line::required,
            Line::new).apply(ByteBufCodecs.list(MAX_LINES));

    private static final StreamCodec<ByteBuf, Task> TASK = ByteBufCodecs.friendly((buffer, task) -> {
        buffer.writeUtf(task.id());
        ByteBufCodecs.COMPONENT.encode(buffer, task.title());
        buffer.writeUtf(task.about());
        ByteBufCodecs.ITEM_STACK.encode(buffer, task.icon());
        buffer.writeEnum(task.state());
        buffer.writeVarInt(task.timeLimitSeconds());
        LINES.encode(buffer, task.steps());
        TEXTS.encode(buffer, task.rewards());
    }, buffer -> new Task(buffer.readUtf(), ByteBufCodecs.COMPONENT.decode(buffer), buffer.readUtf(),
            ByteBufCodecs.ITEM_STACK.decode(buffer), buffer.readEnum(BoardBook.State.class), buffer.readVarInt(),
            LINES.decode(buffer), TEXTS.decode(buffer)));
    private static final StreamCodec<ByteBuf, List<Task>> TASKS = TASK.apply(ByteBufCodecs.list(MAX_LINES));

    public static final StreamCodec<ByteBuf, BoardView> STREAM_CODEC = ByteBufCodecs.friendly((buffer, view) -> {
        buffer.writeUtf(view.id());
        buffer.writeUtf(view.name());
        buffer.writeUtf(view.about());
        buffer.writeVarInt(view.secondsLeft());
        buffer.writeVarInt(view.done());
        buffer.writeVarInt(view.needed());
        buffer.writeVarInt(view.chests());
        buffer.writeBoolean(view.chestOpened());
        TEXTS.encode(buffer, view.chest());
        buffer.writeVarInt(view.swapsLeft());
        ByteBufCodecs.ITEM_STACK.encode(buffer, view.price());
        buffer.writeBoolean(view.canShare());
        TASKS.encode(buffer, view.tasks());
    }, buffer -> new BoardView(buffer.readUtf(), buffer.readUtf(), buffer.readUtf(), buffer.readVarInt(),
            buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), TEXTS.decode(buffer),
            buffer.readVarInt(), ByteBufCodecs.ITEM_STACK.decode(buffer), buffer.readBoolean(), TASKS.decode(buffer)));
}

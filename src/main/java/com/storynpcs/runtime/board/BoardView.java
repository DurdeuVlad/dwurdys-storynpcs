package com.storynpcs.runtime.board;

import com.storynpcs.domain.board.BoardBook;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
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
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Component>> TEXTS =
            ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list(MAX_LINES));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Line>> LINES = StreamCodec.composite(
            ComponentSerialization.TRUSTED_STREAM_CODEC, Line::text,
            ByteBufCodecs.VAR_INT, Line::current,
            ByteBufCodecs.VAR_INT, Line::required,
            Line::new).apply(ByteBufCodecs.list(MAX_LINES));

    private static final StreamCodec<RegistryFriendlyByteBuf, Task> TASK = StreamCodec.of((buffer, task) -> {
        buffer.writeUtf(task.id());
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, task.title());
        buffer.writeUtf(task.about());
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, task.icon());
        buffer.writeEnum(task.state());
        buffer.writeVarInt(task.timeLimitSeconds());
        LINES.encode(buffer, task.steps());
        TEXTS.encode(buffer, task.rewards());
    }, buffer -> new Task(buffer.readUtf(), ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer), buffer.readUtf(),
            ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer), buffer.readEnum(BoardBook.State.class), buffer.readVarInt(),
            LINES.decode(buffer), TEXTS.decode(buffer)));
    private static final StreamCodec<RegistryFriendlyByteBuf, List<Task>> TASKS = TASK.apply(ByteBufCodecs.list(MAX_LINES));

    public static final StreamCodec<RegistryFriendlyByteBuf, BoardView> STREAM_CODEC = StreamCodec.of((buffer, view) -> {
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
        ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, view.price());
        buffer.writeBoolean(view.canShare());
        TASKS.encode(buffer, view.tasks());
    }, buffer -> new BoardView(buffer.readUtf(), buffer.readUtf(), buffer.readUtf(), buffer.readVarInt(),
            buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), TEXTS.decode(buffer),
            buffer.readVarInt(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer), buffer.readBoolean(), TASKS.decode(buffer)));
}

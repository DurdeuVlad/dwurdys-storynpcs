package com.storynpcs.dungeon;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import com.storynpcs.compat.net.ByteBufCodecs;
import com.storynpcs.compat.net.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * What one player sees in the window of a dungeon.
 *
 * @param id           the dungeon, or {@code random}
 * @param price        for each player; empty when it is free
 * @param chestsLeft   -1 for no limit
 * @param resetSeconds until there are chests again
 * @param news         what is in the way, or what is going on; empty text for nothing
 * @param people       those who come along, or could
 */
public record DungeonView(String id, String name, String about, int minPlayers, int maxPlayers, ItemStack price,
                          int chestsLeft, int resetSeconds, List<Component> rewards, List<Difficulty> difficulties,
                          State state, Component news, List<Person> people) {

    /** What the player can do now. */
    public enum State {
        /** Start. */
        FREE,
        /** Nothing: something is in the way. */
        CLOSED,
        /** The player started, or said yes; others still have to answer. */
        ASKING,
        /** Say whether to come along. */
        ASKED,
        /** Wait in line, or while the copy is built. */
        WAITING,
        /** Go back into a dungeon that the player has left. */
        RETURN
    }

    /**
     * @param facts   how it is different, such as "10 minutes"
     * @param closed  why the player can't choose it; empty text when they can
     * @param best    the shortest time in seconds; 0 when it was never finished
     * @param rewards on top of those of the dungeon
     */
    public record Difficulty(String key, String name, List<Component> facts, Component closed, int times, int best,
                             List<Component> rewards) {}

    public enum Answer { YES, NONE, CANNOT }

    public record Person(Component name, Answer answer) {}

    public boolean isOpen(Component closed) { return closed.getString().isEmpty(); }

    private static final int MAX_LINES = 128;
    private static final StreamCodec<ByteBuf, Component> TEXT = ByteBufCodecs.COMPONENT;
    private static final StreamCodec<ByteBuf, List<Component>> TEXTS = TEXT.apply(ByteBufCodecs.list(MAX_LINES));

    private static final StreamCodec<ByteBuf, List<Difficulty>> DIFFICULTIES =
            ByteBufCodecs.<Difficulty>friendly((buffer, one) -> {
                buffer.writeUtf(one.key());
                buffer.writeUtf(one.name());
                TEXTS.encode(buffer, one.facts());
                TEXT.encode(buffer, one.closed());
                buffer.writeVarInt(one.times());
                buffer.writeVarInt(one.best());
                TEXTS.encode(buffer, one.rewards());
            }, buffer -> new Difficulty(buffer.readUtf(), buffer.readUtf(), TEXTS.decode(buffer), TEXT.decode(buffer),
                    buffer.readVarInt(), buffer.readVarInt(), TEXTS.decode(buffer))).apply(ByteBufCodecs.list(MAX_LINES));

    private static final StreamCodec<ByteBuf, List<Person>> PEOPLE =
            ByteBufCodecs.<Person>friendly((buffer, one) -> {
                TEXT.encode(buffer, one.name());
                buffer.writeEnum(one.answer());
            }, buffer -> new Person(TEXT.decode(buffer), buffer.readEnum(Answer.class))).apply(ByteBufCodecs.list(MAX_LINES));

    public static final StreamCodec<ByteBuf, DungeonView> STREAM_CODEC = ByteBufCodecs.friendly((buffer, view) -> {
        buffer.writeUtf(view.id());
        buffer.writeUtf(view.name());
        buffer.writeUtf(view.about());
        buffer.writeVarInt(view.minPlayers());
        buffer.writeVarInt(view.maxPlayers());
        ByteBufCodecs.ITEM_STACK.encode(buffer, view.price());
        buffer.writeInt(view.chestsLeft());
        buffer.writeVarInt(view.resetSeconds());
        TEXTS.encode(buffer, view.rewards());
        DIFFICULTIES.encode(buffer, view.difficulties());
        buffer.writeEnum(view.state());
        TEXT.encode(buffer, view.news());
        PEOPLE.encode(buffer, view.people());
    }, buffer -> new DungeonView(buffer.readUtf(), buffer.readUtf(), buffer.readUtf(), buffer.readVarInt(), buffer.readVarInt(),
            ByteBufCodecs.ITEM_STACK.decode(buffer), buffer.readInt(), buffer.readVarInt(), TEXTS.decode(buffer),
            DIFFICULTIES.decode(buffer), buffer.readEnum(State.class), TEXT.decode(buffer), PEOPLE.decode(buffer)));
}

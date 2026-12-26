package com.storynpcs.integration;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.entity.StoryNpcEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;
import java.util.Optional;

/**
 * The part of StoryNPCs that talks to one other mod. Only a class that implements this may use the
 * classes of that mod: it is loaded when the mod is installed and never otherwise.
 * {@link Integrations} calls it on the server thread, and only for kinds of its own mod.
 *
 * <p>docs/INTEGRATIONS.md shows how to add one.
 */
public interface Integration {

    /**
     * Where the player stands: the number for {@link OutsideKind.Measure#NUMBER}, 1 or 0 for
     * {@link OutsideKind.Measure#YES_NO}. An unknown target counts as 0.
     */
    int measure(ServerPlayer player, OutsideKind kind, String target);

    /** Everything an author can choose as the target of a kind, with the name that players know. */
    List<EditorCatalog.Entry> choices(OutsideKind kind);

    /** The name that players know; for an unknown target something readable. */
    Component name(OutsideKind kind, String target);

    /**
     * Whether a player can still get something from a reward, so that a trainer takes no payment for
     * nothing. False, for example, at the highest level of a skill.
     */
    default boolean canGive(ServerPlayer player, OutsideKind kind, String target, int amount) {
        return true;
    }

    /** Gives a reward. Only for kinds that can be one. */
    default void give(ServerPlayer player, OutsideKind kind, String target, int amount) {
        throw new UnsupportedOperationException(kind.id() + " is no reward");
    }

    /** Pots in which NPCs can cook, for a mod that has them. */
    default Optional<Kitchen> kitchen() { return Optional.empty(); }

    /** How NPCs cast the spells of this mod; only for mods with a kind made by {@link OutsideKind#spell}. */
    default Spells spells() { throw new UnsupportedOperationException("no spells"); }

    /** Spells cast by NPCs. An NPC casts one at a time, and looks at its target while it does. */
    interface Spells {

        /** @return how many ticks it takes to cast, 0 for at once, or -1 when the NPC cannot cast it now */
        int start(StoryNpcEntity npc, LivingEntity target, String spell, int level);

        /** Every tick from the one after the start. @return false when the spell is over */
        boolean tick(StoryNpcEntity npc, LivingEntity target);

        /** Ends a spell early and takes back what is left of it, such as a beam. */
        void stop(StoryNpcEntity npc);
    }
}

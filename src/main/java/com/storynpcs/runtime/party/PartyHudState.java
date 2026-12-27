package com.storynpcs.runtime.party;

import com.storynpcs.runtime.quest.QuestHudState;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Client: the other party members as the frames at the side of the screen show them. */
public final class PartyHudState {

    /** {@code FAR} members get no share of what this player does now. */
    public enum Reach { NEAR, FAR, DEAD }

    /**
     * @param level 0 in a world without levels
     * @param step how far they are with the newest quest that both have
     */
    public record Member(UUID id, String name, boolean leader, int level, int health, int maxHealth, Reach reach,
                         Optional<QuestHudState.Line> step) {}

    private volatile List<Member> members = List.of();

    public List<Member> members() {
        return members;
    }

    public void set(List<Member> next) {
        members = List.copyOf(next);
    }
}

package com.storynpcs.domain.npc;

/**
 * Pure defeat-mode resolution (issue #59 / P3-2): maps the authored
 * {@link NpcStats.Defeat} contract to the concrete decision the entity
 * applies when fatal damage resolves. Headless so the semantics are
 * JUnit-pinned; the entity layer only executes the returned plan.
 */
public final class DefeatResolution {

    /**
     * @param performsDeath       whether the entity resolves as a real death (removal path)
     * @param hiddenTicks         HIDE: ticks until reappearance; {@code -1} = stay hidden
     *                            (authored respawn time <= 0)
     * @param healthAfterFraction FLEE: fraction of max health restored on disengage
     * @param returnsHome         FLEE: entity navigates back to its start position
     * @param respawnTicks        DIE: ticks from the body disappearing until the NPC returns
     *                            home; {@code 0} = death is final (authored respawn time <= 0)
     */
    public record Decision(NpcStats.Defeat.Mode mode, boolean performsDeath,
                           int hiddenTicks, float healthAfterFraction, boolean returnsHome,
                           int respawnTicks) {}

    public static Decision resolve(NpcStats stats) {
        NpcStats.Defeat defeat = stats != null ? stats.getDefeat() : null;
        NpcStats.Defeat.Mode mode = defeat != null ? defeat.getMode() : NpcStats.Defeat.Mode.DIE;
        return switch (mode) {
            case DIE -> new Decision(mode, true, 0, 0.0f, false,
                    stats == null ? 0 : respawnTicks(stats));
            case HIDE -> {
                // A non-positive authored timer means "stay hidden": the
                // projection persists invisible/invulnerable until chunk
                // unload or explicit removal — matching the target's
                // respawn=NONE + hide-body semantics.
                int ticks = respawnTicks(stats);
                yield new Decision(mode, false, ticks <= 0 ? -1 : ticks, 0.0f, false, 0);
            }
            case FLEE -> {
                // Survive at the authored flee threshold (minimum 1% so the
                // entity stays well clear of the dying path it just escaped).
                int pct = Math.max(1, defeat.getFleeHealthPercent());
                yield new Decision(mode, false, 0, pct / 100.0f, true, 0);
            }
        };
    }

    private static int respawnTicks(NpcStats stats) {
        long ticks = Math.max(0, stats.getRespawnTimeSeconds()) * 20L;
        return (int) Math.min(Integer.MAX_VALUE, ticks);
    }
}

package com.storynpcs.runtime.quest;

import com.storynpcs.admin.RuntimeTunables;
import com.storynpcs.admin.RuntimeTunablesView;

/**
 * How much help the owner of the server lets players have. Read again for every use, so that
 * {@code /storynpcs config set} works at once.
 *
 * @param arrows       arrows and distances, and being led to what the journal lists
 * @param suggestRange how near a quest must start for a player without a quest to hear of it, in blocks; 0 for never
 * @param offers       the journal lists quests that the player can start
 * @param bosses       the journal lists bosses
 * @param places       the journal lists travel places
 */
public record GuideRules(boolean arrows, int suggestRange, boolean offers, boolean bosses, boolean places) {

    static final GuideRules NO_HELP = new GuideRules(false, 0, false, false, false);

    public static GuideRules of(RuntimeTunablesView settings) {
        if (!isOn(settings, RuntimeTunables.GUIDE_ENABLED)) return NO_HELP;
        return new GuideRules(isOn(settings, RuntimeTunables.GUIDE_ARROWS),
                (int) settings.longValue(RuntimeTunables.GUIDE_SUGGEST_RANGE),
                isOn(settings, RuntimeTunables.GUIDE_JOURNAL_QUESTS),
                isOn(settings, RuntimeTunables.GUIDE_JOURNAL_BOSSES),
                isOn(settings, RuntimeTunables.GUIDE_JOURNAL_PLACES));
    }

    private static boolean isOn(RuntimeTunablesView settings, String key) { return settings.longValue(key) != 0; }
}

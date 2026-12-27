package com.storynpcs.runtime.quest;

import com.storynpcs.config.ServerSettings;

/**
 * How much help the owner of the server lets players have. Read again for every use, so that
 * {@code /storynpcs config set} works at once.
 *
 * @param arrows       arrows and distances, and being led to what the journal lists
 * @param suggestRange how near a quest must start for a player without a quest to hear of it, in blocks; 0 for never
 * @param offers       the journal lists quests that the player can start
 * @param bosses       the journal lists bosses
 * @param places       the journal lists travel places
 * @param events       the journal lists world events, those that go on and those to come
 */
public record GuideRules(boolean arrows, int suggestRange, boolean offers, boolean bosses, boolean places,
                         boolean events) {

    static final GuideRules NO_HELP = new GuideRules(false, 0, false, false, false, false);

    public static GuideRules now() {
        if (!ServerSettings.GUIDE_ENABLED.get()) return NO_HELP;
        return new GuideRules(ServerSettings.GUIDE_ARROWS.get(),
                ServerSettings.GUIDE_SUGGEST_RANGE_BLOCKS.get().intValue(),
                ServerSettings.GUIDE_JOURNAL_QUESTS.get(),
                ServerSettings.GUIDE_JOURNAL_BOSSES.get(),
                ServerSettings.GUIDE_JOURNAL_PLACES.get(),
                ServerSettings.GUIDE_JOURNAL_EVENTS.get());
    }
}

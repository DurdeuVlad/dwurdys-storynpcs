package com.storynpcs.integration;

import com.storynpcs.integration.OutsideKind.Measure;

import java.util.List;

/** What Iron's Spells 'n Spellbooks knows about a player, can give, and lets NPCs cast. */
final class IronsSpellsKinds {

    /** The highest level of a spell in the spellbook or the gear that the player wears or holds. */
    static final OutsideKind SPELL_LEVEL =
            OutsideKind.conditionAndStep("irons_spellbooks:spell_level", Measure.NUMBER);
    /** Only some spells have to be learned. */
    static final OutsideKind LEARNED = OutsideKind.conditionAndStep("irons_spellbooks:learned", Measure.YES_NO);
    /** Takes a spell, {@code #} and a school, or {@link #ANY}. */
    static final OutsideKind CAST = OutsideKind.step("irons_spellbooks:cast");
    static final OutsideKind LEARN = OutsideKind.gift("irons_spellbooks:learn");
    /** The amount is the level of the spell. */
    static final OutsideKind SCROLL = OutsideKind.reward("irons_spellbooks:scroll");
    static final OutsideKind NPC_SPELL = OutsideKind.spell("irons_spellbooks:npc_spell");

    static final String ANY = "any";

    static final List<OutsideKind> ALL = List.of(SPELL_LEVEL, LEARNED, CAST, LEARN, SCROLL, NPC_SPELL);

    private IronsSpellsKinds() {}
}

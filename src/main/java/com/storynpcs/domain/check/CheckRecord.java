package com.storynpcs.domain.check;

/**
 * How a player last did in the skill check of one answer.
 *
 * @param at    when, in milliseconds since 1970
 * @param bonus what helped the player then
 */
public record CheckRecord(boolean passed, long at, int bonus) {}

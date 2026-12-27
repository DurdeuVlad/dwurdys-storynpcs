package com.storynpcs.domain.progression;

/**
 * How a player stands with one lesson of a trainer.
 *
 * @param times how often they had it
 * @param last  game time of the last one
 */
public record LessonRecord(int times, long last) {

    public static final LessonRecord NONE = new LessonRecord(0, 0);
}

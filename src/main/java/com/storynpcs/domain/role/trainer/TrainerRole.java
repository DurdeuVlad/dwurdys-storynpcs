package com.storynpcs.domain.role.trainer;

import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** An NPC that teaches players for a price, such as skill XP of Lifepath. */
public class TrainerRole {

    public static final int MAX_LESSONS = 32;

    @JsonProperty
    private List<Lesson> lessons = new ArrayList<>();

    public TrainerRole() {}

    public List<Lesson> getLessons() { return lessons; }

    public void setLessons(List<Lesson> lessons) {
        if (lessons != null && lessons.size() > MAX_LESSONS) {
            throw new IllegalArgumentException("a trainer has at most " + MAX_LESSONS + " lessons");
        }
        this.lessons = lessons == null ? new ArrayList<>() : new ArrayList<>(lessons);
    }

    public Optional<Lesson> lesson(String id) {
        return lessons.stream().filter(lesson -> lesson.getId().equals(id)).findFirst();
    }

    /** An id that no lesson ever had: players keep a record of those that were removed since. */
    public static String newId() { return "lesson_" + UUID.randomUUID().toString().substring(0, 8); }
}

package com.storynpcs.entity;

import net.neoforged.neoforge.event.entity.EntityEvent;

/**
 * Gives a {@link StoryNpcEntity} the size of its display contract (model size and authored
 * scales) via NeoForge's {@code EntityEvent.Size}. Which size applies when is decided in
 * {@link StoryNpcEntity#withWalkingBody}.
 */
public final class StoryNpcHitboxHandler {

    private StoryNpcHitboxHandler() {}

    public static void onEntitySize(EntityEvent.Size event) {
        if (!(event.getEntity() instanceof StoryNpcEntity npc)) return;
        float eyes = npc.getType().getDimensions().eyeHeight() * npc.getScale();
        event.setNewSize(npc.currentSize().withEyeHeight(npc.eyeHeightFor(eyes)));
    }
}

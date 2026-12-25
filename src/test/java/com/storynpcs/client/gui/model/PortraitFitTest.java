package com.storynpcs.client.gui.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.storynpcs.domain.npc.DisplayProjectionResolver;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcVariant;
import org.junit.jupiter.api.Test;

class PortraitFitTest {

    private static final int WIDTH = 84;

    private static int scale(int frameHeight, NpcVariant variant, int modelSize) {
        NpcDisplay display = new NpcDisplay();
        display.setVariant(variant);
        display.setModelSize(modelSize);
        var box = DisplayProjectionResolver.resolve(display).hitbox();
        return PortraitFit.pixelsPerBlock(WIDTH, frameHeight,
                PortraitFit.drawnWidth(box.width(), variant.isHumanoid()), box.height());
    }

    @Test
    void playerSizedNpcKeepsTheUsualScale() {
        assertEquals(170 / 4, scale(170, NpcVariant.HUMANOID, 5));
    }

    @Test
    void everySizeOfEveryBodyFitsAndStaysVisible() {
        for (int frameHeight : new int[] {60, 120, 170, 300}) {
            for (NpcVariant variant : NpcVariant.values()) {
                for (int size = 1; size <= 30; size++) {
                    float blocks = size / 5f;
                    int scale = scale(frameHeight, variant, size);
                    String who = variant + " size " + size + " in " + frameHeight;
                    float tall = variant.baseHeight() * blocks * scale;
                    assertTrue(tall <= frameHeight * 0.9f, who + " is too tall: " + tall);
                    assertTrue(PortraitFit.drawnWidth(variant.baseWidth(), variant.isHumanoid()) * blocks * scale <= WIDTH + 0.01f, who + " is too wide");
                    assertTrue(tall >= 12, who + " is too small to see: " + tall);
                }
            }
        }
    }

    @Test
    void biggerNpcNeverLooksSmaller() {
        float last = 0;
        for (int size = 1; size <= 8; size++) {
            float tall = 1.8f * size / 5 * scale(170, NpcVariant.HUMANOID, size);
            assertTrue(tall >= last - 2, "size " + size);
            last = tall;
        }
    }

    @Test
    void extremeSizesStillGiveAUsableScale() {
        assertEquals(1, PortraitFit.pixelsPerBlock(WIDTH, 120, 28.8f, 1000));
        assertTrue(PortraitFit.pixelsPerBlock(WIDTH, 120, 0.012f, 0.036f) * 0.036f >= 30);
        assertTrue(PortraitFit.pixelsPerBlock(WIDTH, 120, 0, 0) >= 1);
    }
}

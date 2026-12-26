package com.storynpcs.client.gui.animation;

import net.minecraft.world.entity.EntitySpawnReason;
import com.storynpcs.domain.animation.AnimationFrame;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcAi;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.npc.NpcDisplay;
import com.storynpcs.domain.npc.NpcVariant;
import com.storynpcs.editor.animation.FigureStage;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import org.joml.Vector3f;

/** A figure that shows animations: the NPC that is being edited, in the size of a player. */
final class FigureView {

    private final StoryNpcEntity figure;

    /** @param look the NPC to look like, or null for the default one */
    FigureView(NpcDefinition look) {
        var level = Minecraft.getInstance().level;
        this.figure = level == null ? null : StoryNpcRegistry.STORY_NPC.get().create(level, EntitySpawnReason.LOAD);
        if (figure == null) return;
        figure.yBodyRot = figure.yBodyRotO = 180;
        figure.yHeadRot = figure.yHeadRotO = 180;
        figure.showPreviewOf(plain(look));
    }

    /** The same skin, clothes and items, but standing straight, and always the size and shape that animations are for. */
    private static NpcDefinition plain(NpcDefinition look) {
        NpcDefinition plain = look == null ? new NpcDefinition()
                : NpcDefinitionSerde.fromJson(NpcDefinitionSerde.toJson(look)).orElseGet(NpcDefinition::new);
        if (plain.getId() == null) plain.setId(NamespacedId.of("storynpcs", "figure"));
        NpcDisplay display = plain.getDisplay();
        if (!movesWithAnimations(display.getVariant())) display.setVariant(NpcVariant.HUMANOID);
        display.setModelSize(5);
        display.setScaleX(1);
        display.setScaleY(1);
        display.setScaleZ(1);
        display.setVisibility(0);
        plain.getAi().setAnimationStance(NpcAi.AnimationStance.NORMAL);
        return plain;
    }

    /** Whether an NPC of this shape has the arms and legs that an animation moves. */
    static boolean movesWithAnimations(NpcVariant variant) {
        return variant.modelFamily() != NpcVariant.ModelFamily.GENERIC;
    }

    /** Draws the figure inside a frame of the screen. */
    void draw(GuiGraphicsExtractor graphics, FigureStage stage, AnimationFrame frame, int left, int top, int right, int bottom) {
        if (figure == null) return;
        figure.figure().hold(frame);
        EntityRenderState look = Minecraft.getInstance().getEntityRenderDispatcher().extractEntity(figure, 1);
        look.shadowPieces.clear();
        look.outlineColor = 0;
        // The game counts from the middle of the frame.
        Vector3f feet = new Vector3f((stage.x() - (left + right) / 2f) / stage.scale(),
                (stage.y() - (top + bottom) / 2f) / stage.scale(), 0);
        graphics.enableScissor(left, top, right, bottom);
        graphics.entity(look, stage.scale(), feet, stage.view(), null, left, top, right, bottom);
        graphics.disableScissor();
    }
}

package com.storynpcs.editor.block;

import com.storynpcs.domain.block.BenchSettings;
import com.storynpcs.domain.block.BlockSettings;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.block.BorderSettings;
import com.storynpcs.domain.block.BuilderSettings;
import com.storynpcs.domain.block.CopySettings;
import com.storynpcs.domain.block.DoorSettings;
import com.storynpcs.domain.block.LocationSettings;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.block.RedstoneSettings;
import com.storynpcs.domain.block.ScriptedSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.dialogue.DialogueCondition;
import com.storynpcs.domain.ranking.RankingBy;
import com.storynpcs.domain.ranking.RankingPeriod;
import com.storynpcs.domain.ranking.ScoreFormat;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.Action;
import com.storynpcs.editor.form.FormField.Kind;
import com.storynpcs.editor.form.FormField.Source;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Consumer;

/** The rows for each kind of block. */
final class BlockRows extends RowBuilder {

    private final BlockForm form;

    BlockRows(BlockForm form) {
        super(form);
        this.form = form;
    }

    List<FormField> build() {
        if (form.settings() instanceof RedstoneSettings settings) {
            redstone(settings);
        } else if (form.settings() instanceof BorderSettings settings) {
            border(settings);
        } else if (form.settings() instanceof LocationSettings settings) {
            location(settings);
        } else if (form.settings() instanceof BenchSettings settings) {
            bench(settings);
        } else if (form.settings() instanceof CopySettings settings) {
            copy(settings);
        } else if (form.settings() instanceof BuilderSettings settings) {
            builder(settings);
        } else if (form.settings() instanceof ScriptedSettings settings) {
            scripted(settings);
        } else if (form.settings() instanceof DoorSettings settings) {
            door(settings);
        } else if (form.settings() instanceof RankingSettings settings) {
            ranking(settings);
        } else if (form.settings() instanceof BoardSettings settings) {
            hinted(pick("block.quest_board.board", Source.BOARD, settings::getBoard, settings::setBoard)).required();
        } else {
            throw new IllegalStateException("no rows for " + form.kind());
        }
        return rows();
    }

    private void redstone(RedstoneSettings settings) {
        if (settings.isBox()) {
            blocks("block.redstone.on_x", 0, settings::getOnX, settings::setOnX);
            blocks("block.redstone.on_y", 0, settings::getOnY, settings::setOnY);
            blocks("block.redstone.on_z", 0, settings::getOnZ, settings::setOnZ);
            blocks("block.redstone.off_x", 0, settings::getOffX, settings::setOffX);
            blocks("block.redstone.off_y", 0, settings::getOffY, settings::setOffY);
            blocks("block.redstone.off_z", 0, settings::getOffZ, settings::setOffZ);
        } else {
            blocks("block.redstone.on", 1, settings::getOnDistance, settings::setOnDistance);
            blocks("block.redstone.off", 1, settings::getOffDistance, settings::setOffDistance);
        }
        // Whoever switched it on has to find it again, also in "Simple" mode.
        hinted(toggle("block.redstone.box", settings::isBox, settings::setBox)).advanced(!settings.isBox());
        who("block.redstone.who", settings.getConditions(), settings::setConditions);
    }

    private void blocks(String id, int min, java.util.function.IntSupplier read,
                        java.util.function.IntConsumer write) {
        hinted(whole(id, min, RedstoneSettings.MAX_DISTANCE, read, write).unit("blocks"));
    }

    private void border(BorderSettings settings) {
        note("block.border.creative");
        whole("block.border.width", 1, BorderSettings.MAX_WIDTH, settings::getWidth, settings::setWidth)
                .unit("blocks");
        whole("block.border.height", 1, BorderSettings.MAX_HEIGHT, settings::getHeight, settings::setHeight)
                .unit("blocks");
        hinted(text("block.border.message", BlockSettings.MAX_MESSAGE, settings::getMessage, settings::setMessage));
        header("block.border.who");
        note(settings.getConditions().isEmpty() ? "block.border.nobody" : "seen.only");
        conditions(settings.getConditions(), settings::setConditions);
    }

    private void location(LocationSettings settings) {
        hinted(text("block.location.name", BlockSettings.MAX_NAME, settings::getName, settings::setName).required());
        hinted(whole("block.location.range", 1, LocationSettings.MAX_RANGE, settings::getRange, settings::setRange)
                .unit("blocks"));
        if (!settings.getName().isEmpty()) note("block.location.target", settings.getName());
    }

    private void bench(BenchSettings settings) {
        hinted(text("block.bench.title", BlockSettings.MAX_NAME, settings::getTitle, settings::setTitle));
        hinted(pick("block.bench.group", Source.RECIPE_GROUP, () -> text(settings.getGroup()),
                value -> settings.setGroup(id(value))));
        hinted(toggle("block.bench.show", settings::isShowRecipes, settings::setShowRecipes));
    }

    private void copy(CopySettings settings) {
        hinted(text("block.copy.name", BlockSettings.MAX_NAME, settings::getName, settings::setName));
        whole("block.copy.width", 1, CopySettings.MAX_SIZE, settings::getWidth, settings::setWidth).unit("blocks");
        whole("block.copy.height", 1, CopySettings.MAX_SIZE, settings::getHeight, settings::setHeight).unit("blocks");
        whole("block.copy.length", 1, CopySettings.MAX_SIZE, settings::getLength, settings::setLength).unit("blocks");
        offset(CopySettings.MAX_OFFSET, settings::getOffsetX, settings::setOffsetX, settings::getOffsetY,
                settings::setOffsetY, settings::getOffsetZ, settings::setOffsetZ);
        add("block.copy.save", Kind.ACTION).action(Action.SAVE_COPY);
    }

    private void offset(int max, java.util.function.IntSupplier x, java.util.function.IntConsumer setX,
                        java.util.function.IntSupplier y, java.util.function.IntConsumer setY,
                        java.util.function.IntSupplier z, java.util.function.IntConsumer setZ) {
        header("block.offset");
        hinted(whole("block.offset.x", -max, max, x, setX).unit("blocks"));
        hinted(whole("block.offset.y", -max, max, y, setY).unit("blocks"));
        hinted(whole("block.offset.z", -max, max, z, setZ).unit("blocks"));
    }

    private void builder(BuilderSettings settings) {
        pick("block.builder.building", Source.SCHEMATIC, () -> text(settings.getBuilding()),
                value -> settings.setBuilding(id(value))).hint(FormText.of("block.builder.building.hint"));
        choice("block.builder.turns", List.of("0", "1", "2", "3"), "block_turns",
                () -> String.valueOf(settings.getTurns()), value -> settings.setTurns(Integer.parseInt(value)));
        choice("block.builder.by", "block_builder", BuilderSettings.Builder.values(), settings::getBuilder,
                settings::setBuilder);
        if (settings.getBuilder() == BuilderSettings.Builder.NPCS) {
            hinted(add("block.builder.npcs", Kind.NOTE).label(FormText.of("block.builder.npcs")));
        }
        choice("block.builder.start", "block_start", BuilderSettings.Start.values(), settings::getStart,
                settings::setStart);
        if (settings.getStart() == BuilderSettings.Start.PLAYER_NEAR) {
            whole("block.builder.range", 1, BuilderSettings.MAX_RANGE, settings::getRange, settings::setRange)
                    .unit("blocks");
        }
        add("block.builder.go", Kind.ACTION).action(Action.START_BUILDING);
        hinted(add("block.builder.reset", Kind.ACTION).action(Action.RESET_BUILDING));
        offset(BuilderSettings.MAX_OFFSET, settings::getOffsetX, settings::setOffsetX, settings::getOffsetY,
                settings::setOffsetY, settings::getOffsetZ, settings::setOffsetZ);
        if (settings.getStart() == BuilderSettings.Start.PLAYER_NEAR) {
            who("block.builder.who", settings.getConditions(), settings::setConditions);
        }
    }

    private void scripted(ScriptedSettings settings) {
        scripts(settings.getScripts(), settings::setScripts);
        header("block.scripted.body");
        hinted(pick("block.scripted.look", Source.BLOCK, settings::getLook, settings::setLook).required());
        hinted(toggle("block.scripted.solid", settings::isSolid, settings::setSolid));
        whole("block.scripted.light", 0, 15, settings::getLight, settings::setLight);
        whole("block.scripted.power", 0, 15, settings::getPower, settings::setPower);
    }

    private void door(DoorSettings settings) {
        pick("block.door.look", Source.DOOR, () -> text(settings.getLook()), value -> settings.setLook(id(value)))
                .required();
        hinted(toggle("block.door.redstone", settings::isRedstone, settings::setRedstone));
        hinted(whole("block.door.close_after", 0, 600, settings::getCloseAfter, settings::setCloseAfter)
                .unit("seconds"));
        header("block.door.who");
        note(settings.getConditions().isEmpty() ? "block.door.everybody" : "seen.only");
        conditions(settings.getConditions(), settings::setConditions);
        if (!settings.getConditions().isEmpty()) {
            hinted(text("block.door.message", BlockSettings.MAX_MESSAGE, settings::getMessage, settings::setMessage));
        }
        advanced = settings.getScripts().isEmpty();
        scripts(settings.getScripts(), settings::setScripts);
    }

    private void ranking(RankingSettings settings) {
        choice("block.ranking.by", "ranking_by", RankingBy.values(), settings::getBy, value -> {
            // The name of a faction means nothing as an objective.
            if (value.target() != settings.getBy().target()) settings.setTarget("");
            settings.setBy(value);
        }).listed();
        switch (settings.getBy().target()) {
            case NPC -> hinted(pick("block.ranking.npc", Source.NPC, settings::getTarget, settings::setTarget))
                    .whenEmpty(FormText.of("block.ranking.npc.all"));
            case FACTION -> pick("block.ranking.faction", Source.FACTION, settings::getTarget, settings::setTarget)
                    .required();
            case OBJECTIVE -> {
                hinted(text("block.ranking.objective", BlockSettings.MAX_MESSAGE, settings::getTarget,
                        settings::setTarget).required());
                choice("block.ranking.format", "ranking_format", ScoreFormat.values(), settings::getFormat,
                        settings::setFormat);
                hinted(toggle("block.ranking.lowest", settings::isLowestFirst, settings::setLowestFirst));
            }
            case NONE -> { }
        }
        if (!settings.isLowestFirstInEffect()) {
            hinted(choice("block.ranking.period", "ranking_period", RankingPeriod.values(), settings::getPeriod,
                    settings::setPeriod));
        }
        header("block.ranking.look");
        hinted(text("block.ranking.title", BlockSettings.MAX_NAME, settings::getTitle, settings::setTitle));
        color("block.ranking.color", settings::getTitleColor, settings::setTitleColor);
        whole("block.ranking.lines", 1, RankingSettings.MAX_LINES, settings::getLines, settings::setLines);
        choice("block.ranking.size", "ranking_size", RankingSettings.Size.values(), settings::getSize,
                settings::setSize);
        hinted(toggle("block.ranking.lit", settings::isLit, settings::setLit));
    }

    /** A signal or a building that not every player sets off. */
    private void who(String id, List<DialogueCondition> conditions, Consumer<List<DialogueCondition>> set) {
        header(id);
        note(conditions.isEmpty() ? "block.any_player" : "seen.only");
        conditions(conditions, set);
    }

    private void conditions(List<DialogueCondition> conditions, Consumer<List<DialogueCondition>> set) {
        conditions("block.condition", conditions, BlockSettings.MAX_CONDITIONS, set);
    }

    private void scripts(List<NamespacedId> scripts, Consumer<List<NamespacedId>> set) {
        header("block.scripts");
        idList("block.script", Source.SCRIPT, BlockSettings.MAX_SCRIPTS, new LinkedHashSet<>(scripts),
                changed -> set.accept(new ArrayList<>(changed)));
    }
}

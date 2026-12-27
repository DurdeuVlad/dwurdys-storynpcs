package com.storynpcs.block;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.block.BlockKind;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.ranking.RankingBy;
import com.storynpcs.domain.ranking.RankingPeriod;
import com.storynpcs.domain.ranking.RankingSheet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/** What stands on a ranking board. */
public class RankingBoardEntity extends StoryBlockEntity<RankingSettings> {

    static final int LARGEST = RankingSettings.Size.HUGE.blocks();
    private static final String SHEET = "Sheet";

    /** How the board looks; the client knows nothing else of the settings. */
    public record Look(String title, int titleColor, int size, int lines, boolean lit) {}

    private RankingSheet sheet = RankingSheet.BLANK;
    /** The numbers that the sheet was made from. */
    private int seen;
    /** The block as it was and its size when its parts were placed; null before that. */
    private BlockState partsFor;
    private int partsSize;
    /** Client side only. */
    private Look look = new Look("", RankingSettings.TITLE_COLOR, 1, 5, true);

    public RankingBoardEntity(BlockPos pos, BlockState state) {
        super(BlockKind.RANKING_BOARD, StoryBlocks.RANKING_ENTITY.get(), pos, state);
    }

    public RankingSheet sheet() { return sheet; }

    public Look look() { return look; }

    /** Width and height in blocks, on both sides. */
    public int size() {
        return level != null && level.isClientSide() ? look.size() : settings().getSize().blocks();
    }

    @Override
    protected void settingsChanged() { seen = 0; }

    @Override
    public void serverTick(ServerLevel level) {
        if (partsFor != getBlockState() || partsSize != size()) placeParts(level);
        if (seen != 0 && !isTimeToLook(level)) return;
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        if (mod == null || mod.getRankings().version() == seen) return;
        seen = mod.getRankings().version();
        RankingSheet now = mod.getRankings().sheet(level.getServer(), settings());
        if (now.equals(sheet)) return;
        sheet = now;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Only where there is nothing else; the board covers what is in the way, but a click on that is no click on the board. */
    private void placeParts(ServerLevel level) {
        BlockState state = getBlockState();
        var places = BoardPartBlock.places(worldPosition, state, size());
        if (!places.stream().allMatch(level::isLoaded)) return;
        partsFor = state;
        partsSize = size();
        BoardPartBlock.remove(level, worldPosition, state, places);
        for (BlockPos place : places) {
            if (level.isInWorldBounds(place) && level.getBlockState(place).isAir()) {
                level.setBlock(place, BoardPartBlock.partOf(state), Block.UPDATE_ALL);
            }
        }
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server) BoardPartBlock.remove(server, pos, state, List.of());
    }

    @Override
    public String status() {
        if (isUnread()) return super.status();
        if (settings().isIncomplete()) return "ranking.incomplete";
        return switch (sheet.state()) {
            case NOT_SET_UP -> "ranking.gone";
            case TURNED_OFF -> "ranking.turned_off";
            case READY -> sheet.lines().isEmpty() ? "ranking.nobody" : "";
        };
    }

    // ---- for clients ----

    @Override
    protected void writeForClients(CompoundTag tag) {
        CompoundTag shown = new CompoundTag();
        shown.putString("Title", settings().getTitle());
        shown.putInt("Color", settings().getTitleColor());
        shown.putInt("Size", settings().getSize().blocks());
        shown.putInt("Lines", settings().getLines());
        shown.putBoolean("Lit", settings().isLit());
        shown.putString("State", sheet.state().name());
        shown.putString("By", sheet.by().name());
        shown.putString("Target", sheet.target());
        shown.putString("Period", sheet.period().name());
        ListTag lines = new ListTag();
        for (RankingSheet.Line line : sheet.lines()) {
            CompoundTag entry = new CompoundTag();
            entry.putInt("Place", line.place());
            entry.putString("Name", line.name());
            entry.putString("Value", line.value());
            lines.add(entry);
        }
        shown.put("Players", lines);
        tag.put(SHEET, shown);
    }

    @Override
    protected void read(CompoundTag tag) {
        super.read(tag);
        seen = 0;
        if (!tag.contains(SHEET)) return;
        CompoundTag shown = tag.getCompoundOrEmpty(SHEET);
        look = new Look(shown.getStringOr("Title", ""), shown.getIntOr("Color", 0), shown.getIntOr("Size", 0), shown.getIntOr("Lines", 0),
                shown.getBooleanOr("Lit", false));
        List<RankingSheet.Line> lines = new ArrayList<>();
        for (Tag one : shown.getListOrEmpty("Players")) {
            CompoundTag line = (CompoundTag) one;
            lines.add(new RankingSheet.Line(line.getIntOr("Place", 0), line.getStringOr("Name", ""), line.getStringOr("Value", "")));
        }
        try {
            sheet = new RankingSheet(RankingSheet.State.valueOf(shown.getStringOr("State", "")),
                    RankingBy.valueOf(shown.getStringOr("By", "")), shown.getStringOr("Target", ""),
                    RankingPeriod.valueOf(shown.getStringOr("Period", "")), lines);
        } catch (IllegalArgumentException ofNewerServer) {
            sheet = RankingSheet.BLANK;
        }
    }
}

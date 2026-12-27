package com.storynpcs.editor.npc;

import com.storynpcs.domain.level.LevelRange;
import com.storynpcs.domain.level.LevelSource;
import com.storynpcs.domain.level.NpcLevel;
import com.storynpcs.domain.level.NpcRank;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.domain.npc.NpcInventory.DropEntry;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.form.FormField.FormException;
import com.storynpcs.editor.form.FormText;
import com.storynpcs.editor.form.RowBuilder;

import java.util.List;

/** The level of an NPC, and the levels at which it drops something. */
final class LevelRows extends RowBuilder {

    private final NpcDefinition npc;

    LevelRows(NpcForm form) {
        super(form);
        this.npc = form.npc();
    }

    List<FormField> level() {
        NpcLevel level = npc.getLevel();
        hinted(toggle("level.has", () -> level != null, on -> npc.setLevel(on ? new NpcLevel() : null)));
        if (level == null) return rows();
        hinted(choice("level.from", "level_from", LevelSource.values(), level::getFrom, level::setFrom));
        // A region without levels, and nobody near, leave these to decide.
        hinted(whole("level.min", 1, LevelRange.HIGHEST, level::getMin, level::setMin));
        hinted(whole("level.max", 1, LevelRange.HIGHEST, () -> level.getRange().max(), level::setMax));
        if (level.getFrom() == LevelSource.PLAYERS) {
            hinted(whole("level.above", -NpcLevel.MAX_ABOVE, NpcLevel.MAX_ABOVE,
                    level::getAbovePlayers, level::setAbovePlayers));
        }
        hinted(choice("level.rank", "level_rank", NpcRank.values(), level::getRank, level::setRank));
        hinted(whole("level.stats_for", 0, LevelRange.HIGHEST, level::getStatsFor, level::setStatsFor));
        return rows();
    }

    List<FormField> drops() {
        if (npc.getLevel() == null) return rows();
        List<DropEntry> drops = npc.getInventory().getDrops().stream()
                .filter(drop -> drop != null && drop.getItem() != null).toList();
        if (!drops.isEmpty()) hinted(header("level.header.drops"));
        for (int i = 0; i < drops.size(); i++) {
            DropEntry drop = drops.get(i);
            text("level.drop." + i, 16, () -> written(drop), value -> read(drop, value.trim()))
                    .label(FormText.literal(name(drop.getItem()))).whenEmpty(FormText.of("level.drop.empty"));
        }
        return rows();
    }

    /** "3 x iron ingot": this side of the editor does not know the names of the game. */
    private static String name(NpcItemStack item) {
        String path = item.itemId().getPath();
        String plain = path.substring(path.lastIndexOf('/') + 1).replace('_', ' ');
        return item.count() > 1 ? item.count() + " x " + plain : plain;
    }

    static String written(DropEntry drop) {
        int min = drop.getMinLevel();
        int max = drop.getMaxLevel();
        if (min == 0 && max == 0) return "";
        return min == max ? String.valueOf(min) : (min == 0 ? "" : min) + "-" + (max == 0 ? "" : max);
    }

    /** Such as 5, 5-10, 5- or -10. */
    static void read(DropEntry drop, String value) {
        if (!value.matches("|\\d{1,4}|\\d{1,4}\\s*-\\s*\\d{0,4}|-\\s*\\d{1,4}")) {
            throw new FormException(FormText.of("level.error.range"));
        }
        String[] ends = value.split("-", 2);
        int min = level(ends[0]);
        int max = ends.length == 1 ? min : level(ends[1]);
        if (max != 0 && min > max || Math.max(min, max) > LevelRange.HIGHEST) {
            throw new FormException(FormText.of("level.error.range"));
        }
        drop.setMinLevel(min);
        drop.setMaxLevel(max);
    }

    private static int level(String number) { return number.isBlank() ? 0 : Integer.parseInt(number.trim()); }
}

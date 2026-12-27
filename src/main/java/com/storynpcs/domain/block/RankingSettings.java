package com.storynpcs.domain.block;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.storynpcs.domain.ranking.RankingBy;
import com.storynpcs.domain.ranking.RankingPeriod;
import com.storynpcs.domain.ranking.ScoreFormat;

/** What a ranking board shows, and how. */
public class RankingSettings extends BlockSettings {

    public static final int MAX_LINES = 10;
    public static final int TITLE_COLOR = 0xFFD75E;

    /** Width and height of the board in blocks. */
    public enum Size {
        SMALL(1), LARGE(3), HUGE(5);

        private final int blocks;

        Size(int blocks) { this.blocks = blocks; }

        public int blocks() { return blocks; }
    }

    @JsonProperty
    private RankingBy by = RankingBy.QUESTS;
    /** An NPC, a faction or an objective, as {@link RankingBy#target()} says. */
    @JsonProperty
    private String target = "";
    @JsonProperty
    private RankingPeriod period = RankingPeriod.ALL_TIME;
    /** Only for scores: less is better, such as for the time of a race. */
    @JsonProperty
    private boolean lowestFirst;
    /** Only for scores. */
    @JsonProperty
    private ScoreFormat format = ScoreFormat.NUMBER;
    /** Blank for one that fits what is ranked. */
    @JsonProperty
    private String title = "";
    @JsonProperty
    private int titleColor = TITLE_COLOR;
    @JsonProperty
    private int lines = 5;
    @JsonProperty
    private Size size = Size.SMALL;
    /** Whether the text can be read in the dark. */
    @JsonProperty
    private boolean lit = true;

    public RankingBy getBy() { return by; }
    public void setBy(RankingBy by) { this.by = by == null ? RankingBy.QUESTS : by; }

    public String getTarget() { return target; }
    public void setTarget(String target) { this.target = text("the target", target, MAX_MESSAGE); }

    public RankingPeriod getPeriod() { return period; }
    public void setPeriod(RankingPeriod period) { this.period = period == null ? RankingPeriod.ALL_TIME : period; }

    public boolean isLowestFirst() { return lowestFirst; }
    public void setLowestFirst(boolean lowestFirst) { this.lowestFirst = lowestFirst; }

    public ScoreFormat getFormat() { return format; }
    public void setFormat(ScoreFormat format) { this.format = format == null ? ScoreFormat.NUMBER : format; }

    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = text("the title", title, MAX_NAME); }

    public int getTitleColor() { return titleColor; }
    public void setTitleColor(int titleColor) { this.titleColor = titleColor & 0xFFFFFF; }

    public int getLines() { return lines; }
    public void setLines(int lines) { this.lines = within("the lines", lines, 1, MAX_LINES); }

    public Size getSize() { return size; }
    public void setSize(Size size) { this.size = size == null ? Size.SMALL : size; }

    public boolean isLit() { return lit; }
    public void setLit(boolean lit) { this.lit = lit; }

    /** Whether something has to be chosen before the board can show anybody. */
    @JsonIgnore
    public boolean isIncomplete() { return by.needsTarget() && target.isBlank(); }

    /** For the lowest score there is no "this week": nobody gets a time by adding to it. */
    @JsonIgnore
    public RankingPeriod periodInEffect() { return isLowestFirstInEffect() ? RankingPeriod.ALL_TIME : period; }

    @JsonIgnore
    public boolean isLowestFirstInEffect() { return by == RankingBy.SCORE && lowestFirst; }

    @JsonIgnore
    public ScoreFormat formatInEffect() { return by == RankingBy.SCORE ? format : ScoreFormat.NUMBER; }
}

package com.storynpcs.lite.board;

import com.storynpcs.StoryNpcs;
import com.storynpcs.domain.block.BoardSettings;
import com.storynpcs.domain.block.RankingSettings;
import com.storynpcs.domain.board.QuestBoard;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.ranking.RankingSheet;
import com.storynpcs.lite.Texts;
import com.storynpcs.runtime.ranking.RankingText;
import io.papermc.paper.adventure.PaperAdventure;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.TextDisplay;
import org.bukkit.map.MinecraftFont;
import org.bukkit.util.Transformation;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What stands in the world for one board: planks and texts as displays, and something to click. None
 * of it is saved, the list of {@link Boards} makes it again. Seen from the front, x runs to the right
 * and z towards the reader, with the middle of the lowest block's floor at 0.
 */
final class BoardFigure {
    /** For owners who look for it with a selector. */
    private static final String TAG = "storynpcs_board";
    private static final float PIXEL = 1 / 16F;
    /** How large a pixel of the font is in a display. */
    private static final float FONT_PIXEL = 1 / 40F;
    private static final float APART = 0.004F;

    /** In pixels of the font, the same as on the boards of the mod. */
    private static final int LINE = 10;
    private static final float TITLE_SIZE = 1.25F;
    private static final int GAP = 3;
    private static final float SMALLEST_ROW = 0.5F;
    private static final int SPACE = 4;
    private static final int QUIET_COLOR = 0xA89F90;
    private static final Color NOTHING = Color.fromARGB(0);
    private static final int INK = 0x3A2F22;
    /** The notes on a quest board: middle, lower edge, width and height, in pixels of a block, and the paper. */
    private static final float[][] NOTES = {{-4.6F, 6.6F, 4.2F, 4.4F}, {0.3F, 5.9F, 3.8F, 5.1F}, {4.8F, 6.9F, 4, 4.1F},
            {-3.9F, 2.2F, 4.6F, 3.5F}, {1.4F, 1.9F, 4, 3.3F}, {5.2F, 2.4F, 3.4F, 3.7F}};
    private static final int[] PAPERS = {0xFFF3E9CF, 0xFFEADCB6, 0xFFF7F0DD, 0xFFE8D7A9, 0xFFF3E9CF, 0xFFEFE2C0};

    private final Board board;
    /** The numbers of the ranking that it was made from. */
    private final int version;
    private final RankingSheet sheet;
    /** Of a quest board. */
    private final String name;
    private final List<Entity> parts = new ArrayList<>();

    private BoardFigure(Board board, RankingSheet sheet, int version, String name) {
        this.board = board;
        this.sheet = sheet;
        this.version = version;
        this.name = name;
    }

    static BoardFigure build(StoryNpcs mod, ServerLevel level, Board board) {
        boolean ranks = board.settings() instanceof RankingSettings;
        BoardFigure figure = new BoardFigure(board, ranks ? sheet(mod, level, board) : null, ranks ? mod.getRankings().version() : 0, ranks ? "" : name(mod, board));
        figure.build(level);
        return figure;
    }

    private static RankingSheet sheet(StoryNpcs mod, ServerLevel level, Board board) {
        return mod.getRankings().sheet(level.getServer(), (RankingSettings) board.settings());
    }

    private static String name(StoryNpcs mod, Board board) {
        return NamespacedId.parse(((BoardSettings) board.settings()).getBoard()).flatMap(mod.getRegistry()::getBoard)
                .map(QuestBoard::getName).orElse("");
    }

    /** Whether it is all there and shows what is true now. */
    boolean isCurrent(StoryNpcs mod, ServerLevel level, Board now) {
        if (now != board || parts.stream().anyMatch(part -> !part.isValid())) return false;
        if (sheet == null) return name(mod, board).equals(name);
        // What was missing can be there now without a new number, such as after a reload.
        return sheet.state() == RankingSheet.State.READY && mod.getRankings().version() == version
                || sheet(mod, level, board).equals(sheet);
    }

    List<UUID> clickable() {
        return parts.stream().filter(Interaction.class::isInstance).map(Entity::getUniqueId).toList();
    }

    void remove() { parts.forEach(Entity::remove); }

    // ---- building ----

    private void build(ServerLevel level) {
        int size = board.size();
        float height = size - 2 * PIXEL;
        float bottom = board.standing() ? 2 * PIXEL : PIXEL;
        float back = board.standing() ? -PIXEL : -0.5F;
        float front = back + 2 * PIXEL;
        float frame = size > 1 ? 2 * PIXEL : PIXEL;

        box(level, Material.SPRUCE_PLANKS, -size / 2F, bottom, back + APART, size, height, 2 * PIXEL - APART);
        box(level, sheet == null ? Material.STRIPPED_OAK_WOOD : Material.DARK_OAK_PLANKS, -size / 2F + frame, bottom + frame,
                front - PIXEL, size - 2 * frame, height - 2 * frame, PIXEL + APART);
        if (board.standing()) {
            for (float leg : new float[]{-size / 2F + PIXEL, size / 2F - 3 * PIXEL}) {
                box(level, Material.SPRUCE_PLANKS, leg, 0, back + APART, 2 * PIXEL, 2 * PIXEL, 2 * PIXEL - 2 * APART);
            }
        }
        float paper = front + 2 * APART;
        if (sheet != null) write(level, bottom + height - frame, paper, size - 2 * frame, height - 2 * frame);
        else pin(level, bottom, paper);

        Direction side = board.facing().getClockWise();
        for (int column = -(size / 2); column <= size / 2; column++) {
            BlockPos at = new BlockPos(board.pos().getX(), board.floor(), board.pos().getZ()).relative(side, column);
            parts.add(level.getWorld().spawn(new Location(level.getWorld(), at.getX() + 0.5, at.getY(), at.getZ() + 0.5),
                    Interaction.class, click -> {
                        click.setInteractionWidth(1);
                        click.setInteractionHeight(size);
                        click.setResponsive(true);
                        temporary(click);
                    }));
        }
    }

    private static void temporary(Entity part) {
        part.setPersistent(false);
        part.addScoreboardTag(TAG);
    }

    private <D extends Display> void place(ServerLevel level, Class<D> kind, float x, float y, float z, Vector3f scale,
                                           java.util.function.Consumer<D> looks) {
        // In the block of the board itself, whose light it then has.
        Location at = new Location(level.getWorld(), board.pos().getX() + 0.5, board.pos().getY(), board.pos().getZ() + 0.5,
                board.facing().toYRot(), 0);
        float down = board.floor() - board.pos().getY();
        parts.add(level.getWorld().spawn(at, kind, part -> {
            part.setTransformation(new Transformation(new Vector3f(x, down + y, z), new Quaternionf(), scale, new Quaternionf()));
            looks.accept(part);
            temporary(part);
        }));
    }

    private void box(ServerLevel level, Material wood, float x, float y, float z, float width, float height, float depth) {
        place(level, BlockDisplay.class, x, y, z, new Vector3f(width, height, depth), part -> part.setBlock(wood.createBlockData()));
    }

    /** @param y the lower edge of its last line */
    private void text(ServerLevel level, Component text, float y, float z, float scale, TextDisplay.TextAlignment alignment, boolean lit) {
        // The font leaves one pixel free below the last line, and a display puts that above the ground.
        place(level, TextDisplay.class, 0, y, z, new Vector3f(scale, scale, scale), part -> {
            part.text(text);
            part.setLineWidth(10_000);
            part.setBackgroundColor(NOTHING);
            part.setAlignment(alignment);
            if (lit) part.setBrightness(new Display.Brightness(15, 15));
        });
    }

    // ---- a ranking board ----

    /** From the upper edge of the room, around its middle. */
    private void write(ServerLevel level, float top, float z, float width, float height) {
        RankingSettings settings = (RankingSettings) board.settings();
        MutableComponent title = RankingText.title(settings.getTitle(), sheet.by(), sheet.target()).withColor(settings.getTitleColor());
        MutableComponent period = RankingText.period(sheet.period());
        float tall = 2 * GAP + LINE * TITLE_SIZE + (period == null ? 0 : LINE) + GAP + settings.getLines() * LINE;
        float pixel = height / tall;
        float room = width / pixel - 2 * GAP;
        float scale = pixel / FONT_PIXEL;

        Component head = written(title);
        float titleSize = Math.min(TITLE_SIZE, room / width(plain(title)));
        float y = top - pixel * (GAP + LINE * TITLE_SIZE);
        text(level, head, y + pixel * (TITLE_SIZE - titleSize) * LINE / 2, z, scale * titleSize, TextDisplay.TextAlignment.CENTER, settings.isLit());
        if (period != null) {
            y -= pixel * LINE;
            text(level, written(period).color(TextColor.color(QUIET_COLOR)), y, z, scale, TextDisplay.TextAlignment.CENTER, settings.isLit());
        }
        y -= pixel * GAP;
        if (sheet.lines().isEmpty()) {
            MutableComponent instead = RankingText.instead(sheet.state());
            float size = Math.min(1, room / width(plain(instead)));
            text(level, written(instead).color(TextColor.color(QUIET_COLOR)), y - pixel * LINE, z, scale * size,
                    TextDisplay.TextAlignment.CENTER, settings.isLit());
            return;
        }
        // Names are what a board is for, so all rows get smaller before one of them is cut.
        float widest = 0;
        for (RankingSheet.Line line : sheet.lines()) widest = Math.max(widest, width(name(line)) + 2 * GAP + width(line.value()));
        float size = Math.clamp(room / widest, SMALLEST_ROW, 1);
        // A display is as wide as its widest line, so a line of spaces puts both columns at the edges.
        String edge = " ".repeat((int) (room / size / SPACE));
        TextComponent.Builder names = Component.text().content(edge);
        TextComponent.Builder values = Component.text().content(edge);
        for (RankingSheet.Line line : sheet.lines()) {
            TextColor color = TextColor.color(RankingText.color(line.place()));
            names.appendNewline().append(Component.text(cut(name(line), room / size - 2 * GAP - width(line.value())), color));
            values.appendNewline().append(Component.text(line.value(), TextColor.color(0xFFFFFF)));
        }
        float below = y - pixel * size * LINE * sheet.lines().size();
        text(level, names.build(), below, z, scale * size, TextDisplay.TextAlignment.LEFT, settings.isLit());
        text(level, values.build(), below, z, scale * size, TextDisplay.TextAlignment.RIGHT, settings.isLit());
    }

    private static String name(RankingSheet.Line line) { return line.place() + ". " + line.name(); }

    private static Component written(net.minecraft.network.chat.Component text) { return PaperAdventure.asAdventure(Texts.written(text)); }

    private static String plain(net.minecraft.network.chat.Component text) { return Texts.written(text).getString(); }

    /** In pixels of the font, with one between the letters. */
    static int width(String text) {
        int width = 0;
        for (char letter : text.toCharArray()) {
            var known = MinecraftFont.Font.getChar(letter);
            width += letter == ' ' ? SPACE : known == null ? 6 : known.getWidth() + 1;
        }
        return Math.max(1, width);
    }

    static String cut(String text, float room) {
        if (width(text) <= room) return text;
        String shorter = text;
        while (!shorter.isEmpty() && width(shorter + "...") > room) shorter = shorter.substring(0, shorter.length() - 1);
        return shorter + "...";
    }

    // ---- a quest board ----

    /** Notes with something scribbled on them, and the name of the board above. */
    private void pin(ServerLevel level, float bottom, float z) {
        for (int i = 0; i < NOTES.length; i++) {
            float[] note = NOTES[i];
            Color paper = Color.fromARGB(PAPERS[i]);
            boolean isMarked = i == 1;
            // The background of a text is one pixel larger than the text on each side.
            String scribble = isMarked ? "!" : "\u2261";
            float wide = (width(scribble) + 1) * FONT_PIXEL;
            float tall = LINE * FONT_PIXEL;
            Vector3f scale = new Vector3f(note[2] * PIXEL / wide, note[3] * PIXEL / tall, 1);
            float apart = i * APART / 4;
            place(level, TextDisplay.class, note[0] * PIXEL, bottom + note[1] * PIXEL, z + apart, scale, part -> {
                part.text(Component.text(scribble, TextColor.color(isMarked ? 0xB3261E : INK)));
                part.setBackgroundColor(paper);
            });
        }
        if (name.isBlank()) return;
        float size = Math.min(0.42F, (1 - 2 * PIXEL) / (width(name) * FONT_PIXEL));
        text(level, Component.text(name, TextColor.color(INK)), bottom + 11.2F * PIXEL, z, size, TextDisplay.TextAlignment.CENTER, false);
    }
}

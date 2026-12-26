package com.storynpcs.client.gui;

import com.storynpcs.block.BenchMenu;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.network.ClientboundBenchRecipesPayload;
import com.storynpcs.network.ClientboundBenchRecipesPayload.Entry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The carpentry bench, with what can be made on it beside it. A click on a
 * recipe lays it out; pointing at one shows its ingredients in the grid.
 */
public class BenchScreen extends AbstractContainerScreen<BenchMenu> {

    private static final int BENCH_W = 176;
    private static final int LIST_W = 112;
    private static final int GAP = 4;
    private static final int ROW = 18;
    private static final int SEARCH_H = 14;
    private static final int SLOT_BG = 0xFF10131A;
    /** Over an ingredient that is shown but not there. */
    private static final int GHOST = 0x90262B36;

    /** One recipe with its place in the menu's list. */
    private record Row(int index, Entry recipe) {}

    private final ScrollState scroll = new ScrollState();
    private List<Entry> recipes = List.of();
    private List<Row> shown = List.of();
    private String search = "";
    private EditBox searchBox;
    /** The recipe that was clicked last; its missing ingredients stay visible. */
    private int laidOut = -1;

    public BenchScreen(BenchMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, BENCH_W, BenchMenu.INVENTORY_Y + 82);
        titleLabelX = BenchMenu.INVENTORY_X;
        titleLabelY = 6;
        inventoryLabelY = BenchMenu.INVENTORY_Y - 11;
    }

    public void show(ClientboundBenchRecipesPayload payload) {
        if (payload.containerId() != menu.containerId) return;
        recipes = payload.recipes();
        rebuildWidgets();
    }

    @Override
    protected void init() {
        super.init();
        if (recipes.isEmpty()) {
            searchBox = null;
            return;
        }
        // Bench and list together are in the middle of the screen.
        leftPos = Math.max(LIST_W + GAP, (width - BENCH_W + LIST_W + GAP) / 2);
        searchBox = new EditBox(font, listX() + 4, topPos + 4, LIST_W - 8, SEARCH_H,
                Component.translatable("gui.storynpcs.npc_form.picker.search"));
        searchBox.setHint(Component.translatable("gui.storynpcs.npc_form.picker.search").withColor(UiTheme.TEXT_MUTED));
        searchBox.setMaxLength(64);
        searchBox.setValue(search);
        searchBox.setResponder(text -> {
            search = text;
            filter();
        });
        addRenderableWidget(searchBox);
        filter();
    }

    private void filter() {
        String wanted = search.trim().toLowerCase(Locale.ROOT);
        List<Row> found = new ArrayList<>();
        for (int i = 0; i < recipes.size(); i++) {
            Entry recipe = recipes.get(i);
            // A recipe that names an item this server does not have cannot be made.
            if (!recipe.output().isEmpty() && name(recipe).getString().toLowerCase(Locale.ROOT).contains(wanted)) {
                found.add(new Row(i, recipe));
            }
        }
        shown = found;
        scroll.setViewportSize(rowsInView());
        scroll.setContentSize(shown.size());
    }

    private static Component name(Entry recipe) {
        return recipe.name().isBlank() ? recipe.output().getHoverName() : Component.literal(recipe.name());
    }

    private int listX() { return leftPos - GAP - LIST_W; }
    private int rowsY() { return topPos + SEARCH_H + 8; }
    private int rowsInView() { return (imageHeight - SEARCH_H - 12) / ROW; }

    @Nullable
    private Row rowAt(double mouseX, double mouseY) {
        if (mouseX < listX() + 4 || mouseX >= listX() + LIST_W - 4 || mouseY < rowsY()) return null;
        int at = (int) (mouseY - rowsY()) / ROW;
        return at < rowsInView() && scroll.offset() + at < shown.size() ? shown.get(scroll.offset() + at) : null;
    }

    // ---- drawing ----

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        Row pointedAt = rowAt(mouseX, mouseY);
        if (pointedAt != null) graphics.setTooltipForNextFrame(font, pointedAt.recipe.output(), mouseX, mouseY);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        panel(graphics, leftPos, imageWidth);
        for (Slot slot : menu.slots) {
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            graphics.fill(x - 1, y - 1, x + 17, y + 17, UiTheme.BORDER);
            graphics.fill(x, y, x + 16, y + 16, SLOT_BG);
        }
        graphics.text(font, "→", leftPos + BenchMenu.RESULT_X - 24, topPos + BenchMenu.RESULT_Y + 4,
                UiTheme.TEXT_MUTED);
        Row pointedAt = rowAt(mouseX, mouseY);
        if (pointedAt != null) drawIngredients(graphics, pointedAt.recipe);
        else if (laidOut >= 0 && laidOut < recipes.size()) drawIngredients(graphics, recipes.get(laidOut));
        if (!recipes.isEmpty()) drawList(graphics, pointedAt);
    }

    private void panel(GuiGraphicsExtractor graphics, int x, int width) {
        graphics.fill(x, topPos, x + width, topPos + imageHeight, UiTheme.SURFACE_BG);
        graphics.outline(x, topPos, width, imageHeight, UiTheme.BORDER);
    }

    private void drawIngredients(GuiGraphicsExtractor graphics, Entry recipe) {
        for (int i = 0; i < recipe.grid().size(); i++) {
            ItemStack wanted = recipe.grid().get(i);
            int place = i / recipe.width() * BenchMenu.SIZE + i % recipe.width();
            Slot slot = menu.slots.get(1 + place);
            if (wanted.isEmpty() || slot.hasItem()) continue;
            int x = leftPos + slot.x;
            int y = topPos + slot.y;
            graphics.fakeItem(wanted, x, y);
            graphics.fill(x, y, x + 16, y + 16, GHOST);
        }
    }

    private void drawList(GuiGraphicsExtractor graphics, @Nullable Row pointedAt) {
        panel(graphics, listX(), LIST_W);
        int x = listX() + 4;
        for (int i = 0; i < rowsInView() && scroll.offset() + i < shown.size(); i++) {
            Row row = shown.get(scroll.offset() + i);
            int y = rowsY() + i * ROW;
            if (row.index == laidOut) graphics.fill(x, y, x + LIST_W - 8, y + ROW, UiTheme.ROW_SELECTED);
            else if (row == pointedAt) graphics.fill(x, y, x + LIST_W - 8, y + ROW, UiTheme.ROW_HOVER);
            graphics.fakeItem(row.recipe.output(), x + 1, y + 1);
            graphics.itemDecorations(font, row.recipe.output(), x + 1, y + 1);
            String name = name(row.recipe).getString();
            int room = LIST_W - 34;
            if (font.width(name) > room) name = font.plainSubstrByWidth(name, room - font.width("…")) + "…";
            graphics.text(font, name, x + 21, y + 5, canMake(row.recipe) ? UiTheme.TEXT : UiTheme.TEXT_DISABLED);
        }
        if (shown.isEmpty()) {
            graphics.text(font, Component.translatable("gui.storynpcs.bench.nothing"), x + 2,
                    rowsY() + 4, UiTheme.TEXT_MUTED);
        }
        if (scroll.scrollable()) {
            int height = rowsInView() * ROW;
            int thumb = Math.max(8, height * scroll.viewportSize() / scroll.contentSize());
            int y = rowsY() + (height - thumb) * scroll.offset() / scroll.maxOffset();
            graphics.fill(listX() + LIST_W - 4, y, listX() + LIST_W - 2, y + thumb, UiTheme.CONTROL_BORDER);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.text(font, title, titleLabelX, titleLabelY, UiTheme.TEXT, false);
        graphics.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, UiTheme.TEXT_MUTED, false);
    }

    /** Whether the player has every ingredient, on the bench or in the inventory. The server has the last word. */
    private boolean canMake(Entry recipe) {
        int[] free = new int[menu.slots.size()];
        for (int i = 1; i < free.length; i++) free[i] = menu.slots.get(i).getItem().getCount();
        for (ItemStack wanted : recipe.grid()) {
            if (wanted.isEmpty()) continue;
            int from = 1;
            while (from < free.length && (free[from] == 0 || !isLike(menu.slots.get(from).getItem(), wanted))) from++;
            if (from == free.length) return false;
            free[from]--;
        }
        return true;
    }

    /** The item with at least the name, enchantments and so on that the recipe asks for. */
    private static boolean isLike(ItemStack stack, ItemStack wanted) {
        return ItemStack.isSameItem(stack, wanted) && wanted.getComponentsPatch().entrySet().stream()
                .allMatch(entry -> entry.getValue().isEmpty()
                        || entry.getValue().get().equals(stack.get(entry.getKey())));
    }

    // ---- input ----

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        Row row = button == 0 ? rowAt(mouseX, mouseY) : null;
        if (row != null) {
            laidOut = row.index;
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, row.index * 2 + (event.hasShiftDown() ? 1 : 0));
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    /** What is dropped onto the list is not thrown out of the window. */
    @Override
    protected boolean hasClickedOutside(double mouseX, double mouseY, int left, int top) {
        boolean onList = !recipes.isEmpty() && mouseX >= listX() && mouseX < listX() + LIST_W
                && mouseY >= topPos && mouseY < topPos + imageHeight;
        return !onList && super.hasClickedOutside(mouseX, mouseY, left, top);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return mouseX >= listX() && mouseX < listX() + LIST_W && scroll.wheel(scrollY)
                || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** The key that closes the inventory is also a letter to search for. */
    @Override
    public boolean keyPressed(KeyEvent event) {
        int keyCode = event.key();
        if (searchBox != null && searchBox.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE) {
            return searchBox.keyPressed(event) || searchBox.canConsumeInput()
                    || super.keyPressed(event);
        }
        return super.keyPressed(event);
    }
}

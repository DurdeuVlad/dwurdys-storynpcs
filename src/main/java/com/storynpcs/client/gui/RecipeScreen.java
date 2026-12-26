package com.storynpcs.client.gui;

import com.storynpcs.client.ui.UiCompat;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.editor.form.FormField;
import com.storynpcs.editor.world.RecipeForm;
import com.storynpcs.editor.world.RecipeForm.Ingredient;
import com.storynpcs.editor.world.WorldEditSession;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * A recipe, laid out as on a crafting table: take an item out of the own
 * inventory or out of the list of all items, and click where it goes. Nothing
 * is taken away from the player.
 */
final class RecipeScreen extends WorldFormScreen {

    private static final int CELL = 18;
    private static final int COLUMNS = 9;
    private static final int INVENTORY_ROWS = 4;
    private static final int NOWHERE = -2;

    private final RecipeForm form;
    private final Map<Ingredient, ItemStack> icons = new HashMap<>();
    /** What hangs on the mouse, to be put into as many places as wanted. */
    private Ingredient held = Ingredient.NONE;

    RecipeScreen(WorldEditSession session, WorldScreen parent) {
        super(session, "", parent);
        this.form = (RecipeForm) session.form();
    }

    @Override
    public Component getTitle() {
        Ingredient output = form.at(RecipeForm.OUTPUT);
        return form.title().isEmpty() && !output.isEmpty() ? icon(output).getHoverName() : super.getTitle();
    }

    // ---- layout ----

    @Override
    protected int formBottom() { return inventoryY() - UiTheme.PAD_S; }

    private int inventoryX() { return contentLeft() + SIDEBAR_W + UiTheme.PAD_M; }

    private int inventoryY() { return contentBottom() - INVENTORY_ROWS * CELL; }

    private int outputX() { return contentLeft() + (form.width() * CELL - CELL) / 2; }

    private int outputY() { return contentTop() + form.width() * CELL + CELL - UiTheme.PAD_S; }

    @Override
    protected void initContent() {
        super.initContent();
        addRenderableWidget(FlatButton.of(Component.translatable("gui.storynpcs.world.recipe.all_items"),
                inventoryX() + COLUMNS * CELL + UiTheme.PAD_M, inventoryY(),
                contentRight() - inventoryX() - COLUMNS * CELL - UiTheme.PAD_M, () -> chooseFor(NOWHERE)));
    }

    /** Lets the author pick any item, for one place or to hang on the mouse. */
    private void chooseFor(int place) {
        minecraft.setScreen(new PickerScreen(Component.translatable("gui.storynpcs.world.recipe.all_items"), this,
                PickLists.entries(FormField.Source.ITEM, catalog()), "", false, false, false, id -> {
            Ingredient item = new Ingredient(id, "");
            if (place == NOWHERE) held = item;
            else put(place, item);
        }));
    }

    // ---- input ----

    private void put(int place, Ingredient item) {
        form.put(place, item);
        valueChanged(false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int place = placeAt(mouseX, mouseY);
        int slot = slotAt(mouseX, mouseY);
        if (button != 0 && button != 1 || place == NOWHERE && slot < 0) return super.mouseClicked(mouseX, mouseY, button);
        setFocused(null);
        if (slot >= 0) {
            take(minecraft.player.getInventory().getItem(slot));
        } else if (button == 1) {
            put(place, Ingredient.NONE);
        } else if (!held.isEmpty()) {
            put(place, held);
        } else if (!form.at(place).isEmpty()) {
            held = form.at(place);
            put(place, Ingredient.NONE);
        } else {
            chooseFor(place);
        }
        return true;
    }

    /** Takes an item instead of what hangs on the mouse; the same item again or an empty slot puts it back. */
    private void take(ItemStack stack) {
        if (stack.isEmpty()) {
            held = Ingredient.NONE;
            return;
        }
        String data = HeldItem.data(stack).orElse(null);
        if (data == null) {
            echo(Component.translatable("gui.storynpcs.npc_equipment.details_lost").withStyle(UiCompat.color(UiTheme.WARNING)), 4000);
        }
        Ingredient taken = new Ingredient(
                NamespacedId.of(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()).toString(), data);
        held = taken.equals(held) ? Ingredient.NONE : taken;
    }

    /** Puts back what hangs on the mouse first; only then does Escape close. */
    @Override
    public void onClose() {
        if (!held.isEmpty()) held = Ingredient.NONE;
        else super.onClose();
    }

    private int placeAt(double mouseX, double mouseY) {
        if (inCell(mouseX, mouseY, outputX(), outputY())) return RecipeForm.OUTPUT;
        int column = (int) Math.floor((mouseX - contentLeft()) / CELL);
        int row = (int) Math.floor((mouseY - contentTop()) / CELL);
        return column >= 0 && row >= 0 && column < form.width() && row < form.width()
                ? row * form.width() + column : NOWHERE;
    }

    /** The slot of the player's inventory, drawn as Minecraft does: the hotbar at the bottom. */
    private int slotAt(double mouseX, double mouseY) {
        int column = (int) Math.floor((mouseX - inventoryX()) / CELL);
        int row = (int) Math.floor((mouseY - inventoryY()) / CELL);
        if (column < 0 || column >= COLUMNS || row < 0 || row >= INVENTORY_ROWS) return -1;
        return row == INVENTORY_ROWS - 1 ? column : (row + 1) * COLUMNS + column;
    }

    private static boolean inCell(double mouseX, double mouseY, int x, int y) {
        return mouseX >= x && mouseX < x + CELL && mouseY >= y && mouseY < y + CELL;
    }

    // ---- drawing ----

    private ItemStack icon(Ingredient item) {
        return item.isEmpty() ? ItemStack.EMPTY
                : icons.computeIfAbsent(item, one -> ItemStacks.icon(one.itemId(), 1, one.data()));
    }

    @Override
    protected void renderSidebar(GuiGraphics graphics, int mouseX, int mouseY) {
        for (int place = 0; place < form.width() * form.width(); place++) {
            cell(graphics, contentLeft() + place % form.width() * CELL, contentTop() + place / form.width() * CELL,
                    icon(form.at(place)), 1, mouseX, mouseY);
        }
        graphics.drawCenteredString(this.font, "↓", outputX() + CELL / 2, outputY() - this.font.lineHeight - 2,
                UiTheme.TEXT_MUTED);
        cell(graphics, outputX(), outputY(), icon(form.at(RecipeForm.OUTPUT)), form.definition().getOutputCount(),
                mouseX, mouseY);
        for (int i = 0; i < INVENTORY_ROWS * COLUMNS; i++) {
            int x = inventoryX() + i % COLUMNS * CELL;
            int y = inventoryY() + i / COLUMNS * CELL;
            ItemStack stack = minecraft.player.getInventory().getItem(slotAt(x + 1, y + 1));
            cell(graphics, x, y, stack, 1, mouseX, mouseY);
        }
        int textX = inventoryX() + COLUMNS * CELL + UiTheme.PAD_M;
        int y = inventoryY() + UiTheme.BUTTON_H + UiTheme.PAD_S;
        for (var line : this.font.split(Component.translatable("gui.storynpcs.world.recipe.how"),
                contentRight() - textX)) {
            if (y + this.font.lineHeight > contentBottom()) break;
            graphics.drawString(this.font, line, textX, y, UiTheme.TEXT_MUTED);
            y += this.font.lineHeight;
        }
        if (!held.isEmpty()) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 250);
            graphics.renderItem(icon(held), mouseX - 8, mouseY - 8);
            graphics.pose().popPose();
        }
    }

    private void cell(GuiGraphics graphics, int x, int y, ItemStack stack, int count, int mouseX, int mouseY) {
        graphics.fill(x, y, x + CELL, y + CELL, UiTheme.BORDER);
        graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, UiTheme.FIELD_BG);
        if (!stack.isEmpty()) {
            graphics.renderItem(stack, x + 1, y + 1);
            graphics.renderItemDecorations(this.font, stack, x + 1, y + 1, count > 1 ? String.valueOf(count) : "");
        }
        if (inCell(mouseX, mouseY, x, y)) {
            graphics.fill(x + 1, y + 1, x + CELL - 1, y + CELL - 1, UiTheme.ROW_HOVER);
            if (!stack.isEmpty() && held.isEmpty()) {
                setTooltipForNextRenderPass(getTooltipFromItem(minecraft, stack).stream()
                        .map(Component::getVisualOrderText).toList());
            }
        }
    }
}

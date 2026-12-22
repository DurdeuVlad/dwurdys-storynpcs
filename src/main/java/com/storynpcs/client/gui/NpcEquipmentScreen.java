package com.storynpcs.client.gui;

import static com.storynpcs.client.ui.UiText.tr;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcDefinitionSerde;
import com.storynpcs.domain.npc.NpcInventory.ItemSlot;
import com.storynpcs.domain.npc.NpcItemStack;
import com.storynpcs.editor.NpcEquipmentScreenModel;
import com.storynpcs.editor.NpcEquipmentScreenModel.Slot;
import com.storynpcs.editor.PayloadBoundRequestId;
import com.storynpcs.network.ServerboundNpcSavePayload;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Equipment and drops of an NPC. Pick a slot, then click an item in your own
 * inventory to copy it there (nothing is taken from you), or type an item id.
 * Right-clicking a slot empties it.
 */
public class NpcEquipmentScreen extends UiScreen {

    private static final int CELL = 18;
    private static final int LABEL_H = 10;
    private static final int INVENTORY_W = 9 * CELL;

    private final NpcEquipmentScreenModel model;
    private long expectedRevision;
    private final PayloadBoundRequestId saveRequestId = new PayloadBoundRequestId();

    private record Cell(int x, int y, Slot slot, int inventoryIndex) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + CELL && my >= y && my < y + CELL;
        }
    }

    private final List<Cell> cells = new ArrayList<>();
    /** Resolved icons; decoding components every frame would be wasteful. */
    private final Map<NpcItemStack, ItemStack> icons = new HashMap<>();

    /** Fields whose text is not usable yet; saving waits for them. */
    private final java.util.Set<EditBox> rejected = new java.util.HashSet<>();
    private EditBox itemField;
    private EditBox countField;
    private EditBox chanceField;
    /** Set while the fields are filled from the model, so that is not taken for typing. */
    private boolean syncing;
    private int equipmentY, dropsY, fieldsY, inventoryX, inventoryY;

    public NpcEquipmentScreen(NpcDefinition npc, long expectedRevision) {
        super(Component.translatableEscape("gui.storynpcs.npc_equipment.title",
                npc.getId() != null ? npc.getId().toString() : "?"));
        this.model = new NpcEquipmentScreenModel(npc);
        this.expectedRevision = Math.max(0L, expectedRevision);
    }

    public void onSaveResult(UUID requestId, boolean success, String message, long revision) {
        if (!saveRequestId.matchesCurrent(requestId)) return;
        echo(Component.literal(message).withColor(success ? UiTheme.TEXT : UiTheme.DANGER), 4000);
        expectedRevision = Math.max(0L, revision);
        saveRequestId.acknowledge(requestId);
    }

    @Override
    protected void initContent() {
        cells.clear();
        rejected.clear();
        int left = contentLeft();
        boolean wide = contentWidth() >= 2 * INVENTORY_W + UiTheme.PAD_L;

        // Stacked, the content just fits the smallest window (320x240).
        int gap = wide ? UiTheme.PAD_S : 1;

        equipmentY = contentTop();
        ItemSlot[] slots = ItemSlot.values();
        for (int i = 0; i < slots.length; i++) {
            cells.add(new Cell(left + i * CELL, equipmentY + LABEL_H, Slot.of(slots[i]), -1));
        }

        dropsY = equipmentY + LABEL_H + CELL + gap;
        // The loot button shares the drops header line, so both are one button high.
        int dropCells = dropsY + UiTheme.BUTTON_H + 1;
        for (int i = 0; i < NpcEquipmentScreenModel.DROP_SLOTS; i++) {
            cells.add(new Cell(left + i * CELL, dropCells, Slot.ofDrop(i), -1));
        }
        int dropLabelW = this.font.width(tr("gui.storynpcs.npc_equipment.drops")) + UiTheme.PAD_S;
        addRenderableWidget(cycleBtn(
                () -> tr("gui.storynpcs.npc_equipment.loot." + model.getLootMode().name().toLowerCase(java.util.Locale.ROOT)),
                left + dropLabelW, dropsY - 1, INVENTORY_W - dropLabelW, model::cycleLootMode));

        fieldsY = dropCells + CELL + gap;
        int fieldsW = wide ? INVENTORY_W : contentWidth();
        int small = 28;
        int itemW = fieldsW - 2 * (small + UiTheme.PAD_XS);
        itemField = box(left, itemW, 128, tr("gui.storynpcs.npc_equipment.item"));
        countField = box(left + itemW + UiTheme.PAD_XS, small, 2, tr("gui.storynpcs.npc_equipment.count"));
        chanceField = box(left + itemW + small + 2 * UiTheme.PAD_XS, small, 3, tr("gui.storynpcs.npc_equipment.chance"));
        itemField.setResponder(this::onItemTyped);
        countField.setResponder(text -> onNumberTyped(countField, model.setCount(text)));
        chanceField.setResponder(text -> onNumberTyped(chanceField, model.setChance(text)));

        inventoryX = wide ? contentRight() - INVENTORY_W : left;
        inventoryY = wide ? contentTop() : fieldsY + LABEL_H + UiTheme.BUTTON_H + gap;
        for (int i = 0; i < 36; i++) {
            // The hotbar (0-8) goes last, as in every vanilla inventory.
            int row = i < 9 ? 3 : i / 9 - 1;
            cells.add(new Cell(inventoryX + (i % 9) * CELL, inventoryY + LABEL_H + row * CELL, null, i));
        }

        addFooterAction(Component.translatable("gui.storynpcs.npc_equipment.save"), b -> save());
        addFooterAction(Component.translatable("gui.storynpcs.npc_equipment.back"), b ->
                minecraft.setScreen(new NpcEditorScreen(model.getNpc(), expectedRevision)));
        setStatus(Component.translatable("gui.storynpcs.npc_equipment.hint"));
        syncFields();
    }

    private EditBox box(int x, int w, int maxLength, String label) {
        EditBox box = new EditBox(this.font, x, fieldsY + LABEL_H, w, UiTheme.BUTTON_H, Component.literal(label));
        box.setMaxLength(maxLength);
        addRenderableWidget(box);
        return box;
    }

    private void save() {
        NpcDefinition npc = model.getNpc();
        if (npc.getId() == null) return;
        if (!rejected.isEmpty()) {
            echo(Component.translatable("gui.storynpcs.npc_equipment.fix_red").withColor(UiTheme.DANGER), 4000);
            return;
        }
        overrideStatus(Component.translatable("gui.storynpcs.npc_editor.saving").withColor(UiTheme.ACCENT));
        String json = NpcDefinitionSerde.toJson(npc);
        PacketDistributor.sendToServer(new ServerboundNpcSavePayload(
                npc.getId().toString(), json, expectedRevision, saveRequestId.forPayload(json)));
    }

    /** Shows the selected slot in the text fields. */
    private void syncFields() {
        syncing = true;
        NpcItemStack stack = model.selectedStack();
        boolean drop = model.getSelected().isDrop();
        itemField.setValue(stack != null ? stack.itemId().toString() : "");
        countField.setValue(stack != null ? String.valueOf(stack.count()) : "");
        chanceField.setValue(stack != null && drop ? String.valueOf(model.chance()) : "");
        for (EditBox box : List.of(itemField, countField, chanceField)) mark(box, true);
        syncing = false;
        updateEditable();
    }

    private void updateEditable() {
        boolean editable = model.getSelected().isDrop() && model.selectedStack() != null;
        countField.setEditable(editable);
        chanceField.setEditable(editable);
    }

    private void onItemTyped(String text) {
        if (syncing) return;
        String id = text.trim();
        ResourceLocation key = ResourceLocation.tryParse(id);
        boolean known = key != null && !id.isEmpty()
                && BuiltInRegistries.ITEM.getOptional(key).filter(item -> item != Items.AIR).isPresent();
        mark(itemField, known || id.isEmpty());
        if (id.isEmpty()) {
            model.clear(model.getSelected());
        } else if (known) {
            model.putItem(NamespacedId.of(key.toString()));
        } else {
            return;
        }
        syncing = true;
        NpcItemStack stack = model.selectedStack();
        countField.setValue(stack != null ? String.valueOf(stack.count()) : "");
        chanceField.setValue(stack != null && model.getSelected().isDrop() ? String.valueOf(model.chance()) : "");
        mark(countField, true);
        mark(chanceField, true);
        syncing = false;
        updateEditable();
    }

    private void onNumberTyped(EditBox box, boolean accepted) {
        if (!syncing) mark(box, accepted);
    }

    private void mark(EditBox box, boolean accepted) {
        box.setTextColor(accepted ? UiTheme.TEXT : UiTheme.DANGER);
        if (accepted) rejected.remove(box);
        else rejected.add(box);
    }

    /** The outlines vanilla draws in empty armour and shield slots. */
    private static ResourceLocation outline(Slot slot) {
        if (slot == null || slot.isDrop()) return null;
        return switch (slot.equipment()) {
            case HELMET -> InventoryMenu.EMPTY_ARMOR_SLOT_HELMET;
            case CHESTPLATE -> InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE;
            case LEGGINGS -> InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS;
            case BOOTS -> InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS;
            case RIGHT_HAND -> ResourceLocation.withDefaultNamespace("item/empty_slot_sword");
            case LEFT_HAND -> InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
            case PROJECTILE -> null;
        };
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        Cell cell = cellAt(mouseX, mouseY);
        if (cell != null && (button == 0 || button == 1)) {
            if (cell.slot() != null) {
                model.select(cell.slot());
                if (button == 1) model.clear(cell.slot());
            } else {
                ItemStack held = minecraft.player.getInventory().getItem(cell.inventoryIndex());
                if (held.isEmpty()) return true;
                model.put(describe(held));
            }
            setFocused(null);
            syncFields();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private Cell cellAt(double mouseX, double mouseY) {
        for (Cell cell : cells) if (cell.contains(mouseX, mouseY)) return cell;
        return null;
    }

    /** Copies a real stack, with its enchantments, dye and custom name. */
    private NpcItemStack describe(ItemStack stack) {
        String components = "";
        if (!stack.getComponentsPatch().isEmpty()) {
            var ops = minecraft.player.registryAccess().createSerializationContext(JsonOps.INSTANCE);
            components = DataComponentPatch.CODEC.encodeStart(ops, stack.getComponentsPatch())
                    .result().map(Object::toString).orElse("");
            if (components.isEmpty() || components.length() > NpcItemStack.MAX_COMPONENTS_LENGTH) {
                components = "";
                echo(Component.translatable("gui.storynpcs.npc_equipment.details_lost").withColor(UiTheme.WARNING), 4000);
            }
        }
        return NpcItemStack.of(NamespacedId.of(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString()),
                Math.min(stack.getCount(), NpcItemStack.MAX_COUNT), components);
    }

    private ItemStack icon(NpcItemStack authored) {
        return icons.computeIfAbsent(authored, key -> {
            ResourceLocation id = ResourceLocation.tryParse(key.itemId().toString());
            var item = id != null ? BuiltInRegistries.ITEM.getOptional(id).orElse(null) : null;
            if (item == null || item == Items.AIR) return new ItemStack(Items.BARRIER);
            ItemStack stack = new ItemStack(item, key.count());
            if (!key.components().isBlank()) {
                try {
                    var ops = minecraft.player.registryAccess().createSerializationContext(JsonOps.INSTANCE);
                    DataComponentPatch.CODEC.parse(ops, JsonParser.parseString(key.components()))
                            .result().ifPresent(stack::applyComponents);
                } catch (RuntimeException malformed) {
                    // The plain item is still the right picture; the server reports the payload.
                }
            }
            return stack;
        });
    }

    @Override
    protected void renderContent(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int left = contentLeft();
        text(g, left, equipmentY, tr("gui.storynpcs.npc_equipment.equipment"));
        text(g, left, dropsY + 3, tr("gui.storynpcs.npc_equipment.drops"));
        text(g, itemField.getX(), fieldsY, this.font.plainSubstrByWidth(slotName(model.getSelected()), itemField.getWidth()));
        text(g, countField.getX(), fieldsY, tr("gui.storynpcs.npc_equipment.count"));
        text(g, chanceField.getX(), fieldsY, tr("gui.storynpcs.npc_equipment.chance"));
        text(g, inventoryX, inventoryY, tr("gui.storynpcs.npc_equipment.inventory"));

        for (Cell cell : cells) {
            boolean selected = cell.slot() != null && cell.slot().equals(model.getSelected());
            g.fill(cell.x(), cell.y(), cell.x() + CELL, cell.y() + CELL, selected ? UiTheme.ACCENT : UiTheme.BORDER);
            g.fill(cell.x() + 1, cell.y() + 1, cell.x() + CELL - 1, cell.y() + CELL - 1, UiTheme.FIELD_BG);
            ItemStack stack = stackIn(cell);
            if (!stack.isEmpty()) {
                g.renderItem(stack, cell.x() + 1, cell.y() + 1);
                g.renderItemDecorations(this.font, stack, cell.x() + 1, cell.y() + 1);
            } else if (outline(cell.slot()) != null) {
                g.blit(cell.x() + 1, cell.y() + 1, 0, 16, 16, minecraft
                        .getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(outline(cell.slot())));
            }
            if (cell.contains(mouseX, mouseY)) {
                g.fill(cell.x() + 1, cell.y() + 1, cell.x() + CELL - 1, cell.y() + CELL - 1, UiTheme.ROW_HOVER);
                setTooltipForNextRenderPass(tooltip(cell, stack));
            }
        }
    }

    private ItemStack stackIn(Cell cell) {
        if (cell.slot() == null) return minecraft.player.getInventory().getItem(cell.inventoryIndex());
        NpcItemStack authored = model.stackIn(cell.slot());
        return authored != null ? icon(authored) : ItemStack.EMPTY;
    }

    private List<net.minecraft.util.FormattedCharSequence> tooltip(Cell cell, ItemStack stack) {
        List<Component> lines = new ArrayList<>();
        if (cell.slot() != null) lines.add(Component.literal(slotName(cell.slot())));
        if (!stack.isEmpty()) lines.addAll(getTooltipFromItem(minecraft, stack));
        return lines.stream().map(Component::getVisualOrderText).toList();
    }

    private static String slotName(Slot slot) {
        return slot.isDrop() ? tr("gui.storynpcs.npc_equipment.drop", slot.drop() + 1)
                : tr("gui.storynpcs.npc_equipment.slot." + slot.equipment().name().toLowerCase(java.util.Locale.ROOT));
    }

    private void text(GuiGraphics g, int x, int y, String text) {
        g.drawString(this.font, text, x, y, UiTheme.TEXT_MUTED);
    }
}

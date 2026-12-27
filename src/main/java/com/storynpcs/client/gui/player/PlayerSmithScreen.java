package com.storynpcs.client.gui.player;

import com.storynpcs.client.ui.UiScreen;
import com.storynpcs.client.ui.UiTheme;
import com.storynpcs.client.ui.widgets.FlatButton;
import com.storynpcs.client.ui.widgets.ScrollState;
import com.storynpcs.client.ui.widgets.SelectableList;
import com.storynpcs.client.ui.widgets.SelectionModel;
import com.storynpcs.domain.panel.PlayerPanels.CostRow;
import com.storynpcs.domain.panel.PlayerPanels.GearRow;
import com.storynpcs.domain.panel.PlayerPanels.SmithView;
import com.storynpcs.domain.role.smith.UpgradeStep.OnFail;
import com.storynpcs.network.ServerboundPanelActionPayload;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** The gear that a blacksmith can upgrade, and for the chosen item what it costs, gives and risks. */
public class PlayerSmithScreen extends UiScreen {

    private static final int ROW_H = 20;
    private static final int LINE_H = 10;
    /** Until the server has answered; if it never does, the button comes back. */
    private static final int ANSWER_TICKS = 60;

    private final SmithView view;
    private final UUID sessionId;
    private final Integer wanted;
    private final SelectionModel<Integer> selection = new SelectionModel<>();
    private final ScrollState scroll = new ScrollState();
    private final ScrollState detailScroll = new ScrollState();
    private List<FormattedCharSequence> details = List.of();
    private SelectableList<GearRow, Integer> list;
    private Button upgrade;
    private Button protect;
    private boolean isProtected;
    /** What came of the last try, until the player looks at something else. */
    private Component answer;
    /** The first click on something that can break only asks. */
    private boolean asked;
    private int waiting;

    /** @param before the screen that this one replaces: after a try, the choice stays */
    public PlayerSmithScreen(SmithView view, UUID sessionId, Screen before) {
        super(Component.translatable("gui.storynpcs.smith.title", view.smith()));
        this.view = view;
        this.sessionId = sessionId != null ? sessionId : new UUID(0L, 0L);
        this.wanted = before instanceof PlayerSmithScreen smith ? smith.selection.selected() : null;
        this.isProtected = before instanceof PlayerSmithScreen smith && smith.isProtected;
    }

    @Override
    protected Component headerNote() { return PriceText.coinsIfAny(); }

    private int detailLeft() { return contentLeft() + contentWidth() * 45 / 100 + UiTheme.PAD_M; }

    private int detailBottom() { return contentBottom() - UiTheme.BUTTON_H - UiTheme.PAD_S; }

    @Override
    protected void initContent() {
        if (answer == null && !view.answer().isEmpty() && !asked) answer = text(view.answer());
        list = new SelectableList<>(contentLeft(), contentTop(), detailLeft() - UiTheme.PAD_M - contentLeft(),
                contentBottom() - contentTop(), ROW_H, GearRow::slot, this::label, selection, scroll);
        list.setIconRenderer(row -> stack(row));
        list.setOnSelect(row -> {
            answer = null;
            chosen();
        });
        list.setRows(view.gear());
        if (selection.selected() == null && !view.gear().isEmpty()) {
            // After an item broke nothing is chosen, so that a quick click does not pay for the next one.
            selection.select(wanted != null ? wanted : view.gear().getFirst().slot());
        }
        addRenderableWidget(list);
        protect = FlatButton.builder(Component.empty(), b -> {
            isProtected = !isProtected;
            chosen();
        }).bounds(detailLeft(), contentBottom() - UiTheme.BUTTON_H, contentRight() - detailLeft(), UiTheme.BUTTON_H).build();
        addRenderableWidget(protect);
        addFooterAction(Component.translatable("gui.storynpcs.smith.upgrade"), b -> upgrade());
        addFooterAction(Component.translatable("gui.storynpcs.close"), b -> onClose());
    }

    @Override
    protected void postInit() {
        upgrade = footerButtons().getFirst();
        chosen();
    }

    private ItemStack stack(GearRow row) { return minecraft.player.getInventory().getItem(row.slot()); }

    private Component label(GearRow row) {
        Component name = stack(row).getHoverName();
        return row.level() == 0 ? name : Component.literal("+" + row.level() + " ")
                .withStyle(ChatFormatting.GOLD).append(name.copy().withStyle(style ->
                        style.getColor() == null ? style.withColor(ChatFormatting.WHITE) : style));
    }

    // ---- the chosen item ----

    private boolean isProtected(GearRow row) { return isProtected && row.protection() != null && row.canProtect(); }

    private void chosen() {
        asked = false;
        GearRow row = list.selectedRow();
        upgrade.active = waiting == 0 && row != null && row.locked().isEmpty();
        upgrade.setMessage(Component.translatable("gui.storynpcs.smith.upgrade"));
        protect.visible = row != null && row.protection() != null;
        List<Component> lines = new ArrayList<>();
        if (answer != null) {
            lines.add(answer);
            lines.add(Component.empty());
        }
        if (row != null) describe(row, lines);
        details = lines.stream().flatMap(line -> line.getString().isEmpty() ? java.util.stream.Stream.of(FormattedCharSequence.EMPTY)
                : font.split(line, contentRight() - detailLeft() - UiTheme.PAD_S).stream()).toList();
        detailScroll.setViewportSize(Math.max(1, (detailBottom() - contentTop()) / LINE_H));
        detailScroll.setContentSize(details.size());
        detailScroll.scrollTo(0);
    }

    private void describe(GearRow row, List<Component> lines) {
        if (row.offer().isEmpty()) {
            lines.add(label(row));
            lines.add(text(row.locked()).copy().withStyle(ChatFormatting.GRAY));
            return;
        }
        boolean safe = isProtected(row);
        lines.add(Component.translatable("gui.storynpcs.smith.next", row.level(), row.level() + 1)
                .withStyle(ChatFormatting.GOLD));
        for (String change : row.changes()) lines.add(text(change));
        lines.add(Component.empty());
        lines.add(Component.translatable("gui.storynpcs.smith.chance", row.chance())
                .withStyle(row.chance() >= 100 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        if (row.chance() < 100) {
            OnFail risk = safe || row.risk().isEmpty() ? OnFail.NOTHING : OnFail.valueOf(row.risk());
            lines.add(Component.translatable("gui.storynpcs.smith.risk." + risk.name().toLowerCase(Locale.ROOT))
                    .withStyle(risk == OnFail.NOTHING ? ChatFormatting.GRAY : ChatFormatting.RED));
            if (view.failBonus() > 0) {
                lines.add(Component.translatable("gui.storynpcs.smith.bonus", view.failBonus())
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        lines.add(Component.empty());
        if (row.costs().isEmpty()) lines.add(Component.translatable("gui.storynpcs.smith.free"));
        for (CostRow cost : row.costs()) lines.add(cost(cost));
        if (safe) lines.add(cost(row.protection()));
        // A missing item is red already; anything else has to be said.
        if (!row.condition().isEmpty()) lines.add(text(row.condition()).copy().withStyle(ChatFormatting.RED));
        else if (!row.locked().isEmpty() && row.costs().stream().allMatch(cost -> cost.held() >= cost.count())) {
            lines.add(text(row.locked()).copy().withStyle(ChatFormatting.RED));
        }
        if (row.protection() != null) {
            protect.active = row.canProtect();
            protect.setMessage(Component.translatable(!row.canProtect() ? "gui.storynpcs.smith.protect_missing"
                            : safe ? "gui.storynpcs.smith.protect_on" : "gui.storynpcs.smith.protect_off",
                    PriceText.of(row.protection().item(), row.protection().count())));
        }
    }

    private static Component cost(CostRow cost) {
        return Component.translatable("gui.storynpcs.smith.cost", PriceText.of(cost.item(), cost.count()), String.format(Locale.ROOT, "%,d", cost.held()))
                .withStyle(cost.held() >= cost.count() ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private Component text(String json) {
        Component text = Component.Serializer.fromJson(json, minecraft.level.registryAccess());
        return text == null ? Component.empty() : text;
    }

    // ---- doing ----

    private void upgrade() {
        GearRow row = list.selectedRow();
        if (row == null || !row.locked().isEmpty() || waiting > 0) return;
        if (row.risk().equals(OnFail.BREAKS.name()) && !isProtected(row) && !asked) {
            asked = true;
            upgrade.setMessage(Component.translatable("gui.storynpcs.smith.sure"));
            return;
        }
        PacketDistributor.sendToServer(new ServerboundPanelActionPayload(sessionId, PlayerPanelViews.PANEL_BLACKSMITH,
                isProtected(row) ? ServerboundPanelActionPayload.ACTION_UPGRADE_PROTECTED
                        : ServerboundPanelActionPayload.ACTION_UPGRADE, row.offer()));
        waiting = ANSWER_TICKS;
        upgrade.active = false;
    }

    @Override
    public void tick() {
        super.tick();
        if (waiting > 0 && --waiting == 0) chosen();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return mouseX >= detailLeft() && detailScroll.wheel(scrollY) || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    protected void renderContent(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        if (view.gear().isEmpty()) {
            renderEmpty(graphics, Component.translatable("gui.storynpcs.smith.empty"));
        }
        for (int i = 0; i < detailScroll.viewportSize() && i + detailScroll.offset() < details.size(); i++) {
            graphics.drawString(font, details.get(i + detailScroll.offset()), detailLeft(), contentTop() + i * LINE_H, UiTheme.TEXT);
        }
        if (detailScroll.scrollable()) {
            boolean more = detailScroll.offset() + detailScroll.viewportSize() < details.size();
            graphics.drawString(font, more ? "v" : "^", contentRight() - 6, more ? detailBottom() - LINE_H : contentTop(), UiTheme.ACCENT);
        }
        GearRow under = list.rowAt(mouseX, mouseY);
        if (under != null && mouseX < list.getX() + UiTheme.PAD_S + 16) graphics.renderTooltip(font, stack(under), mouseX, mouseY);
    }
}

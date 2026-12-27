package com.storynpcs.lite.window;

import com.storynpcs.domain.panel.PlayerPanels.CostRow;
import com.storynpcs.domain.panel.PlayerPanels.GearRow;
import com.storynpcs.domain.panel.PlayerPanels.SmithView;
import com.storynpcs.domain.role.smith.UpgradeStep.OnFail;
import com.storynpcs.network.ServerboundPanelActionPayload;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** A blacksmith as a chest: the gear of the player, with what the next level costs, gives and risks under each. */
final class Smith extends Chest {
    private static final String KEY = "gui.storynpcs.smith.";
    private static final int GEAR_ROWS = 4;

    private final Answers answers;
    private UUID session;
    private SmithView view;
    /** Where each thing lies, by its place in the inventory: it stays there when something else breaks. */
    private final Map<Integer, Integer> places = new LinkedHashMap<>();
    /** What the last click was about, which is where the answer belongs. */
    private int tried = -1;
    private int armed = -1;
    private boolean isProtected;

    private Smith(ServerPlayer player, Answers answers, SmithView view) {
        super(player, text("title", view.smith()), GEAR_ROWS + 2);
        this.answers = answers;
    }

    static void show(ServerPlayer player, Answers answers, UUID session, SmithView view) {
        Smith open = open(player, Smith.class);
        // An answer belongs to the window that asked for it.
        Smith smith = open != null && !view.answer().isEmpty() ? open : new Smith(player, answers, view);
        smith.session = session;
        smith.view = view;
        smith.armed = -1;
        smith.findPlaces();
        if (smith == open) smith.redraw();
        else smith.open();
    }

    private void findPlaces() {
        for (GearRow row : view.gear()) {
            if (places.containsKey(row.slot())) continue;
            for (int at = 0; at < GEAR_ROWS * WIDTH; at++) {
                if (places.containsValue(at)) continue;
                places.put(row.slot(), at);
                break;
            }
        }
    }

    @Override protected void fill() {
        boolean canProtect = view.gear().stream().anyMatch(row -> row.protection() != null);
        List<Component> said = view.answer().isEmpty() ? List.of() : wrapped(saved(view.answer()), ChatFormatting.WHITE);
        put(WIDTH / 2, picture(new ItemStack(Items.ANVIL), said.isEmpty() ? text("title", view.smith()).withStyle(ChatFormatting.GOLD)
                : said.getFirst(), said.isEmpty() ? view.gear().isEmpty() ? wrapped(text("empty"), ChatFormatting.GRAY) : List.of()
                : said.subList(1, said.size())), null);
        for (GearRow row : view.gear()) {
            Integer at = places.get(row.slot());
            if (at != null) putGear(WIDTH + at, row);
        }
        if (view.gear().stream().noneMatch(row -> row.slot() == tried) && !said.isEmpty() && places.containsKey(tried)) {
            // What broke leaves the news behind, and nothing slides under the mouse.
            put(WIDTH + places.get(tried), picture(new ItemStack(Items.GRAY_STAINED_GLASS_PANE), said.getFirst(), said.subList(1, said.size())), null);
        }
        int below = WIDTH * (GEAR_ROWS + 1);
        if (canProtect) {
            ItemStack shield = plain(new ItemStack(Items.SHIELD));
            if (isProtected) shield.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            put(below + 2, picture(shield, Component.translatable("gui.storynpcs.lite.smith.protect." + (isProtected ? "on" : "off"))
                    .withStyle(isProtected ? ChatFormatting.GREEN : ChatFormatting.WHITE),
                    wrapped(Component.translatable("gui.storynpcs.lite.smith.protect.hint"), ChatFormatting.GRAY)), () -> {
                isProtected = !isProtected;
                armed = -1;
                redraw();
            });
        }
        putClose(below + WIDTH / 2);
    }

    private boolean isProtected(GearRow row) { return isProtected && row.protection() != null && row.canProtect(); }

    private void putGear(int at, GearRow row) {
        ItemStack stack = player.getInventory().getItem(row.slot());
        List<Component> lines = new ArrayList<>();
        lines.add(Component.empty());
        if (row.slot() == tried && !view.answer().isEmpty()) lines.addAll(wrapped(saved(view.answer()), ChatFormatting.AQUA));
        if (row.offer().isEmpty()) {
            lines.addAll(wrapped(saved(row.locked()), ChatFormatting.GRAY));
            put(at, picture(stack, null, lines), null);
            return;
        }
        boolean safe = isProtected(row);
        lines.add(text("next", row.level(), row.level() + 1).withStyle(ChatFormatting.GOLD));
        for (String change : row.changes()) lines.add(saved(change).copy().withStyle(ChatFormatting.WHITE));
        lines.add(text("chance", row.chance()).withStyle(row.chance() >= 100 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
        if (row.chance() < 100) {
            OnFail risk = safe || row.risk().isEmpty() ? OnFail.NOTHING : OnFail.valueOf(row.risk());
            lines.addAll(wrapped(text("risk." + risk.name().toLowerCase(Locale.ROOT)),
                    risk == OnFail.NOTHING ? ChatFormatting.GRAY : ChatFormatting.RED));
            if (view.failBonus() > 0) lines.addAll(wrapped(text("bonus", view.failBonus()), ChatFormatting.GRAY));
        }
        if (row.costs().isEmpty()) lines.add(text("free").withStyle(ChatFormatting.GREEN));
        for (CostRow cost : row.costs()) lines.add(cost(cost));
        if (safe) lines.add(cost(row.protection()));
        else if (isProtected && row.protection() != null) lines.add(text("protect_missing", price(row.protection())).withStyle(ChatFormatting.RED));
        // A missing item is red already; anything else has to be said.
        if (!row.condition().isEmpty()) lines.addAll(wrapped(saved(row.condition()), ChatFormatting.RED));
        else if (!row.locked().isEmpty() && row.costs().stream().allMatch(cost -> cost.held() >= cost.count())) {
            lines.addAll(wrapped(saved(row.locked()), ChatFormatting.RED));
        }
        boolean canDo = row.locked().isEmpty() && (!isProtected || row.protection() == null || row.canProtect());
        if (canDo) {
            lines.add(Component.empty());
            lines.add(does("click", row.slot() == armed ? text("sure").withStyle(ChatFormatting.RED) : text("upgrade")));
        }
        put(at, picture(stack, null, lines), canDo ? () -> upgrade(row) : null);
    }

    private void upgrade(GearRow row) {
        if (row.risk().equals(OnFail.BREAKS.name()) && !isProtected(row) && armed != row.slot()) {
            armed = row.slot();
            redraw();
            return;
        }
        tried = row.slot();
        answers.send(player, new ServerboundPanelActionPayload(session, PlayerPanelViews.PANEL_BLACKSMITH, isProtected(row)
                ? ServerboundPanelActionPayload.ACTION_UPGRADE_PROTECTED : ServerboundPanelActionPayload.ACTION_UPGRADE, row.offer()));
    }

    // ---- words ----

    private static MutableComponent text(String key, Object... with) { return Component.translatable(KEY + key, with); }

    private Component price(CostRow cost) { return com.storynpcs.lite.window.Items.price(player, cost.item(), cost.count()); }

    private Component cost(CostRow cost) {
        return text("cost", price(cost), String.format(Locale.ROOT, "%,d", cost.held()))
                .withStyle(cost.held() >= cost.count() ? ChatFormatting.GREEN : ChatFormatting.RED);
    }

    private Component saved(String json) { return PlayerText.fromJson(player.registryAccess(), json); }
}

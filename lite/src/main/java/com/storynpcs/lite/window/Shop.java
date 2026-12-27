package com.storynpcs.lite.window;

import com.storynpcs.domain.role.RoleSerde;
import com.storynpcs.domain.role.trader.TradeListing;
import com.storynpcs.domain.role.trader.TradeSummaries;
import com.storynpcs.domain.role.trader.TraderRole;
import com.storynpcs.network.ClientboundTradeOpenPayload;
import com.storynpcs.network.ServerboundTradeExecutePayload;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The shop of an NPC: two offers in a row, each with what you pay, an arrow and what you get. */
final class Shop extends Chest {
    private static final int OFFERS_IN_A_ROW = 2;
    private static final int OFFER_WIDTH = 5;
    private static final int MOST_ROWS = 5;

    private final Answers answers;
    private ClientboundTradeOpenPayload shop;
    private List<TradeListing> offers;
    private Map<String, Integer> scores;
    private int page;

    private Shop(ServerPlayer player, Answers answers, ClientboundTradeOpenPayload shop, TraderRole trader) {
        super(player, Component.literal(TradeSummaries.title(trader.getMarketName(), shop.npcName())),
                Math.clamp((trader.getListings().size() + 1) / OFFERS_IN_A_ROW, 1, MOST_ROWS) + 1);
        this.answers = answers;
        take(shop, trader);
    }

    static void show(ServerPlayer player, Answers answers, ClientboundTradeOpenPayload shop) {
        TraderRole trader = RoleSerde.traderFromJson(shop.traderJson()).orElseThrow();
        Shop open = open(player, Shop.class);
        if (open != null && open.shop.npcId().equals(shop.npcId())) {
            open.take(shop, trader);
            open.redraw();
        } else {
            new Shop(player, answers, shop, trader).open();
        }
    }

    @SuppressWarnings("unchecked")
    private void take(ClientboundTradeOpenPayload shop, TraderRole trader) {
        this.shop = shop;
        offers = trader.getListings();
        scores = RoleSerde.fromJson(shop.factionScoresJson(), Map.class).orElse(Map.of());
    }

    @Override protected void fill() {
        int size = getInventory().getSize();
        int onPage = (size / WIDTH - 1) * OFFERS_IN_A_ROW;
        int pages = Math.max(1, (offers.size() + onPage - 1) / onPage);
        page = Math.clamp(page, 0, pages - 1);
        for (int i = 0; i < onPage && page * onPage + i < offers.size(); i++) {
            offer(i / OFFERS_IN_A_ROW * WIDTH + i % OFFERS_IN_A_ROW * OFFER_WIDTH, page * onPage + i);
        }
        if (page > 0) put(size - 9, picture(new ItemStack(Items.ARROW), Component.literal("<"), List.of()), () -> turn(-1));
        if (page < pages - 1) put(size - 1, picture(new ItemStack(Items.ARROW), Component.literal(">"), List.of()), () -> turn(1));
        put(size - 5, picture(new ItemStack(Items.BARRIER), Component.translatable("gui.storynpcs.npc_trade.close").withStyle(ChatFormatting.WHITE),
                List.of()), () -> player.getBukkitEntity().closeInventory());
    }

    private void turn(int by) {
        page += by;
        redraw();
    }

    private void offer(int at, int index) {
        TradeListing offer = offers.get(index);
        int score = offer.getRequiredFaction() == null ? 0
                : ((Number) scores.getOrDefault(offer.getRequiredFaction().toString(), 0)).intValue();
        String why = TradeSummaries.unavailableReason(offer, score);
        Runnable buy = why != null ? null : () -> answers.send(player,
                new ServerboundTradeExecutePayload(shop.npcId(), index, shop.sessionId(), UUID.randomUUID()));

        List<Component> lines = new ArrayList<>();
        if (offer.getMaxUses() > 0 && why == null) {
            lines.add(Component.translatable("gui.storynpcs.lite.left", offer.getMaxUses() - offer.getUses())
                    .withStyle(ChatFormatting.GRAY));
        }
        lines.add(why != null ? Component.literal(why).withStyle(ChatFormatting.RED)
                : Component.translatable("gui.storynpcs.lite.click_to_buy").withStyle(ChatFormatting.GREEN));

        put(at, icon(offer.getPriceItemId(), offer.getPriceCount(), offer.getPriceItemData()), buy);
        if (offer.hasTwoInputs()) {
            put(at + 1, icon(offer.getSecondaryPriceItemId(), offer.getSecondaryPriceCount(),
                    offer.getSecondaryPriceItemData()), buy);
        }
        put(at + 2, picture(new ItemStack(why == null ? Items.LIME_STAINED_GLASS_PANE : Items.RED_STAINED_GLASS_PANE),
                Component.translatable("gui.storynpcs.npc_trade.buy"), lines), buy);
        put(at + 3, picture(icon(offer.getOfferItemId(), offer.getOfferCount(), offer.getOfferItemData()), null, lines), buy);
    }

    private ItemStack icon(String id, int count, String data) {
        return com.storynpcs.lite.window.Items.icon(player, id, count, data);
    }
}

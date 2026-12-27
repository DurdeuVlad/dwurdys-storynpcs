package com.storynpcs.runtime.auction;

import com.storynpcs.domain.auction.AuctionListing;
import com.storynpcs.domain.common.ItemKind;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.UUID;

/** What a player sees at an auctioneer. */
public final class AuctionView {

    private static final int MAX_ENTRIES = 512;

    private AuctionView() {}

    /**
     * The rules of the auctioneer.
     *
     * @param enabled  whether anything can be bought and sold; otherwise players only get back what is theirs
     * @param accepts  the only things that can be sold here, everything when empty
     * @param blocked  what can't be sold on this server
     * @param places   how many things a player can offer at a time
     */
    public record Rules(String name, boolean enabled, ItemKind priceItem, int saleFeePercent, int listingFeePercent,
                        int minPrice, int maxPrice, int hours, int maxHours, int places,
                        List<String> accepts, List<String> blocked) {}

    /**
     * @param inMarket whether it is on sale here; players also see what they sell elsewhere
     * @param own      whether the player who sees it sells it
     * @param proceeds what the seller gets for it
     * @param person   the seller, or for something of one's own the buyer; can be blank
     */
    public record Entry(UUID id, ItemStack item, ItemKind priceItem, int price, int proceeds, String person,
                        int secondsLeft, boolean inMarket, boolean own, AuctionListing.State state) {}

    private static final StreamCodec<RegistryFriendlyByteBuf, List<String>> TEXTS =
            ByteBufCodecs.STRING_UTF8.<RegistryFriendlyByteBuf>cast().apply(ByteBufCodecs.list(MAX_ENTRIES));

    private static void writeKind(RegistryFriendlyByteBuf buffer, ItemKind kind) { buffer.writeUtf(kind.toString(), ItemKind.MAX_LENGTH); }

    private static ItemKind readKind(RegistryFriendlyByteBuf buffer) { return ItemKind.of(buffer.readUtf(ItemKind.MAX_LENGTH)); }

    public static final StreamCodec<RegistryFriendlyByteBuf, Rules> RULES = StreamCodec.of((buffer, rules) -> {
        buffer.writeUtf(rules.name());
        buffer.writeBoolean(rules.enabled());
        writeKind(buffer, rules.priceItem());
        buffer.writeVarInt(rules.saleFeePercent());
        buffer.writeVarInt(rules.listingFeePercent());
        buffer.writeVarInt(rules.minPrice());
        buffer.writeVarInt(rules.maxPrice());
        buffer.writeVarInt(rules.hours());
        buffer.writeVarInt(rules.maxHours());
        buffer.writeVarInt(rules.places());
        TEXTS.encode(buffer, rules.accepts());
        TEXTS.encode(buffer, rules.blocked());
    }, buffer -> new Rules(buffer.readUtf(), buffer.readBoolean(), readKind(buffer), buffer.readVarInt(), buffer.readVarInt(),
            buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(),
            TEXTS.decode(buffer), TEXTS.decode(buffer)));

    private static final StreamCodec<RegistryFriendlyByteBuf, Entry> ENTRY = StreamCodec.of((buffer, entry) -> {
        UUIDUtil.STREAM_CODEC.encode(buffer, entry.id());
        ItemStack.STREAM_CODEC.encode(buffer, entry.item());
        writeKind(buffer, entry.priceItem());
        buffer.writeVarInt(entry.price());
        buffer.writeVarInt(entry.proceeds());
        buffer.writeUtf(entry.person());
        buffer.writeVarInt(entry.secondsLeft());
        buffer.writeBoolean(entry.inMarket());
        buffer.writeBoolean(entry.own());
        buffer.writeEnum(entry.state());
    }, buffer -> new Entry(UUIDUtil.STREAM_CODEC.decode(buffer), ItemStack.STREAM_CODEC.decode(buffer), readKind(buffer),
            buffer.readVarInt(), buffer.readVarInt(), buffer.readUtf(), buffer.readVarInt(), buffer.readBoolean(),
            buffer.readBoolean(), buffer.readEnum(AuctionListing.State.class)));

    public static final StreamCodec<RegistryFriendlyByteBuf, List<Entry>> ENTRIES = ENTRY.apply(ByteBufCodecs.list(MAX_ENTRIES));
}

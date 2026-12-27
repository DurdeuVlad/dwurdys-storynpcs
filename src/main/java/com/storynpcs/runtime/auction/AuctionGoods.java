package com.storynpcs.runtime.auction;

import com.storynpcs.domain.auction.ItemFilter;
import com.storynpcs.domain.common.ItemKind;
import com.storynpcs.item.Coins;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ItemContainerContents;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** What can be sold at an auctioneer. The window of the player and the server ask the same questions. */
public final class AuctionGoods {

    /** Boxes in bags in boxes: nobody looks deeper than this. */
    private static final int MAX_DEPTH = 8;

    private AuctionGoods() {}

    /** Why it can't be sold: "is_money", "not_here" or "blocked"; empty when it can. */
    public static Optional<String> refusal(ItemStack stack, ItemKind priceItem, List<String> accepts, List<String> blocked) {
        if (priceItem.isCoins() ? Coins.in(stack) > 0
                : id(stack).equals(priceItem.itemId().toString()) && stack.getComponentsPatch().isEmpty()) return Optional.of("is_money");
        if (!accepts.isEmpty() && !covers(accepts, stack)) return Optional.of("not_here");
        return !blocked.isEmpty() && holds(blocked, stack, 0) ? Optional.of("blocked") : Optional.empty();
    }

    public static String id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }

    private static boolean covers(List<String> entries, ItemStack stack) {
        return ItemFilter.covers(entries, id(stack), tag -> {
            var id = ResourceLocation.tryParse(tag);
            return id != null && stack.is(TagKey.create(Registries.ITEM, id));
        });
    }

    /** Also in a box, where players would hide it. */
    private static boolean holds(List<String> entries, ItemStack stack, int depth) {
        if (covers(entries, stack)) return true;
        if (depth == MAX_DEPTH) return false;
        return Stream.concat(
                stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyStream(),
                stack.getOrDefault(DataComponents.BUNDLE_CONTENTS, BundleContents.EMPTY).itemCopyStream())
                .anyMatch(inside -> holds(entries, inside, depth + 1));
    }
}

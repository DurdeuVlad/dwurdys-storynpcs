package com.storynpcs.compat;

import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * What lies on a crafting table, cut down to the rows and columns in use. Same
 * shape as the vanilla class of that name in Minecraft 1.21 and later.
 */
public record CraftingInput(int width, int height, List<ItemStack> items) {

    public static CraftingInput of(CraftingContainer grid) {
        int left = grid.getWidth(), right = -1, top = grid.getHeight(), bottom = -1;
        for (int i = 0; i < grid.getContainerSize(); i++) {
            if (grid.getItem(i).isEmpty()) continue;
            int x = i % grid.getWidth(), y = i / grid.getWidth();
            left = Math.min(left, x);
            right = Math.max(right, x);
            top = Math.min(top, y);
            bottom = Math.max(bottom, y);
        }
        List<ItemStack> items = new ArrayList<>();
        for (int y = top; y <= bottom; y++) {
            for (int x = left; x <= right; x++) items.add(grid.getItem(y * grid.getWidth() + x));
        }
        return right < 0 ? new CraftingInput(0, 0, List.of())
                : new CraftingInput(right - left + 1, bottom - top + 1, items);
    }

    public boolean isEmpty() { return items.isEmpty(); }
}

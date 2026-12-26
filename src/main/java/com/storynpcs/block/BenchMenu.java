package com.storynpcs.block;

import net.minecraft.world.item.ItemStackTemplate;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.creator.recipe.CarpentryBench;
import com.storynpcs.creator.recipe.CarpentryRecipe;
import com.storynpcs.network.ClientboundBenchRecipesPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.ResultContainer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * The open carpentry bench: four by four places, the result, and the
 * inventory. The server knows the recipes and decides what comes out; the
 * client is only sent what to show beside the bench.
 */
public class BenchMenu extends AbstractContainerMenu {

    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(Registries.MENU, StoryNpcs.MOD_ID);
    private static final DeferredHolder<MenuType<?>, MenuType<BenchMenu>> TYPE = MENUS.register("carpentry_bench",
            () -> new MenuType<>((id, inventory) -> new BenchMenu(id, inventory, ContainerLevelAccess.NULL, List.of()),
                    FeatureFlags.DEFAULT_FLAGS));

    public static final int SIZE = 4;
    private static final int GRID_START = 1;
    private static final int GRID_END = GRID_START + SIZE * SIZE;
    private static final int INVENTORY_END = GRID_END + 27;
    private static final int HOTBAR_END = INVENTORY_END + 9;

    /** Where the places are on the screen. */
    public static final int GRID_X = 22;
    public static final int GRID_Y = 18;
    public static final int RESULT_X = 134;
    public static final int RESULT_Y = 45;
    public static final int INVENTORY_X = 8;
    public static final int INVENTORY_Y = 104;
    /** More recipes than this would make the list slow to look through and to send. */
    private static final int MAX_LISTED = 1_000;

    private final CraftingContainer grid = new TransientCraftingContainer(this, SIZE, SIZE);
    private final ResultContainer result = new ResultContainer();
    private final ContainerLevelAccess access;
    private final Player player;
    private final List<CarpentryRecipe> recipes;
    /** While a recipe is laid out, its result is only worked out once. */
    private boolean layingOut;

    private BenchMenu(int id, Inventory inventory, ContainerLevelAccess access, List<CarpentryRecipe> recipes) {
        super(TYPE.get(), id);
        this.access = access;
        this.player = inventory.player;
        this.recipes = recipes;
        addSlot(new ProductSlot(RESULT_X, RESULT_Y));
        for (int i = 0; i < SIZE * SIZE; i++) {
            addSlot(new Slot(grid, i, GRID_X + i % SIZE * 18, GRID_Y + i / SIZE * 18));
        }
        for (int i = 0; i < 27; i++) {
            addSlot(new Slot(inventory, i + 9, INVENTORY_X + i % 9 * 18, INVENTORY_Y + i / 9 * 18));
        }
        for (int i = 0; i < 9; i++) addSlot(new Slot(inventory, i, INVENTORY_X + i * 18, INVENTORY_Y + 58));
    }

    public static MenuType<BenchMenu> type() { return TYPE.get(); }

    /** Opens a bench for a player and tells their game which recipes it has. */
    static void open(ServerPlayer player, BenchBlockEntity bench) {
        StoryNpcs mod = StoryNpcsAccess.mod(player);
        if (mod == null) return;
        var group = bench.settings().getGroup();
        List<CarpentryRecipe> recipes = group == null ? mod.getRegistry().getAllRecipes()
                : mod.getRegistry().getRecipesInGroup(group);
        BlockPos pos = bench.getBlockPos();
        player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new BenchMenu(id, inventory,
                ContainerLevelAccess.create(player.level(), pos), recipes), bench.title())).ifPresent(id -> {
                    if (bench.settings().isShowRecipes()
                            && player.connection.hasChannel(ClientboundBenchRecipesPayload.TYPE)) {
                        PacketDistributor.sendToPlayer(player, ClientboundBenchRecipesPayload.of(id,
                                recipes.stream().limit(MAX_LISTED).toList(), player.registryAccess()));
                    }
                });
    }

    // ---- crafting ----

    @Override
    public void slotsChanged(Container container) {
        if (!layingOut && player instanceof ServerPlayer carpenter) {
            CarpentryRecipe recipe = CarpentryBench.find(player.registryAccess(), recipes, grid.asCraftInput());
            ItemStack product = recipe == null ? ItemStack.EMPTY
                    : CarpentryBench.output(player.registryAccess(), recipe);
            result.setItem(0, product);
            setRemoteSlot(0, product);
            carpenter.connection.send(new ClientboundContainerSetSlotPacket(containerId, incrementStateId(), 0, product));
        }
    }

    /** One of each ingredient is used up; an empty bucket and the like stay behind. */
    private void useUp() {
        for (int i = 0; i < grid.getContainerSize(); i++) {
            ItemStack used = grid.getItem(i);
            if (used.isEmpty()) continue;
            ItemStackTemplate remainder = used.getCraftingRemainder();
            ItemStack left = remainder == null ? ItemStack.EMPTY : remainder.create();
            layingOut = true;
            grid.removeItem(i, 1);
            if (!left.isEmpty()) {
                if (grid.getItem(i).isEmpty()) grid.setItem(i, left);
                else if (!player.getInventory().add(left)) player.drop(left, false);
            }
            layingOut = false;
        }
        slotsChanged(grid);
    }

    private class ProductSlot extends Slot {

        ProductSlot(int x, int y) { super(result, 0, x, y); }

        @Override
        public boolean mayPlace(ItemStack stack) { return false; }

        @Override
        public void onTake(Player player, ItemStack stack) {
            stack.onCraftedBy(player, stack.getCount());
            net.neoforged.neoforge.event.EventHooks.firePlayerCraftingEvent(player, stack, grid);
            useUp();
        }

        /** The result is all or nothing. */
        @Override
        public ItemStack remove(int amount) { return super.remove(getItem().getCount()); }

        @Override
        public boolean isFake() { return true; }
    }

    /**
     * Lays out a recipe from the player's inventory.
     *
     * @param button twice the place of the recipe in the list, and one more to lay out as many as there are
     */
    @Override
    public boolean clickMenuButton(Player player, int button) {
        int index = button / 2;
        if (button < 0 || index >= recipes.size()) return false;
        layOut(recipes.get(index), button % 2 == 1);
        return true;
    }

    private void layOut(CarpentryRecipe recipe, boolean most) {
        layingOut = true;
        for (int i = GRID_START; i < GRID_END; i++) {
            ItemStack lying = slots.get(i).getItem();
            if (!lying.isEmpty()) moveItemStackTo(lying, GRID_END, HOTBAR_END, false);
        }
        if (grid.isEmpty()) {
            for (int times = most ? 64 : 1; times > 0; times--) {
                if (!layOutOnce(recipe)) break;
            }
        }
        layingOut = false;
        slotsChanged(grid);
    }

    /** Adds one of each ingredient, or nothing at all when one is missing. */
    private boolean layOutOnce(CarpentryRecipe recipe) {
        Inventory inventory = player.getInventory();
        int[] from = new int[recipe.getGrid().size()];
        int[] taken = new int[inventory.getNonEquipmentItems().size()];
        for (int slot = 0; slot < from.length; slot++) {
            from[slot] = -1;
            String wanted = recipe.getGrid().get(slot);
            if (wanted == null || wanted.isBlank()) continue;
            ItemStack lying = grid.getItem(place(recipe, slot));
            // Several places may share one stack of the inventory.
            for (int i = 0; i < taken.length && from[slot] < 0; i++) {
                ItemStack stack = inventory.getNonEquipmentItems().get(i);
                if (stack.getCount() > taken[i] && CarpentryBench.fits(player.registryAccess(), recipe, slot, stack)
                        && (lying.isEmpty() || ItemStack.isSameItemSameComponents(lying, stack)
                                && lying.getCount() < lying.getMaxStackSize())) {
                    from[slot] = i;
                    taken[i]++;
                }
            }
            if (from[slot] < 0) return false;
        }
        for (int slot = 0; slot < from.length; slot++) {
            if (from[slot] < 0) continue;
            ItemStack one = inventory.getNonEquipmentItems().get(from[slot]).split(1);
            int place = place(recipe, slot);
            ItemStack lying = grid.getItem(place);
            if (lying.isEmpty()) grid.setItem(place, one);
            else lying.grow(1);
        }
        return true;
    }

    private static int place(CarpentryRecipe recipe, int slot) {
        return slot / recipe.width() * SIZE + slot % recipe.width();
    }

    // ---- moving items ----

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        boolean moved;
        if (index == 0) {
            if (!hasRoomFor(stack)) return ItemStack.EMPTY;
            moved = moveItemStackTo(stack, GRID_END, HOTBAR_END, true);
        } else if (index < GRID_END) {
            moved = moveItemStackTo(stack, GRID_END, HOTBAR_END, false);
        } else {
            moved = moveItemStackTo(stack, GRID_START, GRID_END, false)
                    || (index < INVENTORY_END ? moveItemStackTo(stack, INVENTORY_END, HOTBAR_END, false)
                            : moveItemStackTo(stack, GRID_END, INVENTORY_END, false));
        }
        if (!moved) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        if (stack.getCount() == before.getCount()) return ItemStack.EMPTY;
        slot.onTake(player, index == 0 ? before.copy() : stack);
        return before;
    }

    /** What does not fit in whole stays on the bench, so that nothing of it is lost. */
    private boolean hasRoomFor(ItemStack stack) {
        int room = 0;
        for (ItemStack there : player.getInventory().getNonEquipmentItems()) {
            if (there.isEmpty()) room += stack.getMaxStackSize();
            else if (ItemStack.isSameItemSameComponents(there, stack)) room += there.getMaxStackSize() - there.getCount();
        }
        return room >= stack.getCount();
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.container != result && super.canTakeItemForPickAll(stack, slot);
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, StoryBlocks.CARPENTRY_BENCH.get());
    }

    @Override
    public void removed(Player player) {
        super.removed(player);
        access.execute((level, pos) -> clearContainer(player, grid));
    }
}

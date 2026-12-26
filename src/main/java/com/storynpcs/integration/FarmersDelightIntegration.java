package com.storynpcs.integration;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.runtime.quest.QuestText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import vectorwing.farmersdelight.common.block.CookingPotBlock;
import vectorwing.farmersdelight.common.block.entity.CookingPotBlockEntity;
import vectorwing.farmersdelight.common.block.entity.container.CookingPotMenu;
import vectorwing.farmersdelight.common.block.entity.container.CookingPotResultSlot;
import vectorwing.farmersdelight.common.crafting.CookingPotRecipe;
import vectorwing.farmersdelight.common.registry.ModRecipeTypes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Cooking pots and meals of Farmer's Delight. Its crops need no class of it, see the block tags of StoryNPCs. */
final class FarmersDelightIntegration implements Integration, Kitchen {

    private final Integrations hook;

    FarmersDelightIntegration(Integrations hook) {
        this.hook = hook;
        ModRecipeTypes.COOKING.get(); // fails here, and only here, with a version that is built differently
        NeoForge.EVENT_BUS.addListener(this::onPotOpened);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::onPotUsed);
    }

    // ---- quest steps ----

    @Override
    public int measure(ServerPlayer player, OutsideKind kind, String target) { return 0; } // counted as it happens

    @Override
    public List<EditorCatalog.Entry> choices(OutsideKind kind) {
        Map<String, String> meals = new LinkedHashMap<>();
        for (Dish dish : dishes(ServerLifecycleHooks.getCurrentServer().overworld())) {
            meals.putIfAbsent(id(dish.meal()).toString(), dish.meal().getHoverName().getString());
        }
        List<EditorCatalog.Entry> choices = new ArrayList<>();
        choices.add(new EditorCatalog.Entry(FarmersDelightKinds.ANY, name(kind, FarmersDelightKinds.ANY).getString()));
        meals.entrySet().stream().sorted(Map.Entry.comparingByValue(String.CASE_INSENSITIVE_ORDER))
                .forEach(meal -> choices.add(new EditorCatalog.Entry(meal.getKey(), meal.getValue())));
        return choices;
    }

    @Override
    public Component name(OutsideKind kind, String target) {
        return target.equals(FarmersDelightKinds.ANY)
                ? Component.translatable("quest.storynpcs.outside.farmersdelight.cook.any") : QuestText.item(target);
    }

    private void cooked(ServerPlayer player, ItemStack meal, int portions) {
        hook.count(player, FarmersDelightKinds.COOK, target -> isMeal(meal, target), portions);
    }

    private static boolean isMeal(ItemStack meal, String target) {
        if (target.equals(FarmersDelightKinds.ANY)) return true;
        boolean tag = target.startsWith("#");
        ResourceLocation id = ResourceLocation.tryParse(tag ? target.substring(1) : target);
        return id != null && (tag ? meal.is(TagKey.create(Registries.ITEM, id)) : id(meal).equals(id));
    }

    /** A bowl in the hand takes one portion out of the pot; the mod does it right after this event. */
    private void onPotUsed(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
                || event.getHand() != InteractionHand.MAIN_HAND || !reachesTheBlock(event, player)
                || !(event.getLevel().getBlockEntity(event.getPos()) instanceof CookingPotBlockEntity pot)) return;
        ItemStack meal = pot.getMeal();
        if (!meal.isEmpty() && pot.isContainerValid(event.getItemStack())) cooked(player, meal, 1);
    }

    /** As the game decides it: whoever sneaks with something in a hand uses that instead of the block. */
    private static boolean reachesTheBlock(PlayerInteractEvent.RightClickBlock event, ServerPlayer player) {
        if (!event.getUseBlock().isDefault()) return event.getUseBlock().isTrue();
        ItemStack main = player.getMainHandItem();
        ItemStack off = player.getOffhandItem();
        return !player.isSecondaryUseActive() || main.isEmpty() && off.isEmpty()
                || main.doesSneakBypassUse(event.getLevel(), event.getPos(), player)
                && off.doesSneakBypassUse(event.getLevel(), event.getPos(), player);
    }

    /**
     * The mod has no event for a meal that is taken out in its window, and its statistic misses meals taken
     * with shift. So the server watches the slot itself. The player's game does not notice.
     */
    private void onPotOpened(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)
                || !(event.getContainer() instanceof CookingPotMenu menu)) return;
        for (int i = 0; i < menu.slots.size(); i++) {
            Slot slot = menu.slots.get(i);
            if (slot.getClass() == CookingPotResultSlot.class) {
                Slot watched = new WatchedSlot(player, menu.blockEntity, (CookingPotResultSlot) slot);
                watched.index = slot.index;
                menu.slots.set(i, watched);
            }
        }
    }

    private final class WatchedSlot extends CookingPotResultSlot {
        private final ServerPlayer player;
        /** What was in the slot when the click began; nothing else happens to it during a click. */
        private ItemStack before = ItemStack.EMPTY;

        private WatchedSlot(ServerPlayer player, CookingPotBlockEntity pot, CookingPotResultSlot slot) {
            super(player, pot, slot.getItemHandler(), slot.getSlotIndex(), slot.x, slot.y);
            this.player = player;
        }

        @Override
        public boolean mayPickup(Player clicking) {
            before = getItem().copy();
            return super.mayPickup(clicking);
        }

        @Override
        public void onTake(Player taking, ItemStack stack) {
            super.onTake(taking, stack);
            int left = ItemStack.isSameItemSameComponents(before, getItem()) ? getItem().getCount() : 0;
            if (before.getCount() > left) cooked(player, before, before.getCount() - left);
            before = getItem().copy();
        }
    }

    // ---- the kitchen of an NPC ----

    @Override
    public Optional<Kitchen> kitchen() { return Optional.of(this); }

    @Override
    public List<Dish> dishes(ServerLevel level) {
        return level.getRecipeManager().getAllRecipesFor(ModRecipeTypes.COOKING.get()).stream()
                .sorted(Comparator.comparing(RecipeHolder::id)).map(holder -> dish(level, holder))
                .filter(dish -> !dish.meal().isEmpty()).toList();
    }

    private static Dish dish(ServerLevel level, RecipeHolder<CookingPotRecipe> holder) {
        CookingPotRecipe recipe = holder.value();
        return new Dish(holder.id(), recipe.getResultItem(level.registryAccess()), recipe.getIngredients(),
                recipe.getOutputContainer(), recipe.getCookTime());
    }

    @Override
    public boolean isPot(BlockState state) { return state.getBlock() instanceof CookingPotBlock; }

    private static Optional<CookingPotBlockEntity> pot(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CookingPotBlockEntity pot ? Optional.of(pot) : Optional.empty();
    }

    @Override
    public Pot look(ServerLevel level, BlockPos pos) {
        return pot(level, pos).map(pot -> new Pot(pot.isHeated(), !isEmpty(pot, CookingPotBlockEntity.MEAL_DISPLAY_SLOT),
                        pot.getInventory().getStackInSlot(mealSlot(pot)).copy(),
                        isEmpty(pot, CookingPotBlockEntity.INVENTORY_SIZE)))
                .orElse(new Pot(false, false, ItemStack.EMPTY, false));
    }

    /** A meal that needs no bowl goes on to the last slot by itself. */
    private static int mealSlot(CookingPotBlockEntity pot) {
        return pot.getMeal().isEmpty() ? CookingPotBlockEntity.OUTPUT_SLOT : CookingPotBlockEntity.MEAL_DISPLAY_SLOT;
    }

    private static boolean isEmpty(CookingPotBlockEntity pot, int slots) {
        for (int slot = 0; slot < slots; slot++) {
            if (!pot.getInventory().getStackInSlot(slot).isEmpty()) return false;
        }
        return true;
    }

    @Override
    public boolean fill(ServerLevel level, BlockPos pos, List<ItemStack> ingredients) {
        CookingPotBlockEntity pot = pot(level, pos).orElse(null);
        if (pot == null || !isEmpty(pot, CookingPotBlockEntity.INVENTORY_SIZE) || ingredients.size() > CookingPotBlockEntity.MEAL_DISPLAY_SLOT) return false;
        for (int slot = 0; slot < ingredients.size(); slot++) {
            pot.getInventory().setStackInSlot(slot, ingredients.get(slot).copyWithCount(1));
        }
        return true;
    }

    @Override
    public ItemStack serve(ServerLevel level, BlockPos pos, int portions) {
        return pot(level, pos).map(pot -> pot.getInventory()
                .extractItem(mealSlot(pot), portions, false)).orElse(ItemStack.EMPTY);
    }

    @Override
    public ItemStack leftover(ItemStack ingredient) {
        if (ingredient.hasCraftingRemainingItem()) return ingredient.getCraftingRemainingItem();
        var other = CookingPotBlockEntity.INGREDIENT_REMAINDER_OVERRIDES.get(ingredient.getItem());
        return other == null ? ItemStack.EMPTY : other.getDefaultInstance();
    }

    private static ResourceLocation id(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()); }
}

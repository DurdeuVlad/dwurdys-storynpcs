package com.storynpcs.runtime.job;

import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.animation.AnimationMoment;
import com.storynpcs.domain.job.JobConfig;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.integration.Kitchen;
import com.storynpcs.integration.Kitchen.Dish;
import com.storynpcs.integration.Kitchen.Pot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A cook at a pot: adds one ingredient after the other, stirs until the meal is done and serves it. With
 * its own ingredients it cooks for show; otherwise it takes them out of a chest and brings the meals back.
 *
 * <p>What the NPC holds is only a picture. Real items go straight from the chest to the pot and back, so
 * nothing is lost when the NPC dies or the server stops.
 */
final class CookWork implements NpcWork {

    /** In the data of the NPC: the pot in which its own meal cooks, so that it comes back to it after a restart. */
    static final String COOKING_KEY = "storynpcs:cooking";
    /** Pots stand on a stove or a campfire, and in kitchens with a step or a cellar. */
    private static final int HEIGHT = 3;
    /** Ticks for which a cook knows its pots and chests before it looks around again. */
    private static final int KNOWS_KITCHEN = 200;
    private static final int IDLE_PAUSE = 100;
    /** A pot that is this much slower than its recipe has gone cold. */
    private static final int PATIENCE = 200;
    private static final int SHOWS_MEAL = 30;
    private static final int LIFTS_LID = 10;
    private static final double REACH = 2.0;
    /** From where a cook that can't walk is seen to be cooking. */
    private static final double SEEN_AT_POT = 3.0;

    private enum Step { REST, FETCH, FILL, STIR, SERVE, STORE }

    private final StoryNpcEntity npc;
    private final ServerLevel level;
    private final JobConfig job;
    private final Supplier<BlockPos> middle;
    private final WorkChests chests;
    private final List<BlockPos> pots = new ArrayList<>();
    private long knownUntil = Long.MIN_VALUE;

    private Step step = Step.REST;
    /** The step takes two strokes, and one of them is done. */
    private boolean half;
    private long nextPlanAt;
    private long nextStrokeAt;
    private BlockPos pot;
    /** The chest to fetch from or to bring the meal to. */
    private BlockPos chest;
    private Dish dish;
    /** The ingredients as they are shown, one for each stroke. */
    private List<ItemStack> ingredients = List.of();
    private int added;
    private long doneAt;
    /** The recipe of the last dish, so that the next one is another. */
    private Identifier last;

    /** What the NPC held before it took something for its work, and what it was given to hold. */
    private ItemStack own = ItemStack.EMPTY;
    private ItemStack held;

    CookWork(StoryNpcEntity npc, ServerLevel level, JobConfig job, Supplier<BlockPos> middle) {
        this.npc = npc;
        this.level = level;
        this.job = job;
        this.middle = middle;
        this.chests = new WorkChests(level);
    }

    private boolean fromChests() { return job.getCookSupplies() == JobConfig.CookSupplies.CHEST; }

    private <T> Optional<T> inKitchen(Function<Kitchen, T> question) {
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        return mod == null ? Optional.empty() : mod.getIntegrations().inKitchen(question);
    }

    private boolean isPot(BlockPos pos) {
        return level.isLoaded(pos) && inKitchen(kitchen -> kitchen.isPot(level.getBlockState(pos))).orElse(false);
    }

    private Pot look(BlockPos pos) {
        return inKitchen(kitchen -> kitchen.look(level, pos)).orElse(new Pot(false, false, ItemStack.EMPTY, false));
    }

    // ---- what comes next ----

    @Override
    @Nullable
    public BlockPos next(long now) {
        chests.tick(now);
        if (step != Step.REST && !(step == Step.STORE ? chests.isChest(chest) : isPot(pot))) {
            rest(now, 0);
        }
        if (step == Step.REST && now >= nextPlanAt) {
            nextPlanAt = now + IDLE_PAUSE;
            plan(now);
        }
        return switch (step) {
            case REST -> null;
            case FETCH, STORE -> chest;
            case FILL, STIR, SERVE -> pot;
        };
    }

    private void rest(long now, int pause) {
        putDown();
        step = Step.REST;
        nextPlanAt = now + pause;
    }

    private void plan(long now) {
        lookAround(now);
        if (pots.isEmpty()) return;
        List<Dish> dishes = inKitchen(kitchen -> kitchen.dishes(level)).orElse(List.of());
        if (comesBack(dishes, now)) return;
        List<Dish> menu = menu(dishes);
        BlockPos free = pots.stream().filter(this::canUse)
                .min(Comparator.comparingDouble(pos -> pos.distToCenterSqr(npc.position()))).orElse(null);
        if (menu.isEmpty() || free == null) return;
        if (!fromChests()) {
            begin(free, menu.getFirst(), Step.FILL);
            ingredients = dish.ingredients().stream().map(CookWork::example).filter(item -> !item.isEmpty()).toList();
        } else if (chests.hasRoom()) { // with full chests the ingredients stay where they are
            Larder larder = new Larder(chests);
            for (Dish next : menu) {
                List<WorkChests.Slot> found = larder.forDish(next);
                if (found == null) continue;
                begin(free, next, Step.FETCH);
                ingredients = found.stream().map(slot -> slot.stack().copyWithCount(1)).toList();
                chest = chests.nearest(npc.blockPosition());
                break;
            }
        }
        show();
    }

    private void begin(BlockPos pot, Dish dish, Step first) {
        this.pot = pot;
        this.dish = dish;
        go(first);
        added = 0;
        last = dish.recipe();
    }

    private void go(Step next) {
        step = next;
        half = false;
    }

    /** Goes on with the meal of an earlier time. @return whether there is one, also when it has to wait */
    private boolean comesBack(List<Dish> dishes, long now) {
        CompoundTag saved = npc.getPersistentData().getCompoundOrEmpty(COOKING_KEY);
        if (saved.isEmpty()) return false;
        BlockPos at = BlockPos.of(saved.getLongOr("pot", 0L));
        Dish cooked = dishes.stream().filter(dish -> dish.recipe().toString().equals(saved.getStringOr("recipe", "")))
                .findFirst().orElse(null);
        Pot state = pots.contains(at) ? look(at) : null;
        boolean ready = state != null && cooked != null && state.meal().is(cooked.meal().getItem());
        if (!fromChests() || cooked == null || state == null || !ready && !state.cooking()) {
            npc.getPersistentData().remove(COOKING_KEY);
            return false;
        }
        if (ready && !state.cooking() ? bowls(cooked) > 0 && chests.hasRoom() : state.hot()) {
            begin(at, cooked, Step.STIR);
            ingredients = List.of();
            doneAt = now + cooked.ticks() + PATIENCE;
            show();
        }
        return true;
    }

    /** For show any pot will do that is hot. A meal that is meant to be eaten needs one that nobody uses. */
    private boolean canUse(BlockPos pos) {
        Pot now = look(pos);
        return now.hot() && (!fromChests() || now.empty());
    }

    /** The pots and chests around the work place. */
    private void lookAround(long now) {
        if (now < knownUntil && !pots.isEmpty() && pots.stream().allMatch(this::isPot)) return;
        knownUntil = now + KNOWS_KITCHEN;
        pots.clear();
        chests.clear();
        double radius = Math.min(job.getWorkRadiusBlocks(), ServerSettings.FARMERS_DELIGHT_COOK_RADIUS.get());
        int bound = (int) Math.ceil(radius);
        BlockPos base = middle.get();
        inKitchen(kitchen -> {
            for (BlockPos pos : BlockPos.betweenClosed(base.offset(-bound, -HEIGHT, -bound),
                    base.offset(bound, HEIGHT, bound))) {
                int dx = pos.getX() - base.getX();
                int dz = pos.getZ() - base.getZ();
                if (dx * dx + dz * dz > radius * radius || !level.isLoaded(pos)) continue;
                var state = level.getBlockState(pos);
                if (kitchen.isPot(state)) pots.add(pos.immutable());
                else if (fromChests() && chests.isChest(state)) chests.add(pos);
            }
            return true;
        });
    }

    /** What this cook may cook now, the next dish first. What its shop has sold comes before everything else. */
    private List<Dish> menu(List<Dish> dishes) {
        Map<String, Boolean> shop = job.isCookForShop() ? npc.getDefinition().flatMap(def ->
                Optional.ofNullable(StoryNpcsAccess.mod(level)).map(mod -> mod.getApplicationService().shopItems(def)))
                .orElse(Map.of()) : Map.of();
        List<String> meals = job.getCookMeals().stream().map(Object::toString).toList();
        List<Dish> menu = dishes.stream().filter(dish -> meals.contains(idOf(dish.meal()))).toList();
        if (meals.isEmpty()) {
            menu = dishes.stream().filter(dish -> shop.containsKey(idOf(dish.meal()))).toList();
            if (menu.isEmpty()) menu = dishes;
        }
        List<Dish> next = inTurn(menu.stream().filter(dish -> shop.getOrDefault(idOf(dish.meal()), false)).toList());
        List<Dish> others = inTurn(menu);
        others.removeAll(next);
        next.addAll(others);
        return next;
    }

    /** Begins after the last dish. The first one differs, so that cooks side by side do not all make the same. */
    private List<Dish> inTurn(List<Dish> menu) {
        List<Dish> inTurn = new ArrayList<>(menu);
        int from = last == null ? npc.getId() : 0;
        for (int i = 0; i < menu.size(); i++) {
            if (menu.get(i).recipe().equals(last)) from = i + 1;
        }
        Collections.rotate(inTurn, -from);
        return inTurn;
    }

    // ---- going there ----

    @Override
    public long place(BlockPos target) { return target.asLong(); }

    @Override
    public boolean isInReach(BlockPos target) { return isWithin(target, REACH); }

    private boolean isWithin(BlockPos target, double reach) {
        double dx = npc.getX() - target.getX() - 0.5;
        double dz = npc.getZ() - target.getZ() - 0.5;
        return dx * dx + dz * dz <= reach * reach && Math.abs(npc.getY() - target.getY()) <= 2.5;
    }

    @Override
    public List<BlockPos> standsFor(BlockPos target) {
        List<BlockPos> stands = new ArrayList<>();
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos stand = Footing.inColumn(level, target.relative(side), 0, 2);
            if (stand != null) stands.add(stand);
        }
        stands.sort(Comparator.comparingDouble(npc.blockPosition()::distSqr));
        return stands;
    }

    @Override
    public BlockPos restingPlace(BlockPos post) { return post; }

    // ---- the work ----

    @Override
    public int work(BlockPos target, long now) {
        int pause = switch (step) {
            case FETCH -> fetch(now);
            case FILL -> fill(now);
            case STIR -> stir(now);
            case SERVE -> serve(now);
            case STORE -> store(now);
            case REST -> 1;
        };
        show();
        return pause;
    }

    private int fetch(long now) {
        if (half) {
            go(Step.FILL);
            return 1;
        }
        half = true;
        chests.openLid(chest, now);
        return WorkChests.LID_OPEN_TICKS;
    }

    /** One ingredient for each stroke. The real ones all go into the pot with the first. */
    private int fill(long now) {
        if (added == 0 && fromChests() && !fillPot()) {
            rest(now, IDLE_PAUSE);
            return 1;
        }
        if (added < ingredients.size()) {
            Vec3 top = Vec3.atBottomCenterOf(pot).add(0, 0.8, 0);
            if (!ingredients.get(added).isEmpty()) {
                level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM,
                                net.minecraft.world.item.ItemStackTemplate.fromNonEmptyStack(ingredients.get(added))),
                        top.x, top.y, top.z, 6, 0.1, 0.05, 0.1, 0.03);
            }
            level.playSound(null, pot, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.15F, 1.4F);
            added++;
        }
        if (added >= ingredients.size()) {
            go(Step.STIR);
            doneAt = now + dish.ticks() + (fromChests() ? PATIENCE : 0);
        }
        return stroke();
    }

    /** Somebody may have been at the chest or the pot in the meantime. */
    private boolean fillPot() {
        List<WorkChests.Slot> found = look(pot).hot() ? new Larder(chests).forDish(dish) : null;
        if (found == null) return false;
        List<ItemStack> taken = found.stream().map(slot -> slot.take(1)).toList();
        if (!inKitchen(kitchen -> kitchen.fill(level, pot, taken)).orElse(false)) {
            taken.forEach(item -> chests.store(item, npc.blockPosition()));
            return false;
        }
        ingredients = taken;
        CompoundTag cooking = new CompoundTag();
        cooking.putLong("pot", pot.asLong());
        cooking.putString("recipe", dish.recipe().toString());
        npc.getPersistentData().put(COOKING_KEY, cooking);
        return true;
    }

    private int stir(long now) {
        if (!fromChests()) {
            if (now >= doneAt) go(Step.SERVE);
            return stroke();
        }
        Pot state = look(pot);
        if (state.meal().is(dish.meal().getItem()) && !state.cooking()) {
            go(Step.SERVE);
            return 1;
        }
        if (now >= doneAt || !state.cooking()) rest(now, IDLE_PAUSE); // see comesBack
        return stroke();
    }

    private int serve(long now) {
        if (half) {
            rest(now, job.getCookPauseTicks());
            return 1;
        }
        int portions = fromChests() ? takeMeal() : dish.meal().getCount();
        if (portions == 0) {
            rest(now, IDLE_PAUSE);
            return 1;
        }
        level.playSound(null, pot, SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
        half = true;
        int left = portions - toShop(portions);
        if (fromChests() && left > 0) {
            BlockPos storage = chests.store(dish.meal().copyWithCount(left), pot);
            if (storage != null) {
                chest = storage;
                go(Step.STORE);
            }
        }
        return SHOWS_MEAL;
    }

    private int store(long now) {
        if (half) {
            rest(now, job.getCookPauseTicks());
            return 1;
        }
        half = true;
        chests.openLid(chest, now);
        return LIFTS_LID;
    }

    private int stroke() { return Math.max(10, job.getTickPeriod()); }

    private int toShop(int portions) {
        StoryNpcs mod = StoryNpcsAccess.mod(level);
        return !job.isCookForShop() || mod == null ? 0 : npc.getDefinition().map(def ->
                mod.getApplicationService().fillShop(def, idOf(dish.meal()), portions)).orElse(0);
    }

    /** How many portions of a meal can be served. */
    private int bowls(Dish dish) {
        return dish.servedIn().isEmpty() ? Integer.MAX_VALUE
                : chests.find(item -> item.is(dish.servedIn().getItem())).stream().mapToInt(slot -> slot.stack().getCount()).sum();
    }

    /** Takes as many portions out of the pot as there are bowls, and what the ingredients left behind. */
    private int takeMeal() {
        int wanted = Math.min(look(pot).meal().getCount(), bowls(dish));
        int served = wanted == 0 ? 0 : inKitchen(kitchen -> kitchen.serve(level, pot, wanted)).orElse(ItemStack.EMPTY).getCount();
        int bowls = dish.servedIn().isEmpty() ? 0 : served;
        for (WorkChests.Slot slot : chests.find(item -> item.is(dish.servedIn().getItem()))) {
            if (bowls > 0) bowls -= slot.take(bowls).getCount();
        }
        if (look(pot).meal().isEmpty()) npc.getPersistentData().remove(COOKING_KEY);
        if (served > 0) collectLeftovers();
        return served;
    }

    /** The pot throws out empty buckets and bottles. */
    private void collectLeftovers() {
        List<ItemEntity> around = level.getEntitiesOfClass(ItemEntity.class, new AABB(pot).inflate(2));
        if (around.isEmpty()) return;
        for (Ingredient ingredient : dish.ingredients()) {
            List<ItemStack> leftovers = inKitchen(kitchen -> ingredient.items().map(ItemStack::new)
                    .map(kitchen::leftover).filter(item -> !item.isEmpty()).toList()).orElse(List.of());
            for (ItemEntity entity : around) {
                if (entity.isAlive() && leftovers.stream().anyMatch(item ->
                        ItemStack.isSameItemSameComponents(item, entity.getItem()))) {
                    chests.store(entity.getItem().split(1), pot);
                    if (entity.getItem().isEmpty()) entity.discard();
                    break;
                }
            }
        }
    }

    @Override
    public void workInPlace(int ticks, long now) {
        BlockPos target = next(now);
        if (target == null || now < nextStrokeAt) return;
        if (isWithin(target, SEEN_AT_POT)) {
            Vec3 middle = Vec3.atCenterOf(target);
            npc.getLookControl().setLookAt(middle);
            NpcWorker.turnTo(npc, middle);
            npc.swing(InteractionHand.MAIN_HAND);
            npc.playMoment(AnimationMoment.WORKING);
        }
        nextStrokeAt = now + work(target, now);
    }

    // ---- the hand ----

    /** The ingredient that comes next, the finished meal, or something to stir with. */
    private void show() {
        ItemStack item = switch (step) {
            case REST -> ItemStack.EMPTY;
            case FETCH -> half && !ingredients.isEmpty() ? ingredients.getFirst() : ItemStack.EMPTY;
            case FILL -> added < ingredients.size() ? ingredients.get(added) : ItemStack.EMPTY;
            case STIR -> (held == null ? npc.getMainHandItem() : own).isEmpty()
                    ? Items.STICK.getDefaultInstance() : ItemStack.EMPTY;
            case SERVE -> half ? dish.meal() : ItemStack.EMPTY;
            case STORE -> dish.meal();
        };
        if (item.isEmpty()) {
            putDown();
        } else if (held == null || !ItemStack.isSameItemSameComponents(item, npc.getMainHandItem())) {
            if (npc.getMainHandItem() != held) own = npc.getMainHandItem(); // also after its things were changed
            held = item.copyWithCount(1);
            npc.setItemSlot(EquipmentSlot.MAINHAND, held);
        }
    }

    private void putDown() {
        if (held != null && npc.getMainHandItem() == held) npc.setItemSlot(EquipmentSlot.MAINHAND, own);
        held = null;
        own = ItemStack.EMPTY;
    }

    @Override
    public void pause() { putDown(); }

    @Override
    public void close() {
        putDown();
        chests.closeLid();
    }

    private static ItemStack example(Ingredient ingredient) {
        return ingredient.items().findFirst().map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private static String idOf(ItemStack stack) { return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(); }

    /** What is in the chests, counted once for all dishes. */
    private static final class Larder {
        private final List<List<WorkChests.Slot>> kinds = new ArrayList<>();
        private final int[] count;

        private Larder(WorkChests chests) {
            for (WorkChests.Slot slot : chests.find(stack -> true)) {
                kinds.stream().filter(kind -> ItemStack.isSameItemSameComponents(kind.getFirst().stack(), slot.stack()))
                        .findFirst().orElseGet(() -> {
                            kinds.add(new ArrayList<>());
                            return kinds.getLast();
                        }).add(slot);
            }
            count = kinds.stream().mapToInt(kind -> kind.stream().mapToInt(slot -> slot.stack().getCount()).sum()).toArray();
        }

        /** Where each ingredient of a dish is, or {@code null} if one is missing or a bowl to serve it in. */
        @Nullable
        private List<WorkChests.Slot> forDish(Dish dish) {
            int[] left = count.clone();
            List<WorkChests.Slot> found = new ArrayList<>();
            return find(dish, 0, left, found) ? found : null;
        }

        /** Tries every way, because the one onion may be needed where nothing else will do. */
        private boolean find(Dish dish, int ingredient, int[] left, List<WorkChests.Slot> found) {
            if (ingredient == dish.ingredients().size()) return hasBowls(dish, left);
            for (int kind = 0; kind < left.length; kind++) {
                if (left[kind] == 0 || !dish.ingredients().get(ingredient).test(kinds.get(kind).getFirst().stack())) continue;
                found.add(slotOf(kind, count[kind] - left[kind]));
                left[kind]--;
                if (find(dish, ingredient + 1, left, found)) return true;
                left[kind]++;
                found.removeLast();
            }
            return false;
        }

        private WorkChests.Slot slotOf(int kind, int nth) {
            for (WorkChests.Slot slot : kinds.get(kind)) {
                if (nth < slot.stack().getCount()) return slot;
                nth -= slot.stack().getCount();
            }
            throw new IllegalStateException("counted more than there is");
        }

        private boolean hasBowls(Dish dish, int[] left) {
            int bowls = 0;
            for (int kind = 0; kind < left.length; kind++) {
                if (kinds.get(kind).getFirst().stack().is(dish.servedIn().getItem())) bowls += left[kind];
            }
            return dish.servedIn().isEmpty() || bowls >= dish.meal().getCount();
        }
    }
}

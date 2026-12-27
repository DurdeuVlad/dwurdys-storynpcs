package com.storynpcs.runtime.quest;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.runtime.Footway;
import com.storynpcs.runtime.job.SummonerWork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.item.Items;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The enemies that attack during one step of a quest. They are gone when the step is over. */
final class Attackers {

    private static final Logger LOGGER = LoggerFactory.getLogger(Attackers.class);
    private static final double NEAR = 8.0;
    private static final double FAR = 16.0;
    /** Half seconds without room for anybody until those who are missing are let off. */
    private static final int TRIES = 20;
    private static final int GLOW_AFTER_TICKS = 30 * 20;
    private static final int RETURN_AFTER_TICKS = 60 * 20;

    /** No entity has this id, so nobody takes them for helpers of their own. */
    private final UUID owner = UUID.randomUUID();
    private final String step;
    private final List<NamespacedId> kinds;
    private final List<Mob> mobs = new ArrayList<>();
    private int missing;
    private int tries;
    private int all;
    private int lastChange;

    /** @param step what the log calls the step they belong to */
    Attackers(String step, List<String> enemies) {
        this.step = step;
        List<NamespacedId> known = new ArrayList<>();
        for (String enemy : enemies) {
            try {
                known.add(NamespacedId.of(enemy.trim()));
            } catch (IllegalArgumentException malformed) {
                LOGGER.warn("Quest step {}: '{}' is no id of an NPC or a mob", step, enemy);
            }
        }
        this.kinds = known;
    }

    void call(int amount, int now) {
        missing = kinds.isEmpty() ? 0 : amount;
        all = missing;
        tries = 0;
        lastChange = now;
    }

    /** Twice a second: lets those come who are missing, and keeps the others at it. */
    void tick(ServerLevel level, BlockPos middle, List<? extends LivingEntity> targets, int now) {
        if (mobs.removeIf(mob -> mob.isRemoved() || !mob.isAlive())) lastChange = now;
        if (missing > 0) callMissing(level, middle, now);
        int since = now - lastChange;
        for (int i = 0; i < mobs.size(); i++) {
            Mob mob = mobs.get(i);
            if (since >= GLOW_AFTER_TICKS) mob.addEffect(new MobEffectInstance(MobEffects.GLOWING, 40, 0, false, false));
            if (since >= RETURN_AFTER_TICKS && isOutOfReach(mob, middle)) {
                BlockPos place = SummonerWork.findPlace(level, middle, mob, NEAR, FAR);
                if (place != null) mob.teleportTo(place.getX() + 0.5, place.getY(), place.getZ() + 0.5);
            }
            if (!targets.isEmpty()) SummonerWork.sendAt(mob, targets.get(i % targets.size()));
        }
        if (since >= RETURN_AFTER_TICKS) lastChange = now - GLOW_AFTER_TICKS;
    }

    /** Too far away, or on a roof or a ledge that has no way down. */
    private static boolean isOutOfReach(Mob mob, BlockPos middle) {
        return mob.blockPosition().distSqr(middle) > FAR * FAR || !Footway.leads(mob, middle);
    }

    private void callMissing(ServerLevel level, BlockPos middle, int now) {
        int before = missing;
        for (int i = 0; i < before; i++) {
            Mob mob = SummonerWork.callTo(level, middle, kinds.get(level.random.nextInt(kinds.size())), owner, NEAR, FAR);
            if (mob == null) continue;
            missing--;
            mob.setPersistenceRequired();
            // Under a block the size of a button the sun does not burn them, and nobody sees it.
            if (mob.getMobType() == MobType.UNDEAD && mob.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
                mob.setItemSlot(EquipmentSlot.HEAD, Items.STONE_BUTTON.getDefaultInstance());
                mob.setDropChance(EquipmentSlot.HEAD, 0.0F);
            }
            mobs.add(mob);
        }
        if (missing < before) {
            tries = 0;
            lastChange = now;
        } else if (++tries >= TRIES) {
            LOGGER.warn("Quest step {}: {} of {} enemies could not come to {}. Is there room, do they exist, "
                    + "and is the difficulty not Peaceful?", step, missing, all, middle.toShortString());
            all -= missing;
            missing = 0;
        }
    }

    /** Beaten in a way that leaves it alive, such as one that hides until it comes back. */
    void beaten(Entity victim) {
        if (victim instanceof Mob mob && mobs.remove(mob)) {
            lastChange = mob.level().getServer().getTickCount();
            if (mob.isAlive() && mob.level() instanceof ServerLevel level) SummonerWork.sendAway(mob, level);
        }
    }

    boolean areBeaten() { return missing == 0 && mobs.isEmpty(); }

    int left() { return missing + mobs.size(); }

    /** How many are left, from 1 for all of them to 0. */
    float share() { return all == 0 ? 0.0F : net.minecraft.util.Mth.clamp((float) left() / all, 0.0F, 1.0F); }

    void sendAway() {
        for (Mob mob : mobs) {
            if (!mob.isRemoved() && mob.level() instanceof ServerLevel level) SummonerWork.sendAway(mob, level);
        }
        mobs.clear();
        missing = 0;
    }
}

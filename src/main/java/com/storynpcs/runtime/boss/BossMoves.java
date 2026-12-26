package com.storynpcs.runtime.boss;

import com.storynpcs.ai.combat.Sides;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.ability.AbilityTrigger;
import com.storynpcs.domain.ability.AbilityType;
import com.storynpcs.domain.ability.NpcAbility;
import com.storynpcs.domain.boss.BossAim;
import com.storynpcs.domain.boss.BossAttack;
import com.storynpcs.domain.boss.BossAttackType;
import com.storynpcs.domain.boss.BossFight;
import com.storynpcs.domain.boss.BossShape;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.ClientboundBossWarningPayload;
import com.storynpcs.runtime.party.KillCredit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The attacks of a boss: it picks one, shows where it will land, and lets it land there. Where the
 * mark is does not change any more once players see it, so stepping out of it always helps.
 */
final class BossMoves {

    private static final int THINK_TICKS = 5;
    /** Blocks per tick of a charge. */
    private static final double CHARGE_SPEED = 0.9;
    private static final double SEEN_FROM = 64;
    private static final int GROUND_SEARCH = 6;
    /** Rocks may touch, but not lie on each other. */
    private static final double ROCK_SPACE = 1.4;

    private final StoryNpcEntity npc;
    private final BossBattle battle;

    private final Map<BossAttack, Long> readyAt = new IdentityHashMap<>();
    private long restUntil;

    private @Nullable BossAttack attack;
    private List<BossShape> marks = List.of();
    private long landsAt;
    private float yaw;
    private final Set<UUID> hit = new HashSet<>();
    /** Set while the boss runs along its line. */
    private boolean charging;
    private double ran;
    /** Set while a spell runs, which ends in its own time. */
    private boolean casting;
    /** Whom the attack is meant for. */
    private @Nullable LivingEntity aimed;
    private int stuck;

    BossMoves(StoryNpcEntity npc, BossBattle battle) {
        this.npc = npc;
        this.battle = battle;
    }

    boolean isBusy() { return attack != null; }

    void restUntil(long tick) { restUntil = tick; }

    void forgetCooldowns() { readyAt.clear(); }

    /** It stands where it stands and looks where it looks. */
    void hold() {
        npc.getNavigation().stop();
        npc.setXxa(0);
        npc.setZza(0);
    }

    void tick(BossFight boss, long now) {
        if (attack != null) {
            if (charging) {
                charge(now);
            } else if (casting) {
                hold();
                if (!npc.spellcasting().isCasting()) done(now);
            } else {
                hold();
                npc.face(yaw);
                if (now >= landsAt) land(now);
            }
            return;
        }
        if (now < restUntil || (now + npc.getId()) % THINK_TICKS != 0 || npc.isPassenger()) return;
        // One of the spells on its Fight page.
        if (npc.spellcasting().isCasting()) return;
        LivingEntity target = battle.target();
        if (target == null) return;
        BossAttack next = pick(boss.attacksIn(battle.phaseNumber() - 1), target, now);
        if (next != null) start(next, now);
    }

    private @Nullable BossAttack pick(List<BossAttack> attacks, LivingEntity target, long now) {
        double distance = Math.sqrt(npc.distanceToSqr(target));
        List<BossAttack> able = attacks.stream()
                .filter(one -> now >= readyAt.getOrDefault(one, Long.MIN_VALUE))
                .filter(one -> one.fitsDistance(distance) && makesSense(one)).toList();
        int all = able.stream().mapToInt(BossAttack::chance).sum();
        if (all == 0) return null;
        int roll = npc.getRandom().nextInt(all);
        for (BossAttack one : able) {
            roll -= one.chance();
            if (roll < 0) return one;
        }
        return null;
    }

    private boolean makesSense(BossAttack one) {
        return switch (one.getType()) {
            case HELPERS -> one.getHelper() != null && battle.helperCount() < one.mostAlive();
            case SHIELD -> !battle.isShielded() && (!one.endsWithHelpers() || battle.hasHelpers());
            case SPELL -> npc.spellcasting().isPossible() && npc.spellcasting().isFree();
            // From the air a jump or a fall would go on under it.
            case CHARGE -> npc.onGround();
            default -> true;
        };
    }

    /** @return false when it did not come about, such as a charge against a wall */
    boolean start(BossAttack chosen, long now) {
        boolean spell = chosen.getType() == BossAttackType.SPELL;
        aimed = aim(chosen);
        yaw = aimed == null || aimed == npc ? npc.getYRot() : yawTo(aimed.position());
        List<BossShape> planned = plan(chosen, aimed);
        if (chosen.getType().marksGround() && planned.isEmpty()
                || spell && (aimed == null || !npc.spellcasting().isPossible())) {
            readyAt.put(chosen, now + 40);
            return false;
        }
        npc.spellcasting().stop();
        attack = chosen;
        marks = planned;
        hit.clear();
        charging = false;
        casting = false;
        int warning = chosen.warning() * (int) (long) ServerSettings.BOSSES_WARNING_PERCENT.get() / 100;
        landsAt = now + warning;
        hold();
        npc.face(yaw);
        if (warning > 0) {
            npc.playAnimation(chosen.plays(), warning);
            if (!marks.isEmpty()) {
                tell(new ClientboundBossWarningPayload(npc.getId(), marks, warning, chosen.markColor(),
                        chosen.getType() == BossAttackType.ROCKS ? rock(chosen) : Blocks.AIR.defaultBlockState()));
                battle.sound("minecraft:block.note_block.bass", npc.position(), 1.6F, 0.6F);
            }
        }
        battle.say(chosen.getLine());
        return true;
    }

    /** Whoever sees the marks must see them go. */
    void cancel() {
        if (attack == null) return;
        if (!marks.isEmpty()) {
            tell(new ClientboundBossWarningPayload(npc.getId(), List.of(), 0, 0, Blocks.AIR.defaultBlockState()));
        }
        if (casting) npc.spellcasting().stop();
        if (npc.playedAnimation() != null) npc.stopAnimation();
        done(npc.level().getGameTime());
    }

    private void done(long now) {
        if (attack != null) readyAt.put(attack, now + attack.cooldown());
        BossFight boss = battle.boss();
        var phase = boss == null ? null : boss.phase(battle.phaseNumber() - 1);
        restUntil = Math.max(restUntil, now + (phase == null ? 40 : phase.pause()));
        attack = null;
        marks = List.of();
        aimed = null;
        charging = false;
        casting = false;
    }

    private @Nullable LivingEntity aim(BossAttack chosen) {
        List<ServerPlayer> fighters = battle.fighters();
        LivingEntity target = battle.target();
        return switch (chosen.aimedAt()) {
            case SELF -> npc;
            case TARGET -> target;
            case RANDOM -> fighters.isEmpty() ? target : fighters.get(npc.getRandom().nextInt(fighters.size()));
            case FARTHEST -> fighters.stream().max(java.util.Comparator.comparingDouble(npc::distanceToSqr))
                    .map(LivingEntity.class::cast).orElse(target);
        };
    }

    private float yawTo(Vec3 place) {
        return (float) Math.toDegrees(Math.atan2(place.z - npc.getZ(), place.x - npc.getX())) - 90;
    }

    // ---- where it lands ----

    private List<BossShape> plan(BossAttack chosen, @Nullable LivingEntity aimed) {
        double y = feetOf(npc);
        switch (chosen.getType()) {
            case CIRCLE -> {
                LivingEntity at = aimed == null ? npc : aimed;
                return List.of(BossShape.circle(at.getX(), feetOf(at), at.getZ(), chosen.size()));
            }
            case CONE -> {
                return List.of(BossShape.cone(npc.getX(), y, npc.getZ(), yaw, chosen.size(), chosen.opening()));
            }
            case CHARGE -> {
                double length = wayAhead(chosen.reach());
                return length < 2 ? List.of()
                        : List.of(BossShape.line(npc.getX(), y, npc.getZ(), yaw, length, chosen.breadth()));
            }
            case ROCKS -> {
                return rocks(chosen);
            }
            default -> {
                return List.of();
            }
        }
    }

    /** One on every fighter, as far as they go round, and the others around the boss. */
    private List<BossShape> rocks(BossAttack chosen) {
        List<BossShape> rocks = new ArrayList<>();
        List<ServerPlayer> fighters = new ArrayList<>(battle.fighters());
        java.util.Collections.shuffle(fighters, new java.util.Random(npc.getRandom().nextLong()));
        List<LivingEntity> aimed = new ArrayList<>(fighters);
        if (aimed.isEmpty() && battle.target() != null) aimed.add(battle.target());
        double reach = chosen.reach();
        for (LivingEntity one : aimed) {
            if (rocks.size() < chosen.many() && one.distanceToSqr(npc) <= Mth.square(reach + 8)) {
                addRock(rocks, chosen, one.getX(), one.getY(), one.getZ());
            }
        }
        for (int tries = 0; tries < chosen.many() * 4 && rocks.size() < chosen.many(); tries++) {
            double angle = npc.getRandom().nextDouble() * Math.PI * 2;
            double far = Math.sqrt(npc.getRandom().nextDouble()) * reach;
            addRock(rocks, chosen, npc.getX() + Math.cos(angle) * far, npc.getY(), npc.getZ() + Math.sin(angle) * far);
        }
        return rocks;
    }

    private void addRock(List<BossShape> rocks, BossAttack chosen, double x, double y, double z) {
        double space = Mth.square(chosen.size() * ROCK_SPACE);
        if (rocks.stream().anyMatch(rock -> Mth.square(rock.x() - x) + Mth.square(rock.z() - z) < space)) return;
        double ground = groundBelow(x, y, z);
        if (Double.isNaN(ground)) return;
        rocks.add(BossShape.circle(x, ground, z, chosen.size()));
    }

    private double feetOf(LivingEntity one) {
        double ground = groundBelow(one.getX(), one.getY(), one.getZ());
        return Double.isNaN(ground) ? one.getY() : ground;
    }

    /** The top of the ground here, or not a number when there is none near. For somebody who jumps, the ground below. */
    private double groundBelow(double x, double y, double z) {
        ServerLevel level = level();
        BlockPos.MutableBlockPos at = BlockPos.containing(x, y + 0.01, z).mutable();
        if (!level.isLoaded(at)) return Double.NaN;
        // Out of a hill, for a rock beside the boss.
        for (int up = 0; up < GROUND_SEARCH && isSolid(level, at); up++) at.move(0, 1, 0);
        for (int down = 0; down < 2 * GROUND_SEARCH; down++) {
            BlockPos below = at.below();
            var shape = level.getBlockState(below).getCollisionShape(level, below);
            if (!shape.isEmpty()) return below.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
            at.move(0, -1, 0);
        }
        return Double.NaN;
    }

    private static boolean isSolid(ServerLevel level, BlockPos pos) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return !shape.isEmpty() && shape.max(net.minecraft.core.Direction.Axis.Y) >= 1;
    }

    /** How far the boss can run ahead before a wall, a cliff or the edge of the arena. */
    private double wayAhead(double most) {
        Vec3 step = Vec3.directionFromRotation(0, yaw).scale(0.5);
        AABB body = npc.getBoundingBox().deflate(0.05);
        double y = npc.getY();
        double far = 0;
        while (far + 0.5 <= most) {
            double x = npc.getX() + step.x * (far / 0.5 + 1);
            double z = npc.getZ() + step.z * (far / 0.5 + 1);
            double ground = groundBelow(x, y + npc.maxUpStep(), z);
            if (Double.isNaN(ground) || ground > y + npc.maxUpStep() || ground < y - 1.5) break;
            y = ground;
            if (!level().noCollision(npc, body.move(x - npc.getX(), y - npc.getY() + 0.05 + npc.maxUpStep() / 2,
                    z - npc.getZ()))) {
                break;
            }
            far += 0.5;
        }
        return far;
    }

    // ---- it lands ----

    private void land(long now) {
        BossAttack landed = attack;
        switch (landed.getType()) {
            case CHARGE -> {
                charging = true;
                ran = 0;
                stuck = 0;
                strike(landed);
                return;
            }
            case HELPERS -> battle.callHelpers(landed.getHelper(),
                    Math.min(landed.many(), landed.mostAlive() - battle.helperCount()), landed.reach());
            case SPELL -> {
                battle.sound(landed.heard(), npc.position(), 1.4F, 1);
                casting = cast(landed);
                if (!casting) done(now);
                return;
            }
            case SHIELD -> battle.raiseShield(landed.lasts(), landed.shieldStrength(), landed.endsWithHelpers());
            default -> {
                for (BossShape mark : marks) hitAll(landed, mark, 0, Double.MAX_VALUE);
                marks.forEach(mark -> burst(landed, mark));
            }
        }
        strike(landed);
        done(now);
    }

    /** @return false when the spell did not come about, such as without a clear line */
    private boolean cast(BossAttack landed) {
        LivingEntity at = aimed != null && aimed.isAlive() ? aimed : battle.target();
        if (at == null) return false;
        NpcAbility spell = new NpcAbility(AbilityType.SPELL, AbilityTrigger.UPDATE);
        spell.setSpell(landed.getSpell());
        spell.setLevel(landed.spellStrength());
        return npc.spellcasting().start(spell, at);
    }

    private void strike(BossAttack landed) {
        if (landed.getType().strike() != null && landed.getAnimation() == null) {
            npc.playAnimation(landed.getType().strike());
        }
        npc.swing(InteractionHand.MAIN_HAND);
        Vec3 at = marks.size() == 1 ? new Vec3(marks.get(0).x(), marks.get(0).y(), marks.get(0).z()) : npc.position();
        battle.sound(landed.heard(), at, 1.4F, 0.8F + npc.getRandom().nextFloat() * 0.2F);
    }

    private void charge(long now) {
        BossShape way = marks.get(0);
        double before = ran;
        ran = Math.max(ran, way.ahead(npc.getX() - way.x(), npc.getZ() - way.z()));
        stuck = ran - before < 0.05 ? stuck + 1 : 0;
        double reach = npc.getBbWidth() / 2 + 0.6;
        hitAll(attack, way, before - reach, ran + reach);
        if (ran >= way.size() - 0.4 || stuck > 6) {
            npc.setDeltaMovement(0, npc.getDeltaMovement().y, 0);
            npc.stopAnimation();
            done(now);
            return;
        }
        npc.getNavigation().stop();
        npc.face(yaw);
        Vec3 step = Vec3.directionFromRotation(0, yaw).scale(Math.min(CHARGE_SPEED, way.size() - ran));
        npc.setDeltaMovement(step.x, npc.getDeltaMovement().y, step.z);
        npc.hasImpulse = true;
        level().sendParticles(ParticleTypes.CLOUD, npc.getX(), npc.getY() + 0.1, npc.getZ(), 3, 0.3, 0.05, 0.3, 0.02);
    }

    /** @param from only those so far along the way of the shape, for a charge */
    private void hitAll(BossAttack landed, BossShape mark, double from, double to) {
        double wide = mark.extent();
        AABB around = new AABB(mark.x() - wide, mark.y() - BossShape.DOWN, mark.z() - wide,
                mark.x() + wide, mark.y() + BossShape.UP, mark.z() + wide);
        for (LivingEntity one : level().getEntitiesOfClass(LivingEntity.class, around, this::isVictim)) {
            if (hit.contains(one.getUUID()) || !mark.contains(one.getX(), one.getY(), one.getZ())) continue;
            if (landed.getType() == BossAttackType.CHARGE) {
                double ahead = mark.ahead(one.getX() - mark.x(), one.getZ() - mark.z());
                if (ahead < from || ahead > to) continue;
            }
            hit.add(one.getUUID());
            hurt(landed, mark, one);
        }
    }

    /** Fighters, their companions and pets, and everybody else the boss is against. Who only watches is spared. */
    private boolean isVictim(LivingEntity one) {
        if (one == npc || !one.isAlive() || one instanceof ArmorStand
                || one instanceof StoryNpcEntity other && other.isHiddenDefeat()
                || one instanceof Player player && (player.isCreative() || player.isSpectator())) {
            return false;
        }
        if (Sides.isCalledByOwnSide(npc, one)) return false;
        ServerPlayer behind = KillCredit.playerBehind(one);
        return behind != null && battle.fighters().contains(behind) || Sides.isEnemy(npc, one);
    }

    private void hurt(BossAttack landed, BossShape mark, LivingEntity one) {
        float amount = (float) npc.levelDamage(landed.hurts());
        if (amount > 0) {
            // A blow of the boss a moment ago must not take the edge off this one.
            one.invulnerableTime = 0;
            one.hurt(npc.damageSources().mobAttack(npc), amount);
        }
        if (landed.pushes() > 0) push(landed, mark, one);
        if (landed.getEffect() != null) {
            ResourceLocation id = ResourceLocation.tryParse(landed.getEffect());
            if (id != null) {
                BuiltInRegistries.MOB_EFFECT.getHolder(id).ifPresent(effect -> one.addEffect(
                        new MobEffectInstance(effect, landed.effectFor(), landed.effectStrength() - 1), npc));
            }
        }
    }

    private void push(BossAttack landed, BossShape mark, LivingEntity one) {
        double dx = one.getX() - mark.x();
        double dz = one.getZ() - mark.z();
        if (mark.kind() == BossShape.Kind.LINE) {
            // Out of the way, to the side somebody is already on.
            Vec3 along = Vec3.directionFromRotation(0, yaw);
            double side = along.x * dz - along.z * dx >= 0 ? 1 : -1;
            dx = along.x - along.z * side;
            dz = along.z + along.x * side;
        }
        if (dx * dx + dz * dz < 1.0E-4) {
            Vec3 along = Vec3.directionFromRotation(0, yaw);
            dx = along.x;
            dz = along.z;
        }
        one.knockback(landed.pushes(), -dx, -dz);
        one.hurtMarked = true;
    }

    private void burst(BossAttack landed, BossShape mark) {
        BlockPos below = BlockPos.containing(mark.x(), mark.y() - 0.1, mark.z());
        BlockState ground = landed.getType() == BossAttackType.ROCKS ? rock(landed) : level().getBlockState(below);
        if (ground.isAir()) ground = Blocks.STONE.defaultBlockState();
        var dust = new BlockParticleOption(ParticleTypes.BLOCK, ground);
        if (mark.kind() == BossShape.Kind.CIRCLE) {
            double spread = mark.size() * 0.45;
            level().sendParticles(dust, mark.x(), mark.y() + 0.2, mark.z(), Math.min(60, 12 + (int) (mark.size() * 8)),
                    spread, 0.15, spread, 0.15);
            level().sendParticles(ParticleTypes.EXPLOSION, mark.x(), mark.y() + 0.5, mark.z(), 1, 0, 0, 0, 0);
        } else {
            Vec3 along = Vec3.directionFromRotation(0, yaw);
            for (double far = 1; far <= mark.size(); far += 1.5) {
                level().sendParticles(ParticleTypes.SWEEP_ATTACK, mark.x() + along.x * far, mark.y() + 0.9,
                        mark.z() + along.z * far, 1, far * 0.25, 0.1, far * 0.25, 0);
            }
            level().sendParticles(dust, mark.x() + along.x * mark.size() / 2, mark.y() + 0.2,
                    mark.z() + along.z * mark.size() / 2, 30, mark.size() / 4, 0.1, mark.size() / 4, 0.1);
        }
    }

    private static BlockState rock(BossAttack chosen) {
        ResourceLocation id = ResourceLocation.tryParse(chosen.fallingBlock());
        return id == null ? Blocks.COBBLESTONE.defaultBlockState()
                : BuiltInRegistries.BLOCK.getOptional(id).filter(block -> block != Blocks.AIR)
                        .orElse(Blocks.COBBLESTONE).defaultBlockState();
    }

    private void tell(ClientboundBossWarningPayload payload) {
        for (ServerPlayer player : level().players()) {
            if (player.distanceToSqr(npc) <= SEEN_FROM * SEEN_FROM && !npc.isHiddenFrom(player)
                    && player.connection.hasChannel(ClientboundBossWarningPayload.TYPE)) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    private ServerLevel level() { return (ServerLevel) npc.level(); }
}

package com.storynpcs.runtime.quest;

import com.storynpcs.StoryNpcs;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.quest.GuideSpot;
import com.storynpcs.domain.quest.Quest;
import com.storynpcs.domain.quest.QuestObjective;
import com.storynpcs.entity.QuestPart;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.entity.StoryNpcRegistry;
import com.storynpcs.runtime.job.SummonerWork;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * A copy of an NPC walks with a player to a place. The NPC of the world stays where its owner put
 * it, so that others can do the quest too, but those who escort it do not see it twice.
 */
final class Escort extends Encounter implements QuestPart {

    private static final double ARRIVED = 12.0;
    private static final int STUCK_TICKS = 100;
    /** Between ambushes when nobody knows how far the way is, as with "any village". */
    private static final double AMBUSH_BLOCKS = 32.0;

    private final String npcId;
    private final ServerBossEvent health = bar(BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.PROGRESS);
    private StoryNpcEntity copy;
    private UUID leader;
    private @Nullable ServerPlayer leaderNow;
    private int aloneSince = -1;
    /** Blocks to go when they set out, or since they came through a portal; negative when nobody can tell. */
    private double wholeWay;
    private int ambushesBefore;
    private Vec3 lastAmbush;
    private int ambushes;
    private Vec3 stuckAt = Vec3.ZERO;
    private int stuckSince;
    private boolean fallen;

    private Escort(StoryNpcs mod, Quest quest, QuestObjective step, ServerPlayer leader, StoryNpcEntity copy, int now) {
        super(mod, quest, step);
        this.npcId = step.getTarget().trim();
        this.leader = leader.getUUID();
        this.leaderNow = leader;
        this.copy = copy;
        this.lastAmbush = copy.position();
        this.stuckSince = now;
        this.wholeWay = wayLeft(leader);
        copy.setQuestPart(this);
    }

    /** @param original the NPC to set out from; null when there is none in the world, so it comes to the player */
    static @Nullable Escort start(StoryNpcs mod, Quest quest, QuestObjective step, ServerPlayer leader,
                                  @Nullable StoryNpcEntity original, int now) {
        ServerLevel level = leader.level();
        StoryNpcEntity copy = create(level, step.getTarget().trim());
        if (copy == null) return null;
        if (original != null) {
            copy.snapTo(original.getX(), original.getY(), original.getZ(), original.getYRot(), 0.0F);
        } else {
            placeBeside(copy, level, leader);
        }
        Escort escort = new Escort(mod, quest, step, leader, copy, now);
        level.addFreshEntity(copy);
        escort.gather();
        escort.tell(ChatFormatting.AQUA, "follows", copy.getName(), QuestText.place(step.getDestination(), mod.getRegistry()));
        return escort;
    }

    private static @Nullable StoryNpcEntity create(ServerLevel level, String npcId) {
        StoryNpcEntity copy = StoryNpcRegistry.STORY_NPC.get().create(level, EntitySpawnReason.EVENT);
        if (copy == null) return null;
        copy.getPersistentData().putBoolean(StoryNpcEntity.TRANSIENT_KEY, true);
        copy.setDefinitionId(npcId);
        return copy;
    }

    private static void placeBeside(StoryNpcEntity copy, ServerLevel level, ServerPlayer leader) {
        BlockPos place = SummonerWork.findPlace(level, leader.blockPosition(), copy, 1.5, 4.0);
        Vec3 at = place == null ? leader.position() : Vec3.atBottomCenterOf(place);
        copy.snapTo(at.x, at.y, at.z, leader.getYRot(), 0.0F);
        copy.getNavigation().stop();
    }

    // ---- part of the NPC ----

    @Override
    public boolean isCopy() { return true; }

    @Override
    public @Nullable ServerPlayer leader() { return leaderNow; }

    @Override
    public boolean onFall(DamageSource source) {
        fallen = true;
        return true;
    }

    // ---- who takes part ----

    boolean isLed(ServerPlayer player) { return leader.equals(player.getUUID()); }

    /** Whether this player sees the copy only, not the NPC it was made from. */
    boolean hides(StoryNpcEntity npc, ServerPlayer player) {
        return !isOver() && npc != copy && npcId.equals(npc.getDefinitionId()) && takesPart(player);
    }

    /** Where they are now. */
    GuideSpot spot() { return GuideSpot.npc(Whereabouts.dimension(copy.level()), copy.getX(), copy.getY(), copy.getZ()); }

    boolean takesPart(ServerPlayer player) { return company.contains(player) || isLed(player); }

    private void gather() {
        MinecraftServer server = copy.level().getServer();
        ServerPlayer first = server.getPlayerList().getPlayer(leader);
        List<ServerPlayer> now = new ArrayList<>();
        if (first != null && canTakePart(first)) now.add(first);
        List<ServerPlayer> others = first != null ? mod.getParties().near(first, copy.level(), copy.position()) : company;
        for (ServerPlayer other : others) {
            // Somebody who has left the game is another object once they are back.
            if (!now.contains(other) && !other.hasDisconnected() && canTakePart(other)) now.add(other);
        }
        Set<UUID> before = company.stream().map(ServerPlayer::getUUID).collect(Collectors.toSet());
        setCompany(now);
        if (!before.equals(company.stream().map(ServerPlayer::getUUID).collect(Collectors.toSet()))) {
            mod.getQuestWorldTracker().guide().whereabouts().showAgain(npcId);
        }
    }

    // ---- the way ----

    @Override
    void tick(MinecraftServer server, int now) {
        gather();
        if (fallen) {
            tell(ChatFormatting.RED, "fell", copy.getName());
            end();
            return;
        }
        if (copy.isRemoved() || nobodyWants(server)) {
            end();
            return;
        }
        chooseLeader(server);
        if (leaderNow == null) {
            if (aloneSince < 0) aloneSince = now;
            int wait = ServerSettings.ESCORT_WAIT_SECONDS.get().intValue();
            if (now - aloneSince >= wait * 20) {
                tell(ChatFormatting.RED, "lost", copy.getName());
                ServerPlayer absent = server.getPlayerList().getPlayer(leader);
                if (absent != null && !company.contains(absent)) {
                    absent.sendSystemMessage(text("lost", copy.getName()).copy().withStyle(ChatFormatting.RED));
                }
                end();
            } else if ((now - aloneSince) % 60 == 0) {
                hint("wait", copy.getName());
            }
            return;
        }
        aloneSince = -1;
        if (leaderNow.level() != copy.level()) followThrough(leaderNow);
        show(health, copy.getName(), copy.getHealth() / copy.getMaxHealth());
        if (hasArrived()) {
            arrive(server);
            return;
        }
        keepMoving(now);
        ambush(now);
        attackers.tick((ServerLevel) copy.level(), copy.blockPosition(), targets(), now);
    }

    /** The step was finished some other way, the quest was given up, or its time is over. */
    private boolean nobodyWants(MinecraftServer server) {
        ServerPlayer first = server.getPlayerList().getPlayer(leader);
        return company.isEmpty() && first != null && !isOpenFor(first);
    }

    private void chooseLeader(MinecraftServer server) {
        ServerPlayer first = server.getPlayerList().getPlayer(leader);
        if (first == null || !canTakePart(first) || !isClose(first)) {
            first = company.stream().filter(this::isClose).findFirst().orElse(null);
        }
        leaderNow = first;
        if (first != null) leader = first.getUUID();
    }

    /** Near enough to go on with, also when they have just gone through a portal. */
    private boolean isClose(ServerPlayer player) {
        // Who comes back from the End is another object there.
        if (player.level() != copy.level()) return leaderNow != null && leaderNow.getUUID().equals(player.getUUID());
        double far = ServerSettings.ESCORT_KEEP_UP_BLOCKS.get();
        return player.distanceToSqr(copy) <= far * far;
    }

    private void followThrough(ServerPlayer player) {
        StoryNpcEntity next = create(player.level(), npcId);
        if (next == null) return;
        float left = copy.getHealth() / copy.getMaxHealth();
        placeBeside(next, player.level(), player);
        leave();
        copy = next;
        copy.setQuestPart(this);
        player.level().addFreshEntity(copy);
        copy.setHealth(Math.max(1.0F, left * copy.getMaxHealth()));
        attackers.sendAway();
        lastAmbush = copy.position();
        wholeWay = wayLeft(player);
        ambushesBefore = ambushes;
    }

    /** One that does not get any closer, such as across a gap, is suddenly beside its leader. */
    private void keepMoving(int now) {
        boolean isMoving = copy.position().distanceToSqr(stuckAt) > 1.0;
        if (isMoving || copy.distanceTo(leaderNow) < 6.0 || copy.getTarget() != null) {
            stuckAt = copy.position();
            stuckSince = now;
        } else if (now - stuckSince >= STUCK_TICKS && leaderNow.onGround()) {
            placeBeside(copy, leaderNow.level(), leaderNow);
            stuckSince = now;
        }
    }

    private boolean hasArrived() {
        return company.stream().anyMatch(player -> player.level() == copy.level()
                && player.distanceToSqr(copy) <= ARRIVED * ARRIVED
                && mod.getQuestWorldTracker().isAt(player, step.getDestination()));
    }

    private void arrive(MinecraftServer server) {
        tell(ChatFormatting.GREEN, "arrived", copy.getName());
        List<ServerPlayer> all = allWhoHelped(server);
        end();
        for (ServerPlayer player : all) mod.getQuestWorldTracker().finishStep(player, quest, step);
    }

    // ---- ambushes ----

    private void ambush(int now) {
        if (step.getEnemies().isEmpty() || ambushes >= step.getAmbushes() || !attackers.areBeaten()) return;
        boolean isDue;
        if (wholeWay >= 0) {
            double left = wayLeft(leaderNow);
            double parts = step.getAmbushes() - ambushesBefore + 1.0;
            isDue = left >= 0 && left <= wholeWay * (1.0 - (ambushes - ambushesBefore + 1.0) / parts);
        } else {
            isDue = copy.position().distanceTo(lastAmbush) >= AMBUSH_BLOCKS;
        }
        if (!isDue) return;
        ambushes++;
        lastAmbush = copy.position();
        attackers.call(step.getEnemyCount(), now);
        tell(ChatFormatting.RED, "ambush", copy.getName());
        warn();
    }

    private double wayLeft(ServerPlayer player) {
        return mod.getQuestWorldTracker().guide().placeSpot(player, step.getDestination())
                .filter(spot -> spot.isIn(Whereabouts.dimension(copy.level())))
                .map(spot -> Math.max(0.0, distance(spot) - spot.radius())).orElse(-1.0);
    }

    private double distance(GuideSpot spot) { return spot.distanceTo(copy.getX(), copy.getY(), copy.getZ()); }

    /** One goes for the NPC, the next for a player, and so on. */
    private List<LivingEntity> targets() {
        List<LivingEntity> targets = new ArrayList<>();
        for (ServerPlayer player : company) {
            if (player.level() != copy.level() || player.isCreative()) continue;
            targets.add(copy);
            targets.add(player);
        }
        return targets.isEmpty() ? List.of(copy) : targets;
    }

    // ---- the end ----

    @Override
    void end() {
        super.end();
        leave();
        mod.getQuestWorldTracker().guide().whereabouts().showAgain(npcId);
    }

    private void leave() {
        if (!copy.isRemoved() && copy.level() instanceof ServerLevel level) SummonerWork.sendAway(copy, level);
    }
}

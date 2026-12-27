package com.storynpcs.integration;

import com.mojang.logging.LogUtils;
import com.storynpcs.ai.combat.Sides;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.entity.StoryNpcEntity;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastSource;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.util.Utils;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import io.redspace.ironsspellbooks.capabilities.magic.SyncedSpellData;
import io.redspace.ironsspellbooks.effect.MagicMobEffect;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * NPCs that cast spells of Iron's Spells 'n Spellbooks. Its own mobs do this in the class
 * AbstractSpellCastingMob; the steps here are the same.
 */
final class IronsSpellsCasting implements Integration.Spells {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Spells that only do something for a player, or nothing in a fight. Tried one by one with 3.16.5. */
    private static final Set<String> FOR_PLAYERS = Stream.of("abyssal_shroud", "angel_wing", "evasion", "gluttony",
            "heartstop", "planar_sight", "pocket_dimension", "portal", "recall", "sacrifice", "spectral_hammer",
            "summon_ender_chest", "summon_horse", "touch_dig", "wall_of_fire", "wololo")
            .map(name -> "irons_spellbooks:" + name).collect(Collectors.toUnmodifiableSet());

    private static final String COUNTERSPELL = "irons_spellbooks:counterspell";
    private static final int COUNTERSPELL_BLOCKS = 80;

    /** From how many blocks away a short spell still hits, measured. Farther away the NPC keeps it for later. */
    private static final Map<String, Integer> REACH = reach(Map.of(
            3, List.of("divine_smite", "flaming_strike"),
            5, List.of("frostwave", "gust", "heat_surge", "stomp"),
            8, List.of("cone_of_cold", "devour", "dragon_breath", "electrocute", "fang_strike", "fire_breath",
                    "frost_step", "ice_spikes", "lob_creeper", "magma_bomb", "poison_breath", "raise_hell",
                    "ray_of_siphoning", "shadow_slash", "shockwave", "telekinesis", "throw")));

    private static Map<String, Integer> reach(Map<Integer, List<String>> byBlocks) {
        Map<String, Integer> bySpell = new HashMap<>();
        byBlocks.forEach((blocks, names) -> names.forEach(name -> bySpell.put("irons_spellbooks:" + name, blocks)));
        return Map.copyOf(bySpell);
    }

    /** Spells of add-ons that were made for another version of Iron's Spells. No NPC casts them again before a restart. */
    private final Set<String> broken = new HashSet<>();
    /** Spells whose errors the log was already told. */
    private final Set<String> reported = new HashSet<>();
    /** The running spell of an NPC. Iron's Spells keeps it only for its own mobs before 3.15. */
    private final Map<StoryNpcEntity, MagicData> running = new HashMap<>();

    IronsSpellsCasting(Integrations hook) {
        // Not SpellDamageEvent: what stays on the ground, such as burning or poisoned places, does without it.
        MinecraftForge.EVENT_BUS.addListener((LivingAttackEvent event) -> {
            if (event.getSource().getEntity() instanceof StoryNpcEntity npc && isSpell(event.getSource())
                    && !Sides.isEnemy(npc, event.getEntity())) event.setCanceled(true);
        });
        MinecraftForge.EVENT_BUS.addListener((LivingHurtEvent event) -> {
            if (event.getSource().getEntity() instanceof StoryNpcEntity npc && isSpell(event.getSource())) onDamage(event, npc);
        });
        MinecraftForge.EVENT_BUS.addListener((SpellOnCastEvent event) -> {
            if (event.getSpellId().equals(COUNTERSPELL) && !event.getEntity().level().isClientSide) counter(event.getEntity());
        });
    }

    /** Counterspell itself sees only players and the mobs of its own mod, and flies through everybody else. */
    private static void counter(LivingEntity caster) {
        Vec3 from = caster.getEyePosition();
        Vec3 to = from.add(caster.getForward().scale(COUNTERSPELL_BLOCKS));
        to = caster.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster))
                .getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(caster.level(), caster, from, to,
                new AABB(from, to).inflate(1), entity -> entity instanceof StoryNpcEntity || Utils.validAntiMagicTarget(entity),
                0.35F);
        if (hit == null || !(hit.getEntity() instanceof StoryNpcEntity npc)) return;
        npc.spellcasting().stop();
        List.copyOf(npc.getActiveEffectsMap().keySet()).stream()
                .filter(effect -> effect instanceof MagicMobEffect).forEach(npc::removeEffect);
    }

    static boolean suitsNpcs(AbstractSpell spell) {
        return !FOR_PLAYERS.contains(spell.getSpellId())
                && !ServerSettings.IRONS_SPELLS_NOT_FOR_NPCS.covers(spell.getSpellId());
    }

    @Override
    public int start(StoryNpcEntity npc, LivingEntity target, String id, int level) {
        AbstractSpell spell = IronsSpellsIntegration.spell(id);
        if (spell == null || !ServerSettings.IRONS_SPELLS_NPCS_CAST.get() || !suitsNpcs(spell)
                || broken.contains(spell.getSpellId())) {
            return -1;
        }
        return guard(npc, spell, -1, () -> start(npc, target, spell, level));
    }

    private int start(StoryNpcEntity npc, LivingEntity target, AbstractSpell spell, int level) {
        if (npc.distanceTo(target) > REACH.getOrDefault(spell.getSpellId(), Integer.MAX_VALUE)
                || spell.shouldAIStopCasting(level, npc, target)) {
            return -1;
        }
        // Fresh each time: a spell that was cut short by a restart would still count as running.
        MagicData magic = freshMagic(npc);
        if (!spell.checkPreCastConditions(npc.level(), level, npc, magic)) {
            magic.resetAdditionalCastData();
            running.remove(npc);
            return -1;
        }
        int ticks = spell.getEffectiveCastTime(level, npc);
        magic.initiateCast(spell, level, ticks, CastSource.MOB, SpellSelectionManager.MAINHAND);
        spell.onServerPreCast(npc.level(), level, npc, magic);
        return ticks;
    }

    @Override
    public boolean tick(StoryNpcEntity npc, LivingEntity target) {
        MagicData magic = running.get(npc);
        if (magic == null || !magic.isCasting()) return false;
        AbstractSpell spell = magic.getCastingSpell().getSpell();
        boolean goesOn = guard(npc, spell, false, () -> tick(npc, target, spell, magic));
        if (!goesOn) running.remove(npc);
        return goesOn;
    }

    private static boolean tick(StoryNpcEntity npc, LivingEntity target, AbstractSpell spell, MagicData magic) {
        int level = magic.getCastingSpellLevel();
        magic.handleCastDuration();
        spell.onServerCastTick(npc.level(), level, npc, magic);
        int left = magic.getCastDurationRemaining();
        boolean isBeam = spell.getCastType() == CastType.CONTINUOUS;
        if (left > 0) {
            if (!isBeam) return true;
            if (spell.shouldAIStopCasting(level, npc, target)) return false;
            if ((left + 1) % MagicManager.CONTINUOUS_CAST_TICK_INTERVAL == 0) cast(spell, level, npc, magic);
            return true;
        }
        if (!isBeam) cast(spell, level, npc, magic);
        spell.onServerCastComplete(npc.level(), level, npc, magic, false);
        return false;
    }

    private static void cast(AbstractSpell spell, int level, StoryNpcEntity npc, MagicData magic) {
        if (spell.getSpellId().equals(COUNTERSPELL)) counter(npc);
        spell.onCast(npc.level(), level, npc, CastSource.MOB, magic);
    }

    @Override
    public void stop(StoryNpcEntity npc) {
        MagicData magic = running.remove(npc);
        if (magic == null || !magic.isCasting()) return;
        AbstractSpell spell = magic.getCastingSpell().getSpell();
        guard(npc, spell, false, () -> {
            spell.onServerCastComplete(npc.level(), magic.getCastingSpellLevel(), npc, magic, true);
            return true;
        });
    }

    /** A spell that fails costs only itself: not the others, and not the rest of what Iron's Spells is used for. */
    private <T> T guard(StoryNpcEntity npc, AbstractSpell spell, T failed, Supplier<T> step) {
        String id = spell.getSpellId();
        try {
            return step.get();
        } catch (LinkageError outdated) {
            // A spell of Iron's Spells itself: then this version of the mod does not fit at all.
            if (id.startsWith("irons_spellbooks:")) throw outdated;
            broken.add(id);
            LOGGER.warn("NPCs do not cast {} any more: its add-on does not fit the installed version of Iron's Spells. "
                    + "Look for an update of the add-on.", id, outdated);
        } catch (RuntimeException error) {
            if (reported.add(id)) LOGGER.warn("The spell {} of {} failed", id, npc.getName().getString(), error);
        }
        freshMagic(npc);
        running.remove(npc);
        return failed;
    }

    private MagicData freshMagic(StoryNpcEntity npc) {
        MagicData magic = MagicData.getPlayerMagicData(npc);
        magic.resetAdditionalCastData();
        magic.setSyncedData(new SyncedSpellData(npc));
        magic.resetCastingState();
        running.put(npc, magic);
        return magic;
    }

    private static boolean isSpell(DamageSource source) {
        return source.typeHolder().unwrapKey().filter(type -> type.location().getNamespace().equals("irons_spellbooks")).isPresent();
    }

    /** Many spells hit everybody around: bystanders are spared, as they are by the blows of an NPC. */
    private static void onDamage(LivingHurtEvent event, StoryNpcEntity npc) {
        LivingEntity victim = event.getEntity();
        if (!Sides.isEnemy(npc, victim)) {
            event.setCanceled(true);
            return;
        }
        event.setAmount((float) npc.levelDamage(event.getAmount()) * ServerSettings.IRONS_SPELLS_NPC_DAMAGE_PERCENT.get() / 100F);
        // As with blows: a fight goes on while somebody gets hurt.
        if (npc.getThreatManager().getCurrentTarget().filter(victim.getUUID()::equals).isPresent()) {
            npc.getThreatManager().addThreat(victim.getUUID(), 1);
        }
    }
}

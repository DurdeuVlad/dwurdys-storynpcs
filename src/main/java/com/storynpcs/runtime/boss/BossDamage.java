package com.storynpcs.runtime.boss;

import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.runtime.party.KillCredit;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

/** What a running boss fight changes about blows, whatever they come from: weapons, arrows, spells or attacks. */
public final class BossDamage {

    private BossDamage() {}

    /** Before the blow lands: what does not count at all. */
    public static void onAttack(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof StoryNpcEntity npc) || !counts(npc, event.getSource())) return;
        BossBattle battle = npc.bossBattle();
        if (event.getSource().getEntity() instanceof LivingEntity attacker && attacker != npc && battle.refuses(attacker)) {
            event.setCanceled(true);
            ServerPlayer player = KillCredit.playerBehind(attacker);
            if (player != null && battle.mayExplainRefusal()) {
                player.displayClientMessage(Component.translatable("message.storynpcs.boss_out_of_reach", npc.getName())
                        .withStyle(ChatFormatting.YELLOW), true);
            }
            return;
        }
        if (battle.isRunning() && battle.isShielded()) {
            if (event.getSource().getEntity() != null) battle.hitShield(event.getAmount());
            event.setCanceled(true);
        }
    }

    /** Before armor: how much the fight makes of it. The event before this one cannot change the amount. */
    public static void onHurt(LivingHurtEvent event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide()) return;
        var source = event.getSource();
        if (source.getEntity() instanceof StoryNpcEntity boss && boss != victim && boss.bossBattle().isRunning()) {
            event.setAmount((float) (event.getAmount() * boss.bossBattle().damageFactor()));
        }
        if (victim instanceof StoryNpcEntity npc && counts(npc, source) && npc.bossBattle().isRunning()) {
            event.setAmount((float) (event.getAmount() * npc.bossBattle().damageTakenFactor()));
        }
    }

    /** After armor: one huge blow ends where the next phase begins. */
    public static void onDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof StoryNpcEntity npc) || npc.level().isClientSide()
                || event.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            return;
        }
        float most = npc.bossBattle().mostDamage();
        if (event.getAmount() > most) event.setAmount(most);
    }

    private static boolean counts(StoryNpcEntity npc, DamageSource source) {
        return !npc.level().isClientSide() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && !npc.isHiddenDefeat();
    }
}

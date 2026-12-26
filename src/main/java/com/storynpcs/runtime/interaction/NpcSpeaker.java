package com.storynpcs.runtime.interaction;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.npc.NpcVoice;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.ClientboundNpcSpeechPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/** Decides when one NPC says its authored lines and sends them to the players who can see it. */
public final class NpcSpeaker {

    private final StoryNpcEntity npc;
    private long nextIdleLine = -1;
    private long nextAttackLine;

    public NpcSpeaker(StoryNpcEntity npc) {
        this.npc = npc;
    }

    /** When a script last made it speak. */
    private long lastScriptLine = -1;

    /** Once a second on the server: says an idle line when its time has come and someone can hear it. */
    public void tick(long now) {
        NpcVoice voice = voice();
        if (voice == null || voice.linesFor(NpcVoice.Moment.IDLE).isEmpty()) {
            nextIdleLine = -1;
            return;
        }
        if (nextIdleLine < 0) {
            nextIdleLine = now + pause(voice);
            return;
        }
        if (now < nextIdleLine || npc.getThreatManager().getCurrentTarget().isPresent()) return;
        ServerPlayer listener = nearestListener(voice);
        if (listener == null) return; // stays due, so the first visitor hears something
        nextIdleLine = now + pause(voice);
        say(NpcVoice.Moment.IDLE, listener);
    }

    /** Half to one and a half times the authored pause, so a crowd does not speak in chorus. */
    private int pause(NpcVoice voice) {
        int ticks = voice.getIdleSeconds() * 20;
        return ticks / 2 + npc.getRandom().nextInt(ticks);
    }

    /** Says a line about {@code subject}; false when there is no line for the moment. */
    public boolean say(NpcVoice.Moment moment, @Nullable LivingEntity subject) {
        NpcVoice voice = voice();
        if (!(npc.level() instanceof ServerLevel level)) return false;
        // Its script has just answered the click: a standard line would cover that.
        if (moment == NpcVoice.Moment.INTERACT && lastScriptLine == level.getGameTime()) return true;
        if (voice == null) return false;
        if (moment == NpcVoice.Moment.ATTACK) {
            if (level.getGameTime() < nextAttackLine) return false;
            // A group fight sets off many target changes; one shout covers them.
            nextAttackLine = level.getGameTime() + ServerSettings.SPEECH_FIGHT_LINE_SECONDS.get() * 20;
        }
        var line = voice.pick(moment, npc.getRandom()::nextInt, npc.getName().getString(),
                subject == null ? "" : subject.getName().getString());
        if (line.isEmpty()) return false;
        for (ServerPlayer player : level.players()) {
            if (hears(player, voice.getRange())) sendTo(player, line.get(), voice.isShowInChat());
        }
        return true;
    }

    /** Says a line of a script to everybody near. @return how many players see it */
    public int announce(String line) {
        NpcVoice voice = voiceOrDefault();
        lastScriptLine = npc.level().getGameTime();
        int heard = 0;
        for (ServerPlayer player : ((ServerLevel) npc.level()).players()) {
            if (hears(player, voice.getRange())) {
                sendTo(player, line, voice.isShowInChat());
                heard++;
            }
        }
        return heard;
    }

    /** Like {@link #announce}, for one player. @return whether that player is near enough */
    public boolean tellNearby(ServerPlayer player, String line) {
        NpcVoice voice = voiceOrDefault();
        if (!hears(player, voice.getRange())) return false;
        lastScriptLine = npc.level().getGameTime();
        sendTo(player, line, voice.isShowInChat());
        return true;
    }

    private NpcVoice voiceOrDefault() {
        NpcVoice voice = voice();
        return voice == null ? new NpcVoice() : voice;
    }

    /** Shows one line to one player only. */
    public void tell(ServerPlayer player, String line) {
        sendTo(player, line, false);
    }

    private void sendTo(ServerPlayer player, String line, boolean chat) {
        String text = line.length() > ClientboundNpcSpeechPayload.MAX_TEXT
                ? line.substring(0, ClientboundNpcSpeechPayload.MAX_TEXT) : line;
        // Without the bubble the line still arrives, as chat.
        boolean bubble = player.connection.hasChannel(ClientboundNpcSpeechPayload.TYPE);
        if (bubble) {
            PacketDistributor.sendToPlayer(player, new ClientboundNpcSpeechPayload(
                    npc.getId(), text, Math.clamp(40 + text.length() * 2L, 60, 240)));
        }
        if (chat || !bubble) {
            player.sendSystemMessage(Component.translatableEscape(
                    "message.storynpcs.npc_says", npc.getName(), text));
        }
    }

    private ServerPlayer nearestListener(NpcVoice voice) {
        ServerPlayer nearest = null;
        for (ServerPlayer player : ((ServerLevel) npc.level()).players()) {
            if (hears(player, voice.getRange())
                    && (nearest == null || npc.distanceToSqr(player) < npc.distanceToSqr(nearest))) {
                nearest = player;
            }
        }
        return nearest;
    }

    private boolean hears(ServerPlayer player, int range) {
        return !player.isSpectator() && npc.distanceToSqr(player) <= (double) range * range
                && !npc.isHiddenFrom(player);
    }

    private NpcVoice voice() {
        return npc.getDefinition().map(NpcDefinition::getVoice).orElse(null);
    }
}

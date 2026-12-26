package com.storynpcs.runtime.party;

import com.storynpcs.network.StoryNpcsNetwork;
import com.storynpcs.permission.Right;
import com.storynpcs.runtime.PlayerText;
import com.storynpcs.service.AuthorizedActionResult;
import com.storynpcs.service.PlayerProgressionActionRequest;
import com.storynpcs.StoryNpcs;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What players do with their party, from the command, the party window or a click on another
 * player. Tells everybody it concerns. All changes go through the application service.
 */
public final class PartyActions {

    /** An invitation is shown for five minutes, and not sent again within half a minute. */
    private static final int INVITE_SHOWN_TICKS = 6_000;
    private static final int INVITE_AGAIN_TICKS = 600;

    private record Invitation(UUID from, UUID to) {}

    private final StoryNpcs mod;
    /** When an invitation was last sent, in server ticks. */
    private final Map<Invitation, Integer> sent = new HashMap<>();

    public PartyActions(StoryNpcs mod) {
        this.mod = mod;
    }

    /** Forgets the invitations of the world that closes. */
    public void clear() {
        sent.clear();
    }

    /** Sneak and right-click a player with an empty hand: opens the party window at them. */
    public void onPlayerClicked(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof ServerPlayer target)
                || target instanceof FakePlayer || event.getHand() != InteractionHand.MAIN_HAND
                || !player.isSecondaryUseActive() || player.isSpectator() || !player.getMainHandItem().isEmpty()) {
            return;
        }
        if (!mod.getParties().enabled()) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        StoryNpcsNetwork.sendPartyPanel(player, target.getUUID());
    }

    /** Tells the player so when the server has turned parties off. */
    public boolean refusedAsOff(ServerPlayer player) {
        return !mod.getParties().enabled() && !refuse(player, "off");
    }

    public boolean invite(ServerPlayer player, ServerPlayer target) {
        if (!mod.getParties().enabled()) return refuse(player, "off");
        if (target == player) return refuse(player, "invite_self");
        if (isExternal(player)) return refuse(player, "external");
        if (mod.getParties().of(target).isPresent()) {
            boolean mine = mod.getParties().othersOnline(player).contains(target);
            return refuse(player, mine ? "already_in_yours" : "already_in_party", target.getDisplayName());
        }
        var roster = mod.getParties().roster(player.getUUID());
        if (roster.isEmpty()) {
            if (!done(player, mod.getApplicationService().teamCreate(request("team.create", player)))) return false;
        } else {
            if (roster.get().members().size() >= mod.getParties().maxMembers()) {
                return refuse(player, "full", mod.getParties().maxMembers());
            }
            if (!leads(player)) return refuseNotLeader(player);
        }
        prune(player);
        var invitation = new Invitation(player.getUUID(), target.getUUID());
        Integer last = sent.get(invitation);
        if (last != null && player.level().getServer().getTickCount() - last < INVITE_AGAIN_TICKS) {
            return refuse(player, "invited_already", target.getDisplayName());
        }
        boolean stillOpen = mod.getParties().roster(player.getUUID())
                .map(r -> r.invited().contains(target.getUUID())).orElse(false);
        if (!stillOpen && !done(player, mod.getApplicationService().teamInvite(
                request("team.invite", player), target.getUUID()))) {
            return false;
        }
        sent.put(invitation, player.level().getServer().getTickCount());
        say(player, "invited", ChatFormatting.GREEN, target.getDisplayName());
        String name = player.getGameProfile().name();
        target.sendSystemMessage(PlayerText.of("message.storynpcs.party.invitation", player.getDisplayName())
                .withStyle(ChatFormatting.GOLD)
                .append(" ").append(button("accept", ChatFormatting.GREEN, "/storynpcs party accept " + name))
                .append(" ").append(button("decline", ChatFormatting.RED, "/storynpcs party decline " + name)));
        target.connection.send(new ClientboundSoundPacket(SoundEvents.NOTE_BLOCK_CHIME, target.getSoundSource(),
                target.getX(), target.getY(), target.getZ(), 0.7F, 1.4F, target.getRandom().nextLong()));
        return true;
    }

    public boolean accept(ServerPlayer player, UUID inviter) {
        if (!mod.getParties().enabled()) return refuse(player, "off");
        if (isExternal(player)) return refuse(player, "external");
        if (mod.getParties().of(player).isPresent()) return refuse(player, "leave_first");
        var roster = inviter == null ? null : mod.getParties().roster(inviter).orElse(null);
        if (roster == null || !roster.invited().contains(player.getUUID())) return refuse(player, "no_invitation");
        if (roster.members().size() >= mod.getParties().maxMembers()) {
            return refuse(player, "full", mod.getParties().maxMembers());
        }
        if (!done(player, mod.getApplicationService().teamJoin(request("team.join", player), inviter))) return false;
        sent.keySet().removeIf(invitation -> invitation.to().equals(player.getUUID()));
        say(player, "you_joined", ChatFormatting.GREEN, nameOf(player, inviter));
        tell(player, roster.members(), "joined", player.getDisplayName());
        return true;
    }

    public boolean decline(ServerPlayer player, UUID inviter) {
        if (inviter == null || !mod.getApplicationService().teamDecline(request("team.decline", player), inviter).applied()) {
            return refuse(player, "no_invitation");
        }
        say(player, "you_declined", ChatFormatting.GRAY, nameOf(player, inviter));
        tell(player, List.of(inviter), "declined", player.getDisplayName());
        return true;
    }

    public boolean leave(ServerPlayer player) {
        if (isExternal(player)) return refuse(player, "external");
        var roster = mod.getParties().roster(player.getUUID()).orElse(null);
        if (roster == null) return refuse(player, "none");
        if (!done(player, mod.getApplicationService().teamLeave(request("team.leave", player)))) return false;
        say(player, "you_left", ChatFormatting.GRAY);
        tell(player, roster.members(), "left", player.getDisplayName());
        if (player.getUUID().equals(roster.ownerUuid())) {
            for (UUID member : roster.members()) {
                mod.getParties().roster(member).ifPresent(now -> {
                    if (member.equals(now.ownerUuid())) tell(player, now.members(), "leads", nameOf(player, member));
                });
            }
        }
        return true;
    }

    public boolean remove(ServerPlayer player, UUID member) {
        if (isExternal(player)) return refuse(player, "external");
        var roster = mod.getParties().roster(player.getUUID()).orElse(null);
        if (roster == null || member == null || !roster.members().contains(member) || member.equals(player.getUUID())) {
            return refuse(player, "not_in_yours");
        }
        if (!leads(player)) return refuseNotLeader(player);
        if (!done(player, mod.getApplicationService().teamRemove(request("team.remove", player), member))) return false;
        tell(player, List.of(member), "you_were_removed");
        tell(player, roster.members().stream().filter(id -> !id.equals(member)).toList(),
                "removed", nameOf(player, member));
        return true;
    }

    public boolean makeLeader(ServerPlayer player, UUID member) {
        if (isExternal(player)) return refuse(player, "external");
        var roster = mod.getParties().roster(player.getUUID()).orElse(null);
        if (roster == null || member == null || !roster.members().contains(member)) return refuse(player, "not_in_yours");
        if (!leads(player)) return refuseNotLeader(player);
        if (member.equals(player.getUUID())) return refuse(player, "you_lead");
        if (!done(player, mod.getApplicationService().teamTransferOwner(request("team.owner", player), member))) {
            return false;
        }
        tell(player, roster.members(), "leads", nameOf(player, member));
        return true;
    }

    /** The players whose invitation this player can still answer, the newest first. */
    public List<UUID> invitationsFor(ServerPlayer player) {
        prune(player);
        return sent.entrySet().stream()
                .filter(e -> e.getKey().to().equals(player.getUUID()))
                .sorted(Map.Entry.<Invitation, Integer>comparingByValue().reversed())
                .map(e -> e.getKey().from())
                .filter(from -> mod.getParties().roster(from)
                        .map(roster -> roster.invited().contains(player.getUUID())).orElse(false))
                .toList();
    }

    /** Another member by name, also one who is not online; null when there is none. */
    public UUID memberNamed(ServerPlayer player, String name) {
        return namesOfMembers(player).entrySet().stream()
                .filter(e -> e.getKey().equalsIgnoreCase(name)).map(Map.Entry::getValue).findFirst().orElse(null);
    }

    public List<String> inviterNames(ServerPlayer player) {
        return invitationsFor(player).stream().map(id -> nameOf(player, id).getString()).toList();
    }

    /** Who invited the player, by name; null when nobody of that name did. */
    public UUID inviterNamed(ServerPlayer player, String name) {
        return invitationsFor(player).stream()
                .filter(id -> nameOf(player, id).getString().equalsIgnoreCase(name)).findFirst()
                .orElseGet(() -> {
                    ServerPlayer online = player.level().getServer().getPlayerList().getPlayerByName(name);
                    return online == null ? null : online.getUUID();
                });
    }

    /** The other members, by name. */
    public Map<String, UUID> namesOfMembers(ServerPlayer player) {
        Map<String, UUID> names = new HashMap<>();
        mod.getParties().roster(player.getUUID()).ifPresent(roster -> roster.members().stream()
                .filter(id -> !id.equals(player.getUUID()))
                .forEach(id -> names.put(nameOf(player, id).getString(), id)));
        return names;
    }

    static Component nameOf(ServerPlayer asker, UUID id) {
        ServerPlayer online = asker.level().getServer().getPlayerList().getPlayer(id);
        if (online != null) return online.getName();
        return Component.literal(asker.level().getServer().services().nameToIdCache().get(id)
                .map(net.minecraft.server.players.NameAndId::name).orElse("?"));
    }

    /**
     * Whether the player leads their party. While its leader is not online, the member who wants to
     * do something takes over, so that a party is never stuck.
     */
    private boolean leads(ServerPlayer player) {
        var roster = mod.getParties().roster(player.getUUID()).orElse(null);
        if (roster == null) return false;
        if (player.getUUID().equals(roster.ownerUuid())) return true;
        if (roster.ownerUuid() != null && player.level().getServer().getPlayerList().getPlayer(roster.ownerUuid()) != null) {
            return false;
        }
        boolean took = mod.getApplicationService().teamTransferOwner(new PlayerProgressionActionRequest(
                "team.owner", "command", null, player.getUUID(), UUID.randomUUID(), 2), player.getUUID()).applied();
        if (took) tell(player, roster.members(), "leads", player.getDisplayName());
        return took;
    }

    private boolean refuseNotLeader(ServerPlayer player) {
        return refuse(player, "not_leader", mod.getParties().roster(player.getUUID())
                .map(roster -> nameOf(player, roster.ownerUuid())).orElse(Component.literal("?")));
    }

    private boolean isExternal(ServerPlayer player) {
        return mod.getParties().of(player).map(Parties.Party::external).orElse(false);
    }

    private void prune(ServerPlayer player) {
        int now = player.level().getServer().getTickCount();
        sent.values().removeIf(at -> now - at > INVITE_SHOWN_TICKS);
    }

    private static PlayerProgressionActionRequest request(String operation, ServerPlayer player) {
        return new PlayerProgressionActionRequest(operation, "player", player.getUUID(), player.getUUID(),
                UUID.randomUUID(), Right.PLAYERS.has(player) ? 2 : 0);
    }

    /** Whether it worked; a refusal that the checks before did not foresee is told as it is. */
    private static boolean done(ServerPlayer player, AuthorizedActionResult result) {
        if (result.applied()) return true;
        return refuse(player, "failed", result.decision() != null && !result.decision().allowed()
                ? result.decision().message() : "-");
    }

    private static boolean refuse(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(text(key, args).withStyle(ChatFormatting.RED), true);
        return false;
    }

    private static void say(ServerPlayer player, String key, ChatFormatting color, Object... args) {
        player.sendSystemMessage(text(key, args).withStyle(color));
    }

    /** Tells the ones who are online, except the player who did it when they were told already. */
    private static void tell(ServerPlayer actor, Collection<UUID> members, String key, Object... args) {
        for (UUID id : new ArrayList<>(members)) {
            ServerPlayer member = actor.level().getServer().getPlayerList().getPlayer(id);
            boolean told = member == actor && (key.equals("joined") || key.equals("left"));
            if (member != null && !told) say(member, key, ChatFormatting.YELLOW, args);
        }
    }

    private static MutableComponent text(String key, Object... args) {
        return PlayerText.of("message.storynpcs.party." + key, args);
    }

    private static Component button(String key, ChatFormatting color, String command) {
        return Component.literal("[").append(text(key)).append("]").withStyle(style -> style.withColor(color)
                .withClickEvent(new ClickEvent.RunCommand(command))
                .withHoverEvent(new HoverEvent.ShowText(Component.literal(command))));
    }
}

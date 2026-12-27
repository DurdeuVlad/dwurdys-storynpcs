package com.storynpcs.runtime.interaction;

import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.domain.job.JobType;
import com.storynpcs.domain.npc.NpcDefinition;
import com.storynpcs.domain.role.NpcRoleKind;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.StoryNpcsNetwork;
import com.storynpcs.service.PlayerPanelViews;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.Comparator;
import java.util.stream.Stream;

/**
 * Opens the service an NPC offers. Shared by the plain right-click and by the
 * {@code OPEN_ROLE} dialogue action so both paths run the same checks.
 */
public final class NpcRoleOpener {

    private NpcRoleOpener() {}

    /** Returns false when the NPC does not offer the requested service. */
    public static boolean open(ServerPlayer player, StoryNpcEntity npc, NpcRoleKind kind) {
        if (player == null || npc == null || !npc.isAlive() || npc.isHiddenDefeat()) {
            return false;
        }
        NpcDefinition def = npc.getDefinition().orElse(null);
        if (def == null) {
            return false;
        }
        if (kind != null && kind != NpcRoleKind.AUTO) {
            return openOne(player, npc, def, kind);
        }
        // What the server has turned off comes last, so that it does not hide another service. Hiring goes on out of hours.
        return Stream.of(NpcRoleKind.values())
                .filter(candidate -> candidate != NpcRoleKind.AUTO)
                .sorted(Comparator.comparing(candidate -> isOff(candidate)
                        || candidate != NpcRoleKind.COMPANION && npc.getRoutine().isClosed()))
                .anyMatch(candidate -> openOne(player, npc, def, candidate));
    }

    private static boolean isOff(NpcRoleKind kind) {
        return switch (kind) {
            case TRADER -> !PlayerService.SHOPS.enabled();
            case BANKER -> !PlayerService.BANKS.enabled();
            case TRANSPORTER -> !PlayerService.TRAVEL.enabled();
            case COMPANION -> !PlayerService.HIRING.enabled();
            case TRAINER -> !PlayerService.TRAINERS.enabled();
            case BLACKSMITH -> !PlayerService.BLACKSMITHS.enabled();
            case AUCTIONEER -> !PlayerService.AUCTIONS.enabled();
            case AUTO, ITEM_GIVER, POSTMAN -> false;
        };
    }

    private static boolean openOne(ServerPlayer player, StoryNpcEntity npc,
                                   NpcDefinition def, NpcRoleKind kind) {
        if (kind != NpcRoleKind.COMPANION && npc.getRoutine().isClosed() && offers(def, kind)) {
            npc.getRoutine().sayClosed(player);
            return true;
        }
        return switch (kind) {
            case AUTO -> false;
            case TRADER -> {
                if (def.getTrader() == null) yield false;
                StoryNpcsNetwork.sendTradeOpen(player, def);
                yield true;
            }
            case BANKER -> {
                if (def.getBanker() == null) yield false;
                StoryNpcsNetwork.sendBankOpen(player, def);
                yield true;
            }
            case TRANSPORTER -> {
                if (def.getTransporter() == null) yield false;
                StoryNpcsNetwork.sendNpcPanel(player, PlayerPanelViews.PANEL_TRANSPORT, npc);
                yield true;
            }
            case COMPANION -> openCompanion(player, npc);
            case ITEM_GIVER -> {
                if (def.getJob() == null || def.getJob().getType() != JobType.ITEM_GIVER
                        || def.getJob().effectiveGifts().isEmpty()) {
                    yield false;
                }
                npc.giveJobItemTo(player, def);
                yield true;
            }
            case POSTMAN -> {
                if (def.getPostman() == null) yield false;
                npc.deliverMailTo(player, def, StoryNpcsAccess.mod(npc));
                StoryNpcsNetwork.sendNpcPanel(player, PlayerPanelViews.PANEL_MAIL, npc);
                yield true;
            }
            case TRAINER -> {
                if (def.getTrainer() == null) yield false;
                StoryNpcsNetwork.sendNpcPanel(player, PlayerPanelViews.PANEL_TRAINER, npc);
                yield true;
            }
            case BLACKSMITH -> {
                if (def.getBlacksmith() == null) yield false;
                StoryNpcsNetwork.sendNpcPanel(player, PlayerPanelViews.PANEL_BLACKSMITH, npc);
                yield true;
            }
            case AUCTIONEER -> {
                if (def.getAuctioneer() == null) yield false;
                StoryNpcsAccess.mod(npc).getAuctions().open(player, npc.getName().getString(), def.getAuctioneer());
                yield true;
            }
        };
    }

    private static boolean offers(NpcDefinition def, NpcRoleKind kind) {
        return switch (kind) {
            case TRADER -> def.getTrader() != null;
            case BANKER -> def.getBanker() != null;
            case TRANSPORTER -> def.getTransporter() != null;
            case ITEM_GIVER -> def.getJob() != null && def.getJob().getType() == JobType.ITEM_GIVER
                    && !def.getJob().effectiveGifts().isEmpty();
            case POSTMAN -> def.getPostman() != null;
            case TRAINER -> def.getTrainer() != null;
            case BLACKSMITH -> def.getBlacksmith() != null;
            case AUCTIONEER -> def.getAuctioneer() != null;
            case AUTO, COMPANION -> false;
        };
    }

    private static boolean openCompanion(ServerPlayer player, StoryNpcEntity npc) {
        var role = npc.getFollowerRole();
        if (role == null) {
            return false;
        }
        if (role.isOwnedBy(player.getUUID())) {
            StoryNpcsNetwork.sendNpcPanel(player, PlayerPanelViews.PANEL_COMPANIONS, npc);
            return true;
        }
        if (role.getOwnerUuid() != null) {
            player.sendSystemMessage(Component.translatable(
                    "message.storynpcs.companion.serves_other", npc.getName()), true);
            return true;
        }
        if (!npc.isHireable()) {
            return false;
        }
        StoryNpcsNetwork.sendNpcPanel(player, PlayerPanelViews.PANEL_FOLLOWER_HIRE, npc);
        return true;
    }
}

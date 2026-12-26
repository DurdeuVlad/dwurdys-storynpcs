package com.storynpcs.runtime.party;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Reads parties from the FTB Teams mod when it is installed. Goes through its public API by
 * reflection, so that StoryNPCs neither needs that mod nor has to be built with it.
 */
final class FtbTeams {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String API = "dev.ftb.mods.ftbteams.api.";

    /** The members of a party and the id it has in FTB Teams. */
    record FtbParty(UUID id, Set<UUID> members) {}

    private boolean ready;
    private boolean tried;
    private Method api, managerLoaded, manager, teamOf, teamId, members;

    /** The FTB Teams party of a player; empty for a player who has only the team of their own. */
    Optional<FtbParty> partyOf(ServerPlayer player) {
        if (!isReady()) return Optional.empty();
        try {
            Object ftb = api.invoke(null);
            if (!(boolean) managerLoaded.invoke(ftb)) return Optional.empty();
            var team = (Optional<?>) teamOf.invoke(manager.invoke(ftb), player);
            if (team.isEmpty()) return Optional.empty();
            @SuppressWarnings("unchecked") var all = Set.copyOf((Set<UUID>) members.invoke(team.get()));
            return all.size() < 2 ? Optional.empty()
                    : Optional.of(new FtbParty((UUID) teamId.invoke(team.get()), all));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            ready = false;
            LOGGER.warn("FTB Teams parties are ignored from now on, this version of it answers differently", failure);
            return Optional.empty();
        }
    }

    private boolean isReady() {
        if (tried) return ready;
        tried = true;
        if (ModList.get() == null || !ModList.get().isLoaded("ftbteams")) return false;
        try {
            Class<?> entry = Class.forName(API + "FTBTeamsAPI");
            Class<?> root = Class.forName(API + "FTBTeamsAPI$API");
            Class<?> team = Class.forName(API + "Team");
            api = entry.getMethod("api");
            managerLoaded = root.getMethod("isManagerLoaded");
            manager = root.getMethod("getManager");
            teamOf = Class.forName(API + "TeamManager").getMethod("getTeamForPlayer", ServerPlayer.class);
            teamId = team.getMethod("getTeamId");
            members = team.getMethod("getMembers");
            ready = true;
            LOGGER.info("Parties of FTB Teams share StoryNPCs quests");
        } catch (ReflectiveOperationException | LinkageError unknownVersion) {
            LOGGER.warn("FTB Teams is installed, but its parties cannot be read: {}", unknownVersion.toString());
        }
        return ready;
    }
}

package com.storynpcs.service;

import java.util.Map;

/**
 * Registry of every capability routed through the canonical authorization
 * boundary. Each capability maps to exactly one policy family: definition
 * mutations (operator/tool authority) or player-scoped runtime operations
 * (subject identity, command/dialogue/dialogue-action wrappers, script deny).
 */
public final class CapabilityRegistry {

    public enum Policy {
        /** Authoring/definition mutations — gated by tool style + permission level. */
        DEFINITION,
        /** Runtime operations on a single player subject — same actor rules as progression. */
        PLAYER_SCOPED,
        /** What a script may have its NPC do in the world. Only scripts use these. */
        SCRIPT_NPC
    }

    private static final Map<String, Policy> CAPABILITIES = Map.ofEntries(
            // NPC actions of scripts, see ScriptHostApi
            Map.entry("npc.say", Policy.SCRIPT_NPC),
            Map.entry("npc.walk", Policy.SCRIPT_NPC),
            Map.entry("npc.animate", Policy.SCRIPT_NPC),
            Map.entry("npc.attack", Policy.SCRIPT_NPC),
            Map.entry("npc.command", Policy.SCRIPT_NPC),
            Map.entry("block.change", Policy.SCRIPT_NPC),
            // Definition operations (MutationRequest)
            Map.entry("npc.mutate", Policy.DEFINITION),
            Map.entry("npc.edit", Policy.DEFINITION),
            Map.entry("npc.delete", Policy.DEFINITION),
            Map.entry("dialogue.mutate", Policy.DEFINITION),
            Map.entry("dialogue.edit", Policy.DEFINITION),
            Map.entry("dialogue.delete", Policy.DEFINITION),
            Map.entry("quest.mutate", Policy.DEFINITION),
            Map.entry("quest.edit", Policy.DEFINITION),
            Map.entry("quest.delete", Policy.DEFINITION),
            Map.entry("faction.mutate", Policy.DEFINITION),
            Map.entry("faction.edit", Policy.DEFINITION),
            Map.entry("faction.delete", Policy.DEFINITION),
            Map.entry("transport.mutate", Policy.DEFINITION),
            Map.entry("transport.edit", Policy.DEFINITION),
            Map.entry("transport.delete", Policy.DEFINITION),
            Map.entry("template.mutate", Policy.DEFINITION),
            Map.entry("spawner.mutate", Policy.DEFINITION),
            Map.entry("spawner.edit", Policy.DEFINITION),
            Map.entry("spawner.delete", Policy.DEFINITION),
            Map.entry("worldtool.mutate", Policy.DEFINITION),
            Map.entry("worldtool.edit", Policy.DEFINITION),
            Map.entry("worldtool.delete", Policy.DEFINITION),
            Map.entry("worldtool.activate", Policy.DEFINITION),
            Map.entry("recipe.mutate", Policy.DEFINITION),
            Map.entry("recipe.delete", Policy.DEFINITION),
            Map.entry("scene.mutate", Policy.DEFINITION),
            Map.entry("scene.delete", Policy.DEFINITION),
            Map.entry("transform.mutate", Policy.DEFINITION),
            Map.entry("transform.delete", Policy.DEFINITION),
            Map.entry("naturalspawn.mutate", Policy.DEFINITION),
            Map.entry("naturalspawn.delete", Policy.DEFINITION),
            Map.entry("region.mutate", Policy.DEFINITION),
            Map.entry("region.delete", Policy.DEFINITION),
            Map.entry("title.mutate", Policy.DEFINITION),
            Map.entry("check.mutate", Policy.DEFINITION),
            Map.entry("board.mutate", Policy.DEFINITION),
            Map.entry("board.delete", Policy.DEFINITION),
            Map.entry("title.delete", Policy.DEFINITION),
            Map.entry("check.delete", Policy.DEFINITION),
            Map.entry("dungeon.mutate", Policy.DEFINITION),
            Map.entry("dungeon.delete", Policy.DEFINITION),
            Map.entry("site.mutate", Policy.DEFINITION),
            Map.entry("site.delete", Policy.DEFINITION),
            Map.entry("event.mutate", Policy.DEFINITION),
            Map.entry("event.delete", Policy.DEFINITION),
            Map.entry("guilayout.mutate", Policy.DEFINITION),
            Map.entry("guilayout.delete", Policy.DEFINITION),
            Map.entry("modelpreset.mutate", Policy.DEFINITION),
            Map.entry("modelpreset.delete", Policy.DEFINITION),
            Map.entry("script.mutate", Policy.DEFINITION),
            Map.entry("script.delete", Policy.DEFINITION),
            Map.entry("animation.mutate", Policy.DEFINITION),
            Map.entry("animation.edit", Policy.DEFINITION),
            Map.entry("animation.delete", Policy.DEFINITION),
            Map.entry("overlay.show", Policy.PLAYER_SCOPED),
            Map.entry("npc.link", Policy.DEFINITION),
            Map.entry("template.edit", Policy.DEFINITION),
            Map.entry("template.delete", Policy.DEFINITION),
            // Player-scoped progression operations
            Map.entry("quest.start", Policy.PLAYER_SCOPED),
            Map.entry("quest.progress", Policy.PLAYER_SCOPED),
            Map.entry("quest.complete", Policy.PLAYER_SCOPED),
            Map.entry("quest.reset", Policy.PLAYER_SCOPED),
            Map.entry("quest.fail", Policy.PLAYER_SCOPED),
            Map.entry("config.mutate", Policy.DEFINITION),
            Map.entry("faction.progress.set", Policy.PLAYER_SCOPED),
            Map.entry("faction.progress.adjust", Policy.PLAYER_SCOPED),
            Map.entry("faction.progress.remove", Policy.PLAYER_SCOPED),
            Map.entry("follower.state.set", Policy.PLAYER_SCOPED),
            Map.entry("follower.formation.set", Policy.PLAYER_SCOPED),
            Map.entry("follower.owner.set", Policy.PLAYER_SCOPED),
            Map.entry("follower.release", Policy.PLAYER_SCOPED),
            // Player-scoped economy/runtime operations
            Map.entry("bank.deposit", Policy.PLAYER_SCOPED),
            Map.entry("bank.withdraw", Policy.PLAYER_SCOPED),
            Map.entry("bank.share", Policy.PLAYER_SCOPED),
            Map.entry("bank.unlock", Policy.PLAYER_SCOPED),
            Map.entry("trade.execute", Policy.PLAYER_SCOPED),
            // Player-scoped progression actions (PlayerProgressionActionRequest)
            Map.entry("mail.read", Policy.PLAYER_SCOPED),
            Map.entry("mail.delete", Policy.PLAYER_SCOPED),
            Map.entry("mail.send", Policy.PLAYER_SCOPED),
            Map.entry("transport.unlock", Policy.PLAYER_SCOPED),
            Map.entry("transport.request", Policy.PLAYER_SCOPED),
            Map.entry("dialogue.visit.record", Policy.PLAYER_SCOPED),
            Map.entry("dialogue.mark.read", Policy.PLAYER_SCOPED),
            Map.entry("dialogue.mark.clear", Policy.PLAYER_SCOPED),
            // P9-4 player-data administration — SELF for a player's own data,
            // ADMIN (permission 2) for cross-player operations.
            Map.entry("playerdata.read", Policy.PLAYER_SCOPED),
            Map.entry("playerdata.clear", Policy.PLAYER_SCOPED),
            Map.entry("playerdata.edit", Policy.PLAYER_SCOPED),
            // Shared-party membership actions (P5-5) — subject is the player
            // whose membership changes; ADMIN scope gates cross-subject ops.
            Map.entry("team.create", Policy.PLAYER_SCOPED),
            Map.entry("team.join", Policy.PLAYER_SCOPED),
            Map.entry("team.leave", Policy.PLAYER_SCOPED),
            Map.entry("team.invite", Policy.PLAYER_SCOPED),
            Map.entry("team.decline", Policy.PLAYER_SCOPED),
            Map.entry("team.remove", Policy.PLAYER_SCOPED),
            Map.entry("team.owner", Policy.PLAYER_SCOPED),
            Map.entry("team.share", Policy.PLAYER_SCOPED)
    );

    private CapabilityRegistry() {}

    public static boolean isRegistered(String capability) {
        return capability != null && CAPABILITIES.containsKey(capability.trim().toLowerCase());
    }

    /** Whether a script file may ask for this capability. */
    public static boolean isForScripts(String capability) {
        Policy policy = policyOf(capability);
        return policy == Policy.PLAYER_SCOPED || policy == Policy.SCRIPT_NPC;
    }

    public static Policy policyOf(String capability) {
        if (capability == null) return null;
        return CAPABILITIES.get(capability.trim().toLowerCase());
    }
}

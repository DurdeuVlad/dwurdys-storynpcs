package com.storynpcs.permission;

import com.storynpcs.StoryNpcs;
import com.storynpcs.command.OpLevel;
import com.storynpcs.editor.world.WorldSection;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.server.permission.PermissionAPI;
import net.neoforged.neoforge.server.permission.events.PermissionGatherEvent;
import net.neoforged.neoforge.server.permission.nodes.PermissionNode;
import net.neoforged.neoforge.server.permission.nodes.PermissionTypes;

import java.util.stream.Stream;

/**
 * What the people who run a server may do. Each is a permission node {@code storynpcs.<name>} for
 * mods such as LuckPerms. Without such a mod, operators of level 2 have all of them.
 *
 * <p>A player has a right only through {@link #has}: the operator level alone does not tell.
 */
public enum Right {
    /** Everything, and alone: settings, reload, imports, earlier versions, scripts, and commands inside content. */
    ADMIN("admin"),
    NPCS("npcs"),
    DIALOGUES("dialogues"),
    QUESTS("quests"),
    FACTIONS("factions"),
    SCENES("scenes"),
    SPAWNS("spawns"),
    RECIPES("recipes"),
    TRAVEL("travel"),
    /** To make regions, and to do what they forbid to others. */
    REGIONS("regions"),
    /** To make world events, and to begin and end them by hand. */
    EVENTS("events"),
    /** To make quest boards, to open them for players and to bring new tasks. */
    BOARDS("boards"),
    /** To make dungeons, to build in them, and to open and end them for players. */
    DUNGEONS("dungeons"),
    /** To make places that look different per player, to build their looks and to choose what players see. */
    SITES("sites"),
    /** To make skill checks, and to roll them for players or let players try them again. */
    CHECKS("checks"),
    /** To make titles, and to give and take them. */
    TITLES("titles"),
    /** To give and take coins, and to see how many somebody has. */
    COINS("coins"),
    /** To see what everybody sells at auctioneers, and to take it off the market. */
    AUCTIONS("auctions"),
    /** To see and change the progress, mail and vaults of other players. */
    PLAYERS("players"),
    BUILD("build"),
    /** A zone brings NPCs, quests and scripts along and changes the land, so this is a lot. */
    ZONES("zones"),
    /** To run boss fights by hand: start one, choose the phase, let the boss begin again. */
    BOSSES("bosses");

    private static final int OPERATOR = 2;

    private final PermissionNode<Boolean> node;

    Right(String name) {
        node = new PermissionNode<>(StoryNpcs.MOD_ID, name, PermissionTypes.BOOLEAN,
                (player, id, context) -> player != null && OpLevel.has(player, OPERATOR));
    }

    /** What the permission mod calls it. */
    public String nodeName() { return node.getNodeName(); }

    /** False for a player on the client, which does not know. */
    public boolean has(Player player) {
        return player instanceof ServerPlayer known && (isGranted(known) || this != ADMIN && ADMIN.isGranted(known));
    }

    private boolean isGranted(ServerPlayer player) {
        // The first list of commands goes out before a joining player is in the world. LuckPerms
        // does not know them yet and throws, and they could not join at all. See onLogin.
        return player.isAddedToLevel() && !(player instanceof FakePlayer)
                ? PermissionAPI.getPermission(player, node)
                : OpLevel.has(player, OPERATOR);
    }

    /** The console, command blocks and scripts go by their level, also when they run something as a player. */
    public boolean has(CommandSourceStack source) {
        if (!(source.getEntity() instanceof ServerPlayer player)) return OpLevel.has(source, OPERATOR);
        return has(player) || OpLevel.has(source, OPERATOR) && !OpLevel.has(player, OPERATOR);
    }

    public static boolean hasAny(Player player) { return Stream.of(values()).anyMatch(right -> right.has(player)); }

    public static boolean hasAny(CommandSourceStack source) {
        return Stream.of(values()).anyMatch(right -> right.has(source));
    }

    /** What a list of the StoryNPCs screen is about. */
    public static Right of(WorldSection section) {
        return switch (section) {
            case NPCS -> NPCS;
            case DIALOGUES -> DIALOGUES;
            case QUESTS -> QUESTS;
            case FACTIONS -> FACTIONS;
            case SCENES -> SCENES;
            case EVENTS -> EVENTS;
            case SPAWNERS, WILD -> SPAWNS;
            case RECIPES -> RECIPES;
            case TRAVEL -> TRAVEL;
            case REGIONS -> REGIONS;
            case BOARDS -> BOARDS;
            case DUNGEONS -> DUNGEONS;
            case CHECKS -> CHECKS;
            case TITLES -> TITLES;
            case SITES -> SITES;
            case PLAYERS -> PLAYERS;
            case HISTORY -> ADMIN;
        };
    }

    public static void register(PermissionGatherEvent.Nodes event) {
        for (Right right : values()) event.addNodes(right.node);
    }

    /** The game builds the list of commands before the player is in the world, when only the level is known. */
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) { sendCommands(event.getEntity()); }

    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) { sendCommands(event.getEntity()); }

    private static void sendCommands(Player entity) {
        if (entity instanceof ServerPlayer player
                && Stream.of(values()).anyMatch(right -> right.has(player) != OpLevel.has(player, OPERATOR))) {
            player.level().getServer().getCommands().sendCommands(player);
        }
    }
}

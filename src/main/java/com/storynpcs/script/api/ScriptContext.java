package com.storynpcs.script.api;

/**
 * The immutable dispatch context a hook invocation sees (P9-2). Exposed to
 * scripts as the {@code context} global alongside {@code storynpcs}. Every
 * field is a plain read-only value: live entities, enums, and service
 * internals never cross into the sandbox (a non-API class on this record
 * would be unreachable anyway under the class shutter).
 *
 * @param hook           the hook being dispatched (js name, e.g. "interact")
 * @param npcId          definition id of the NPC the hook is about, or null
 * @param npcUuid        the one NPC in the world that {@code say}, {@code walkTo}
 *                       and the other NPC actions work on, or null
 * @param playerUuid     the player the hook is about, or null
 * @param playerName     that player's name, or null
 * @param dialogueId     the dialogue in play for {@code dialog} hooks
 * @param dialogueNode   the line the talk is at now, for {@code dialog} hooks
 * @param dialogueFrom   the line the player has just answered, or null when the talk opened
 * @param dialogueOption number of the chosen answer from 0, or -1 when the talk opened
 * @param questId        the quest in play for {@code quest} hooks
 * @param timerName      the fired timer's name for {@code timer} hooks
 * @param walkName       the name the script gave the walk, for {@code arrived} hooks
 * @param arrived        whether that walk led to its goal
 * @param levelKey       the dimension/level key the event fired in
 * @param block          the placed block that the hook is about, as its position
 *                       "x y z" in that level, or null
 * @param args           operator-supplied argument string for {@code script trigger}
 *                       (target's space-split args, carried as one bounded string)
 */
public record ScriptContext(
        String hook,
        String npcId,
        String npcUuid,
        String playerUuid,
        String playerName,
        String dialogueId,
        String dialogueNode,
        String dialogueFrom,
        int dialogueOption,
        String questId,
        String timerName,
        String walkName,
        boolean arrived,
        String levelKey,
        String block,
        String args) {

    /** A hook about an NPC, a player, both or neither. */
    public static ScriptContext of(String hook, String npcId, String npcUuid,
                                   String playerUuid, String playerName, String levelKey) {
        return new ScriptContext(hook, npcId, npcUuid, playerUuid, playerName,
                null, null, null, -1, null, null, null, false, levelKey, null, null);
    }

    public ScriptContext withDialogue(String dialogueId, String node, String from, int option) {
        return new ScriptContext(hook, npcId, npcUuid, playerUuid, playerName,
                dialogueId, node, from, option, questId, timerName, walkName, arrived, levelKey, block, args);
    }

    public ScriptContext withQuest(String questId) {
        return new ScriptContext(hook, npcId, npcUuid, playerUuid, playerName, dialogueId, dialogueNode,
                dialogueFrom, dialogueOption, questId, timerName, walkName, arrived, levelKey, block, args);
    }

    public ScriptContext withArgs(String args) {
        return new ScriptContext(hook, npcId, npcUuid, playerUuid, playerName, dialogueId, dialogueNode,
                dialogueFrom, dialogueOption, questId, timerName, walkName, arrived, levelKey, block, args);
    }

    public ScriptContext atBlock(String block) {
        return new ScriptContext(hook, npcId, npcUuid, playerUuid, playerName, dialogueId, dialogueNode,
                dialogueFrom, dialogueOption, questId, timerName, walkName, arrived, levelKey, block, args);
    }

    /** Whose hook it is: one NPC or one placed block in the world; null for neither. */
    public String owner() {
        return npcUuid != null ? npcUuid : block == null ? null : levelKey + " " + block;
    }

    /** What the {@code timer} hook sees: the NPC and player of the hook that started the timer. */
    public ScriptContext forTimer(String name) {
        return new ScriptContext("timer", npcId, npcUuid, playerUuid, playerName,
                null, null, null, -1, null, name, null, false, levelKey, block, null);
    }

    /** What the {@code arrived} hook sees: the NPC and player of the hook that sent the NPC off. */
    public ScriptContext forArrival(String walk, boolean arrived) {
        return new ScriptContext("arrived", npcId, npcUuid, playerUuid, playerName,
                null, null, null, -1, null, null, walk, arrived, levelKey, block, null);
    }

    public String hookName() { return hook; }
}

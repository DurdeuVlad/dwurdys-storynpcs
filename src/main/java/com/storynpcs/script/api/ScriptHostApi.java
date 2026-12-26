package com.storynpcs.script.api;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.script.ScriptBudget.Meter;
import com.storynpcs.service.AuthorizationPolicy;
import com.storynpcs.service.AuthorizedActionResult;
import com.storynpcs.service.CanonicalMutationResult;
import com.storynpcs.service.FactionProgressionMutationRequest;
import com.storynpcs.service.PlayerProgressionActionRequest;
import com.storynpcs.service.QuestCompletionMutationRequest;
import com.storynpcs.service.QuestProgressionMutationRequest;
import com.storynpcs.service.StoryNpcsApplicationService;

/**
 * The only object scripts can reach (P9-2): a typed host surface bound to one
 * dispatch. Exposed as the {@code storynpcs} global. Reads are free; every
 * mutating call counts one canonical op against the invocation meter and
 * routes through the service's scripted boundary — which re-checks the
 * authored grants server-side. What the NPC itself does (talk, walk, fight, animate,
 * run commands) needs its grant in the same way. A script can therefore never
 * invoke an operation its definition did not declare, and definition writes
 * have no scripted boundary at all. The one way around is {@code npc.command},
 * which a script file must ask for by name: a command can do whatever a
 * command block can.
 *
 * <p>All mutating calls return {@code true}/{@code false} applied status;
 * denials are observable via the canonical mutation events the service emits.</p>
 */
public final class ScriptHostApi {

    /** Receives bounded script log lines — implemented by the runtime. */
    public interface LogSink {
        void log(String scriptId, String line);

        /** Tells the author why an action did nothing; the same line is logged only once. */
        void hint(String scriptId, String line);
    }

    /** Schedules a named timer for the calling script — implemented by the runtime. */
    public interface TimerSink {
        /** @param origin the hook that starts the timer; the timer belongs to its NPC */
        boolean startTimer(String scriptId, String name, long delayTicks, ScriptContext origin);
        boolean cancelTimer(String scriptId, String name, ScriptContext origin);
    }

    /**
     * Does things in the world with the NPC that a hook is about, implemented
     * by {@link com.storynpcs.runtime.ScriptNpcs}. Each call looks the NPC up
     * again: it may be gone by now, and then the call does nothing.
     */
    public interface NpcSink {
        /** @return the number of players who hear it */
        int say(ScriptContext context, String text);
        boolean sayTo(ScriptContext context, UUID player, String text);
        boolean openDialogue(ScriptContext context, UUID player, NamespacedId dialogue);
        boolean walkTo(String scriptId, ScriptContext context, double x, double y, double z,
                       String name, double speed);
        boolean walkToPlayer(String scriptId, ScriptContext context, UUID player, String name, double speed);
        boolean walkHome(String scriptId, ScriptContext context, String name, double speed);
        boolean stopWalking(ScriptContext context);
        boolean isWalking(ScriptContext context);
        /** @param ticks how long, or 0 to play it as it was made */
        boolean animate(ScriptContext context, String animation, int ticks);
        boolean stopAnimation(ScriptContext context);
        /** @return x, y and z, or {@code null} without an NPC */
        double[] position(ScriptContext context);
        /** @return the distance in blocks, or -1 if they are not in the same world */
        double distanceTo(ScriptContext context, UUID player);
        CommandResult runCommand(ScriptContext context, String command);
        boolean attack(ScriptContext context, UUID target);
        boolean stopAttacking(ScriptContext context);
        /** @param value text, a {@code Double}, a {@code Boolean}, or {@code null} to forget it */
        boolean remember(ScriptContext context, String key, Object value, boolean saved);
        Object recall(ScriptContext context, String key, boolean saved);
        /** @param player whom it is about, or {@code null} for the world */
        boolean rememberAbout(UUID player, String key, Object value);
        Object recallAbout(UUID player, String key);
        boolean setHealth(ScriptContext context, float health);
        /** The name over its head, or {@code null} without an NPC. */
        String name(ScriptContext context);

        // What a placed block does, for hooks that are about one.

        /** @param signal from 0 to 15 */
        default boolean setPower(ScriptContext context, int signal) { return false; }
        /** @param light from 0 to 15 */
        default boolean setLight(ScriptContext context, int light) { return false; }
        /** @param block for example {@code minecraft:oak_stairs[facing=east]} */
        default boolean setLook(ScriptContext context, String block) { return false; }
        default boolean setSolid(ScriptContext context, boolean solid) { return false; }
        default boolean openDoor(ScriptContext context, boolean open) { return false; }
        default boolean isDoorOpen(ScriptContext context) { return false; }
        /** @return the redstone signal that the block gets, from 0 to 15 */
        default int receivedPower(ScriptContext context) { return 0; }
        /** @return the redstone signal that the block gives */
        default int power(ScriptContext context) { return 0; }
        default int light(ScriptContext context) { return 0; }
        default boolean isSolid(ScriptContext context) { return false; }
    }

    /**
     * @param value  what the command returned, 0 if it failed
     * @param output what the command answered
     * @param broken whether the game does not understand the command at all
     */
    public record CommandResult(int value, String output, boolean broken) {}

    /** Different things scripts can remember about one NPC, saved and unsaved each, and about one player. */
    public static final int MAX_DATA_KEYS = 128;
    /** Different things they can remember about the world. */
    public static final int MAX_WORLD_DATA_KEYS = 1_024;
    /** Longest text that they can remember. */
    public static final int MAX_DATA_TEXT = 1_024;
    /** Longest command a script can run, as long as one in a command block. */
    public static final int MAX_COMMAND_LENGTH = 32_500;
    /** Longest answer of a command that a script gets to see. */
    public static final int MAX_COMMAND_OUTPUT = 4_096;

    /**
     * Deterministic actor identity for a script — the same value identifies
     * the script in the scheduler and in canonical mutation audit records.
     */
    public static UUID actorUuidFor(String scriptId) {
        return UUID.nameUUIDFromBytes(("storynpcs:script/" + scriptId)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    private final String scriptId;
    private final UUID scriptActor;
    private final ScriptContext context;
    private final Meter meter;
    private final Set<String> grants;
    private final StoryNpcsApplicationService service;
    private final TimerSink timers;
    private final LogSink logger;
    private final NpcSink npcs;
    private String commandOutput = "";

    public ScriptHostApi(String scriptId, ScriptContext context, Meter meter,
                         Set<String> grants, StoryNpcsApplicationService service,
                         TimerSink timers, LogSink logger, NpcSink npcs) {
        this.scriptId = Objects.requireNonNull(scriptId);
        this.scriptActor = actorUuidFor(scriptId);
        this.context = Objects.requireNonNull(context);
        this.meter = Objects.requireNonNull(meter);
        this.grants = Set.copyOf(grants);
        this.service = Objects.requireNonNull(service);
        this.timers = Objects.requireNonNull(timers);
        this.logger = Objects.requireNonNull(logger);
        this.npcs = Objects.requireNonNull(npcs);
    }

    // ── Read views (free — no canonical op, no grant required) ───────────────

    public String hookName() { return context.hookName(); }
    public String npcId() { return context.npcId(); }
    public String playerUuid() { return context.playerUuid(); }
    public String playerName() { return context.playerName(); }
    public String dialogueId() { return context.dialogueId(); }
    public String questId() { return context.questId(); }
    public String timerName() { return context.timerName(); }
    public String levelKey() { return context.levelKey(); }
    public String args() { return context.args(); }

    /** Bounded tagged log line — truncated at 512 chars. */
    public void log(String message) {
        String line = message == null ? "null" : String.valueOf(message);
        if (line.length() > 512) line = line.substring(0, 512);
        meter.allocate(line.length() * 2L);
        logger.log(scriptId, line);
    }

    /** Like {@link #log}, but the same line only once until the scripts are loaded again. */
    public void hint(String message) {
        meter.canonicalOp();
        if (!isBlank(message)) logger.hint(scriptId, shorten(message));
    }

    // ── Timers ───────────────────────────────────────────────────────────────

    /** Schedules a named {@code timer} hook for this script. */
    public boolean startTimer(String name, long delayTicks) {
        meter.canonicalOp();
        if (name == null || name.isBlank() || name.length() > 64 || delayTicks < 1) return false;
        return timers.startTimer(scriptId, name, delayTicks, context);
    }

    public boolean cancelTimer(String name) {
        meter.canonicalOp();
        if (name == null || name.isBlank()) return false;
        return timers.cancelTimer(scriptId, name, context);
    }

    // ── The NPC: talk (needs npc.say) ────────────────────────────────────────

    /**
     * The NPC says a line in a bubble over its head. {@code @player} and
     * {@code @npc} stand for the names, as in the lines of its voice. For a
     * placed block, players nearby read the line in their chat.
     * @return whether anybody was near enough to hear it
     */
    public boolean say(String text) {
        return mayHere("npc.say") && !isBlank(text) && npcs.say(context, line(text)) > 0;
    }

    /** Like {@link #say}, but only this player sees it. */
    public boolean sayTo(String playerUuid, String text) {
        return mayHere("npc.say") && !isBlank(text) && npcs.sayTo(context, uuid(playerUuid), line(text));
    }

    /** Opens a conversation with the NPC on the player's screen. */
    public boolean openDialogue(String playerUuid, String dialogueId) {
        return mayWithNpc("npc.say") && npcs.openDialogue(context, uuid(playerUuid), id(dialogueId));
    }

    private String line(String text) {
        meter.allocate(text.length() * 2L);
        return text;
    }

    // ── The NPC: walk (needs npc.walk) ───────────────────────────────────────

    /**
     * Sends the NPC to a place. It comes back to this after a fight or a talk.
     * At the end the script's {@code arrived} hook runs: {@code context.arrived()}
     * tells whether it got there, {@code context.walkName()} which walk it was.
     * @param speed 1 is the NPC's normal speed
     * @return whether it sets off; not when a player has hired it
     */
    public boolean walkTo(double x, double y, double z, String name, double speed) {
        return mayWithNpc("npc.walk") && npcs.walkTo(scriptId, context, x, y, z, name(name), speed);
    }

    public boolean walkTo(double x, double y, double z, String name) { return walkTo(x, y, z, name, 1.0); }
    public boolean walkTo(double x, double y, double z, double speed) { return walkTo(x, y, z, "", speed); }
    public boolean walkTo(double x, double y, double z) { return walkTo(x, y, z, "", 1.0); }

    /** Walks up to a player, also when the player moves on. */
    public boolean walkToPlayer(String playerUuid, String name, double speed) {
        return mayWithNpc("npc.walk")
                && npcs.walkToPlayer(scriptId, context, uuid(playerUuid), name(name), speed);
    }

    public boolean walkToPlayer(String playerUuid, String name) { return walkToPlayer(playerUuid, name, 1.0); }
    public boolean walkToPlayer(String playerUuid) { return walkToPlayer(playerUuid, "", 1.0); }

    /** Walks back to where the NPC was placed. */
    public boolean walkHome(String name, double speed) {
        return mayWithNpc("npc.walk") && npcs.walkHome(scriptId, context, name(name), speed);
    }

    public boolean walkHome(String name) { return walkHome(name, 1.0); }
    public boolean walkHome() { return walkHome("", 1.0); }

    /** Ends a walk that a script started, without {@code arrived}. */
    public boolean stopWalking() {
        return mayWithNpc("npc.walk") && npcs.stopWalking(context);
    }

    public boolean isWalking() { return hasNpc() && npcs.isWalking(context); }

    /** Where the NPC or the block is; 0 without either. */
    public double npcX() { return position(0); }
    public double npcY() { return position(1); }
    public double npcZ() { return position(2); }

    private double position(int axis) {
        double[] position = context.owner() != null ? npcs.position(context) : null;
        return position == null ? 0 : position[axis];
    }

    public String npcName() { return hasNpc() ? npcs.name(context) : null; }

    /** Blocks between the NPC or the block and the player, or -1 if they are not in the same world. */
    public double distanceTo(String playerUuid) {
        return context.owner() != null ? npcs.distanceTo(context, uuid(playerUuid)) : -1;
    }

    private static String name(String name) {
        return name == null ? "" : name.length() > 64 ? name.substring(0, 64) : name;
    }

    // ── The NPC: fight (needs npc.attack) ────────────────────────────────────

    /**
     * The NPC attacks this player or mob, whoever else it is fighting. It calms down
     * by itself like after any fight. It never attacks players in creative mode or
     * the player who has hired it.
     */
    public boolean attack(String uuid) {
        return mayWithNpc("npc.attack") && npcs.attack(context, uuid(uuid));
    }

    /** The NPC forgets everybody it is angry with. */
    public boolean stopAttacking() {
        return mayWithNpc("npc.attack") && npcs.stopAttacking(context);
    }

    // ── The NPC: memory (needs nothing) ──────────────────────────────────────

    /**
     * Remembers a text, a number or true/false about this NPC or block; it is saved
     * with the world. All scripts of the NPC share it. {@code null} and
     * {@code undefined} forget the key.
     */
    public boolean setData(String key, Object value) { return remember(key, value, true); }

    /** What {@link #setData} remembered, or null. */
    public Object getData(String key) { return context.owner() != null ? npcs.recall(context, key(key), true) : null; }

    /** Like {@link #setData}, but only until the NPC is defeated or unloaded, or the server stops. */
    public boolean setTemp(String key, Object value) { return remember(key, value, false); }

    public Object getTemp(String key) { return context.owner() != null ? npcs.recall(context, key(key), false) : null; }

    // ── Memory about players and the world (needs nothing) ───────────────────

    /** Remembers something about this player for all scripts; it is saved with the world. */
    public boolean setPlayerData(String playerUuid, String key, Object value) {
        meter.canonicalOp();
        return npcs.rememberAbout(uuid(playerUuid), key(key), plain(key, value));
    }

    public Object getPlayerData(String playerUuid, String key) {
        return npcs.recallAbout(uuid(playerUuid), key(key));
    }

    /** Remembers something about the world for all scripts; it is saved with the world. */
    public boolean setWorldData(String key, Object value) {
        meter.canonicalOp();
        return npcs.rememberAbout(null, key(key), plain(key, value));
    }

    public Object getWorldData(String key) { return npcs.recallAbout(null, key(key)); }

    private boolean remember(String key, Object value, boolean saved) {
        meter.canonicalOp();
        return context.owner() != null && npcs.remember(context, key(key), plain(key, value), saved);
    }

    /** The value as it can be saved. */
    private Object plain(String key, Object value) {
        if ("undefined".equals(value)) {
            value = null; // how the script engine hands over a value that is not set
        }
        Object plain = value == null || value instanceof Boolean ? value
                : value instanceof Number number ? (Object) number.doubleValue()
                : value instanceof CharSequence ? value.toString() : null;
        if (plain == null && value != null) {
            throw new IllegalArgumentException("only text, numbers and true or false can be remembered, not "
                    + "lists or objects. JSON.stringify turns them into text");
        }
        if (plain instanceof String text) {
            if (text.length() > MAX_DATA_TEXT) {
                throw new IllegalArgumentException("'" + key + "' is longer than " + MAX_DATA_TEXT + " characters");
            }
            meter.allocate(text.length() * 2L);
        }
        return plain;
    }

    private static String key(String key) {
        if (key == null || key.isBlank() || key.length() > 64) {
            throw new IllegalArgumentException("a key needs 1 to 64 characters");
        }
        return key;
    }

    // ── The NPC: animations (needs npc.animate) ──────────────────────────────

    /** Plays an animation, for example {@code wave} or the id of your own. One that repeats goes on until it is stopped. */
    public boolean animate(String animation) { return animate(animation, 0); }

    public boolean animate(String animation, int ticks) {
        return mayWithNpc("npc.animate") && !isBlank(animation) && npcs.animate(context, animation, ticks);
    }

    public boolean stopAnimation() {
        return mayWithNpc("npc.animate") && npcs.stopAnimation(context);
    }

    // ── The placed block (needs block.change) ────────────────────────────────

    /** The block gives this redstone signal from now on, 0 to 15. */
    public boolean setPower(int signal) { return mayWithBlock() && npcs.setPower(context, level(signal)); }

    /** The block shines from now on, 0 to 15. */
    public boolean setLight(int light) { return mayWithBlock() && npcs.setLight(context, level(light)); }

    /** The block looks like another one, for example {@code minecraft:oak_stairs[facing=east]}. */
    public boolean setLook(String block) {
        if (!mayWithBlock() || isBlank(block)) return false;
        if (npcs.setLook(context, line(block.trim()))) return true;
        logger.hint(scriptId, "there is no block '" + shorten(block) + "' to look like");
        return false;
    }

    /** Whether players and mobs bump into the block or walk through it. */
    public boolean setSolid(boolean solid) { return mayWithBlock() && npcs.setSolid(context, solid); }

    /** Opens or closes the door, whoever may open it by hand. */
    public boolean openDoor(boolean open) { return mayWithBlock() && npcs.openDoor(context, open); }

    public boolean isDoorOpen() { return context.block() != null && npcs.isDoorOpen(context); }

    /** The redstone signal that the block gets, 0 to 15. */
    public int receivedPower() { return context.block() == null ? 0 : npcs.receivedPower(context); }

    /** The redstone signal that the block gives, 0 to 15. */
    public int power() { return context.block() == null ? 0 : npcs.power(context); }

    public int light() { return context.block() == null ? 0 : npcs.light(context); }

    public boolean isSolid() { return context.block() != null && npcs.isSolid(context); }

    private static int level(int value) { return net.minecraft.util.Mth.clamp(value, 0, 15); }

    private boolean mayWithBlock() {
        if (!may("block.change")) return false;
        if (context.block() != null) return true;
        if (!"init".equals(context.hook())) {
            logger.hint(scriptId, "this run of " + context.hook() + " is not about a scripted block or door");
        }
        return false;
    }

    // ── Commands (needs npc.command) ─────────────────────────────────────────

    /**
     * Runs a command as the NPC, from where it stands, with the rights of a
     * command block. {@code %player%} stands for the name of the player the hook
     * is about. Hooks of a block run it from the block, others as the server.
     * @return what the command returned, 0 if it failed
     */
    public int runCommand(String command) {
        commandOutput = "";
        if (!may("npc.command") || isBlank(command)) return 0;
        if (command.length() > MAX_COMMAND_LENGTH) {
            throw new IllegalArgumentException("command is longer than " + MAX_COMMAND_LENGTH + " characters");
        }
        CommandResult result = npcs.runCommand(context, command.trim());
        commandOutput = result.output();
        if (result.broken()) {
            logger.hint(scriptId, "the game does not understand the command '" + shorten(command)
                    + "': " + shorten(result.output()));
        }
        return result.value();
    }

    /** Sets how much health the NPC has left, up to its most; 0 kills it. */
    public boolean setNpcHealth(double health) {
        return mayWithNpc("npc.command") && Double.isFinite(health) && npcs.setHealth(context, (float) health);
    }

    /** What the last {@code runCommand} of this hook answered. */
    public String commandOutput() { return commandOutput; }

    private static String shorten(String text) {
        return text.length() > 200 ? text.substring(0, 200) + "..." : text;
    }

    private boolean may(String capability) {
        meter.canonicalOp();
        if (AuthorizationPolicy.evaluateScriptedNpcAction(capability, grants).allowed()) return true;
        logger.hint(scriptId, "may not do this yet: add " + capability + " to its capabilities");
        return false;
    }

    /** For what a placed block can do as well. */
    private boolean mayHere(String capability) {
        return context.block() != null ? may(capability) : mayWithNpc(capability);
    }

    private boolean mayWithNpc(String capability) {
        if (!may(capability)) return false;
        if (hasNpc()) return true;
        // Every script gets one init without an NPC when it is loaded; that is no mistake.
        if (!"init".equals(context.hook())) {
            logger.hint(scriptId, "this run of " + context.hook() + " is not about an NPC, so " + capability
                    + " has nobody to act");
        }
        return false;
    }

    private boolean hasNpc() { return context.npcUuid() != null; }

    private static boolean isBlank(String text) { return text == null || text.isBlank(); }

    // ── Faction progression (canonical scripted boundary) ────────────────────

    public boolean factionSet(String playerUuid, String factionId, int points) {
        meter.canonicalOp();
        var request = FactionProgressionMutationRequest.set("script", scriptActor,
                uuid(playerUuid), id(factionId), points,
                service.currentFactionProgressionRevision(uuid(playerUuid)),
                UUID.randomUUID(), 0);
        return applied(service.mutateFactionProgressionScripted(request, grants));
    }

    public boolean factionAdjust(String playerUuid, String factionId, int delta) {
        meter.canonicalOp();
        var request = FactionProgressionMutationRequest.adjust("script", scriptActor,
                uuid(playerUuid), id(factionId), delta,
                service.currentFactionProgressionRevision(uuid(playerUuid)),
                UUID.randomUUID(), 0);
        return applied(service.mutateFactionProgressionScripted(request, grants));
    }

    public boolean factionRemove(String playerUuid, String factionId) {
        meter.canonicalOp();
        var request = FactionProgressionMutationRequest.remove("script", scriptActor,
                uuid(playerUuid), id(factionId),
                service.currentFactionProgressionRevision(uuid(playerUuid)),
                UUID.randomUUID(), 0);
        return applied(service.mutateFactionProgressionScripted(request, grants));
    }

    /** How the faction likes this player, 0 if there is no such faction. */
    public int factionPoints(String playerUuid, String factionId) {
        return service.factionPointsOf(uuid(playerUuid), id(factionId));
    }

    // ── Quest progression (canonical scripted boundary) ──────────────────────

    public boolean questStart(String playerUuid, String questId) {
        meter.canonicalOp();
        var request = QuestProgressionMutationRequest.start("script", scriptActor,
                uuid(playerUuid), id(questId),
                service.currentQuestProgressionRevision(uuid(playerUuid)),
                UUID.randomUUID());
        return applied(service.mutateQuestProgressionScripted(request, grants));
    }

    public boolean questProgress(String playerUuid, String questId,
                                 String objectiveId, int amount) {
        meter.canonicalOp();
        var request = QuestProgressionMutationRequest.progress("script", scriptActor,
                uuid(playerUuid), id(questId), objectiveId, amount,
                service.currentQuestProgressionRevision(uuid(playerUuid)),
                UUID.randomUUID());
        return applied(service.mutateQuestProgressionScripted(request, grants));
    }

    public boolean questReset(String playerUuid, String questId) {
        meter.canonicalOp();
        var request = QuestProgressionMutationRequest.reset("script", scriptActor,
                uuid(playerUuid), id(questId),
                service.currentQuestProgressionRevision(uuid(playerUuid)),
                UUID.randomUUID(), -1);
        return applied(service.mutateQuestProgressionScripted(request, grants));
    }

    public boolean questComplete(String playerUuid, String questId) {
        meter.canonicalOp();
        var request = QuestCompletionMutationRequest.of("script", scriptActor,
                uuid(playerUuid), id(questId),
                service.currentQuestProgressionRevision(uuid(playerUuid)),
                UUID.randomUUID());
        var result = service.completeQuestScripted(request, grants);
        return result != null && result.outcome() == com.storynpcs.service.QuestCompletionResult.Outcome.COMPLETED;
    }

    /** NOT_STARTED, IN_PROGRESS, COMPLETED or FAILED. */
    public String questStatus(String playerUuid, String questId) {
        return service.questStatusOf(uuid(playerUuid), id(questId)).name();
    }

    // ── Dialogue read markers ────────────────────────────────────────────────

    public boolean markDialogueRead(String playerUuid, String dialogueId) {
        meter.canonicalOp();
        var request = progressionRequest("dialogue.mark.read", uuid(playerUuid));
        var result = service.markDialogueReadScripted(request, id(dialogueId), grants);
        return result != null && result.applied();
    }

    public boolean clearDialogueReadMarkers(String playerUuid, String dialogueId) {
        meter.canonicalOp();
        var request = progressionRequest("dialogue.mark.clear", uuid(playerUuid));
        var result = service.clearDialogueReadMarkersScripted(request, id(dialogueId), grants);
        return result != null && result.applied();
    }

    public boolean hasReadDialogue(String playerUuid, String dialogueId) {
        return service.hasReadDialogue(uuid(playerUuid), id(dialogueId));
    }

    // ── Transport + mail ─────────────────────────────────────────────────────

    public boolean unlockTransport(String playerUuid, String locationId) {
        meter.canonicalOp();
        var request = progressionRequest("transport.unlock", uuid(playerUuid));
        var result = service.unlockTransportLocationScripted(request, id(locationId), grants);
        return result != null && result.applied();
    }

    public boolean sendMail(String playerUuid, String recipientUuid,
                            String senderLabel, String subject, String body) {
        meter.canonicalOp();
        var request = progressionRequest("mail.send", uuid(playerUuid));
        var result = service.sendMailScripted(request, uuid(recipientUuid),
                senderLabel, subject, body, grants);
        return result != null && result.applied();
    }

    // ── Internals ────────────────────────────────────────────────────────────

    private PlayerProgressionActionRequest progressionRequest(String operation, UUID subject) {
        return new PlayerProgressionActionRequest(operation, "script", scriptActor,
                subject, UUID.randomUUID(), 0);
    }

    private static UUID uuid(String raw) {
        try {
            return UUID.fromString(Objects.requireNonNull(raw, "player uuid"));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("malformed uuid: " + raw);
        }
    }

    private static NamespacedId id(String raw) {
        try {
            return NamespacedId.of(Objects.requireNonNull(raw, "namespaced id"));
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new IllegalArgumentException("malformed namespaced id: " + raw);
        }
    }

    private static boolean applied(CanonicalMutationResult result) {
        return result != null && result.applied();
    }
}

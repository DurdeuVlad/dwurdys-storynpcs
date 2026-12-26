package com.storynpcs.runtime;

import com.storynpcs.command.OpLevel;
import com.storynpcs.ai.NpcErrandGoal;
import com.storynpcs.config.ServerSettings;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.entity.StoryNpcEntity;
import com.storynpcs.network.StoryNpcsNetwork;
import com.storynpcs.runtime.block.ScriptBlocks;
import com.storynpcs.script.ScriptHook;
import com.storynpcs.script.ScriptRuntime;
import com.storynpcs.script.ScriptScheduler;
import com.storynpcs.script.api.ScriptContext;
import com.storynpcs.script.api.ScriptHostApi;
import com.storynpcs.service.StoryNpcsApplicationService;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.LevelBasedPermissionSet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;

/** What scripts make their NPC do in the world: talk, walk, play animations and run commands. */
public final class ScriptNpcs implements ScriptHostApi.NpcSink {

    /** The rights of a command block and of a function in a datapack. */
    /** Where scripts keep what they save about an NPC. */
    public static final String DATA_KEY = "storynpcs:script_data";
    /** As much as a few hard hits. */
    private static final int ATTACK_THREAT = 100;
    private static final double MIN_SPEED = 0.1;
    private static final double MAX_SPEED = 3;

    private final Supplier<MinecraftServer> server;
    private final StoryNpcsApplicationService service;
    private final ScriptScheduler scheduler;
    private final Supplier<ScriptRuntime> scripts;
    /** Does the same for hooks that are about a placed block. */
    private final ScriptBlocks blocks;

    public ScriptNpcs(Supplier<MinecraftServer> server, StoryNpcsApplicationService service,
                      ScriptScheduler scheduler, Supplier<ScriptRuntime> scripts) {
        this.server = server;
        this.service = service;
        this.scheduler = scheduler;
        this.scripts = scripts;
        this.blocks = new ScriptBlocks(server);
    }

    @Nullable
    private StoryNpcEntity npc(ScriptContext context) {
        return find(server.get(), context.npcUuid());
    }

    /** The NPC with this id in any loaded part of the world, or {@code null}. */
    @Nullable
    public static StoryNpcEntity find(@Nullable MinecraftServer server, @Nullable String uuid) {
        if (server == null || uuid == null) {
            return null;
        }
        UUID id = UUID.fromString(uuid);
        for (ServerLevel level : server.getAllLevels()) {
            if (level.getEntity(id) instanceof StoryNpcEntity npc) {
                return npc;
            }
        }
        return null;
    }

    @Nullable
    private ServerPlayer player(UUID id) {
        MinecraftServer running = server.get();
        return running == null ? null : running.getPlayerList().getPlayer(id);
    }

    /** The player, if the NPC could speak to it. */
    @Nullable
    private ServerPlayer playerNear(StoryNpcEntity npc, UUID id) {
        ServerPlayer player = player(id);
        return player == null || player.level() != npc.level() || npc.isHiddenFrom(player) ? null : player;
    }

    // ---- talk ----

    @Override
    public int say(ScriptContext context, String text) {
        if (context.block() != null) {
            return blocks.say(context, text);
        }
        StoryNpcEntity npc = npc(context);
        if (npc == null || npc.isHiddenDefeat()) {
            return 0;
        }
        if (context.playerUuid() != null) {
            turnTo(npc, playerNear(npc, UUID.fromString(context.playerUuid())));
        }
        return npc.getSpeaker().announce(withNames(npc, context, text));
    }

    @Override
    public boolean sayTo(ScriptContext context, UUID playerId, String text) {
        if (context.block() != null) {
            return blocks.sayTo(context, player(playerId), text);
        }
        StoryNpcEntity npc = npc(context);
        ServerPlayer player = npc == null || npc.isHiddenDefeat() ? null : playerNear(npc, playerId);
        turnTo(npc, player);
        return player != null && npc.getSpeaker().tellNearby(player, withNames(npc, context, text)
                .replace("@player", player.getName().getString()));
    }

    /** Looks at the one it speaks to, unless it is on its way somewhere. */
    private static void turnTo(StoryNpcEntity npc, @Nullable ServerPlayer player) {
        if (player != null && !npc.getErrand().isPending()) {
            npc.attendTo(player);
        }
    }

    private static String withNames(StoryNpcEntity npc, ScriptContext context, String text) {
        String named = text.replace("@npc", npc.getName().getString());
        return context.playerName() == null ? named : named.replace("@player", context.playerName());
    }

    @Override
    public boolean openDialogue(ScriptContext context, UUID playerId, NamespacedId dialogue) {
        StoryNpcEntity npc = npc(context);
        ServerPlayer player = npc == null || !npc.isAlive() || npc.isHiddenDefeat()
                ? null : playerNear(npc, playerId);
        if (player == null || !service.isDialogueAvailable(playerId, dialogue)) {
            return false;
        }
        var view = service.startDialogue(playerId, dialogue, npc.getUUID(),
                npc.level().dimension().identifier().toString(), npc.getX(), npc.getY(), npc.getZ());
        npc.attendTo(player);
        StoryNpcsNetwork.sendOpenDialogue(player, view);
        return true;
    }

    // ---- walk ----

    @Override
    public boolean walkTo(String scriptId, ScriptContext context, double x, double y, double z,
                          String name, double speed) {
        StoryNpcEntity npc = npc(context);
        Vec3 spot = new Vec3(x, y, z);
        if (npc == null || !Double.isFinite(x + y + z)
                || npc.position().distanceTo(spot) > NpcErrandGoal.MAX_DISTANCE) {
            return false;
        }
        return send(npc, errand(scriptId, context, name, spot, null, speed));
    }

    @Override
    public boolean walkToPlayer(String scriptId, ScriptContext context, UUID player, String name, double speed) {
        StoryNpcEntity npc = npc(context);
        return npc != null && playerNear(npc, player) != null
                && send(npc, errand(scriptId, context, name, null, player, speed));
    }

    @Override
    public boolean walkHome(String scriptId, ScriptContext context, String name, double speed) {
        StoryNpcEntity npc = npc(context);
        BlockPos home = npc == null ? null : npc.getStartPosition();
        return home != null && walkTo(scriptId, context, home.getX() + 0.5, home.getY(), home.getZ() + 0.5,
                name, speed);
    }

    private NpcErrandGoal.Errand errand(String scriptId, ScriptContext context, String name,
                                        @Nullable Vec3 spot, @Nullable UUID player, double speed) {
        return new NpcErrandGoal.Errand(scriptId + "|" + name, spot, player, bounded(speed),
                arrived -> scripts.get().dispatchScript(scriptId, ScriptHook.ARRIVED,
                        context.forArrival(name, arrived)));
    }

    /** Sends the NPC off, unless it is dead or works for a player. */
    public static boolean send(StoryNpcEntity npc, NpcErrandGoal.Errand errand) {
        if (!npc.isAlive() || npc.isHiddenDefeat() || npc.isHired()) {
            return false;
        }
        npc.getErrand().send(errand);
        return true;
    }

    private static double bounded(double speed) {
        return Double.isNaN(speed) ? 1 : Math.clamp(speed, MIN_SPEED, MAX_SPEED);
    }

    @Override
    public boolean stopWalking(ScriptContext context) {
        StoryNpcEntity npc = npc(context);
        return npc != null && npc.getErrand().forget();
    }

    @Override
    public boolean isWalking(ScriptContext context) {
        StoryNpcEntity npc = npc(context);
        return npc != null && npc.getErrand().isPending();
    }

    @Override
    public double[] position(ScriptContext context) {
        if (context.block() != null) {
            return blocks.position(context);
        }
        StoryNpcEntity npc = npc(context);
        return npc == null ? null : new double[] {npc.getX(), npc.getY(), npc.getZ()};
    }

    @Override
    public double distanceTo(ScriptContext context, UUID playerId) {
        if (context.block() != null) {
            return blocks.distanceTo(context, player(playerId));
        }
        StoryNpcEntity npc = npc(context);
        ServerPlayer player = npc == null ? null : player(playerId);
        return player == null || player.level() != npc.level() ? -1 : npc.distanceTo(player);
    }

    // ---- fight ----

    @Override
    public boolean attack(ScriptContext context, UUID target) {
        StoryNpcEntity npc = npc(context);
        return npc != null && attack(npc, target);
    }

    /** Makes {@code target} the one the NPC fights, whatever its faction says. */
    public static boolean attack(StoryNpcEntity npc, UUID target) {
        if (!npc.isAlive() || npc.isHiddenDefeat() || target.equals(npc.getUUID())
                || !(((ServerLevel) npc.level()).getEntity(target) instanceof LivingEntity enemy) || !enemy.isAlive()
                || !enemy.canBeSeenAsEnemy()) {
            return false;
        }
        var threat = npc.getThreatManager();
        if (threat.getCurrentTarget().filter(target::equals).isEmpty()) {
            int most = threat.getThreatTable().values().stream().mapToInt(Integer::intValue).max().orElse(0);
            threat.addThreat(target, most + ATTACK_THREAT);
        }
        return threat.getCurrentTarget().filter(target::equals).isPresent();
    }

    @Override
    public boolean stopAttacking(ScriptContext context) {
        StoryNpcEntity npc = npc(context);
        if (npc == null || npc.getThreatManager().getCurrentTarget().isEmpty()) {
            return false;
        }
        npc.getThreatManager().clearAll();
        return true;
    }

    // ---- memory ----

    @Override
    public boolean remember(ScriptContext context, String key, @Nullable Object value, boolean saved) {
        if (context.block() != null) {
            return blocks.remember(context, key, value, saved);
        }
        StoryNpcEntity npc = npc(context);
        if (npc == null) {
            return false;
        }
        if (!saved) {
            return remember(npc.getScriptMemory(), key, value);
        }
        CompoundTag data = npc.getPersistentData().getCompoundOrEmpty(DATA_KEY);
        boolean remembered = ScriptMemory.write(data, key, value, ScriptHostApi.MAX_DATA_KEYS);
        npc.getPersistentData().put(DATA_KEY, data);
        return remembered;
    }

    /** @return whether there was room for it */
    public static boolean remember(Map<String, Object> memory, String key, @Nullable Object value) {
        if (value == null) {
            memory.remove(key);
            return true;
        }
        if (!memory.containsKey(key) && memory.size() >= ScriptHostApi.MAX_DATA_KEYS) {
            return false;
        }
        memory.put(key, value);
        return true;
    }

    @Override
    @Nullable
    public Object recall(ScriptContext context, String key, boolean saved) {
        if (context.block() != null) {
            return blocks.recall(context, key, saved);
        }
        StoryNpcEntity npc = npc(context);
        if (npc == null) {
            return null;
        }
        if (!saved) {
            return npc.getScriptMemory().get(key);
        }
        return ScriptMemory.read(npc.getPersistentData().getCompoundOrEmpty(DATA_KEY), key);
    }

    @Override
    public boolean rememberAbout(@Nullable UUID player, String key, @Nullable Object value) {
        MinecraftServer running = server.get();
        return running != null && ScriptMemory.of(running).remember(player, key, value);
    }

    @Override
    @Nullable
    public Object recallAbout(@Nullable UUID player, String key) {
        MinecraftServer running = server.get();
        return running == null ? null : ScriptMemory.of(running).recall(player, key);
    }

    @Override
    public boolean setHealth(ScriptContext context, float health) {
        StoryNpcEntity npc = npc(context);
        if (npc == null || !npc.isAlive()) return false;
        if (health > 0) npc.setHealth(health);
        else if (npc.level() instanceof ServerLevel level) npc.kill(level);
        return true;
    }

    @Override
    @Nullable
    public String name(ScriptContext context) {
        StoryNpcEntity npc = npc(context);
        return npc == null ? null : npc.getName().getString();
    }

    // ---- animations ----

    @Override
    public boolean animate(ScriptContext context, String animation, int ticks) {
        StoryNpcEntity npc = npc(context);
        return npc != null && npc.isAlive() && animate(npc, animation, ticks);
    }

    /**
     * Plays an animation of this world or one that comes with the mod.
     * @param animation its id; {@code wave} is short for {@code storynpcs:wave}
     * @param ticks     how long, or 0 to play it as it was made
     * @return whether there is an animation with that name
     */
    public static boolean animate(StoryNpcEntity npc, String animation, int ticks) {
        try {
            return npc.playAnimation(NamespacedId.of(animation.contains(":") ? animation : "storynpcs:" + animation),
                    ticks);
        } catch (IllegalArgumentException notAnId) {
            return false;
        }
    }

    @Override
    public boolean stopAnimation(ScriptContext context) {
        StoryNpcEntity npc = npc(context);
        if (npc == null) {
            return false;
        }
        npc.stopEmote();
        npc.stopAnimation();
        return true;
    }

    // ---- commands ----

    @Override
    public ScriptHostApi.CommandResult runCommand(ScriptContext context, String command) {
        MinecraftServer running = server.get();
        if (running == null) {
            return new ScriptHostApi.CommandResult(0, "", false);
        }
        if (context.block() != null) {
            return scheduler.outsideBudget(() -> blocks.runCommand(running, context, command));
        }
        return scheduler.outsideBudget(
                () -> runCommand(running, npc(context), context.playerName(), command));
    }

    // ---- placed blocks ----

    @Override
    public boolean setPower(ScriptContext context, int signal) { return blocks.setPower(context, signal); }

    @Override
    public boolean setLight(ScriptContext context, int light) { return blocks.setLight(context, light); }

    @Override
    public boolean setLook(ScriptContext context, String block) { return blocks.setLook(context, block); }

    @Override
    public boolean setSolid(ScriptContext context, boolean solid) { return blocks.setSolid(context, solid); }

    @Override
    public boolean openDoor(ScriptContext context, boolean open) { return blocks.openDoor(context, open); }

    @Override
    public boolean isDoorOpen(ScriptContext context) { return blocks.isDoorOpen(context); }

    @Override
    public int receivedPower(ScriptContext context) { return blocks.receivedPower(context); }

    @Override
    public int power(ScriptContext context) { return blocks.power(context); }

    @Override
    public int light(ScriptContext context) { return blocks.light(context); }

    @Override
    public boolean isSolid(ScriptContext context) { return blocks.isSolid(context); }

    // ---- running a command ----

    public static LevelBasedPermissionSet commandPermission() {
        return OpLevel.permissions(ServerSettings.SCRIPT_COMMAND_PERMISSION.get().intValue());
    }

    /**
     * Runs a command with the rights that the server gives to scripts and waits for its result.
     * @param npc        who runs it from where it stands, or {@code null} for the server
     * @param playerName what {@code %player%} stands for, or {@code null}
     */
    public static ScriptHostApi.CommandResult runCommand(MinecraftServer running, @Nullable StoryNpcEntity npc,
                                                         @Nullable String playerName, String command) {
        return runCommand(running, answer -> npc == null
                ? running.createCommandSourceStack().withSource(answer)
                : new CommandSourceStack(answer, npc.position(), new Vec2(npc.getXRot(), npc.getYRot()),
                        (ServerLevel) npc.level(), commandPermission(), npc.getName().getString(),
                        npc.getDisplayName(), running, npc), playerName, command);
    }

    /** @param from who runs it and where, given what collects the answers */
    public static ScriptHostApi.CommandResult runCommand(MinecraftServer running,
                                                         Function<CommandSource, CommandSourceStack> from,
                                                         @Nullable String playerName, String command) {
        Answer answer = new Answer();
        CommandSourceStack source = from.apply(answer)
                .withPermission(commandPermission())
                .withCallback((success, result) -> {
                    answer.answered = true;
                    answer.value += success ? result : 0;
                });
        String line = command.startsWith("/") ? command.substring(1) : command;
        if (playerName != null) {
            // One word that a command can read, whatever the name of the player is.
            line = line.replace("%player%", playerName.replaceAll("[^a-zA-Z0-9_.+-]", ""));
        }
        // Inside another command, this one would only be queued and its result come too late.
        var outer = Commands.CURRENT_EXECUTION_CONTEXT.get();
        Commands.CURRENT_EXECUTION_CONTEXT.remove();
        try {
            running.getCommands().performPrefixedCommand(source, line);
        } finally {
            if (outer == null) {
                Commands.CURRENT_EXECUTION_CONTEXT.remove();
            } else {
                Commands.CURRENT_EXECUTION_CONTEXT.set(outer);
            }
        }
        boolean broken = false;
        if (!answer.answered) {
            var problem = Commands.getParseException(running.getCommands().getDispatcher().parse(line, source));
            broken = problem != null;
            if (broken && answer.text.isEmpty()) {
                answer.sendSystemMessage(ComponentUtils.fromMessage(problem.getRawMessage()));
            }
        }
        return new ScriptHostApi.CommandResult(answer.value, answer.text.toString(), broken);
    }

    /** Collects what a command says instead of writing it into the chat. */
    private static final class Answer implements CommandSource {
        private final StringBuilder text = new StringBuilder();
        private int value;
        private boolean answered;

        @Override
        public void sendSystemMessage(Component message) {
            if (text.length() >= ScriptHostApi.MAX_COMMAND_OUTPUT) {
                return;
            }
            if (!text.isEmpty()) {
                text.append('\n');
            }
            text.append(message.getString());
            text.setLength(Math.min(text.length(), ScriptHostApi.MAX_COMMAND_OUTPUT));
        }

        @Override
        public boolean acceptsSuccess() {
            return true;
        }

        @Override
        public boolean acceptsFailure() {
            return true;
        }

        @Override
        public boolean shouldInformAdmins() {
            return false;
        }
    }
}

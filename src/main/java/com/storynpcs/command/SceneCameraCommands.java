package com.storynpcs.command;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.creator.scene.CameraShot;
import com.storynpcs.creator.scene.SceneCamera;
import com.storynpcs.creator.scene.SceneDefinition;
import com.storynpcs.creator.scene.SceneStep;
import com.storynpcs.domain.common.NamespacedId;
import com.storynpcs.editor.form.RowBuilder;
import com.storynpcs.editor.world.DefinitionForm;
import com.storynpcs.runtime.PlayerText;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.IdentifierArgument;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.stream.Stream;

/** {@code /storynpcs scene camera <scene>}: shots are taken from where the author stands and looks. */
final class SceneCameraCommands {

    private static final String KEY = "command.storynpcs.camera.";
    private static final double PAUSE_BEFORE_NEXT = 4;
    private static final List<String> FIELDS = List.of("watchers", "radius", "seconds", "skippable", "bars", "fade");
    private static final String NONE = "none";

    private SceneCameraCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("camera").then(Commands.argument("scene_id", IdentifierArgument.id())
                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(mod(ctx).getRegistry().getAllScenes().stream()
                        .map(scene -> scene.getId().toString()), builder))
                .executes(SceneCameraCommands::list)
                .then(Commands.literal("list").executes(SceneCameraCommands::list))
                .then(Commands.literal("add").executes(ctx -> add(ctx, -1, null))
                        .then(Commands.argument("seconds", DoubleArgumentType.doubleArg(0, SceneCamera.MAX_SECONDS))
                                .executes(ctx -> add(ctx, DoubleArgumentType.getDouble(ctx, "seconds"), null))
                                .then(Commands.argument("move", StringArgumentType.word()).suggests((ctx, builder) ->
                                                SharedSuggestionProvider.suggest(names(CameraShot.Move.values()), builder))
                                        .executes(ctx -> add(ctx, DoubleArgumentType.getDouble(ctx, "seconds"),
                                                StringArgumentType.getString(ctx, "move"))))))
                .then(Commands.literal("shot").then(Commands.argument("number", IntegerArgumentType.integer(1, SceneCamera.MAX_SHOTS))
                        .then(Commands.literal("here").executes(SceneCameraCommands::here))
                        .then(Commands.literal("go").executes(SceneCameraCommands::go))
                        .then(Commands.literal("remove").executes(SceneCameraCommands::remove))
                        .then(Commands.literal("at").then(Commands.argument("seconds", DoubleArgumentType.doubleArg(0, SceneCamera.MAX_SECONDS))
                                .executes(ctx -> shot(ctx, "at", DoubleArgumentType.getDouble(ctx, "seconds")))))
                        .then(word("move", (ctx, builder) -> SharedSuggestionProvider.suggest(names(CameraShot.Move.values()), builder)))
                        .then(word("look", (ctx, builder) -> SharedSuggestionProvider.suggest(Stream.concat(Stream.of(NONE, SceneStep.PLAYER),
                                mod(ctx).getRegistry().getAllNpcs().stream().map(npc -> npc.getId().toString())), builder)))
                        .then(word("text", (ctx, builder) -> SharedSuggestionProvider.suggest(List.of(NONE), builder)))))
                .then(Commands.literal("set").then(Commands.argument("field", StringArgumentType.word())
                        .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(FIELDS, builder))
                        .then(Commands.argument("value", StringArgumentType.greedyString()).executes(SceneCameraCommands::set))))
                .then(Commands.literal("clear").executes(SceneCameraCommands::clear))
                .then(Commands.literal("test").executes(SceneCameraCommands::test)));
    }

    /** {@code /storynpcs scene skip}: gives players their own eyes back. */
    static LiteralArgumentBuilder<CommandSourceStack> skip() {
        return Commands.literal("skip").then(Commands.argument("players", EntityArgument.players()).executes(ctx -> {
            var players = EntityArgument.getPlayers(ctx, "players").stream()
                    .filter(mod(ctx).getSceneRuntime().cutscenes()::isWatching).toList();
            if (players.isEmpty()) return fail(ctx, "nobody_watches");
            players.forEach(mod(ctx).getSceneRuntime().cutscenes()::release);
            done(ctx, "released", players.size());
            return players.size();
        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> word(String what,
            com.mojang.brigadier.suggestion.SuggestionProvider<CommandSourceStack> suggestions) {
        return Commands.literal(what).then(Commands.argument("value", StringArgumentType.greedyString()).suggests(suggestions)
                .executes(ctx -> shot(ctx, what, StringArgumentType.getString(ctx, "value").trim())));
    }

    // ---- helpers ----

    private static StoryNpcs mod(CommandContext<CommandSourceStack> ctx) { return StoryNpcsAccess.require(ctx.getSource().getLevel()); }

    private static int fail(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendFailure(PlayerText.of(KEY + key, args));
        return 0;
    }

    private static int done(CommandContext<CommandSourceStack> ctx, String key, Object... args) {
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + key, args), true);
        return 1;
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(value -> value.name().toLowerCase(Locale.ROOT)).toList();
    }

    private static SceneDefinition find(CommandContext<CommandSourceStack> ctx) {
        NamespacedId id = NamespacedId.of(IdentifierArgument.getId(ctx, "scene_id").toString());
        SceneDefinition scene = mod(ctx).getRegistry().getScene(id).orElse(null);
        if (scene == null) fail(ctx, "unknown", id.toString());
        return scene;
    }

    private static String number(double value) { return RowBuilder.plain(value); }

    /** Changes a copy, so that a refused change leaves the scene as it was. */
    private static boolean change(CommandContext<CommandSourceStack> ctx, SceneDefinition scene, Consumer<SceneCamera> change) {
        SceneDefinition copy = DefinitionForm.read(SceneDefinition.class, DefinitionForm.write(scene)).orElseThrow();
        copy.setId(scene.getId());
        // Without shots the settings are not in the file, but they still count while the scene is changed.
        copy.setCamera(new SceneCamera(scene.getCamera()));
        try {
            change.accept(copy.getCamera());
        } catch (IllegalArgumentException e) {
            return fail(ctx, "not_saved", String.valueOf(e.getMessage())) > 0;
        }
        var service = mod(ctx).getApplicationService();
        var result = service.saveScene(StoryNpcsCommands.commandMutationRequest(ctx, service, "scene", "replace", scene.getId()), copy);
        return result.applied() || fail(ctx, "not_saved", result.formatReport(5)) > 0;
    }

    /** From 0; -1 after the reason was said. */
    private static int shotNumber(CommandContext<CommandSourceStack> ctx, SceneDefinition scene) {
        int number = IntegerArgumentType.getInteger(ctx, "number"), all = scene.getCamera().getShots().size();
        if (number <= all) return number - 1;
        fail(ctx, "unknown_shot", number, all);
        return -1;
    }

    private static CameraShot view(CameraShot shot, ServerPlayer player) {
        return shot.from(rounded(player.getX()), rounded(player.getEyeY()), rounded(player.getZ()),
                (float) rounded(net.minecraft.util.Mth.wrapDegrees(player.getYRot())), (float) rounded(player.getXRot()));
    }

    private static double rounded(double value) { return Math.round(value * 100) / 100.0; }

    // ---- commands ----

    private static int list(CommandContext<CommandSourceStack> ctx) {
        SceneDefinition scene = find(ctx);
        if (scene == null) return 0;
        SceneCamera camera = scene.getCamera();
        if (!camera.isUsed()) return fail(ctx, "none", scene.getId().toString());
        ctx.getSource().sendSuccess(() -> PlayerText.of(KEY + "about", scene.getId().toString(), number(camera.length()),
                camera.getWatchers().name().toLowerCase(Locale.ROOT), camera.getRadius()), false);
        int at = 0;
        for (CameraShot shot : camera.getShots()) {
            String line = " " + ++at + ".  " + number(shot.atSeconds()) + " s  " + shot.move().name().toLowerCase(Locale.ROOT) + "  "
                    + number(shot.x()) + " " + number(shot.y()) + " " + number(shot.z()) + "  "
                    + (shot.lookAt().isEmpty() ? number(shot.yaw()) + " " + number(shot.pitch()) : shot.lookAt())
                    + (shot.text().isEmpty() ? "" : "  \"" + shot.text() + '"');
            ctx.getSource().sendSuccess(() -> net.minecraft.network.chat.Component.literal(line), false);
        }
        return at;
    }

    private static int add(CommandContext<CommandSourceStack> ctx, double seconds, String move) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        SceneDefinition scene = find(ctx);
        if (scene == null) return 0;
        List<CameraShot> shots = new ArrayList<>(scene.getCamera().getShots());
        double at = seconds >= 0 ? seconds : shots.isEmpty() ? 0
                : Math.min(SceneCamera.MAX_SECONDS, shots.getLast().atSeconds() + PAUSE_BEFORE_NEXT);
        boolean saved = change(ctx, scene, camera -> {
            CameraShot.Move how = move != null ? CameraShot.Move.fromString(move)
                    : shots.isEmpty() ? CameraShot.Move.CUT : CameraShot.Move.SMOOTH;
            shots.add(view(new CameraShot(at, 0, 0, 0, 0, 0, "", how, ""), player));
            camera.setShots(shots);
        });
        return saved ? done(ctx, "added", shots.size(), number(at)) : 0;
    }

    private static int here(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        return replace(ctx, shot -> view(shot, player));
    }

    private static int shot(CommandContext<CommandSourceStack> ctx, String what, Object value) {
        return replace(ctx, shot -> {
            String word = NONE.equals(value) ? "" : String.valueOf(value);
            return switch (what) {
                case "at" -> shot.at((Double) value);
                case "move" -> shot.moving(CameraShot.Move.fromString(word));
                case "look" -> shot.lookingAt(word);
                default -> shot.saying(word);
            };
        });
    }

    private static int replace(CommandContext<CommandSourceStack> ctx, java.util.function.UnaryOperator<CameraShot> change) {
        SceneDefinition scene = find(ctx);
        int at = scene == null ? -1 : shotNumber(ctx, scene);
        if (at < 0) return 0;
        boolean saved = change(ctx, scene, camera -> {
            List<CameraShot> shots = new ArrayList<>(camera.getShots());
            shots.set(at, change.apply(shots.get(at)));
            camera.setShots(shots);
        });
        return saved ? done(ctx, "changed_shot", at + 1) : 0;
    }

    private static int remove(CommandContext<CommandSourceStack> ctx) {
        SceneDefinition scene = find(ctx);
        int at = scene == null ? -1 : shotNumber(ctx, scene);
        if (at < 0) return 0;
        boolean saved = change(ctx, scene, camera -> {
            List<CameraShot> shots = new ArrayList<>(camera.getShots());
            shots.remove(at);
            camera.setShots(shots);
        });
        return saved ? done(ctx, "removed", at + 1) : 0;
    }

    /** Stands the author where the camera is, looking the same way. */
    private static int go(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        SceneDefinition scene = find(ctx);
        int at = scene == null ? -1 : shotNumber(ctx, scene);
        if (at < 0) return 0;
        CameraShot shot = scene.getCamera().getShots().get(at);
        if (player.getAbilities().mayfly) {
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
        }
        player.teleportTo(player.level(), shot.x(), shot.y() - player.getEyeHeight(), shot.z(), Set.of(), shot.yaw(), shot.pitch(), true);
        return done(ctx, "arrived", at + 1);
    }

    private static int set(CommandContext<CommandSourceStack> ctx) {
        SceneDefinition scene = find(ctx);
        if (scene == null) return 0;
        String field = StringArgumentType.getString(ctx, "field"), value = StringArgumentType.getString(ctx, "value").trim();
        if (!FIELDS.contains(field)) return fail(ctx, "no_such_field", field, String.join(", ", FIELDS));
        if (!scene.getCamera().isUsed()) return fail(ctx, "none", scene.getId().toString());
        boolean saved = change(ctx, scene, camera -> {
            switch (field) {
                case "watchers" -> camera.setWatchers(SceneCamera.Watchers.fromString(value));
                case "radius" -> camera.setRadius(Integer.parseInt(value));
                case "seconds" -> camera.setSeconds(Double.parseDouble(value));
                case "skippable" -> camera.setSkippable(isTrue(value));
                case "bars" -> camera.setBars(isTrue(value));
                default -> camera.setFade(isTrue(value));
            }
        });
        return saved ? done(ctx, "changed", field, value) : 0;
    }

    private static boolean isTrue(String value) {
        if (!value.equals("true") && !value.equals("false")) throw new IllegalArgumentException("true or false, not " + value);
        return value.equals("true");
    }

    private static int clear(CommandContext<CommandSourceStack> ctx) {
        SceneDefinition scene = find(ctx);
        if (scene == null) return 0;
        return change(ctx, scene, camera -> camera.setShots(List.of())) ? done(ctx, "cleared", scene.getId().toString()) : 0;
    }

    private static int test(CommandContext<CommandSourceStack> ctx) throws CommandSyntaxException {
        ServerPlayer player = ctx.getSource().getPlayerOrException();
        SceneDefinition scene = find(ctx);
        if (scene == null) return 0;
        if (!scene.getCamera().isUsed()) return fail(ctx, "none", scene.getId().toString());
        mod(ctx).getSceneRuntime().testCamera(scene, player);
        return mod(ctx).getSceneRuntime().cutscenes().isWatching(player) ? 1 : fail(ctx, "off");
    }
}

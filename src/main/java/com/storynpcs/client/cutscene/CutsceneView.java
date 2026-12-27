package com.storynpcs.client.cutscene;

import com.mojang.blaze3d.platform.InputConstants;
import com.storynpcs.StoryNpcs;
import com.storynpcs.client.StoryNpcsClientConfig;
import com.storynpcs.client.gui.DialogueScreen;
import com.storynpcs.client.hud.FadeLayer;
import com.storynpcs.creator.scene.CameraPath;
import com.storynpcs.creator.scene.CameraShot;
import com.storynpcs.network.ClientboundCutsceneLinePayload;
import com.storynpcs.network.ClientboundCutscenePayload;
import com.storynpcs.network.ClientboundFadePayload;
import com.storynpcs.network.ServerboundSkipCutscenePayload;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderBlockScreenEffectEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.minecraft.util.TriState;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/** The scene that this player sees through its camera. */
public final class CutsceneView {

    private static final float TICKS_PER_SECOND = 20;
    private static final int TICKS_TO_BLACK = 8;
    private static final ClientboundFadePayload BEGINNING = new ClientboundFadePayload(0, 5, 14);
    private static final ClientboundFadePayload ENDING = new ClientboundFadePayload(TICKS_TO_BLACK, 4, 14);
    private static final ClientboundFadePayload CUT_SHORT = new ClientboundFadePayload(0, 4, 12);
    /** How long the key is held, so that nobody skips a scene by accident. */
    static final int TICKS_TO_SKIP = 16;
    private static final int TICKS_HINT = 100;
    /** Blocks around a body in which the camera would see nothing but that body. */
    private static final double IN_THE_WAY = 0.3;

    /** What stays on the screen: the pictures of the scene are not covered by hearts and hotbars. */
    private static final Set<Identifier> LAYERS = Set.of(VanillaGuiLayers.TITLE, 
            VanillaGuiLayers.SUBTITLE_OVERLAY, Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "fade"),
            Identifier.fromNamespaceAndPath(StoryNpcs.MOD_ID, "cutscene"));

    private static final AtomicReference<CutsceneView> PLAYING = new AtomicReference<>();

    private final ClientboundCutscenePayload scene;
    private final CameraPath path;
    private final ClientLevel level;
    private final LocalPlayer player;
    private final Eye eye;
    private final CameraType typeBefore;
    private int ticks;
    private int held;
    private int hint = TICKS_HINT;
    private boolean isEnding;
    /** The conversation that goes on after the scene. */
    @Nullable private DialogueScreen talk;
    @Nullable private ClientboundCutsceneLinePayload line;
    private int lineUntil;
    private Vec3 told;
    private boolean toldOnGround;

    /**
     * What the game looks out of. It is only here, not on the server, and has the eye height of the player,
     * because the game would slide from one height to another otherwise.
     */
    private static final class Eye extends Marker {
        private final float height;

        Eye(ClientLevel level, float height) {
            super(EntityType.MARKER, level);
            this.height = height;
            refreshDimensions();
        }

        @Override
        public EntityDimensions getDimensions(Pose pose) { return EntityDimensions.fixed(0, 0).withEyeHeight(height); }

        void look(CameraPath.Pose pose) {
            setPos(pose.x(), pose.y() - height, pose.z());
            setYRot(pose.yaw());
            setXRot(pose.pitch());
            setOldPosAndRot();
        }
    }

    private CutsceneView(ClientboundCutscenePayload scene, Minecraft mc, CameraType typeBefore) {
        this.scene = scene;
        this.path = new CameraPath(scene.shots());
        this.level = mc.level;
        this.player = mc.player;
        this.eye = new Eye(mc.level, mc.player.getEyeHeight());
        this.typeBefore = typeBefore;
        this.ticks = scene.passed();
        this.told = player.position();
        // The game asks no keys while it looks out of something else, and would let whoever was running run on.
        player.xxa = 0;
        player.zza = 0;
        player.setJumping(false);
    }

    public static void register(IEventBus bus) {
        bus.addListener((ClientTickEvent.Post event) -> {
            CutsceneView view = PLAYING.get();
            if (view != null) view.tick(Minecraft.getInstance());
        });
        bus.addListener((RenderFrameEvent.Pre event) -> {
            CutsceneView view = PLAYING.get();
            if (view != null) view.place(event.getPartialTick().getGameTimeDeltaPartialTick(true));
        });
        // Who speaks is read below the picture; signs above the heads would only cover it.
        bus.addListener((RenderNameTagEvent.CanRender event) -> { if (isPlaying()) event.setCanRender(TriState.FALSE); });
        // A shot from where its author stood would otherwise show the inside of their own head.
        bus.addListener((RenderLivingEvent.Pre<?, ?, ?> event) -> {
            CutsceneView view = PLAYING.get();
            if (view != null && body(event.getRenderState()).inflate(IN_THE_WAY).contains(view.eye.getEyePosition())) event.setCanceled(true);
        });
        bus.addListener((RenderHandEvent event) -> { if (isPlaying()) event.setCanceled(true); });
        // The fire, the water and the block in front of the eyes of the player, who is somewhere else.
        bus.addListener((RenderBlockScreenEffectEvent event) -> { if (isPlaying()) event.setCanceled(true); });
        bus.addListener((RenderGuiLayerEvent.Pre event) -> {
            if (isPlaying() && !LAYERS.contains(event.getName())) event.setCanceled(true);
        });
    }

    private static AABB body(EntityRenderState state) {
        return AABB.ofSize(new Vec3(state.x, state.y + state.boundingBoxHeight / 2, state.z),
                state.boundingBoxWidth, state.boundingBoxHeight, state.boundingBoxWidth);
    }

    public static boolean isPlaying() { return PLAYING.get() != null; }

    static @Nullable CutsceneView playing() { return PLAYING.get(); }

    // ---- beginning and end ----

    public static void receive(ClientboundCutscenePayload scene) {
        Minecraft mc = Minecraft.getInstance();
        CutsceneView before = PLAYING.get();
        if (scene.shots().isEmpty()) {
            if (before != null) before.stop(mc, before.isEnding ? null : before.scene.fade() ? CUT_SHORT : null);
            return;
        }
        if (mc.level == null || mc.player == null) return;
        if (!StoryNpcsClientConfig.PLAY_CUTSCENES.get()) {
            ClientPacketDistributor.sendToServer(new ServerboundSkipCutscenePayload(true));
            return;
        }
        CutsceneView view = new CutsceneView(scene, mc, before == null ? mc.options.getCameraType() : before.typeBefore);
        PLAYING.set(view);
        if (before != null) view.talk = before.talk;
        view.takeTheScreen(mc);
        if (scene.fade()) FadeLayer.start(BEGINNING);
        view.place(0);
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.setCameraEntity(view.eye);
    }

    public static void receive(ClientboundCutsceneLinePayload said) {
        CutsceneView view = PLAYING.get();
        if (view == null) return;
        view.line = said;
        view.lineUntil = view.ticks + 40 + said.text().length() * 3 / 2;
    }

    /**
     * What an NPC says now is not a window over the picture: it waits for the end of the scene.
     *
     * @return false when nothing plays
     */
    public static boolean keepForLater(DialogueScreen talk) {
        CutsceneView view = PLAYING.get();
        if (view == null) return false;
        view.talk = talk;
        view.takeTheScreen(Minecraft.getInstance());
        return true;
    }

    /** The conversation is over, so it does not go on after the scene either. */
    public static void forgetTalk() {
        CutsceneView view = PLAYING.get();
        if (view != null) view.talk = null;
    }

    /** Chests and conversations make room. Whoever writes in the chat or in an editor finishes that first. */
    private void takeTheScreen(Minecraft mc) {
        if (mc.screen instanceof DialogueScreen open) {
            if (talk == null) talk = open;
            mc.setScreen(new CutsceneScreen());
        } else if (mc.screen instanceof AbstractContainerScreen<?>) {
            player.closeContainer();
        }
    }

    /** The world of the scene is gone; the game looks after its camera itself. */
    public static void clear() {
        CutsceneView view = PLAYING.getAndSet(null);
        if (view != null) Minecraft.getInstance().options.setCameraType(view.typeBefore);
    }

    private void stop(Minecraft mc, @Nullable ClientboundFadePayload fade) {
        if (!PLAYING.compareAndSet(this, null)) return;
        if (fade != null) FadeLayer.start(fade);
        mc.options.setCameraType(typeBefore);
        if (mc.player != null) mc.setCameraEntity(mc.player);
        boolean goesOn = talk != null && mc.level == level && mc.player == player && player.isAlive();
        if (goesOn || mc.screen instanceof CutsceneScreen) mc.setScreen(goesOn ? talk : null);
    }

    // ---- while it plays ----

    private void tick(Minecraft mc) {
        if (mc.level != level || mc.player != player || !player.isAlive()) {
            stop(mc, null);
            return;
        }
        if (mc.isPaused()) return;
        tellPlace();
        // Something else, such as the death of an entity it looked at, may have taken the camera away.
        if (mc.getCameraEntity() != eye) mc.setCameraEntity(eye);
        if (mc.options.getCameraType() != CameraType.FIRST_PERSON) mc.options.setCameraType(CameraType.FIRST_PERSON);
        if (mc.screen == null) mc.setScreen(new CutsceneScreen());
        ticks++;
        if (hint > 0) hint--;
        if (scene.fade() && !isEnding && ticks >= scene.length() - TICKS_TO_BLACK) {
            isEnding = true;
            FadeLayer.start(ENDING);
        }
        if (ticks >= scene.length()) {
            stop(mc, null);
            return;
        }
        held = scene.skippable() && mc.screen instanceof CutsceneScreen && isDown(mc, skipKey(mc)) ? held + 1 : 0;
        if (held > 0) hint = TICKS_HINT;
        if (held == TICKS_TO_SKIP) ClientPacketDistributor.sendToServer(new ServerboundSkipCutscenePayload(false));
    }

    /**
     * The game tells the server where the player is only while it looks out of their eyes. Without this, somebody
     * who was in the middle of a jump would hang in the air for everybody else until the end, and a server that
     * does not allow flying would throw them out after four seconds.
     */
    private void tellPlace() {
        if (player.isPassenger() || player.position().equals(told) && player.onGround() == toldOnGround) return;
        told = player.position();
        toldOnGround = player.onGround();
        player.connection.send(new ServerboundMovePlayerPacket.Pos(told, toldOnGround, player.horizontalCollision));
    }

    private void place(float partialTick) {
        eye.look(path.at(seconds(partialTick), who -> eyes(who, partialTick)));
    }

    private double seconds(float partialTick) { return (ticks + partialTick) / TICKS_PER_SECOND; }

    private @Nullable CameraPath.Point eyes(String who, float partialTick) {
        List<CameraShot> shots = scene.shots();
        for (int i = 0; i < shots.size(); i++) {
            if (!shots.get(i).lookAt().equals(who)) continue;
            Entity entity = level.getEntity(scene.targets().get(i));
            if (entity == null) return null;
            Vec3 eyes = entity.getEyePosition(partialTick);
            return new CameraPath.Point(eyes.x, eyes.y, eyes.z);
        }
        return null;
    }

    // ---- keys ----

    /** The key for jumping, unless that is a button of the mouse. */
    static InputConstants.Key skipKey(Minecraft mc) {
        KeyMapping jump = mc.options.keyJump;
        return jump.getKey().getType() == InputConstants.Type.KEYSYM && !jump.isUnbound() ? jump.getKey() : jump.getDefaultKey();
    }

    private static boolean isDown(Minecraft mc, InputConstants.Key key) {
        return mc.isWindowActive() && InputConstants.isKeyDown(mc.getWindow(), key.getValue());
    }

    /** Somebody who presses keys wants to know how it goes on. */
    void showHint() { hint = TICKS_HINT; }

    // ---- for the layer ----

    boolean hasBars() { return scene.bars(); }

    boolean showsHint() { return scene.skippable() && hint > 0; }

    float skipped() { return Math.min(1, held / (float) TICKS_TO_SKIP); }

    /** Who speaks; empty for the text of the scene itself. */
    String speaker() { return isLineShown() ? line.name() : ""; }

    String text() { return isLineShown() ? line.text() : path.textAt(seconds(0)); }

    private boolean isLineShown() { return line != null && ticks < lineUntil; }
}

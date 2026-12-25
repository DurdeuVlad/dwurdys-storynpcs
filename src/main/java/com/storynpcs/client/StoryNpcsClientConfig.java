package com.storynpcs.client;

import net.minecraftforge.common.ForgeConfigSpec;

/** Per-player display settings ({@code config/storynpcs-client.toml}, also in the Mods screen). */
public final class StoryNpcsClientConfig {

    public enum Side { LEFT, RIGHT }

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue SHOW_TRACKER;
    public static final ForgeConfigSpec.EnumValue<Side> TRACKER_SIDE;
    public static final ForgeConfigSpec.DoubleValue TRACKER_HEIGHT;
    public static final ForgeConfigSpec.IntValue TRACKER_MAX_QUESTS;
    public static final ForgeConfigSpec.DoubleValue TRACKER_SCALE;
    public static final ForgeConfigSpec.BooleanValue SHOW_TOASTS;

    public static final ForgeConfigSpec.BooleanValue DOWNLOAD_SKINS;

    /** Set by the "Show" button of the NPC editor. */
    public static final ForgeConfigSpec.BooleanValue EDITOR_SHOWS_ALL;

    static {
        var b = new ForgeConfigSpec.Builder();
        b.translation("storynpcs.configuration.quests").push("quests");
        SHOW_TRACKER = b.comment("Show quests in progress on the screen.")
                .translation("storynpcs.configuration.showTracker").define("showTracker", true);
        TRACKER_SIDE = b.comment("Screen side of the quest tracker.")
                .translation("storynpcs.configuration.trackerSide").defineEnum("trackerSide", Side.RIGHT);
        TRACKER_HEIGHT = b.comment("Vertical position of the quest tracker: 0 is the top, 1 the bottom.")
                .translation("storynpcs.configuration.trackerHeight").defineInRange("trackerHeight", 0.3, 0.0, 1.0);
        TRACKER_SCALE = b.comment("Size of the quest tracker.")
                .translation("storynpcs.configuration.trackerScale").defineInRange("trackerScale", 1.0, 0.5, 2.0);
        TRACKER_MAX_QUESTS = b.comment("How many quests the tracker shows at once.")
                .translation("storynpcs.configuration.trackerMaxQuests").defineInRange("trackerMaxQuests", 3, 1, 3);
        SHOW_TOASTS = b.comment("Show a pop-up when a quest starts or is completed.")
                .translation("storynpcs.configuration.showToasts").define("showToasts", true);
        b.pop();
        b.translation("storynpcs.configuration.npcs").push("npcs");
        DOWNLOAD_SKINS = b.comment("Download NPC skins that a server or map links from the web.",
                        "Turn off to show the default skin instead and contact no other sites.")
                .translation("storynpcs.configuration.downloadSkins").define("downloadSkins", true);
        EDITOR_SHOWS_ALL = b.comment("Show every option in the NPC editor instead of the common ones.")
                .translation("storynpcs.configuration.editorShowsAll").define("editorShowsAll", false);
        b.pop();
        SPEC = b.build();
    }

    private StoryNpcsClientConfig() {}
}

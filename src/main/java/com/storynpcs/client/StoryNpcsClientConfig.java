package com.storynpcs.client;

import net.minecraftforge.common.ForgeConfigSpec;

/** Per-player display settings ({@code config/storynpcs-client.toml}, also in the Mods screen). */
public final class StoryNpcsClientConfig {

    public enum Side { LEFT, RIGHT }

    /** Of the marks that warn of boss attacks: as the attack is made, or one color that the player sees well. */
    public enum MarkColor {
        AS_MADE(-1), RED(0xFF2A1A), ORANGE(0xFF9A1F), YELLOW(0xFFE635), BLUE(0x2F9BFF), PINK(0xFF4FC3), WHITE(0xFFFFFF);

        private final int color;

        MarkColor(int color) { this.color = color; }

        public int or(int made) { return color < 0 ? made : color; }
    }

    public static final ForgeConfigSpec SPEC;
    public static final ForgeConfigSpec.BooleanValue SHOW_TRACKER;
    public static final ForgeConfigSpec.EnumValue<Side> TRACKER_SIDE;
    public static final ForgeConfigSpec.DoubleValue TRACKER_HEIGHT;
    public static final ForgeConfigSpec.IntValue TRACKER_MAX_QUESTS;
    public static final ForgeConfigSpec.DoubleValue TRACKER_SCALE;
    public static final ForgeConfigSpec.BooleanValue SHOW_ARROWS;
    public static final ForgeConfigSpec.BooleanValue SUGGEST_QUESTS;
    public static final ForgeConfigSpec.BooleanValue SHOW_TOASTS;

    public static final ForgeConfigSpec.BooleanValue SHOW_PARTY;
    public static final ForgeConfigSpec.EnumValue<Side> PARTY_SIDE;
    public static final ForgeConfigSpec.DoubleValue PARTY_HEIGHT;
    public static final ForgeConfigSpec.DoubleValue PARTY_SCALE;

    public static final ForgeConfigSpec.EnumValue<MarkColor> WARNING_COLOR;
    public static final ForgeConfigSpec.DoubleValue WARNING_STRENGTH;

    public static final ForgeConfigSpec.BooleanValue DOWNLOAD_SKINS;

    public static final ForgeConfigSpec.BooleanValue PLAY_MUSIC;
    public static final ForgeConfigSpec.BooleanValue SHOW_REGION_NAMES;
    public static final ForgeConfigSpec.BooleanValue SHOW_TITLES;
    public static final ForgeConfigSpec.BooleanValue PLAY_CUTSCENES;

    public static final ForgeConfigSpec.BooleanValue ROLL_DICE;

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
        TRACKER_MAX_QUESTS = b.comment("The most quests that the tracker shows. The server shows 3, unless its owner changed that.")
                .translation("storynpcs.configuration.trackerMaxQuests").defineInRange("trackerMaxQuests", 10, 1, 10);
        SHOW_ARROWS = b.comment("Show an arrow and the distance to the next step of a quest.")
                .translation("storynpcs.configuration.showArrows").define("showArrows", true);
        SUGGEST_QUESTS = b.comment("Show a quest that starts nearby while you have none.")
                .translation("storynpcs.configuration.suggestQuests").define("suggestQuests", true);
        SHOW_TOASTS = b.comment("Show a pop-up when a quest starts or is completed.")
                .translation("storynpcs.configuration.showToasts").define("showToasts", true);
        b.pop();
        b.translation("storynpcs.configuration.party").push("party");
        SHOW_PARTY = b.comment("Show the other members of your party on the screen.")
                .translation("storynpcs.configuration.showParty").define("showParty", true);
        PARTY_SIDE = b.comment("Screen side of the party.")
                .translation("storynpcs.configuration.partySide").defineEnum("partySide", Side.LEFT);
        PARTY_HEIGHT = b.comment("Vertical position of the party: 0 is the top, 1 the bottom.")
                .translation("storynpcs.configuration.partyHeight").defineInRange("partyHeight", 0.3, 0.0, 1.0);
        PARTY_SCALE = b.comment("Size of the party.")
                .translation("storynpcs.configuration.partyScale").defineInRange("partyScale", 1.0, 0.5, 2.0);
        b.pop();
        b.translation("storynpcs.configuration.bosses").push("bosses");
        WARNING_COLOR = b.comment("Color of the marks on the ground that show where an attack of a boss lands.",
                        "AS_MADE is what the maker of the boss chose. Pick another one if you can't see that well.")
                .translation("storynpcs.configuration.warningColor").defineEnum("warningColor", MarkColor.AS_MADE);
        WARNING_STRENGTH = b.comment("How strong these marks are.")
                .translation("storynpcs.configuration.warningStrength").defineInRange("warningStrength", 1.0, 0.4, 2.0);
        b.pop();
        b.translation("storynpcs.configuration.npcs").push("npcs");
        DOWNLOAD_SKINS = b.comment("Download NPC skins that a server or map links from the web.",
                        "Turn off to show the default skin instead and contact no other sites.")
                .translation("storynpcs.configuration.downloadSkins").define("downloadSkins", true);
        PLAY_MUSIC = b.comment("Play the music of regions and fights in place of that of the game.")
                .translation("storynpcs.configuration.playMusic").define("playMusic", true);
        SHOW_REGION_NAMES = b.comment("Show the name of a region when you enter it.")
                .translation("storynpcs.configuration.showRegionNames").define("showRegionNames", true);
        SHOW_TITLES = b.comment("Show the titles of players above their names.")
                .translation("storynpcs.configuration.showTitles").define("showTitles", true);
        PLAY_CUTSCENES = b.comment("See scenes that have a camera as cutscenes.",
                        "Turn off if a moving camera makes you feel sick: you then see every scene with your own eyes.")
                .translation("storynpcs.configuration.playCutscenes").define("playCutscenes", true);
        ROLL_DICE = b.comment("Show the dice rolling for a skill check in a conversation. Off, you see the result at once.")
                .translation("storynpcs.configuration.rollDice").define("rollDice", true);
        EDITOR_SHOWS_ALL = b.comment("Show every option in the NPC editor instead of the common ones.")
                .translation("storynpcs.configuration.editorShowsAll").define("editorShowsAll", false);
        b.pop();
        SPEC = b.build();
    }

    private StoryNpcsClientConfig() {}
}

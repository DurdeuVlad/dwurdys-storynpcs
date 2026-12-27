package com.storynpcs.integration;

import com.storynpcs.config.ServerSettings;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Stream;

/** The mods that StoryNPCs works together with. A new one is one more constant here. */
public enum OutsideMod {
    // Lifepath, Iron's Spells and Farmer's Delight have no version for this Minecraft (looked up on 2026-12-27), so
    // nothing here talks to them. Their kinds stay known, so that content made for them is read and saved unchanged.
    // Once one exists: make its class with a lambda. A reference such as LifepathIntegration::new would load the
    // class, and with it classes of a mod that may be missing.

    /** What the game itself knows. */
    STORYNPCS("storynpcs", "StoryNPCs", "", InstalledMods.KINDS, () -> true, hook -> new InstalledMods()),
    LIFEPATH("lifepath", "Lifepath", "", LifepathKinds.ALL,
            () -> ServerSettings.LIFEPATH_ENABLED.get(), null),
    IRONS_SPELLS("irons_spellbooks", "Iron's Spells 'n Spellbooks", "", IronsSpellsKinds.ALL,
            () -> ServerSettings.IRONS_SPELLS_ENABLED.get(), null),
    FARMERS_DELIGHT("farmersdelight", "Farmer's Delight", "", FarmersDelightKinds.ALL,
            () -> ServerSettings.FARMERS_DELIGHT_ENABLED.get(), null);

    private final String modId;
    private final String title;
    private final String needs;
    private final List<OutsideKind> kinds;
    private final BooleanSupplier switchedOn;
    private final Function<Integrations, Integration> start;

    /**
     * @param needs the oldest version that works, for the message about an older one
     * @param start runs only when the mod is installed; before that nothing may touch its classes. Null while
     *              nothing here can talk to the mod
     */
    OutsideMod(String modId, String title, String needs, List<OutsideKind> kinds, BooleanSupplier switchedOn,
               Function<Integrations, Integration> start) {
        this.modId = modId;
        this.title = title;
        this.needs = needs;
        this.kinds = kinds;
        this.switchedOn = switchedOn;
        this.start = start;
    }

    public String modId() { return modId; }
    public String title() { return title; }
    public String needs() { return needs; }
    public List<OutsideKind> kinds() { return kinds; }

    /** The setting of the server; only while a world is open. */
    boolean switchedOn() { return switchedOn.getAsBoolean(); }

    /** Whether this StoryNPCs has code for the mod at all. */
    boolean canStart() { return start != null; }

    Integration start(Integrations hook) { return start.apply(hook); }

    /** Everything that StoryNPCs knows of, whether its mod is installed or not. */
    public static Stream<OutsideKind> allKinds() {
        return Arrays.stream(values()).flatMap(mod -> mod.kinds.stream());
    }

    public static Optional<OutsideKind> kind(String id) {
        String wanted = id == null ? "" : id.trim();
        return allKinds().filter(kind -> kind.id().equals(wanted)).findFirst();
    }

    public static Optional<OutsideKind> kind(String id, OutsideKind.Use use) {
        return kind(id).filter(kind -> kind.canBe(use));
    }

    static OutsideMod of(OutsideKind kind) {
        return Arrays.stream(values()).filter(mod -> mod.kinds.contains(kind)).findFirst().orElseThrow();
    }
}

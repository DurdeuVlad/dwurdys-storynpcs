package com.storynpcs;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.CapabilityToken;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.capabilities.RegisterCapabilitiesEvent;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;

/**
 * World-scoped handle to the mod. {@link #MOD_HANDLE} carries the constructed
 * {@link StoryNpcs} instance on each {@link Level}, attached while the level is
 * created and resolved by {@link StoryNpcsAccess}. It is a lookup handle only:
 * it is never saved and is owned by the level's lifecycle, so no mutable static
 * singleton is required to reach the mod instance.
 */
public final class StoryNpcsAttachments {

    /** What a level carries. */
    public record Handle(StoryNpcs mod) {}

    public static final Capability<Handle> MOD_HANDLE = CapabilityManager.get(new CapabilityToken<>() {});

    private StoryNpcsAttachments() {}

    static void register(RegisterCapabilitiesEvent event) {
        event.register(Handle.class);
    }

    static void attach(AttachCapabilitiesEvent<Level> event, StoryNpcs mod) {
        LazyOptional<Handle> handle = LazyOptional.of(() -> new Handle(mod));
        event.addCapability(new ResourceLocation(StoryNpcs.MOD_ID, "mod_handle"), new ICapabilityProvider() {
            @Override
            public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
                return MOD_HANDLE.orEmpty(capability, handle);
            }
        });
        // Never invalidated: the shutdown path still resolves the mod from its levels.
    }
}

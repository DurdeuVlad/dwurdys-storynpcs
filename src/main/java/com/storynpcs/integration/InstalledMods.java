package com.storynpcs.integration;

import com.storynpcs.editor.form.EditorCatalog;
import com.storynpcs.integration.OutsideKind.Measure;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.forgespi.language.IModInfo;

import java.util.Comparator;
import java.util.List;

/** Whether another mod is installed, so that one pack of content fits servers with and without it. */
final class InstalledMods implements Integration {

    static final OutsideKind INSTALLED = OutsideKind.condition("storynpcs:mod", Measure.YES_NO);
    static final List<OutsideKind> KINDS = List.of(INSTALLED);

    @Override
    public int measure(ServerPlayer player, OutsideKind kind, String target) {
        return ModList.get().isLoaded(target) ? 1 : 0;
    }

    @Override
    public List<EditorCatalog.Entry> choices(OutsideKind kind) {
        return ModList.get().getMods().stream()
                .map(mod -> new EditorCatalog.Entry(mod.getModId(), mod.getDisplayName()))
                .sorted(Comparator.comparing(EditorCatalog.Entry::label, String.CASE_INSENSITIVE_ORDER)).toList();
    }

    @Override
    public Component name(OutsideKind kind, String target) {
        return Component.literal(ModList.get().getModContainerById(target)
                .map(mod -> mod.getModInfo()).map(IModInfo::getDisplayName).orElse(target));
    }
}

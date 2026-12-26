package com.storynpcs.integration;

import com.storynpcs.editor.form.EditorCatalog;
import io.redspace.ironsspellbooks.api.events.SpellOnCastEvent;
import io.redspace.ironsspellbooks.api.magic.MagicData;
import io.redspace.ironsspellbooks.api.magic.SpellSelectionManager;
import io.redspace.ironsspellbooks.api.registry.SchoolRegistry;
import io.redspace.ironsspellbooks.api.registry.SpellRegistry;
import io.redspace.ironsspellbooks.api.spells.AbstractSpell;
import io.redspace.ironsspellbooks.api.spells.CastType;
import io.redspace.ironsspellbooks.api.spells.ISpellContainer;
import io.redspace.ironsspellbooks.api.spells.SchoolType;
import io.redspace.ironsspellbooks.capabilities.magic.MagicManager;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;
import java.util.stream.Stream;

/** Spells, schools and scrolls of Iron's Spells 'n Spellbooks. */
final class IronsSpellsIntegration implements Integration {

    private static final ResourceLocation SCROLL = ResourceLocation.parse("irons_spellbooks:scroll");
    private static final String TEXT = "quest.storynpcs.outside.irons_spellbooks.";

    private final Integrations hook;
    private final IronsSpellsCasting casting;

    IronsSpellsIntegration(Integrations hook) {
        this.hook = hook;
        this.casting = new IronsSpellsCasting(hook);
        NeoForge.EVENT_BUS.addListener(this::onCast);
    }

    @Override
    public int measure(ServerPlayer player, OutsideKind kind, String target) {
        AbstractSpell spell = spell(target);
        if (spell == null) return 0;
        if (kind == IronsSpellsKinds.LEARNED) return spell.isLearned(player) ? 1 : 0;
        var carried = new SpellSelectionManager(player);
        int level = 0;
        for (int i = 0; i < carried.getSpellCount(); i++) {
            var one = carried.getSpellData(i);
            if (one.getSpell() == spell) level = Math.max(level, one.getLevel());
        }
        return level;
    }

    @Override
    public List<EditorCatalog.Entry> choices(OutsideKind kind) {
        if (kind == IronsSpellsKinds.LEARNED || kind == IronsSpellsKinds.LEARN) {
            return spells(AbstractSpell::requiresLearning).toList();
        }
        if (kind == IronsSpellsKinds.NPC_SPELL) return spells(IronsSpellsCasting::suitsNpcs).toList();
        if (kind != IronsSpellsKinds.CAST) return spells(spell -> true).toList();
        List<EditorCatalog.Entry> all = new ArrayList<>();
        all.add(entry(IronsSpellsKinds.ANY, name(kind, IronsSpellsKinds.ANY)));
        SchoolRegistry.REGISTRY.keySet().stream().map(id -> "#" + id).map(id -> entry(id, name(kind, id)))
                .sorted(Comparator.comparing(EditorCatalog.Entry::label)).forEach(all::add);
        spells(spell -> true).forEach(all::add);
        return all;
    }

    private static Stream<EditorCatalog.Entry> spells(Predicate<AbstractSpell> which) {
        return SpellRegistry.getEnabledSpells().stream().filter(spell -> spell != SpellRegistry.none()).filter(which)
                .map(spell -> entry(spell.getSpellId(), Component.translatable(TEXT + "spell", nameOf(spell),
                        spell.getSchoolType().getDisplayName(), spell.getMaxLevel())))
                .sorted(Comparator.comparing(EditorCatalog.Entry::label));
    }

    private static EditorCatalog.Entry entry(String id, Component name) {
        return new EditorCatalog.Entry(id, name.getString());
    }

    @Override
    public Component name(OutsideKind kind, String target) {
        if (target.equals(IronsSpellsKinds.ANY)) return Component.translatable(TEXT + "any");
        if (target.startsWith("#")) {
            ResourceLocation id = ResourceLocation.tryParse(target.substring(1));
            SchoolType school = id == null ? null : SchoolRegistry.REGISTRY.get(id);
            return school == null ? Component.literal(target)
                    : Component.translatable(TEXT + "school", school.getDisplayName());
        }
        AbstractSpell spell = spell(target);
        return spell == null ? Component.literal(target) : nameOf(spell);
    }

    @Override
    public boolean canGive(ServerPlayer player, OutsideKind kind, String target, int amount) {
        AbstractSpell spell = spell(target);
        return spell != null && (kind != IronsSpellsKinds.LEARN || !spell.isLearned(player));
    }

    @Override
    public void give(ServerPlayer player, OutsideKind kind, String target, int amount) {
        AbstractSpell spell = spell(target);
        if (spell == null) return;
        if (kind == IronsSpellsKinds.LEARN) {
            MagicData.getPlayerMagicData(player).getSyncedData().learnSpell(spell);
            return;
        }
        ItemStack scroll = new ItemStack(BuiltInRegistries.ITEM.get(SCROLL));
        ISpellContainer.createScrollContainer(spell, Math.min(amount, spell.getMaxLevel()), scroll);
        ItemHandlerHelper.giveItemToPlayer(player, scroll);
    }

    @Override
    public Spells spells() { return casting; }

    /** Once per spell: a beam casts again and again while it lasts, and some spells can be repeated for free. */
    private void onCast(SpellOnCastEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        MagicData magic = MagicData.getPlayerMagicData(player);
        if (magic.getPlayerRecasts().hasRecastForSpell(event.getSpellId())) return;
        if (magic.getCastType() == CastType.CONTINUOUS
                && magic.getCastDurationRemaining() <= magic.getCastDuration() - MagicManager.CONTINUOUS_CAST_TICK_INTERVAL) {
            return;
        }
        String school = "#" + event.getSchoolType().getId();
        hook.count(player, IronsSpellsKinds.CAST, target -> target.equals(IronsSpellsKinds.ANY)
                || target.equals(event.getSpellId()) || target.equals(school), 1);
    }

    private static Component nameOf(AbstractSpell spell) { return Component.translatable(spell.getComponentId()); }

    /** Null for a spell that is not there or that the server turned off. */
    static AbstractSpell spell(String id) {
        ResourceLocation key = ResourceLocation.tryParse(id);
        AbstractSpell spell = key == null ? SpellRegistry.none() : SpellRegistry.getSpell(key);
        return spell == SpellRegistry.none() || !spell.isEnabled() ? null : spell;
    }
}

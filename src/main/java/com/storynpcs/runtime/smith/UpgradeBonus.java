package com.storynpcs.runtime.smith;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.item.GearUpgrade;
import com.storynpcs.network.ClientboundUpgradeRulesPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/** Makes upgraded items as strong as {@link UpgradeRules} say, on the server and in the texts of the client. */
public final class UpgradeBonus {

    /**
     * Client side: rules that were changed since this player joined. The game sends the settings
     * themselves only to those who join.
     */
    @Nullable
    private volatile UpgradeRules changed;

    public void register(IEventBus bus) {
        bus.addListener(this::onModifiers);
        bus.addListener(this::onHit);
        bus.addListener(this::onBreakSpeed);
    }

    public UpgradeRules rules() {
        UpgradeRules newer = changed;
        if (newer != null) return newer;
        return ServerSettings.isLoaded() ? UpgradeRules.ofSettings() : UpgradeRules.NONE;
    }

    /** Client side. @param rules null when joining a world, where the settings are fresh */
    public void received(@Nullable UpgradeRules rules) { changed = rules; }

    /** Tells everybody who is online, and what they wear follows at once. */
    public void onSettingsChanged(MinecraftServer server) {
        var payload = new ClientboundUpgradeRulesPayload(rules());
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.connection.hasChannel(payload)) PacketDistributor.sendToPlayer(player, payload);
            wearAgain(player);
        }
    }

    /** The game applies the numbers of an item only when it is put on. */
    private static void wearAgain(ServerPlayer player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = player.getItemBySlot(slot);
            if (GearUpgrade.of(stack).level() == 0) continue;
            stack.forEachModifier(slot, (attribute, modifier) -> {
                var numbers = player.getAttribute(attribute);
                if (numbers != null && numbers.hasModifier(modifier.id())) {
                    numbers.removeModifier(modifier.id());
                    numbers.addTransientModifier(modifier);
                }
            });
        }
    }

    private void onModifiers(ItemAttributeModifierEvent event) {
        if (GearUpgrade.of(event.getItemStack()).level() == 0) return;
        UpgradeRules rules = rules();
        double factor = rules.factor(event.getItemStack());
        event.getDefaultModifiers().modifiers().stream().filter(rules::raises).forEach(entry -> {
            AttributeModifier plain = entry.modifier();
            event.replaceModifier(entry.attribute(),
                    new AttributeModifier(plain.id(), plain.amount() * factor, plain.operation()), entry.slot());
        });
    }

    /** Arrows and thrown tridents know the weapon they came from. */
    private void onHit(LivingIncomingDamageEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof Projectile shot)) return;
        ItemStack weapon = shot.getWeaponItem();
        if (weapon != null && GearUpgrade.of(weapon).level() > 0 && rules().raisesShots(weapon)) {
            event.setAmount((float) (event.getAmount() * rules().factor(weapon)));
        }
    }

    private void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        ItemStack tool = event.getEntity().getMainHandItem();
        if (GearUpgrade.of(tool).level() > 0 && rules().raisesMining(tool) && tool.getDestroySpeed(event.getState()) > 1) {
            event.setNewSpeed((float) (event.getNewSpeed() * rules().factor(tool)));
        }
    }
}

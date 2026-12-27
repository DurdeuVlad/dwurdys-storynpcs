package com.storynpcs.runtime.smith;

import com.storynpcs.config.ServerSettings;
import com.storynpcs.item.GearUpgrade;
import com.storynpcs.network.ClientboundUpgradeRulesPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import com.storynpcs.compat.net.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.stream.Stream;

/** Makes upgraded items as strong as {@link UpgradeRules} say, on the server and in the texts of the client. */
public final class UpgradeBonus {

    /** On an arrow or a thrown trident: the level of the weapon it came from. */
    private static final String SHOT_LEVEL = "storynpcs_shot_level";

    /**
     * Client side: rules that were changed since this player joined. The game sends the settings
     * themselves only to those who join.
     */
    @Nullable
    private volatile UpgradeRules changed;

    public void register(IEventBus bus) {
        bus.addListener(this::onModifiers);
        bus.addListener(this::onShot);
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
            if (PacketDistributor.canReceive(player)) PacketDistributor.sendToPlayer(player, payload);
            wearAgain(player);
        }
    }

    /** The game applies the numbers of an item only when it is put on. */
    private static void wearAgain(ServerPlayer player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = player.getItemBySlot(slot);
            if (GearUpgrade.of(stack).level() == 0) continue;
            stack.getAttributeModifiers(slot).forEach((attribute, modifier) -> {
                var numbers = player.getAttribute(attribute);
                if (numbers != null && numbers.getModifier(modifier.getId()) != null) {
                    numbers.removeModifier(modifier.getId());
                    numbers.addTransientModifier(modifier);
                }
            });
        }
    }

    private void onModifiers(ItemAttributeModifierEvent event) {
        if (GearUpgrade.of(event.getItemStack()).level() == 0) return;
        UpgradeRules rules = rules();
        double factor = rules.factor(event.getItemStack());
        for (var entry : List.copyOf(event.getModifiers().entries())) {
            AttributeModifier plain = entry.getValue();
            if (!rules.raises(entry.getKey(), plain)) continue;
            event.removeModifier(entry.getKey(), plain);
            event.addModifier(entry.getKey(), new AttributeModifier(plain.getId(), plain.getName(),
                    plain.getAmount() * factor, plain.getOperation()));
        }
    }

    /** Here arrows and thrown tridents forget their weapon, so they remember its level from the start. */
    private void onShot(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk() || !(event.getEntity() instanceof AbstractArrow shot)
                || !(shot.getOwner() instanceof LivingEntity shooter)) return;
        Stream.of(shooter.getUseItem(), charged(shooter.getMainHandItem()), charged(shooter.getOffhandItem()),
                        shooter.getMainHandItem(), shooter.getOffhandItem())
                .filter(UpgradeRules::shoots).findFirst().map(weapon -> GearUpgrade.of(weapon).level())
                .filter(level -> level > 0).ifPresent(level -> shot.getPersistentData().putInt(SHOT_LEVEL, level));
    }

    /** With a crossbow in each hand the arrow comes from the one that was ready. */
    private static ItemStack charged(ItemStack stack) {
        return stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack) ? stack : ItemStack.EMPTY;
    }

    private void onHit(LivingHurtEvent event) {
        if (!(event.getSource().getDirectEntity() instanceof AbstractArrow shot)) return;
        int level = shot.getPersistentData().getInt(SHOT_LEVEL);
        if (level > 0 && rules().ranged()) event.setAmount((float) (event.getAmount() * rules().factor(level)));
    }

    private void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        ItemStack tool = event.getEntity().getMainHandItem();
        if (GearUpgrade.of(tool).level() > 0 && rules().raisesMining(tool) && tool.getDestroySpeed(event.getState()) > 1) {
            event.setNewSpeed((float) (event.getNewSpeed() * rules().factor(tool)));
        }
    }
}

package com.storynpcs.lite.window;

import com.storynpcs.network.ClientboundRewardChoicePayload;
import com.storynpcs.network.ServerboundPickRewardPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;

/** The rewards of which a player can pick one. Closed without picking, the choice waits. */
final class RewardChoice extends Chest {
    private static final String KEY = "gui.storynpcs.pick_reward.";
    private static final int MOST_ROWS = 4;

    private final Answers answers;
    private final ClientboundRewardChoicePayload choice;
    private int picked = -1;

    private RewardChoice(ServerPlayer player, Answers answers, ClientboundRewardChoicePayload choice) {
        super(player, choice.from().isBlank() ? Component.translatable(KEY + "title")
                : Component.translatable(KEY + "title_from", choice.from()), rowsFor(choice.options().size()) + 2);
        this.answers = answers;
        this.choice = choice;
    }

    private static int rowsFor(int options) { return Math.clamp((options + WIDTH - 1) / WIDTH, 1, MOST_ROWS); }

    static void show(ServerPlayer player, Answers answers, ClientboundRewardChoicePayload choice) {
        new RewardChoice(player, answers, choice).open();
    }

    @Override protected void fill() {
        List<Component> about = new ArrayList<>();
        if (choice.more() > 0) about.add(Component.translatable(KEY + "more", choice.more()).withStyle(ChatFormatting.GRAY));
        put(WIDTH / 2, picture(new ItemStack(Items.OAK_SIGN), Component.translatable(KEY + "hint").withStyle(ChatFormatting.GOLD), about), null);
        int rows = rowsFor(choice.options().size());
        int count = Math.min(choice.options().size(), rows * WIDTH);
        for (int i = 0; i < count; i++) {
            int inRow = Math.min(WIDTH, count - i / WIDTH * WIDTH);
            int step = inRow * 2 - 1 <= WIDTH ? 2 : 1;
            int first = (WIDTH - (inRow * step - step + 1)) / 2;
            putOption(WIDTH * (1 + i / WIDTH) + first + i % WIDTH * step, i);
        }
        int below = WIDTH * (rows + 1);
        if (picked >= 0) {
            put(below + 3, picture(new ItemStack(Items.LIME_DYE), Component.translatable(KEY + "take").withStyle(ChatFormatting.GREEN),
                    List.of(choice.options().get(picked).text().copy().withStyle(ChatFormatting.GRAY))), this::take);
        }
        put(below + 5, picture(new ItemStack(Items.CLOCK), Component.translatable(KEY + "later"), List.of()),
                () -> player.getBukkitEntity().closeInventory());
    }

    private void putOption(int slot, int index) {
        var option = choice.options().get(index);
        ItemStack icon = option.icon().isEmpty() ? new ItemStack(Items.PAPER) : option.icon().copy();
        // An item shows what it can do, so that the choice is an informed one. Anything else only stands for its text.
        if (!option.isItem()) icon = plain(icon);
        if (index == picked) icon.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        put(slot, picture(icon, option.text(), index == picked
                ? List.of(Component.literal("\u2714").withStyle(ChatFormatting.GREEN)) : List.of()), () -> {
            picked = index;
            redraw();
        });
    }

    private void take() {
        int taken = picked;
        picked = -1;
        // The answer can bring the next choice, which then has taken the place of this one.
        answers.send(player, new ServerboundPickRewardPayload(choice.id(), taken));
        if (open(player, RewardChoice.class) == this) player.getBukkitEntity().closeInventory();
    }
}

package com.storynpcs.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.storynpcs.StoryNpcs;
import com.storynpcs.StoryNpcsAccess;
import com.storynpcs.block.StoryBlockEntity;
import com.storynpcs.domain.block.LocationSettings;
import com.storynpcs.permission.Right;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.List;

/** {@code /storynpcs blocks}: finds placed blocks again, since some of them are invisible. */
final class BlockListCommand {

    private static final String KEY = "command.storynpcs.blocks.";
    private static final int MAX_LISTED = 20;

    private BlockListCommand() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("blocks").requires(Right.BUILD::has)
                .executes(context -> list(context.getSource()));
    }

    private static int list(CommandSourceStack source) {
        StoryNpcs mod = StoryNpcsAccess.mod(source.getLevel());
        if (mod == null) return 0;
        Vec3 here = source.getPosition();
        List<StoryBlockEntity<?>> blocks = mod.getStoryBlocks().in(source.getLevel()).stream()
                .sorted(Comparator.comparingDouble(block -> block.getBlockPos().distToCenterSqr(here))).toList();
        if (blocks.isEmpty()) {
            source.sendSuccess(() -> Component.translatable(KEY + "none"), false);
            return 0;
        }
        source.sendSuccess(() -> Component.translatable(KEY + "header", blocks.size()), false);
        for (StoryBlockEntity<?> block : blocks.subList(0, Math.min(MAX_LISTED, blocks.size()))) {
            source.sendSuccess(() -> line(block, here), false);
        }
        return blocks.size();
    }

    private static Component line(StoryBlockEntity<?> block, Vec3 here) {
        BlockPos pos = block.getBlockPos();
        MutableComponent name = block.getBlockState().getBlock().getName();
        if (block.settings() instanceof LocationSettings location && !location.getName().isEmpty()) {
            name.append(" \"" + location.getName() + "\"");
        }
        long distance = Math.round(Math.sqrt(pos.distToCenterSqr(here)));
        String there = pos.getX() + " " + pos.getY() + " " + pos.getZ();
        return Component.translatable(KEY + "line", name, there, distance).withStyle(style -> style
                .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tp @s " + there))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable(KEY + "go"))));
    }
}

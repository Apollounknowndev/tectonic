/* SPDX-License-Identifier: AGPL-3.0-only */

package com.fexl.circumnavigate.command;

import com.fexl.circumnavigate.core.CoordinateConstants;
import com.fexl.circumnavigate.core.DimensionTransformer;
import com.fexl.circumnavigate.options.DimensionWrappingSettings;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * /grandeur locate seams: shows where the current dimension wraps around.
 */
public final class SeamCommand {
	private static final int CHUNK = CoordinateConstants.CHUNK_WIDTH;

	private SeamCommand() {
	}

	public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.register(Commands.literal("grandeur")
			.then(Commands.literal("locate")
				.then(Commands.literal("seams").executes(SeamCommand::locateSeams))));
	}

	private static int locateSeams(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();
		ServerLevel level = source.getLevel();
		DimensionTransformer transformer = level.getTransformer();
		String dimension = level.dimension().location().toString();

		if (transformer == null || transformer == DimensionTransformer.DISABLED) {
			source.sendSuccess(() -> Component.literal("World wrapping is off in " + dimension + ", so there are no seams."), false);
			return 0;
		}

		DimensionWrappingSettings settings = transformer.wrappingSettings;
		Axis x = Axis.of("X", "x", settings.xChunkBoundMin(), settings.xChunkBoundMax(), "east", "west");
		Axis z = Axis.of("Z", "z", settings.zChunkBoundMin(), settings.zChunkBoundMax(), "south", "north");

		source.sendSuccess(() -> Component.literal("World seams in " + dimension + " (" + x.size() + " × " + z.size() + " chunks)").withStyle(ChatFormatting.GOLD), false);
		source.sendSuccess(() -> x.describe(), false);
		source.sendSuccess(() -> z.describe(), false);

		if (settings.shiftAmount() != 0) {
			source.sendSuccess(() -> Component.literal("Shift: crossing the " + settings.shiftAxis() + " seam offsets the other axis by " + settings.shiftAmount() + ".").withStyle(ChatFormatting.GRAY), false);
		}

		if (source.getEntity() instanceof ServerPlayer player) {
			// The client's coordinates (the F3 screen) keep counting past a seam, so measure from those.
			double clientX = player.getClientX();
			double clientZ = player.getClientZ();
			source.sendSuccess(() -> Component.literal(String.format("Your position: x %.1f, z %.1f (world x %.1f, z %.1f)", clientX, clientZ, player.getX(), player.getZ())).withStyle(ChatFormatting.GRAY), false);
			if (x.wraps()) source.sendSuccess(() -> x.nearest(clientX), false);
			if (z.wraps()) source.sendSuccess(() -> z.nearest(clientZ), false);
		}

		return 1;
	}

	private record Axis(String name, String coord, int minChunk, int maxChunk, boolean wraps, String positive, String negative) {
		static Axis of(String name, String coord, int minChunk, int maxChunk, String positive, String negative) {
			boolean wraps = minChunk != -CoordinateConstants.DISABLING_CHUNK_POS && maxChunk != CoordinateConstants.DISABLING_CHUNK_POS;
			return new Axis(name, coord, minChunk, maxChunk, wraps, positive, negative);
		}

		String size() {
			return wraps ? String.valueOf(maxChunk - minChunk) : "∞";
		}

		MutableComponent describe() {
			if (!wraps) {
				return Component.literal(name + ": doesn't wrap (infinite in this direction)");
			}
			// The world covers blocks [min, max), so the last block before the seam is max - 1.
			int minBlock = minChunk * CHUNK;
			int maxBlock = maxChunk * CHUNK;
			return Component.literal(String.format("%s seam: %s %d | %d (chunk %d | %d)", name, coord, maxBlock - 1, minBlock, maxChunk - 1, minChunk));
		}

		MutableComponent nearest(double clientCoord) {
			int minBlock = minChunk * CHUNK;
			int width = (maxChunk - minChunk) * CHUNK;
			// Seams repeat every world width in the client's view: min, min + width, min - width, ...
			double before = minBlock + Math.floor((clientCoord - minBlock) / width) * width;
			double after = before + width;
			double toAfter = after - clientCoord;
			double toBefore = clientCoord - before;

			boolean ahead = toAfter <= toBefore;
			double distance = ahead ? toAfter : toBefore;
			int seam = (int) (ahead ? after : before);
			String direction = ahead ? positive : negative;
			return Component.literal(String.format("Nearest %s seam: %d blocks %s, at %s %d (chunk %d)", name, Math.round(distance), direction, coord, seam, Math.floorDiv(seam, CHUNK))).withStyle(ChatFormatting.AQUA);
		}
	}
}

package com.thatapplefreak.voxelcam.client.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.thatapplefreak.voxelcam.client.screenshot.Timelapse;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.network.chat.Component;

/**
 * {@code /voxelcam timelapse <interval> <count>} arms a session-only timer; {@code
 * /voxelcam timelapse stop} ends it. Interval and count are per-run parameters, not
 * preferences, so they are not a settings row and not a capture-menu wedge.
 *
 * <p>Feedback goes through the command source, as {@code /bigscreenshot} does: a command's
 * reply belongs where the player typed it. The running indicator is the capture status HUD.
 */
public final class TimelapseCommand {

	private TimelapseCommand() {
	}

	public static void register() {
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registryAccess) -> register(dispatcher));
	}

	private static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
		dispatcher.register(ClientCommands.literal("voxelcam")
				.then(ClientCommands.literal("timelapse")
						.executes(TimelapseCommand::report)
						.then(ClientCommands.literal("stop")
								.executes(TimelapseCommand::stop))
						.then(ClientCommands.argument("interval",
										IntegerArgument.integer(Timelapse.MIN_INTERVAL_TICKS,
												Timelapse.MAX_INTERVAL_TICKS))
								.then(ClientCommands.argument("count",
												IntegerArgument.integer(1, Timelapse.MAX_COUNT))
										.executes(TimelapseCommand::start)))));
	}

	private static int report(CommandContext<FabricClientCommandSource> context) {
		FabricClientCommandSource source = context.getSource();
		if (!Timelapse.isRunning()) {
			source.sendFeedback(Component.translatable("voxelcam.timelapse.idle"));
			return 1;
		}
		Timelapse.Progress progress = Timelapse.progress();
		source.sendFeedback(Component.translatable("voxelcam.timelapse.status",
				progress.taken(), progress.total(), progress.dropped()));
		return 1;
	}

	private static int start(CommandContext<FabricClientCommandSource> context) {
		FabricClientCommandSource source = context.getSource();
		Minecraft client = source.getClient();
		if (client.level == null || client.player == null) {
			source.sendError(Component.translatable("voxelcam.timelapse.unavailable"));
			return 0;
		}
		if (Timelapse.isRunning()) {
			source.sendError(Component.translatable("voxelcam.timelapse.already"));
			return 0;
		}
		int interval = IntegerArgument.getInteger(context, "interval");
		int count = IntegerArgument.getInteger(context, "count");
		if (!Timelapse.begin(count, interval)) {
			source.sendError(Component.translatable("voxelcam.timelapse.already"));
			return 0;
		}
		source.sendFeedback(Component.translatable("voxelcam.timelapse.started", count, interval));
		return 1;
	}

	private static int stop(CommandContext<FabricClientCommandSource> context) {
		FabricClientCommandSource source = context.getSource();
		if (!Timelapse.isRunning()) {
			source.sendError(Component.translatable("voxelcam.timelapse.notrunning"));
			return 0;
		}
		Timelapse.Progress progress = Timelapse.progress();
		Timelapse.cancel();
		source.sendFeedback(Component.translatable("voxelcam.timelapse.cancelled",
				progress.taken(), progress.total(), progress.dropped()));
		return 1;
	}
}

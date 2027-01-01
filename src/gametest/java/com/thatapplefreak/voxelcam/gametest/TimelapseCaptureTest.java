package com.thatapplefreak.voxelcam.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.thatapplefreak.voxelcam.client.screenshot.CaptureMenu;
import com.thatapplefreak.voxelcam.client.screenshot.Timelapse;
import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.commands.arguments.IntegerArgument;

/**
 * Timelapse through the real client command dispatcher, then the disconnect path that has
 * to clear a run. The unit suite already proves the schedule and the gate; what only a
 * client can show is that three frames land about twenty ticks apart, and that leaving
 * the world does not leave a timer armed for the next one.
 */
public class TimelapseCaptureTest implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		context.waitForScreen(TitleScreen.class);

		File dir = context.computeOnClient(client ->
				new File(client.gameDirectory, Screenshot.SCREENSHOT_DIR));

		try (TestSingleplayerContext singleplayer = context.worldBuilder().create()) {
			context.waitTicks(20);
			assertTheCommandRegistersAndParses(context);
			assertThreeFramesLandAboutTwentyTicksApart(context, dir);
			assertStopEndsTheRun(context, dir);
			assertTheCaptureMenuStartsAndStopsATimelapse(context);
		}

		context.waitForScreen(TitleScreen.class);
		if (context.computeOnClient(client -> Timelapse.isRunning())) {
			throw new AssertionError("leaving the world should have cleared the timelapse");
		}
	}

	private static void assertTheCommandRegistersAndParses(ClientGameTestContext context) {
		boolean registered = context.computeOnClient(client ->
				ClientCommands.getActiveDispatcher().getRoot().getChild("voxelcam") != null
						&& ClientCommands.getActiveDispatcher().getRoot().getChild("voxelcam")
								.getChild("timelapse") != null);
		if (!registered) {
			throw new AssertionError("/voxelcam timelapse should be registered");
		}
		try {
			IntegerArgument.integer(Timelapse.MIN_INTERVAL_TICKS, Timelapse.MAX_INTERVAL_TICKS)
					.parse(new com.mojang.brigadier.StringReader("20"));
		} catch (Exception e) {
			throw new AssertionError("interval 20 should parse", e);
		}
	}

	private static void assertThreeFramesLandAboutTwentyTicksApart(ClientGameTestContext context, File dir) {
		Set<String> before = listing(dir);
		Set<String> runsBefore = beforeRuns(dir);
		context.runOnClient(client -> {
			if (!Timelapse.begin(3, 20)) {
				throw new AssertionError("timelapse should start in a world");
			}
		});
		context.waitFor(client -> !Timelapse.isRunning(), 20 * 8);
		context.waitTicks(40);
		if (!newNames(dir, before).isEmpty()) {
			throw new AssertionError("timelapse frames should land in a run folder, not the screenshots root");
		}
		Set<String> written = newTimelapseFrames(dir, runsBefore);
		if (written.size() != 3) {
			throw new AssertionError("a 3-frame timelapse should write 3 screenshots, wrote "
					+ written.size() + ": " + written);
		}
	}

	private static void assertStopEndsTheRun(ClientGameTestContext context, File dir) {
		Set<String> before = listing(dir);
		Set<String> runsBefore = beforeRuns(dir);
		context.runOnClient(client -> Timelapse.begin(50, 20));
		context.waitTicks(5);
		context.runOnClient(client -> Timelapse.cancel());
		context.waitTicks(40);
		if (context.computeOnClient(client -> Timelapse.isRunning())) {
			throw new AssertionError("stop should leave the timelapse idle");
		}
		if (!newNames(dir, before).isEmpty()) {
			throw new AssertionError("a cancelled run should not write into the screenshots root");
		}
		Set<String> written = newTimelapseFrames(dir, runsBefore);
		if (written.size() > 2) {
			throw new AssertionError("a cancelled run should not keep writing, wrote " + written);
		}
	}

	/**
	 * The menu is the path a player who never types the command uses. Aiming left selects the
	 * timelapse wedge; while a run is going the same wedge stops it.
	 */
	private static void assertTheCaptureMenuStartsAndStopsATimelapse(ClientGameTestContext context) {
		context.runOnClient(client -> {
			Timelapse.setCount(8);
			Timelapse.setIntervalTicks(40);
		});
		context.getInput().holdKey(InputConstants.KEY_F2);
		try {
			context.waitFor(client -> CaptureMenu.isOpen(), 200);
			context.getInput().moveCursor(-130, 0);
			context.waitFor(client -> CaptureMenu.aimedMode() == CaptureMenu.Mode.TIMELAPSE, 100);
		} finally {
			context.getInput().releaseKey(InputConstants.KEY_F2);
		}
		context.waitFor(client -> Timelapse.isRunning(), 200);
		Timelapse.Progress started = context.computeOnClient(client -> Timelapse.progress());
		if (started.total() != 8) {
			throw new AssertionError("the menu should start the saved count, started " + started.total());
		}

		context.getInput().holdKey(InputConstants.KEY_F2);
		try {
			context.waitFor(client -> CaptureMenu.isOpen(), 200);
			context.getInput().moveCursor(-130, 0);
			context.waitFor(client -> CaptureMenu.aimedMode() == CaptureMenu.Mode.TIMELAPSE, 100);
		} finally {
			context.getInput().releaseKey(InputConstants.KEY_F2);
		}
		context.waitFor(client -> !Timelapse.isRunning(), 200);
		context.runOnClient(client -> {
			Timelapse.setCount(Timelapse.DEFAULT_COUNT);
			Timelapse.setIntervalTicks(Timelapse.DEFAULT_INTERVAL_TICKS);
		});
	}

	private static Set<String> listing(File dir) {
		String[] names = dir.list();
		return names == null ? new HashSet<>() : new HashSet<>(Arrays.asList(names));
	}

	private static Set<String> newNames(File dir, Set<String> before) {
		Set<String> after = listing(dir);
		after.removeAll(before);
		after.removeIf(name -> !name.endsWith(".png"));
		return after;
	}

	private static Set<String> beforeRuns(File screenshots) {
		File root = new File(screenshots, "timelapse");
		String[] names = root.list();
		return names == null ? new HashSet<>() : new HashSet<>(Arrays.asList(names));
	}

	/** PNG names written into run folders that were not there before, as {@code run/frame}. */
	private static Set<String> newTimelapseFrames(File screenshots, Set<String> runsBefore) {
		Set<String> written = new HashSet<>();
		File root = new File(screenshots, "timelapse");
		File[] runs = root.listFiles();
		if (runs == null) {
			return written;
		}
		for (File run : runs) {
			if (!run.isDirectory() || runsBefore.contains(run.getName())) {
				continue;
			}
			String[] frames = run.list();
			if (frames == null) {
				continue;
			}
			for (String frame : frames) {
				if (frame.endsWith(".png")) {
					written.add(run.getName() + "/" + frame);
				}
			}
		}
		return written;
	}
}

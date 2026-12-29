package com.thatapplefreak.voxelcam.client.screenshot;

import com.thatapplefreak.voxelcam.client.VoxelCamClient;
import java.io.File;
import net.minecraft.client.Minecraft;

/**
 * A session-only timer that takes a plain screenshot every N ticks, for unattended
 * documentation of a build or a farm. Armed by {@code /voxelcam timelapse} or the capture
 * menu. The run itself is never persisted: a timer that survived a restart and fired into an
 * unrelated world would be a bug. The interval and count the menu starts with are preferences,
 * and those are.
 *
 * <p>Shaped like {@link AutoCapture}: the interval is counted in ticks, a due frame is armed
 * as a flag, and {@link #beforeBlit()} consumes it where the frame is finished. Counting in
 * {@code beforeBlit} would make the interval framerate-dependent.
 *
 * <p>The gate is a third policy, distinct from the two already here. {@link BigScreenshot}
 * refuses, because resizing under a screen freezes the game. {@link AutoCapture} drops, because
 * the moment is gone. A timelapse <em>skips this interval and keeps running</em>: a player
 * opening their inventory for ten seconds should not cancel a five-minute run, and should not
 * produce ten frames of the inventory either. A skipped interval is not retried — the interval
 * is the schedule, and a late frame would land at the wrong time. That inverts {@link Burst}'s
 * "throttled, not dropped" rule on purpose.
 *
 * <p>Timelapse frames are user-initiated. They are not blocked by the automatic-capture
 * cooldown and they do not charge it.
 */
public final class Timelapse {

	public static final int MAX_COUNT = 500;
	public static final int MIN_INTERVAL_TICKS = 5;
	/** One hour at 20 ticks a second: long enough for a slow build, short enough that a typo
	 * cannot arm a timer that looks stopped. */
	public static final int MAX_INTERVAL_TICKS = 72_000;
	/** One screenshot a second: slow enough to watch a build, fast enough that a short run
	 * still shows change. */
	public static final int DEFAULT_INTERVAL_TICKS = 20;
	/** Half a minute at the default interval. Long enough to be worth starting from the menu,
	 * short enough that a mistaken start does not fill the folder. */
	public static final int DEFAULT_COUNT = 30;
	/** Interval options on the capture menu's outer ring, in ticks. Four fit a 90° wedge. */
	public static final int[] DIAL_OPTIONS = { 10, 20, 40, 100 };

	/** Persisted through {@code VoxelCamConfig}. What the next menu-started run will use. */
	private static volatile int intervalSetting = DEFAULT_INTERVAL_TICKS;
	private static volatile int countSetting = DEFAULT_COUNT;

	enum Gate {
		CAPTURE,
		SKIP
	}

	private static boolean running;
	private static int intervalTicks;
	private static int total;
	private static int taken;
	private static int dropped;
	private static int ticksUntilNext;
	private static boolean pending;
	private static boolean capturesThisFrame;
	/** The folder this run writes into, created on the first frame that is actually taken.
	 * A run that never captures leaves no folder behind. */
	private static File runDirectory;

	private Timelapse() {
	}

	public static boolean isRunning() {
		return running;
	}

	public static int getIntervalTicks() {
		return intervalSetting;
	}

	public static void setIntervalTicks(int ticks) {
		intervalSetting = Math.clamp(ticks, MIN_INTERVAL_TICKS, MAX_INTERVAL_TICKS);
	}

	public static int getCount() {
		return countSetting;
	}

	public static void setCount(int count) {
		countSetting = Math.clamp(count, 1, MAX_COUNT);
	}

	/** Starts a run with the saved interval and count. The capture menu's start path. */
	public static boolean beginWithDefaults() {
		return begin(countSetting, intervalSetting);
	}

	/** Whether this frame's blit takes a timelapse frame. Valid after {@link #beforeFrame()}. */
	static boolean capturesThisFrame() {
		return capturesThisFrame;
	}

	public static Progress progress() {
		return new Progress(taken, dropped, total, ticksUntilNext);
	}

	public record Progress(int taken, int dropped, int total, int ticksToNext) {
	}

	/**
	 * Starts a run. The first frame is due on the next eligible blit, then every
	 * {@code intervalTicks} after that.
	 *
	 * @return false if a run is already going, or the arguments are out of range
	 */
	/** The folder the current run writes into, or null before its first frame. */
	public static File runDirectory() {
		return runDirectory;
	}

	static void setRunDirectory(File directory) {
		runDirectory = directory;
	}

	public static boolean begin(int count, int interval) {
		if (running) {
			return false;
		}
		if (!validCount(count) || !validInterval(interval)) {
			return false;
		}
		running = true;
		intervalTicks = interval;
		total = count;
		taken = 0;
		dropped = 0;
		ticksUntilNext = 0;
		pending = true;
		capturesThisFrame = false;
		return true;
	}

	/** Stops a run. Safe to call when idle. */
	public static void cancel() {
		running = false;
		pending = false;
		capturesThisFrame = false;
		ticksUntilNext = 0;
		// A save already issued still holds the folder it was given. Clearing the
		// reference only stops the next run from writing into this one's folder.
		runDirectory = null;
	}

	/** From {@code ClientPlayConnectionEvents.DISCONNECT}: a timer that survived the world
	 * would fire into a null level on the next join and look like the command did nothing. */
	public static void forgetSession() {
		cancel();
		taken = 0;
		dropped = 0;
		total = 0;
		intervalTicks = 0;
	}

	/**
	 * Counts the interval in ticks. A due frame is armed here and consumed at the blit, the
	 * same split {@link AutoCapture#tick} uses: the main render target at tick time still
	 * holds the previous frame.
	 */
	public static void tick(Minecraft client) {
		if (!running) {
			return;
		}
		// A respawn or a loading screen can briefly have no player. Disconnect is what
		// ends the run; see forgetSession().
		if (client.level == null || client.player == null) {
			return;
		}
		if (pending) {
			return;
		}
		if (ticksUntilNext > 0) {
			ticksUntilNext--;
		}
		if (ticksUntilNext <= 0) {
			pending = true;
		}
	}

	/** Head of the frame: settle whether this blit will read the frame back, so the HUD can
	 * hide for that frame only. */
	public static void beforeFrame() {
		capturesThisFrame = false;
		if (!running || !pending) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		capturesThisFrame = gateFor(client.level != null, client.player != null,
				CaptureMenu.isArmed(), AutoCapture.screenKind(client.gui.screen())) == Gate.CAPTURE
				&& !BigScreenshot.isBusy() && !Burst.isBusy();
	}

	/**
	 * After {@link Burst#beforeBlit()} and before {@link AutoCapture#beforeBlit()}: a scheduled
	 * capture the player armed outranks an unbidden one, and yields to an oversized capture
	 * that has already claimed the frame.
	 */
	public static void beforeBlit() {
		boolean announced = capturesThisFrame;
		capturesThisFrame = false;
		if (!running || !pending) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client.level == null || client.player == null) {
			return;
		}

		pending = false;
		Gate gate = gateFor(true, true, CaptureMenu.isArmed(),
				AutoCapture.screenKind(client.gui.screen()));
		if (gate != Gate.CAPTURE || BigScreenshot.isBusy() || Burst.isBusy() || !announced) {
			skipInterval();
			return;
		}

		if (!ScreenshotHandler.captureTimelapse(client.gameRenderer.mainRenderTarget())) {
			skipInterval();
			return;
		}
		taken++;
		afterInterval();
	}

	static boolean validCount(int count) {
		return count >= 1 && count <= MAX_COUNT;
	}

	static boolean validInterval(int interval) {
		return interval >= MIN_INTERVAL_TICKS && interval <= MAX_INTERVAL_TICKS;
	}

	static boolean shouldFireAt(int ticksSinceLast, int interval) {
		return ticksSinceLast >= interval;
	}

	/**
	 * Skip this interval and keep running, unless the world itself is gone. A screen the
	 * player opened is not a reason to cancel a run they started.
	 */
	static Gate gateFor(boolean hasLevel, boolean hasPlayer, boolean captureMenuArmed, AutoCapture.ScreenKind screen) {
		if (!hasLevel || !hasPlayer) {
			return Gate.SKIP;
		}
		if (captureMenuArmed) {
			return Gate.SKIP;
		}
		return screen == AutoCapture.ScreenKind.NONE ? Gate.CAPTURE : Gate.SKIP;
	}

	static void skipInterval() {
		dropped++;
		afterInterval();
	}

	private static void afterInterval() {
		if (taken + dropped >= total) {
			finish(null);
			return;
		}
		ticksUntilNext = intervalTicks;
	}

	private static void finish(String reason) {
		int saved = taken;
		int missed = dropped;
		int planned = total;
		boolean wasRunning = running;
		cancel();
		if (!wasRunning) {
			return;
		}
		if (reason != null) {
			VoxelCamClient.LOGGER.info("Timelapse stopped: {}", reason);
			CaptureStatus.post(CaptureStatus.Kind.REFUSED, "voxelcam.timelapse.cancelled",
					saved, planned, missed);
			return;
		}
		if (missed > 0) {
			CaptureStatus.post(CaptureStatus.Kind.SAVED, "voxelcam.timelapse.finished.dropped",
					saved, planned, missed);
		} else {
			CaptureStatus.post(CaptureStatus.Kind.SAVED, "voxelcam.timelapse.finished", saved);
		}
	}

	/** Test-only reset. */
	static void forgetAll() {
		forgetSession();
		intervalSetting = DEFAULT_INTERVAL_TICKS;
		countSetting = DEFAULT_COUNT;
	}
}

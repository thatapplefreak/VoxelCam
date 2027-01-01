package com.thatapplefreak.voxelcam.client.screenshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The capture itself needs a live client. What is reachable here is the schedule, the
 * argument bounds, the skip-and-continue gate, and that a cancel leaves progress consistent.
 */
class TimelapseTest {

	@AfterEach
	void settle() {
		Timelapse.forgetAll();
		CaptureStatus.forgetAll();
	}

	@Test
	void theIntervalFiresOnScheduleAndNotBetween() {
		assertFalse(Timelapse.shouldFireAt(4, 5));
		assertTrue(Timelapse.shouldFireAt(5, 5));
		assertTrue(Timelapse.shouldFireAt(6, 5));
	}

	@Test
	void aCountAboveTheCapIsRefused() {
		assertFalse(Timelapse.validCount(10_000));
		assertFalse(Timelapse.begin(10_000, Timelapse.MIN_INTERVAL_TICKS));
		assertFalse(Timelapse.isRunning());
	}

	@Test
	void anIntervalBelowTheFloorIsRefused() {
		assertFalse(Timelapse.validInterval(1));
		assertFalse(Timelapse.begin(3, 1));
		assertFalse(Timelapse.isRunning());
	}

	@Test
	void aCancelMidRunLeavesProgressConsistent() {
		assertTrue(Timelapse.begin(10, 20));
		Timelapse.skipInterval();
		Timelapse.Progress before = Timelapse.progress();
		assertEquals(0, before.taken());
		assertEquals(1, before.dropped());
		assertEquals(10, before.total());

		Timelapse.cancel();
		assertFalse(Timelapse.isRunning());
		Timelapse.Progress after = Timelapse.progress();
		assertEquals(before.taken(), after.taken());
		assertEquals(before.dropped(), after.dropped());
		assertEquals(before.total(), after.total());
	}

	@Test
	void theGateSkipsAndContinuesRatherThanDroppingTheRun() {
		assertEquals(Timelapse.Gate.CAPTURE, Timelapse.gateFor(true, true, false, AutoCapture.ScreenKind.NONE));
		assertEquals(Timelapse.Gate.SKIP, Timelapse.gateFor(true, true, false, AutoCapture.ScreenKind.OTHER),
				"an inventory should skip this interval, not cancel a five-minute run");
		assertEquals(Timelapse.Gate.SKIP, Timelapse.gateFor(true, true, true, AutoCapture.ScreenKind.NONE),
				"a held capture menu is the player's own doing, like a screen");
		assertEquals(Timelapse.Gate.SKIP, Timelapse.gateFor(false, true, false, AutoCapture.ScreenKind.NONE));

		assertTrue(Timelapse.begin(3, 5));
		Timelapse.skipInterval();
		assertTrue(Timelapse.isRunning(), "a skipped interval must not end the run");
		assertEquals(1, Timelapse.progress().dropped());
	}

	@Test
	void aSecondBeginIsRefusedWhileARunIsGoing() {
		assertTrue(Timelapse.begin(3, 5));
		assertFalse(Timelapse.begin(4, 10));
		assertEquals(3, Timelapse.progress().total());
	}

	@Test
	void theMenuDefaultsAreAOneSecondIntervalAndThirtyFrames() {
		assertEquals(20, Timelapse.DEFAULT_INTERVAL_TICKS);
		assertEquals(30, Timelapse.DEFAULT_COUNT);
		assertEquals(20, Timelapse.getIntervalTicks());
		assertEquals(30, Timelapse.getCount());
	}

	@Test
	void settingsClampToTheSameBoundsTheCommandEnforces() {
		Timelapse.setIntervalTicks(1);
		assertEquals(Timelapse.MIN_INTERVAL_TICKS, Timelapse.getIntervalTicks());
		Timelapse.setIntervalTicks(Timelapse.MAX_INTERVAL_TICKS + 1);
		assertEquals(Timelapse.MAX_INTERVAL_TICKS, Timelapse.getIntervalTicks());
		Timelapse.setCount(0);
		assertEquals(1, Timelapse.getCount());
		Timelapse.setCount(Timelapse.MAX_COUNT + 1);
		assertEquals(Timelapse.MAX_COUNT, Timelapse.getCount());
	}

	@Test
	void aRequestStartsWithTheSavedDefaults() {
		Timelapse.setIntervalTicks(40);
		Timelapse.setCount(12);
		assertTrue(Timelapse.beginWithDefaults());
		assertEquals(12, Timelapse.progress().total());
		assertTrue(Timelapse.isRunning());
	}
}

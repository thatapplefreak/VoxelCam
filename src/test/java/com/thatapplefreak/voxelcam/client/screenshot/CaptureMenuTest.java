package com.thatapplefreak.voxelcam.client.screenshot;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import net.minecraft.util.Util;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * What's reachable here without a live client is the pure wedge/mode geometry, and the corners of
 * the state machine that never touch {@code Minecraft}: arming from idle, a duplicate key-down not
 * resetting an already-armed hold, a sub-threshold tick never opening the menu, and the busy-guard
 * refusal, which only posts a notice. Crossing into {@code OPEN} (which checks the current screen
 * and grabs the cursor) and firing either mode (which resolves a render target or touches the
 * window) both need a real client — that's the gametest suite's job, the same split
 * {@code BigScreenshotTest} draws around {@code request()}/{@code beginCapture()}/{@code finish()}.
 */
class CaptureMenuTest {

	/** The state machine is static, so a test that leaves it armed would follow the next one in. */
	@AfterEach
	void settle() {
		CaptureMenu.abort();
		CaptureMenu.discardPendingCapture();
		Burst.forgetBurst();
		Timelapse.forgetAll();
		ScreenshotHandler.forgetSavesInFlight();
		CaptureStatus.forgetAll();
	}

	// --- wedgeForAngle -------------------------------------------------------------------------

	@Test
	void straightUpSelectsWedgeZero() {
		assertEquals(0, CaptureMenu.wedgeForAngle(0, 2));
		assertEquals(0, CaptureMenu.wedgeForAngle(0, 3));
	}

	@Test
	void angleWrapsAroundAtTwoPi() {
		double twoPi = Math.PI * 2;
		assertEquals(CaptureMenu.wedgeForAngle(0.01, 4), CaptureMenu.wedgeForAngle(twoPi + 0.01, 4));
		assertEquals(CaptureMenu.wedgeForAngle(-0.01, 4), CaptureMenu.wedgeForAngle(twoPi - 0.01, 4));
	}

	@Test
	void twoWedgesSplitAtTheHorizon() {
		// Wedge 0 centred on "up" (0), wedge 1 centred on "down" (pi): the boundary sits at ±pi/2.
		assertEquals(0, CaptureMenu.wedgeForAngle(Math.PI / 2 - 0.01, 2));
		assertEquals(1, CaptureMenu.wedgeForAngle(Math.PI / 2 + 0.01, 2));
	}

	@Test
	void threeWedgesDivideEvenly() {
		double third = Math.PI * 2 / 3;
		assertEquals(0, CaptureMenu.wedgeForAngle(0, 3));
		assertEquals(1, CaptureMenu.wedgeForAngle(third, 3));
		assertEquals(2, CaptureMenu.wedgeForAngle(2 * third, 3));
	}

	// --- modeForOffset ---------------------------------------------------------------------------

	@Test
	void deadCentreDefaultsToTheFirstModeRatherThanThrowing() {
		assertEquals(CaptureMenu.Mode.SCREENSHOT, CaptureMenu.modeForOffset(0, 0));
	}

	@Test
	void offsetsResolveToTheGeometricallyCorrectWedgeForAFourModeMenu() {
		// Mouse above the anchor (screen-space y decreases upward) selects the first mode.
		// Four wedges put the others on the compass points: right, down, left.
		assertEquals(CaptureMenu.Mode.SCREENSHOT, CaptureMenu.modeForOffset(0, -50));
		assertEquals(CaptureMenu.Mode.BIG_SCREENSHOT, CaptureMenu.modeForOffset(50, 0));
		assertEquals(CaptureMenu.Mode.BURST, CaptureMenu.modeForOffset(0, 50));
		assertEquals(CaptureMenu.Mode.TIMELAPSE, CaptureMenu.modeForOffset(-50, 0));
	}

	/**
	 * Freeing the cursor leaves it wherever it happens to sit. Without a dead zone a pixel of
	 * drift below the anchor already selects the wedge below, so a hold the player never aimed
	 * would fire whichever mode the cursor was nearest instead of an ordinary screenshot.
	 */
	@Test
	void aCursorThatBarelyDriftedOffCentreStillSelectsTheFirstMode() {
		assertEquals(CaptureMenu.Mode.SCREENSHOT, CaptureMenu.modeForOffset(0, 1));
		assertEquals(CaptureMenu.Mode.SCREENSHOT, CaptureMenu.modeForOffset(0, 12));
		assertEquals(CaptureMenu.Mode.SCREENSHOT, CaptureMenu.modeForOffset(-8, 8));
	}

	// --- subOptionForAngle -----------------------------------------------------------------------

	@Test
	void aWedgesOwnCentreSelectsTheMiddleOption() {
		double wedgeWidth = Math.PI * 2 / 4;
		double wedgeOneCenter = wedgeWidth;
		assertEquals(2, CaptureMenu.subOptionForAngle(wedgeOneCenter, 4, 1, 5));
	}

	@Test
	void theWedgesOwnNearEdgeSelectsTheFirstOption() {
		double wedgeWidth = Math.PI * 2 / 4;
		double wedgeOneCenter = wedgeWidth;
		assertEquals(0, CaptureMenu.subOptionForAngle(wedgeOneCenter - wedgeWidth / 2 + 0.001, 4, 1, 5));
	}

	@Test
	void theWedgesOwnFarEdgeSelectsTheLastOption() {
		double wedgeWidth = Math.PI * 2 / 4;
		double wedgeOneCenter = wedgeWidth;
		assertEquals(4, CaptureMenu.subOptionForAngle(wedgeOneCenter + wedgeWidth / 2 - 0.001, 4, 1, 5));
	}

	/**
	 * Exactly on the wedge's own far boundary, the raw division lands one index past the last
	 * valid option — clamped rather than thrown, since aiming at the seam between two wedges is
	 * an ordinary thing to do with a mouse and must not crash the HUD that recomputes this every
	 * frame the menu is open.
	 */
	@Test
	void anAngleExactlyOnTheWedgesEdgeClampsRatherThanOverflowing() {
		double wedgeWidth = Math.PI; // two wedges, for a wide, easy-to-land-on boundary
		assertEquals(2, CaptureMenu.subOptionForAngle(wedgeWidth / 2, 2, 0, 3));
	}

	// --- optionForOffset -------------------------------------------------------------------------

	@Test
	void insideOptionRadiusSelectsNoOptionRegardlessOfAngle() {
		assertEquals(-1, CaptureMenu.optionForOffset(0, 50));
		assertEquals(-1, CaptureMenu.optionForOffset(80, 0));
	}

	@Test
	void screenshotHasNoOptionsEvenWellPastOptionRadius() {
		assertEquals(-1, CaptureMenu.optionForOffset(0, -200));
	}

	@Test
	void aWedgesOwnCentrePastOptionRadiusSelectsItsMiddleOption() {
		// The same compass-point centres the four-mode wedge test uses, both well past
		// OPTION_RADIUS (90). Big screenshot has five ring options, so the middle is 2;
		// burst has four, and a wedge centre lands on the later of the two middle options.
		assertEquals(2, CaptureMenu.optionForOffset(130, 0));
		assertEquals(2, CaptureMenu.optionForOffset(0, 130));
		assertEquals(2, CaptureMenu.optionForOffset(-130, 0));
	}

	// --- state machine, no Minecraft ------------------------------------------------------------

	@Test
	void keyDownArmsFromIdle() {
		CaptureMenu.onKeyDown();

		assertTrue(CaptureMenu.isArmed(), "a fresh key-down should arm the menu");
		assertFalse(CaptureMenu.isOpen(), "arming alone must not open the menu yet");
	}

	// --- the busy refusal -------------------------------------------------------------------------

	/** A burst that is still recording is not saving anything the player would recognise as a
	 * save, and the recording cue is what is on screen, so the refusal has to say recording. */
	@Test
	void aPressWhileABurstIsRecordingIsRefusedAsRecording() {
		Burst.beginBurst(30, Util.getMillis());

		CaptureMenu.onKeyDown();

		assertFalse(CaptureMenu.isArmed(), "a burst is still running");
		assertEquals("voxelcam.recordingpleasewait", onlyNotice().key());
	}

	/** A running timelapse is the one busy state the menu still has to open for: stopping it
	 * is a wedge on that menu, and refusing the press would leave only the command. */
	@Test
	void aPressWhileATimelapseIsRunningStillArmsTheMenu() {
		assertTrue(Timelapse.begin(3, 20));

		CaptureMenu.onKeyDown();

		assertTrue(CaptureMenu.isArmed(), "the menu has to open so the player can stop the run");
	}

	/** Once the burst has stopped recording, its last frames are ordinary saves still encoding —
	 * the same as a plain screenshot that has not finished, and under the same "Saving…" line. */
	@Test
	void aPressWhileFramesAreStillEncodingIsRefusedAsSaving() {
		assertTrue(ScreenshotHandler.beginSave(1));

		CaptureMenu.onKeyDown();

		assertFalse(CaptureMenu.isArmed(), "a save is still in flight");
		assertEquals("voxelcam.savingpleasewait", onlyNotice().key());
	}

	private static CaptureStatus.Notice onlyNotice() {
		List<CaptureStatus.Notice> notices = CaptureStatus.visibleAt(Util.getMillis());
		assertEquals(1, notices.size(), "the refusal should say why nothing happened");
		assertEquals(CaptureStatus.Kind.BUSY, notices.get(0).kind());
		return notices.get(0);
	}

	@Test
	void aDuplicateKeyDownWhileAlreadyArmedIsANoOp() {
		CaptureMenu.onKeyDown();
		CaptureMenu.onKeyDown();

		assertTrue(CaptureMenu.isArmed(), "the menu should still be armed, not disarmed by the duplicate");
		assertFalse(CaptureMenu.isOpen());
	}

	@Test
	void subThresholdTicksNeverOpenTheMenu() {
		CaptureMenu.onKeyDown();
		for (int i = 0; i < 3; i++) {
			CaptureMenu.tick();
		}

		assertTrue(CaptureMenu.isArmed(), "still holding, under the threshold");
		assertFalse(CaptureMenu.isOpen(), "3 ticks must stay under the 4-tick hold threshold");
	}

	/**
	 * A tap has to reach the capture path at all: sampling the key's down-state once a tick misses
	 * a press that began and ended between two ticks, and since the binding shares F2 with
	 * vanilla's screenshot key, nothing else picks that press up either — it took the key.
	 */
	@Test
	void aTapOwesACaptureRatherThanTakingNone() {
		CaptureMenu.onKeyDown();
		CaptureMenu.onKeyUp();

		assertFalse(CaptureMenu.isArmed(), "the tap is over");
		assertTrue(CaptureMenu.isCapturePending(), "and it should have asked for a screenshot");
	}

	/**
	 * The frame still in the framebuffer when the key comes up is the one the menu was drawn on.
	 * Capturing it is how the menu ends up in the screenshot, so a queued capture has to sit out
	 * every blit until a frame has begun with the menu already gone.
	 */
	@Test
	void aQueuedCaptureSitsOutTheFrameTheMenuWasStillIn() {
		CaptureMenu.onKeyDown();
		CaptureMenu.onKeyUp();

		CaptureMenu.beforeBlit();

		assertTrue(CaptureMenu.isCapturePending(),
				"the blit of the frame the menu was drawn on must not be the one captured");
	}

	/**
	 * A screenshot-key press the menu never saw is queued the same way. The frame on screen when it
	 * arrives has the capture status HUD in it, so it waits for a frame that has begun — the one
	 * {@code CaptureStatus.beforeFrame} hides the HUD for, because this reports it is captured.
	 */
	@Test
	void aKeyPressOutsideTheMenuWaitsForAFrameThatHidesTheHud() {
		CaptureMenu.queueScreenshot();

		CaptureMenu.beforeBlit();
		assertTrue(CaptureMenu.isCapturePending(), "the frame already on screen must not be the one captured");

		CaptureMenu.beforeFrame();
		assertTrue(CaptureMenu.capturesThisFrame(), "the next frame should be marked as read back");
	}

	@Test
	void abortFromArmedReturnsToIdleWithoutTouchingTheClient() {
		CaptureMenu.onKeyDown();

		CaptureMenu.abort();

		assertFalse(CaptureMenu.isArmed());
		assertFalse(CaptureMenu.isOpen());
	}

	@Test
	void abortFromIdleIsANoOp() {
		CaptureMenu.abort();

		assertFalse(CaptureMenu.isArmed());
	}

	@Test
	void aStrayKeyUpWithNothingArmedDoesNotThrow() {
		CaptureMenu.onKeyUp();

		assertFalse(CaptureMenu.isArmed());
	}
}

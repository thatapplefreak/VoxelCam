package com.thatapplefreak.voxelcam.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.Gson;
import com.thatapplefreak.voxelcam.client.screenshot.BigScreenshot;
import com.thatapplefreak.voxelcam.client.screenshot.Burst;
import com.thatapplefreak.voxelcam.client.screenshot.SortMode;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * {@link VoxelCamConfig#load()} needs {@code FabricLoader}, which is unavailable outside a real
 * mod environment — the package-private {@code load(Path)}/{@code save(Path, ...)} seams this
 * exercises instead are what make the actual read/write logic reachable here, the same "extract
 * a seam beside the untestable thing" pattern {@code ScreenshotHandler.writeOrDiscard} uses for
 * a GL-backed write.
 */
class VoxelCamConfigTest {

	@TempDir
	Path dir;

	/** {@code current()} is static and shared, so a test that leaves a setting flipped follows the
	 * next one in — and would leave every other suite's triggers switched off. */
	@AfterEach
	void settle() {
		VoxelCamConfig.forgetCurrent();
	}

	private Path configFile() {
		return dir.resolve("voxelcam.json");
	}

	@Test
	void roundTripsThroughDisk() {
		VoxelCamConfig original = new VoxelCamConfig();
		original.burstSeconds = 4;
		original.bigScreenshotSize = "4k";
		original.sortMode = SortMode.NAME_A_TO_Z.name();
		original.favoritesOnly = true;
		original.autoCaptureAdvancement = false;
		original.autoCaptureBossDefeat = false;
		original.autoCaptureDeath = false;
		original.autoCaptureNewDimension = false;
		original.autoCaptureCooldownSeconds = 42;
		original.timelapseIntervalTicks = 40;
		original.timelapseCount = 12;

		VoxelCamConfig.save(original, configFile());
		VoxelCamConfig read = VoxelCamConfig.load(configFile());

		assertEquals(original.burstSeconds, read.burstSeconds);
		assertEquals(original.bigScreenshotSize, read.bigScreenshotSize);
		assertEquals(original.sortMode, read.sortMode);
		assertEquals(original.favoritesOnly, read.favoritesOnly);
		assertFalse(read.autoCaptureAdvancement);
		assertFalse(read.autoCaptureBossDefeat);
		assertFalse(read.autoCaptureDeath);
		assertFalse(read.autoCaptureNewDimension);
		assertEquals(42, read.autoCaptureCooldownSeconds);
		assertEquals(40, read.timelapseIntervalTicks);
		assertEquals(12, read.timelapseCount);
	}

	@Test
	void missingFileYieldsDefaults() {
		VoxelCamConfig config = VoxelCamConfig.load(configFile());

		VoxelCamConfig defaults = new VoxelCamConfig();
		assertEquals(defaults.burstSeconds, config.burstSeconds);
		assertEquals(defaults.bigScreenshotSize, config.bigScreenshotSize);
		assertEquals(defaults.sortMode, config.sortMode);
		assertFalse(config.favoritesOnly);
		assertTrue(config.autoCaptureAdvancement, "the automatic triggers ship on");
		assertTrue(config.autoCaptureBossDefeat);
		assertTrue(config.autoCaptureDeath);
		assertTrue(config.autoCaptureNewDimension);
	}

	/**
	 * A {@code voxelcam.json} written before these fields existed has no key for them, and Gson
	 * leaves a field it finds no key for at whatever the constructor set — which is the whole reason
	 * the defaults are written as field initialisers rather than applied after the parse.
	 */
	@Test
	void aConfigWrittenBeforeTheseSettingsExistedKeepsTheirDefaults() throws IOException {
		Files.writeString(configFile(), "{ \"burstSeconds\": 4 }", StandardCharsets.UTF_8);

		VoxelCamConfig config = VoxelCamConfig.load(configFile());

		assertEquals(4, config.burstSeconds);
		assertTrue(config.autoCaptureAdvancement, "an older file must not read as every trigger off");
		assertEquals(new VoxelCamConfig().autoCaptureCooldownSeconds, config.autoCaptureCooldownSeconds);
		assertEquals(new VoxelCamConfig().timelapseIntervalTicks, config.timelapseIntervalTicks);
		assertEquals(new VoxelCamConfig().timelapseCount, config.timelapseCount);
	}

	/** The old {@code burstLength} counted frames; read as seconds, a saved 8 or 20 would be a
	 * nonsense length, so an upgraded file starts from the default instead. */
	@Test
	void anOldFrameCountIsNotReadAsSeconds() throws IOException {
		Files.writeString(configFile(), "{ \"burstLength\": 20 }", StandardCharsets.UTF_8);

		VoxelCamConfig config = VoxelCamConfig.load(configFile());

		assertEquals(new VoxelCamConfig().burstSeconds, config.burstSeconds);
	}

	/** A file another program is mid-write to, or one hand-edited into something broken, must
	 * not take capture settings down with it — the manager still has to open. */
	@Test
	void corruptJsonFallsBackToDefaultsRatherThanThrowing() throws IOException {
		Files.writeString(configFile(), "{ this is not valid json", StandardCharsets.UTF_8);

		VoxelCamConfig config = VoxelCamConfig.load(configFile());

		assertEquals(new VoxelCamConfig().burstSeconds, config.burstSeconds);
	}

	@Test
	void literalJsonNullFallsBackToDefaults() throws IOException {
		Files.writeString(configFile(), "null", StandardCharsets.UTF_8);

		VoxelCamConfig config = VoxelCamConfig.load(configFile());

		assertEquals(new VoxelCamConfig().burstSeconds, config.burstSeconds);
	}

	/**
	 * Not the same file as the literal {@code null} above: here the object parses, and Gson
	 * writes the JSON null over the field's initialiser. The settings are applied during mod
	 * initialisation, before anything could save a repaired file, so a throw there repeats at
	 * every launch until the player edits voxelcam.json by hand.
	 */
	@Test
	void aNullBigScreenshotSizeLeavesTheSizeInPlaceRatherThanCrashingTheLaunch() throws IOException {
		Files.writeString(configFile(), "{ \"burstSeconds\": 4, \"bigScreenshotSize\": null, \"sortMode\": \"NAME_A_TO_Z\" }",
				StandardCharsets.UTF_8);
		String sizeBefore = BigScreenshot.getSize().token();
		try {
			VoxelCamConfig.applyToSession(VoxelCamConfig.load(configFile()));

			assertEquals(sizeBefore, BigScreenshot.getSize().token());
			assertEquals(4, Burst.getSeconds(), "the settings either side of the bad one still apply");
			assertEquals(SortMode.NAME_A_TO_Z, SortMode.current());
		} finally {
			Burst.setSeconds(Burst.DEFAULT_SECONDS);
			SortMode.setCurrent(SortMode.DATE_NEWEST);
		}
	}

	@Test
	void saveCreatesTheConfigDirectoryIfItDoesNotExistYet() {
		Path nested = dir.resolve("nested").resolve("voxelcam.json");

		VoxelCamConfig.save(new VoxelCamConfig(), nested);

		assertTrue(Files.exists(nested));
	}

	private static VoxelCamConfig configWith(int burstSeconds, String bigScreenshotSize, SortMode sortMode) {
		VoxelCamConfig config = new VoxelCamConfig();
		config.burstSeconds = burstSeconds;
		config.bigScreenshotSize = bigScreenshotSize;
		config.sortMode = sortMode.name();
		return config;
	}

	/** Strict where {@code load} is forgiving: {@code load} turns a file it cannot parse into
	 * defaults, which is the damage these tests are about and would hide it from them. */
	private VoxelCamConfig parsedStrictly() throws IOException {
		return new Gson().fromJson(Files.readString(configFile(), StandardCharsets.UTF_8), VoxelCamConfig.class);
	}

	/**
	 * Every change is its own task on a pool with several threads, so the write for an earlier
	 * change can be the one that runs last. The file then keeps the setting from before the
	 * player's last click, and the next launch restores that.
	 */
	@Test
	void anOlderSnapshotWrittenLateDoesNotReplaceANewerOne() throws IOException {
		long earlierClick = VoxelCamConfig.nextSaveSequence();
		long laterClick = VoxelCamConfig.nextSaveSequence();

		VoxelCamConfig.saveIfNewest(configWith(5, "4k", SortMode.NAME_A_TO_Z), configFile(), laterClick);
		VoxelCamConfig.saveIfNewest(configWith(2, "2x", SortMode.DATE_NEWEST), configFile(), earlierClick);

		assertEquals(5, parsedStrictly().burstSeconds);
	}

	/**
	 * Two fast clicks on the sort button are two writes that can overlap. Truncate-and-write
	 * let their bytes interleave into a file that no longer parsed; the next launch then ran
	 * on defaults and the first change after it wrote those defaults over everything. The two
	 * snapshots differ in length so that an interleaving leaves a visible tail.
	 */
	@Test
	void overlappingSavesLeaveTheNewestSnapshotWholeOnDisk() throws Exception {
		VoxelCamConfig shorter = configWith(2, "2x", SortMode.DATE_NEWEST);
		VoxelCamConfig longer = configWith(5, "1920x1080", SortMode.DIMENSIONS_LARGEST);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			for (int round = 0; round < 200; round++) {
				long earlierClick = VoxelCamConfig.nextSaveSequence();
				long laterClick = VoxelCamConfig.nextSaveSequence();
				CyclicBarrier together = new CyclicBarrier(2);
				Future<?> first = pool.submit(() -> {
					together.await();
					VoxelCamConfig.saveIfNewest(shorter, configFile(), earlierClick);
					return null;
				});
				Future<?> second = pool.submit(() -> {
					together.await();
					VoxelCamConfig.saveIfNewest(longer, configFile(), laterClick);
					return null;
				});
				first.get(10, TimeUnit.SECONDS);
				second.get(10, TimeUnit.SECONDS);

				VoxelCamConfig onDisk = parsedStrictly();
				assertEquals(longer.bigScreenshotSize, onDisk.bigScreenshotSize, "round " + round);
				assertEquals(longer.sortMode, onDisk.sortMode, "round " + round);
			}
		} finally {
			pool.shutdownNow();
		}
	}

	/** The write goes through a temp file beside the target, which must not pile up in the
	 * config folder the player sees. */
	@Test
	void aSaveLeavesNothingButTheConfigFileBehind() throws IOException {
		VoxelCamConfig.save(new VoxelCamConfig(), configFile());
		VoxelCamConfig.save(configWith(4, "4k", SortMode.NAME_A_TO_Z), configFile());

		try (var listing = Files.list(dir)) {
			assertEquals(List.of("voxelcam.json"), listing.map(path -> path.getFileName().toString()).toList());
		}
		assertEquals(4, parsedStrictly().burstSeconds);
	}

	/**
	 * The trap this seam exists for. {@code saveCurrent()} builds a fresh object and has to copy
	 * every setting that has no session-static holder across from {@code current()} — miss one and
	 * toggling it in the settings screen writes its default straight back to disk, silently undoing
	 * what the player just did. {@code roundTripsThroughDisk} cannot catch that: it builds its
	 * object directly and never comes through here.
	 */
	@Test
	void snapshotKeepsTheSettingsThatHaveNoSessionStatic() {
		VoxelCamConfig live = VoxelCamConfig.current();
		live.favoritesOnly = true;
		live.autoCaptureAdvancement = false;
		live.autoCaptureBossDefeat = false;
		live.autoCaptureDeath = false;
		live.autoCaptureNewDimension = false;
		live.autoCaptureCooldownSeconds = 42;
		live.captureStatusHud = false;

		VoxelCamConfig snapshot = VoxelCamConfig.snapshot();

		assertTrue(snapshot.favoritesOnly);
		assertFalse(snapshot.autoCaptureAdvancement);
		assertFalse(snapshot.autoCaptureBossDefeat);
		assertFalse(snapshot.autoCaptureDeath);
		assertFalse(snapshot.autoCaptureNewDimension);
		assertEquals(42, snapshot.autoCaptureCooldownSeconds);
		assertFalse(snapshot.captureStatusHud);
	}

	/** Interval and count live on {@code Timelapse}, like burst length. A snapshot that left
	 * them at the field defaults would write those defaults back the next time anything else
	 * was saved, undoing a ring pick or a settings click. */
	@Test
	void snapshotReadsTimelapseDefaultsOffTheSession() {
		com.thatapplefreak.voxelcam.client.screenshot.Timelapse.setIntervalTicks(40);
		com.thatapplefreak.voxelcam.client.screenshot.Timelapse.setCount(12);
		try {
			VoxelCamConfig snapshot = VoxelCamConfig.snapshot();
			assertEquals(40, snapshot.timelapseIntervalTicks);
			assertEquals(12, snapshot.timelapseCount);
		} finally {
			com.thatapplefreak.voxelcam.client.screenshot.Timelapse.setIntervalTicks(
					com.thatapplefreak.voxelcam.client.screenshot.Timelapse.DEFAULT_INTERVAL_TICKS);
			com.thatapplefreak.voxelcam.client.screenshot.Timelapse.setCount(
					com.thatapplefreak.voxelcam.client.screenshot.Timelapse.DEFAULT_COUNT);
		}
	}

	@Test
	void parseSortModeRoundTripsAValidName() {
		assertEquals(SortMode.NAME_Z_TO_A, VoxelCamConfig.parseSortMode(SortMode.NAME_Z_TO_A.name()));
	}

	@Test
	void parseSortModeFallsBackToDateNewestForGarbage() {
		assertEquals(SortMode.DATE_NEWEST, VoxelCamConfig.parseSortMode("not a real sort mode"));
		assertEquals(SortMode.DATE_NEWEST, VoxelCamConfig.parseSortMode(null));
	}
}

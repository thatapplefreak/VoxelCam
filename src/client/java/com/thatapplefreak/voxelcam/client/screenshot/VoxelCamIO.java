package com.thatapplefreak.voxelcam.client.screenshot;

import com.thatapplefreak.voxelcam.client.VoxelCamClient;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class VoxelCamIO {

	private static List<File> screenShotFiles = new ArrayList<>();
	private static File selected;

	/** How many sub-frames are folded under each burst key, from the same scan that builds
	 * {@link #screenShotFiles}. A key absent here has none. */
	private static Map<File, Integer> burstCounts = Map.of();

	/** PNG count of each timelapse folder on the main list, from the scan that listed it. */
	private static Map<File, Integer> timelapseCounts = Map.of();

	/** The frame a timelapse folder's row shows, the first PNG by name. */
	private static Map<File, File> folderCovers = Map.of();

	private VoxelCamIO() {
	}

	public static List<File> getScreenShotFiles() {
		return screenShotFiles;
	}

	public static void selectPhoto(File file) {
		selected = file;
	}

	public static File getSelectedPhoto() {
		return selected;
	}

	/**
	 * Lists .png files in the directory, ordered by {@link SortMode#current()}, filtered by a
	 * case-insensitive name match — except a burst's sub-frames, which are folded under their key
	 * rather than listed, so a burst shows as one row.
	 *
	 * <p>This runs on the render thread from {@code GuiScreenShotManager.init()}, which is re-run
	 * for every search keystroke and every window-resize event, so what it does per entry is
	 * paid tens of times during a window drag. That is why the name is lowercased once rather
	 * than per predicate, why the sort is {@link SortMode#sort} rather than a comparator, and
	 * why the extension test is not backed up by an {@code isFile()} guard: that would stat
	 * every entry — including under the name modes, which otherwise touch the disk not at all
	 * — to exclude a directory someone named {@code something.png}. Such a directory is listed
	 * and refuses to be deleted, which {@code VoxelCamIOTest} relies on.
	 *
	 * <p>The key-name lookup used to fold a sub-frame away is built from the <em>unfiltered</em>
	 * listing, not the needle-filtered one: with the needle applied first, typing something that
	 * excludes a key's own name would make all of its frames pop back into view as if they were
	 * orphaned. A frame whose key is genuinely absent — renamed or deleted — is not folded and
	 * reappears as an ordinary screenshot; that is the orphan rule, and it is what keeps a
	 * sub-frame reachable even if the two channels this mod uses to track a group (the filename
	 * tag and the PNG's embedded {@code voxelcam:burst} tags) ever disagree.
	 */
	public static void updateScreenShotFilesList(File screenshotsDir, String filter) {
		File[] filesInDir = screenshotsDir.listFiles();
		String needle = filter == null ? "" : filter.toLowerCase(Locale.ROOT);
		List<File> files = new ArrayList<>();
		Map<File, Integer> counts = new HashMap<>();

		Map<File, Integer> folderCounts = new HashMap<>();
		Map<File, File> covers = new HashMap<>();

		if (filesInDir != null) {
			Map<String, File> byLowerName = new HashMap<>();
			for (File file : filesInDir) {
				String name = file.getName().toLowerCase(Locale.ROOT);
				if (name.endsWith(".png")) {
					byLowerName.put(name, file);
				}
			}

			for (File file : filesInDir) {
				String name = file.getName().toLowerCase(Locale.ROOT);
				if (!name.endsWith(".png") || !name.contains(needle)) {
					continue;
				}
				String keyName = ScreenshotNamer.burstKeyName(name);
				File key = keyName == null ? null : byLowerName.get(keyName);
				if (key != null) {
					counts.merge(key, 1, Integer::sum);
					continue;
				}
				files.add(file);
			}
		}

		// Timelapse frames live one folder down, so the root listing above never sees them.
		// Only the screenshots root has a timelapse/ child; browsing a run lists that run
		// with the PNG scan alone.
		addTimelapseFolders(screenshotsDir, needle, files, folderCounts, covers);

		SortMode.current().sort(files);
		screenShotFiles = files;
		burstCounts = counts;
		timelapseCounts = folderCounts;
		folderCovers = covers;
	}

	/**
	 * Adds one row per non-empty run under {@code screenshots/timelapse/}. A folder matches
	 * the search when its own name matches or any frame inside it does, so a renamed frame
	 * is still findable from the main list.
	 */
	private static void addTimelapseFolders(File screenshotsDir, String needle, List<File> files,
			Map<File, Integer> folderCounts, Map<File, File> covers) {
		File root = new File(screenshotsDir, ScreenshotNamer.TIMELAPSE_FOLDER);
		File[] runs = root.listFiles();
		if (runs == null) {
			return;
		}
		for (File run : runs) {
			if (!run.isDirectory() || run.getName().toLowerCase(Locale.ROOT).endsWith(".png")) {
				continue;
			}
			List<File> frames = pngsIn(run);
			if (frames.isEmpty()) {
				continue;
			}
			boolean matched = needle.isEmpty()
					|| run.getName().toLowerCase(Locale.ROOT).contains(needle);
			if (!matched) {
				for (File frame : frames) {
					if (frame.getName().toLowerCase(Locale.ROOT).contains(needle)) {
						matched = true;
						break;
					}
				}
			}
			if (!matched) {
				continue;
			}
			files.add(run);
			folderCounts.put(run, frames.size());
			covers.put(run, frames.get(0));
		}
	}

	/** PNGs directly inside {@code dir}, sorted by name so the cover is stable. */
	private static List<File> pngsIn(File dir) {
		File[] listed = dir.listFiles();
		if (listed == null) {
			return List.of();
		}
		List<File> pngs = new ArrayList<>();
		for (File file : listed) {
			if (file.getName().toLowerCase(Locale.ROOT).endsWith(".png")) {
				pngs.add(file);
			}
		}
		pngs.sort(Comparator.comparing(file -> file.getName().toLowerCase(Locale.ROOT)));
		return pngs;
	}

	/**
	 * A run folder the main list shows. Identified by its parent being {@code timelapse},
	 * not by {@code isDirectory()} alone: a directory named {@code something.png} in the
	 * screenshots root is still the refused-delete stand-in the listing tests use.
	 */
	public static boolean isTimelapseFolder(File file) {
		if (file == null) {
			return false;
		}
		File parent = file.getParentFile();
		return parent != null
				&& ScreenshotNamer.TIMELAPSE_FOLDER.equals(parent.getName())
				&& !file.getName().toLowerCase(Locale.ROOT).endsWith(".png");
	}

	/** How many PNGs the last main-list scan found in {@code folder}, or 0. */
	public static int timelapseFrameCount(File folder) {
		return timelapseCounts.getOrDefault(folder, 0);
	}

	/** The frame a folder row previews, or null if the last scan did not list it. */
	public static File folderCover(File folder) {
		return folderCovers.get(folder);
	}

	/** Every PNG in a timelapse folder, name order, read fresh for delete, export and rename. */
	public static List<File> timelapseFrames(File folder) {
		if (folder == null) {
			return List.of();
		}
		return pngsIn(folder);
	}

	/** The frames a folder preview shows: the first {@code max} in name order. */
	public static List<File> folderPreviewFrames(File folder, int max) {
		List<File> frames = timelapseFrames(folder);
		if (frames.size() <= max) {
			return frames;
		}
		return List.copyOf(frames.subList(0, max));
	}

	/**
	 * Bytes a size sort and the caption use. A folder's own length is not its contents,
	 * so a timelapse folder sums its PNGs. An ordinary file still pays one {@code length()}.
	 */
	public static long byteSize(File file) {
		if (!isTimelapseFolder(file)) {
			return file.length();
		}
		long total = 0L;
		for (File frame : pngsIn(file)) {
			total += frame.length();
		}
		return total;
	}

	/** The image a selection stands for: a folder's cover, otherwise the file itself. */
	public static File previewFile(File selected) {
		if (!isTimelapseFolder(selected)) {
			return selected;
		}
		File cover = folderCover(selected);
		if (cover != null) {
			return cover;
		}
		List<File> frames = pngsIn(selected);
		return frames.isEmpty() ? null : frames.get(0);
	}

	/** The number of sub-frames folded under {@code key}, or 0 if it is not a burst key —
	 * never 1, since a burst of one frame has no sub-frames to fold. Free: counted from the
	 * name scan {@link #updateScreenShotFilesList} already did. */
	public static int burstFrameCount(File key) {
		return burstCounts.getOrDefault(key, 0);
	}

	/**
	 * The sub-frames folded under {@code key}, in index order, read fresh from disk. The caller
	 * is about to touch these files (the frame browser, delete, rename), so a fresh listing
	 * rather than the cached count is worth the extra directory read here.
	 */
	public static List<File> burstFrames(File screenshotsDir, File key) {
		if (key == null) {
			return List.of();
		}
		File[] filesInDir = screenshotsDir.listFiles();
		if (filesInDir == null) {
			return List.of();
		}
		String keyLower = key.getName().toLowerCase(Locale.ROOT);
		List<File> frames = new ArrayList<>();
		for (File file : filesInDir) {
			String name = file.getName().toLowerCase(Locale.ROOT);
			if (!name.endsWith(".png")) {
				continue;
			}
			if (keyLower.equals(ScreenshotNamer.burstKeyName(name))) {
				frames.add(file);
			}
		}
		frames.sort(Comparator.comparing(File::getName));
		return frames;
	}

	/**
	 * Whether {@code newName} is already taken by a file other than {@code currentFile}.
	 * A bare {@code exists()} probe answers yes for a case-only rename on macOS and Windows,
	 * where the case variant resolves to the very file being renamed — so the popup would
	 * refuse a rename that {@code File.renameTo} performs happily. {@link Files#isSameFile}
	 * asks by file identity instead, which is false for that self-match on a
	 * case-insensitive filesystem and still true for a genuine collision anywhere.
	 * A candidate that cannot be compared counts as taken: refusing is the safe direction,
	 * and the rename would fail anyway.
	 */
	public static boolean nameCollides(File screenshotsDir, String newName, File currentFile) {
		return fileCollides(new File(screenshotsDir, newName + ".png"), currentFile);
	}

	/** {@link #nameCollides} for a timelapse folder, whose name has no {@code .png}. */
	public static boolean folderNameCollides(File timelapseDir, String newName, File currentFile) {
		return fileCollides(new File(timelapseDir, newName), currentFile);
	}

	/** {@link #nameCollides} for any target file, so an animation's WebP copy is checked the
	 * same way as the PNG it travels with. */
	private static boolean fileCollides(File candidate, File currentFile) {
		if (!candidate.exists()) {
			return false;
		}
		if (currentFile == null) {
			return true;
		}
		try {
			return !Files.isSameFile(candidate.toPath(), currentFile.toPath());
		} catch (IOException e) {
			return true;
		}
	}

	/**
	 * Whether a file named {@code newName} would be folded under another screenshot as one of
	 * its burst frames: the name ends in a burst frame's tag and the key it points at exists.
	 *
	 * <p>{@link ScreenshotNamer#burstKeyName} accepts a hand-named {@code holiday_burst01.png}
	 * grouping under {@code holiday.png} because that only hides the file. A rename from the
	 * manager is different. The row the player just named vanishes into another row's
	 * filmstrip, and when it was a burst's key frame its own frames follow it to
	 * {@code <newName>_burstNN} and fold under a key the list no longer shows, since
	 * {@link #updateScreenShotFilesList} folds one level only. They are then in no row and no
	 * filmstrip, and deleting the other screenshot takes the renamed key frame with it.
	 *
	 * <p>The key is looked up the way the fold does it, by lowercased name over the directory,
	 * so the answer matches the list on a case-sensitive filesystem too. That costs a
	 * directory read, paid only for a name that already ends in the tag. {@code currentFile}
	 * does not count as the key: it will not have that name once it is renamed.
	 */
	public static boolean nameFoldsUnderAnotherScreenshot(File screenshotsDir, String newName, File currentFile) {
		String keyName = ScreenshotNamer.burstKeyName(newName.toLowerCase(Locale.ROOT) + ".png");
		if (keyName == null) {
			return false;
		}
		String[] namesInDir = screenshotsDir.list();
		if (namesInDir == null) {
			return false;
		}
		for (String name : namesInDir) {
			boolean isTheFileBeingRenamed = currentFile != null && name.equals(currentFile.getName());
			if (!isTheFileBeingRenamed && name.toLowerCase(Locale.ROOT).equals(keyName)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * {@link #nameFoldsUnderAnotherScreenshot} from the other side: whether a file named
	 * {@code newName} would become the key that a screenshot already in the folder folds
	 * under. With no {@code dragon.png}, a burst may be named {@code dragon_burst2} and is an
	 * ordinary row; naming another screenshot {@code dragon} afterwards is what hides that key
	 * frame, strands its frames and lets a delete of {@code dragon} take it. Either order ends
	 * in the same folder, so both are refused.
	 *
	 * <p>Two files that would fold under the new name are no reason to refuse. The file being
	 * renamed can be named like a frame itself ({@code dragon_burst2} to {@code dragon}): it
	 * is leaving that name. And when the new name differs from the current one only in case,
	 * whatever folds under it is this screenshot's own burst, which already does and is
	 * carried along.
	 *
	 * <p>Unlike the other direction this cannot be ruled out from the name alone, so it reads
	 * the folder every time it is asked.
	 */
	public static boolean nameTakesInAnotherScreenshot(File screenshotsDir, String newName, File currentFile) {
		String wouldBeKey = newName.toLowerCase(Locale.ROOT) + ".png";
		if (currentFile != null && wouldBeKey.equals(currentFile.getName().toLowerCase(Locale.ROOT))) {
			return false;
		}
		String[] namesInDir = screenshotsDir.list();
		if (namesInDir == null) {
			return false;
		}
		for (String name : namesInDir) {
			boolean isTheFileBeingRenamed = currentFile != null && name.equals(currentFile.getName());
			if (!isTheFileBeingRenamed && wouldBeKey.equals(ScreenshotNamer.burstKeyName(name.toLowerCase(Locale.ROOT)))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The screenshot a browser listing {@code files} should have selected, given the
	 * {@code current} one it is already showing.
	 *
	 * A screen that keeps its own copy of the selection has one that predates whatever a
	 * popup just did, since returning from a popup rebuilds it: after a rename {@code current}
	 * names a file that no longer exists, and defaulting straight to the head of the list
	 * would silently move the player onto whichever screenshot the sort happens to put first
	 * — the one the next Delete would then be aimed at. The selection {@link #rename} left
	 * here is the one that followed the file, so it gets asked before the fallback.
	 *
	 * It lives beside {@code rename} rather than in the manager so a plain JUnit test can
	 * reach it, the same reason {@link #nameCollides} is here and not in the popup.
	 */
	public static File selectionFor(List<File> files, File current) {
		if (current != null && files.contains(current)) {
			return current;
		}
		if (selected != null && files.contains(selected)) {
			return selected;
		}
		return files.isEmpty() ? null : files.get(0);
	}

	/**
	 * Drops the selection for a manager being opened rather than returned to, so that
	 * {@link #selectionFor} lands it on the head of the list: under the default sort, the
	 * screenshot the player has just taken. The selection here outlives every screen, which
	 * is what lets it follow a file across a popup's rebuild, but a new opening inherited it
	 * too — a week-old file deep in the list, which Rename, Delete and Share then acted on.
	 */
	public static void forgetSelection() {
		selected = null;
	}

	/**
	 * Renames the selected screenshot, returning the new file — or null if it did not
	 * happen, which the caller has to tell the player about: nothing here throws, the file
	 * keeps its old name, and the manager re-lists it as if nothing had been asked.
	 *
	 * <p>When the selection is a burst key, its sub-frames are carried across too: every target
	 * name (the key's and every frame's) is collision-checked up front, then the frames are
	 * renamed before the key, and a failure anywhere rolls back everything already moved. A
	 * player renaming a burst key — something they do constantly to their good shots — would
	 * otherwise shatter the group into several ungrouped rows on every rename.
	 *
	 * <p>{@code File.renameTo} rather than {@link Files#move}: move reports success without
	 * moving anything for a case-only rename on a case-insensitive filesystem, where it
	 * finds source and target are the same file — silently undoing the recapitalisation
	 * renameTo performs. The reason for a failure is lost to a bare false, so it is only
	 * ever as good as the log line below.
	 */
	public static File rename(File screenshotsDir, String newName) {
		if (selected == null) {
			return null;
		}
		if (isTimelapseFolder(selected)) {
			return renameTimelapseFolder(screenshotsDir, newName);
		}
		File target = new File(screenshotsDir, newName + ".png");
		// The names, not the Files: WinNTFileSystem compares paths with
		// compareToIgnoreCase, so File.equals would make this guard swallow the case-only
		// rename it is not meant to catch — it only exists to refuse an unchanged name.
		if (target.getName().equals(selected.getName())) {
			return null;
		}
		if (nameCollides(screenshotsDir, newName, selected)) {
			return null;
		}
		if (nameFoldsUnderAnotherScreenshot(screenshotsDir, newName, selected)
				|| nameTakesInAnotherScreenshot(screenshotsDir, newName, selected)) {
			return null;
		}

		List<File> frames = burstFrames(screenshotsDir, selected);
		List<File> frameTargets = new ArrayList<>(frames.size());
		for (File frame : frames) {
			String suffix = ScreenshotNamer.burstFrameSuffix(frame.getName());
			if (suffix == null || nameCollides(screenshotsDir, newName + suffix, frame)) {
				return null;
			}
			frameTargets.add(new File(screenshotsDir, newName + suffix + ".png"));
		}

		// An exported animation's WebP copy travels with it, checked and rolled back like a frame:
		// left behind, Share would lose it, and the old name would no longer be free to reuse.
		File webp = AnimatedPng.sharingCopyOf(selected);
		if (webp != null) {
			File webpTarget = AnimatedPng.webpBeside(target);
			if (fileCollides(webpTarget, webp)) {
				return null;
			}
			frames = new ArrayList<>(frames);
			frames.add(webp);
			frameTargets.add(webpTarget);
		}

		List<File> movedFrom = new ArrayList<>();
		List<File> movedTo = new ArrayList<>();
		for (int i = 0; i < frames.size(); i++) {
			File from = frames.get(i);
			File to = frameTargets.get(i);
			if (!from.renameTo(to)) {
				VoxelCamClient.LOGGER.error("Failed to rename {} to {} along with its group; rolling back", from, to);
				rollbackRename(movedFrom, movedTo);
				return null;
			}
			movedFrom.add(from);
			movedTo.add(to);
		}

		if (!selected.renameTo(target)) {
			if (movedTo.isEmpty()) {
				VoxelCamClient.LOGGER.error("Failed to rename {} to {}", selected, target);
			} else {
				VoxelCamClient.LOGGER.error("Failed to rename {} to {}; rolling back its burst frames", selected, target);
			}
			rollbackRename(movedFrom, movedTo);
			return null;
		}

		// The old paths: that is where the textures and claims are. The new ones hold nothing
		// yet, and releasing those instead left a renamed burst's thumbnails resident until
		// the manager closed. What ScreenshotMetadata has cached under the same paths is the
		// caller's to evict, as it is for setAsKey below.
		for (File frame : movedFrom) {
			ScreenshotImageCache.release(frame);
		}
		ScreenshotImageCache.release(selected);
		selected = target;
		return target;
	}

	/**
	 * Renames the run folder. The frames keep their own names: they are only reachable
	 * through the folder, and renaming the folder is what the row the player selected is.
	 */
	private static File renameTimelapseFolder(File timelapseDir, String newName) {
		File target = new File(timelapseDir, newName);
		if (target.getName().equals(selected.getName())) {
			return null;
		}
		if (folderNameCollides(timelapseDir, newName, selected)) {
			return null;
		}
		if (!selected.renameTo(target)) {
			VoxelCamClient.LOGGER.error("Failed to rename timelapse folder {} to {}", selected, target);
			return null;
		}
		selected = target;
		return target;
	}

	/** Undoes whichever burst-frame renames already succeeded, in reverse order, after the
	 * group rename they were part of failed partway through. */
	private static void rollbackRename(List<File> movedFrom, List<File> movedTo) {
		for (int i = movedTo.size() - 1; i >= 0; i--) {
			File from = movedFrom.get(i);
			File to = movedTo.get(i);
			if (!to.renameTo(from)) {
				VoxelCamClient.LOGGER.error("Failed to roll back {} to {} after a failed group rename", to, from);
			}
		}
	}

	/**
	 * Swaps the bytes of the selected burst key with one of its frames — the iPhone "set key
	 * photo" gesture. Only the two files' contents move; their paths, and so the whole group's
	 * structure (which one is the key, which are frames, the collapse that hides the frames),
	 * are untouched. The tags inside each file — capture order, offset from the key — are
	 * deliberately NOT rewritten to match: the name a swap changes is a presentation choice, the
	 * tags record capture history, and a future export needs the latter regardless of which
	 * frame is shown first.
	 *
	 * <p>The favorite flag is the one tag that is put back where it was. It is a chunk in the
	 * same bytes, so it changes places with them, but what the player starred is the burst: the
	 * row, the star button and favorites only all read the key's path. Left to travel, a star
	 * would end up on a frame the list folds away, where nothing shows it or can clear it.
	 *
	 * @return true if the swap happened.
	 */
	public static boolean setAsKey(File frame) {
		if (selected == null || frame == null || frame.equals(selected)) {
			return false;
		}
		boolean keyStarred = Favorite.isStarred(selected);
		boolean frameStarred = Favorite.isStarred(frame);
		File dir = selected.getParentFile();
		File tmp;
		try {
			Path tmpPath = Files.createTempFile(dir.toPath(), "voxelcam-setkey-", ".png.tmp");
			Files.delete(tmpPath);
			tmp = tmpPath.toFile();
		} catch (IOException e) {
			VoxelCamClient.LOGGER.error("Failed to reserve a swap file for Set as key", e);
			return false;
		}

		if (!selected.renameTo(tmp)) {
			VoxelCamClient.LOGGER.error("Failed to swap {} aside for Set as key", selected);
			return false;
		}
		if (!frame.renameTo(selected)) {
			VoxelCamClient.LOGGER.error("Failed to move {} into the key slot for Set as key; rolling back", frame);
			if (!tmp.renameTo(selected)) {
				VoxelCamClient.LOGGER.error("Failed to roll back {} to {} after a failed Set as key", tmp, selected);
			}
			return false;
		}
		if (!tmp.renameTo(frame)) {
			VoxelCamClient.LOGGER.error("Failed to move the old key into {} for Set as key; rolling back", frame);
			if (!selected.renameTo(frame) || !tmp.renameTo(selected)) {
				VoxelCamClient.LOGGER.error("Failed to fully roll back a failed Set as key swap between {} and {}",
						selected, frame);
			}
			return false;
		}

		// Only when they differ: equal flags already agree with their paths after the swap,
		// and a rewrite is a second chance to fail on a file that needed none.
		if (keyStarred != frameStarred) {
			restoreStar(selected, keyStarred);
			restoreStar(frame, frameStarred);
		}

		// Cache invalidation is the caller's job, the same as toggleSelectedFavorite()'s: this
		// class only touches files, and ScreenshotMetadata lives in the gui package that calls
		// into this one, not the other way around.
		ScreenshotImageCache.release(selected);
		ScreenshotImageCache.release(frame);
		return true;
	}

	/** Each path on its own, so that one file refusing the rewrite does not leave the other
	 * with the wrong flag as well. The swap itself has already happened and is not undone for
	 * this: it is logged, like any other lost star toggle. */
	private static void restoreStar(File file, boolean starred) {
		try {
			Favorite.setStarred(file, starred);
		} catch (IOException e) {
			VoxelCamClient.LOGGER.error("Failed to keep the favorite flag on {} across Set as key", file, e);
		}
	}

	/**
	 * Reads the flag back off the disk every time, deliberately. The GUI asks
	 * {@code ScreenshotMetadata.isStarred} instead, since it asks once per frame; what is
	 * left here is the ground-truth check the game test uses to prove a toggle actually
	 * reached the file rather than only the cache in front of it.
	 */
	public static boolean isSelectedFavorite() {
		File image = previewFile(selected);
		return image != null && Favorite.isStarred(image);
	}

	/**
	 * The screenshot itself is unaffected either way; losing a star toggle to a rare I/O
	 * failure is logged rather than surfaced, the same call {@code ScreenshotHandler} makes
	 * for a failed capture-context embed.
	 */
	public static void toggleSelectedFavorite() {
		File image = previewFile(selected);
		if (image == null) {
			return;
		}
		try {
			Favorite.setStarred(image, !Favorite.isStarred(image));
		} catch (IOException e) {
			VoxelCamClient.LOGGER.error("Failed to toggle the favorite flag on {}", image, e);
		}
	}

	/**
	 * Deletes the selected screenshot, reporting whether the file actually went.
	 * {@code File.delete} signals a locked, read-only or otherwise undeletable file with a
	 * bare false, so {@link Files#delete} is used for the reason and the failure is logged.
	 * The list and the selection are only touched once the file is gone: the manager
	 * re-lists the directory when a popup closes, so a row dropped from an optimistic
	 * delete would silently come back with nothing to explain it.
	 *
	 * <p>When the selection is a burst key, its sub-frames go first and the key only if every
	 * one of them actually went. Deleting the key after a frame failure would both manufacture
	 * orphans and make a "deleted" report a lie about a file that is still there; this way a
	 * partial failure leaves an honest row behind with a smaller badge.
	 *
	 * <p>The selection moves to the row after the deleted one, or the one before it when it was
	 * last, and is only cleared when it was the only row. The manager's own copy of the
	 * selection still names the deleted file when the confirm dialog hands back to it, so
	 * {@link #selectionFor} asks here next; with nothing here it took the head of the list, and
	 * a player who had scrolled down to delete one screenshot was left aiming the next Delete
	 * at the first.
	 *
	 * @param listed the rows the caller is showing, in their order. Not always {@link
	 *        #getScreenShotFiles()}: favorites only is the manager's own filter, and the next
	 *        file in the folder may be one it is not showing.
	 */
	public static boolean delete(List<File> listed) {
		if (selected == null) {
			return false;
		}
		// Worked out before anything goes: listed can be screenShotFiles itself, which loses
		// the deleted row below, and with it the place to look either side of.
		File neighbour = neighbourOf(listed, selected);
		if (isTimelapseFolder(selected)) {
			return deleteTimelapseFolder(neighbour);
		}
		File dir = selected.getParentFile();
		List<File> frames = new ArrayList<>(burstFrames(dir, selected));
		// An exported animation's WebP copy goes with it, first, for the same reason frames do.
		File webp = AnimatedPng.sharingCopyOf(selected);
		if (webp != null) {
			frames.add(webp);
		}
		for (File frame : frames) {
			try {
				Files.delete(frame.toPath());
			} catch (IOException e) {
				VoxelCamClient.LOGGER.error("Failed to delete {} along with its group", frame, e);
				return false;
			}
			ScreenshotImageCache.release(frame);
		}

		try {
			Files.delete(selected.toPath());
		} catch (IOException e) {
			VoxelCamClient.LOGGER.error("Failed to delete {}", selected, e);
			return false;
		}
		ScreenshotImageCache.release(selected);
		screenShotFiles.remove(selected);
		selected = neighbour;
		return true;
	}

	/**
	 * Deletes every file in the run, then the folder. A file that will not go stops the
	 * delete with the folder still there, the same way a burst frame that will not go
	 * leaves its key.
	 */
	private static boolean deleteTimelapseFolder(File neighbour) {
		File folder = selected;
		File[] contents = folder.listFiles();
		if (contents != null) {
			for (File file : contents) {
				try {
					Files.delete(file.toPath());
				} catch (IOException e) {
					VoxelCamClient.LOGGER.error("Failed to delete {} with its timelapse folder", file, e);
					return false;
				}
				ScreenshotImageCache.release(file);
			}
		}
		try {
			Files.delete(folder.toPath());
		} catch (IOException e) {
			VoxelCamClient.LOGGER.error("Failed to delete timelapse folder {}", folder, e);
			return false;
		}
		screenShotFiles.remove(folder);
		selected = neighbour;
		return true;
	}

	private static File neighbourOf(List<File> listed, File file) {
		int index = listed.indexOf(file);
		if (index < 0) {
			return null;
		}
		if (index + 1 < listed.size()) {
			return listed.get(index + 1);
		}
		return index > 0 ? listed.get(index - 1) : null;
	}
}

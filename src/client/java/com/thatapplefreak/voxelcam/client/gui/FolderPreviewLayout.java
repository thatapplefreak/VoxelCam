package com.thatapplefreak.voxelcam.client.gui;

import java.util.ArrayList;
import java.util.List;

/**
 * The thumbnail grid a selected timelapse folder shows in the preview. At most
 * {@link #MAX_THUMBS} frames, laid out so every cell stays inside the preview.
 *
 * <p>Beside the manager and free of Minecraft types, for the same reason
 * {@link FilmstripLayout} is: a plain JUnit test can sweep the widths.
 */
final class FolderPreviewLayout {

	static final int MAX_THUMBS = 12;
	static final int GAP = 4;
	static final int MIN_CELL = 24;

	record Cell(int x, int y, int size) {
	}

	private FolderPreviewLayout() {
	}

	/** How many thumbnails the grid shows for a folder of {@code frameCount} frames. */
	static int shownCount(int frameCount) {
		return Math.max(0, Math.min(MAX_THUMBS, frameCount));
	}

	/**
	 * Cells for {@code count} thumbnails, centred in the preview. Empty when the preview
	 * is too small for even one {@link #MIN_CELL} cell.
	 */
	static List<Cell> cells(int previewX, int previewY, int previewWidth, int previewHeight, int count) {
		int n = shownCount(count);
		if (n == 0 || previewWidth <= 0 || previewHeight <= 0) {
			return List.of();
		}
		int columns = columnsFor(n);
		int rows = (n + columns - 1) / columns;
		int size = Math.min(
				(previewWidth - GAP * (columns + 1)) / columns,
				(previewHeight - GAP * (rows + 1)) / rows);
		if (size < MIN_CELL) {
			return List.of();
		}
		int gridWidth = columns * size + (columns - 1) * GAP;
		int gridHeight = rows * size + (rows - 1) * GAP;
		int left = previewX + (previewWidth - gridWidth) / 2;
		int top = previewY + (previewHeight - gridHeight) / 2;
		List<Cell> cells = new ArrayList<>(n);
		for (int i = 0; i < n; i++) {
			int column = i % columns;
			int row = i / columns;
			cells.add(new Cell(left + column * (size + GAP), top + row * (size + GAP), size));
		}
		return cells;
	}

	private static int columnsFor(int count) {
		if (count <= 1) {
			return 1;
		}
		if (count <= 4) {
			return 2;
		}
		if (count <= 9) {
			return 3;
		}
		return 4;
	}
}

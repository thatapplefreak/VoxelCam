package com.thatapplefreak.voxelcam.client.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * A selected timelapse folder shows at most twelve thumbnails, and every cell has to
 * stay inside the preview at the narrowest window the manager lays out.
 */
class FolderPreviewLayoutTest {

	/** Same narrow preview {@link FilmstripLayoutTest} uses: scaled width 320. */
	private static final int NARROW_WIDTH = 138;
	private static final int NARROW_HEIGHT = 160;

	@Test
	void aFolderNeverShowsMoreThanTwelveThumbnails() {
		assertEquals(12, FolderPreviewLayout.shownCount(29));
		assertEquals(3, FolderPreviewLayout.shownCount(3));
		assertEquals(0, FolderPreviewLayout.shownCount(0));
	}

	@Test
	void twelveThumbnailsStayInsideTheNarrowestPreview() {
		List<FolderPreviewLayout.Cell> cells = FolderPreviewLayout.cells(10, 52, NARROW_WIDTH, NARROW_HEIGHT, 29);

		assertEquals(12, cells.size());
		for (FolderPreviewLayout.Cell cell : cells) {
			assertTrue(cell.x() >= 10, "cell starts left of the preview");
			assertTrue(cell.y() >= 52, "cell starts above the preview");
			assertTrue(cell.x() + cell.size() <= 10 + NARROW_WIDTH, "cell runs past the preview");
			assertTrue(cell.y() + cell.size() <= 52 + NARROW_HEIGHT, "cell runs below the preview");
		}
	}

	@Test
	void cellsDoNotOverlap() {
		List<FolderPreviewLayout.Cell> cells = FolderPreviewLayout.cells(0, 0, 400, 240, 12);

		for (int i = 0; i < cells.size(); i++) {
			for (int j = i + 1; j < cells.size(); j++) {
				FolderPreviewLayout.Cell a = cells.get(i);
				FolderPreviewLayout.Cell b = cells.get(j);
				boolean apart = a.x() + a.size() <= b.x() || b.x() + b.size() <= a.x()
						|| a.y() + a.size() <= b.y() || b.y() + b.size() <= a.y();
				assertTrue(apart, "cells " + i + " and " + j + " overlap");
			}
		}
	}
}

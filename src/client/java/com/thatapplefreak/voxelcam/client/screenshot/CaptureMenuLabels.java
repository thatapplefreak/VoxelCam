package com.thatapplefreak.voxelcam.client.screenshot;

/**
 * Where {@link CaptureMenuHud} puts a label's plate, and how far out each outer-ring option starts
 * being selected as a result. Renderer-free so both can be checked without a client; the HUD
 * measures the text and draws, this only does the arithmetic.
 */
final class CaptureMenuLabels {

	/** Vanilla's font is 9px tall; kept as a constant so the plate does not depend on a field. */
	static final int LINE_HEIGHT = 9;

	/** How far out the outer ring's labels sit. Past {@link CaptureMenu#OPTION_RADIUS}, and far
	 * enough that the middle option of a sideways wedge clears that wedge's own mode label:
	 * with four modes Big Screenshot sits straight right, and "fhd" met "Big Screenshot" at the
	 * old gap of 14. */
	static final int OPTION_LABEL_RADIUS = CaptureMenu.OPTION_RADIUS + 38;

	private CaptureMenuLabels() {
	}

	/** The mid-angle of option {@code option} on wedge {@code wedgeIndex}'s arc, in the convention
	 * {@link CaptureMenu#subOptionForAngle} resolves by. */
	static double optionAngle(int wedgeCount, int wedgeIndex, int optionCount, int option) {
		double wedgeWidth = Math.PI * 2 / wedgeCount;
		double optionWidth = wedgeWidth / optionCount;
		return wedgeIndex * wedgeWidth - wedgeWidth / 2 + optionWidth * (option + 0.5);
	}

	/**
	 * The plate for a label of {@code textWidth} on {@code angle}'s ray, {@code radius} out from the
	 * centre of a {@code guiWidth} by {@code guiHeight} screen, as {@code {left, top, right,
	 * bottom}}; the text is centred in it with its top at {@code top + 3}.
	 *
	 * <p>A plate that would land on vanilla's hotbar or the health and food row above it is pulled
	 * in along its own ray until it clears them. Below about 290 GUI pixels of height the outer
	 * ring's lowest labels reach that band, and 854x480 at its automatic scale is 240. Along the
	 * ray rather than straight up or sideways, so the label still points at the middle of its own
	 * arc segment. A pulled ring label lands inside {@link CaptureMenu#OPTION_RADIUS}, so its
	 * option's radius comes down to meet it ({@link #optionRadii}). The armour row above the
	 * hearts is not kept clear: at 240 high a label pulled that far would sit on the dial.
	 */
	static int[] plate(double angle, int radius, int textWidth, int guiWidth, int guiHeight) {
		int[] plate = placeOnRay(angle, radius, textWidth, guiWidth, guiHeight);
		for (int pulled = radius - 1; pulled > 0 && onHotbar(plate, guiWidth, guiHeight); pulled--) {
			plate = placeOnRay(angle, pulled, textWidth, guiWidth, guiHeight);
		}
		return plate;
	}

	/**
	 * Where each of wedge {@code wedgeIndex}'s options starts being selected, given its labels'
	 * {@code textWidths}: {@link CaptureMenu#OPTION_RADIUS}, or for an option whose label
	 * {@link #plate} pulled in, the distance from the dial's centre to the nearest point of that
	 * label's plate. So the whole label selects its option, and the option engages from the label
	 * outward with no gap below the old radius for the ring to flicker off in. The radius only
	 * ever comes down, and only for a pulled label: anything that selected an option before still
	 * selects the same one. {@code CaptureMenuHud} draws each option's arc segment at its radius.
	 */
	static int[] optionRadii(int wedgeCount, int wedgeIndex, int[] textWidths,
			int guiWidth, int guiHeight) {
		int[] radii = new int[textWidths.length];
		for (int i = 0; i < textWidths.length; i++) {
			double angle = optionAngle(wedgeCount, wedgeIndex, textWidths.length, i);
			int[] plate = ringPlate(angle, textWidths[i], guiWidth, guiHeight);
			double near = nearestDistance(plate, guiWidth, guiHeight);
			// A pulled or shifted label can sit inside OPTION_RADIUS. The option has to engage
			// where the label is, or aiming at the word the player can read selects nothing.
			radii[i] = near < CaptureMenu.OPTION_RADIUS
					? (int) Math.floor(near)
					: CaptureMenu.OPTION_RADIUS;
		}
		return radii;
	}

	/** A ring label, pulled off the hotbar along its own ray. The angle still names the option. */
	static int[] ringPlate(double angle, int textWidth, int guiWidth, int guiHeight) {
		return plate(angle, OPTION_LABEL_RADIUS, textWidth, guiWidth, guiHeight);
	}

	/**
	 * The mode label, slid sideways when a ring label pulled off the hotbar landed on it. With
	 * four modes the burst wedge points straight down, and those pulled labels sit in the one
	 * band between the dial and the hotbar — the same band the mode label uses. The ring labels
	 * stay on their rays, so the angle still names the option; only the mode name moves.
	 */
	static int[] modePlate(int wedgeCount, int wedgeIndex, int modeWidth, int[][] obstacles,
			int guiWidth, int guiHeight) {
		double angle = wedgeIndex * Math.PI * 2 / wedgeCount;
		int[] mode = plate(angle, CaptureMenuHud.RADIUS + CaptureMenuHud.LABEL_GAP, modeWidth, guiWidth, guiHeight);
		if (!overlapsAny(mode, obstacles)) {
			return mode;
		}
		for (int dir : new int[] { -1, 1 }) {
			for (int step = 1; step < guiWidth; step++) {
				int shift = dir * step;
				int[] moved = { mode[0] + shift, mode[1], mode[2] + shift, mode[3] };
				if (moved[0] < 2 || moved[2] > guiWidth - 2) {
					break;
				}
				if (!overlapsAny(moved, obstacles) && !onHotbar(moved, guiWidth, guiHeight)) {
					return moved;
				}
			}
		}
		return mode;
	}

	private static boolean overlapsAny(int[] plate, int[][] others) {
		for (int[] other : others) {
			if (intersects(plate, other)) {
				return true;
			}
		}
		return false;
	}

	private static boolean intersects(int[] a, int[] b) {
		return a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3];
	}

	/** From the dial's centre, the aim offset's origin, to the closest point of {@code plate}. */
	static double nearestDistance(int[] plate, int guiWidth, int guiHeight) {
		double centreX = guiWidth / 2;
		double centreY = guiHeight / 2;
		double x = Math.max(plate[0], Math.min(plate[2], centreX));
		double y = Math.max(plate[1], Math.min(plate[3], centreY));
		return Math.hypot(x - centreX, y - centreY);
	}

	private static int[] placeOnRay(double angle, int radius, int textWidth, int guiWidth, int guiHeight) {
		int half = textWidth / 2 + 4;
		int x = guiWidth / 2 + (int) Math.round(Math.sin(angle) * radius);
		int y = guiHeight / 2 - (int) Math.round(Math.cos(angle) * radius) - LINE_HEIGHT / 2;
		// Clamped to the screen so a wedge pointing sideways cannot push its label off it.
		x = Math.max(half + 2, Math.min(guiWidth - half - 2, x));
		y = Math.max(2, Math.min(guiHeight - LINE_HEIGHT - 4, y));
		return new int[] {x - half, y - 3, x + half, y + LINE_HEIGHT + 1};
	}

	/** Vanilla's {@code Hud}: a 182-wide hotbar centred at the bottom, hearts and food from
	 * {@code guiHeight - 39} down to it. */
	private static boolean onHotbar(int[] plate, int guiWidth, int guiHeight) {
		return plate[0] < guiWidth / 2 + 91 && plate[2] > guiWidth / 2 - 91 && plate[3] > guiHeight - 39;
	}
}

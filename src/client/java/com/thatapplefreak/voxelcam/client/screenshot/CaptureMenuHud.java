package com.thatapplefreak.voxelcam.client.screenshot;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Draws the radial capture menu while {@link CaptureMenu#isOpen()}. Kept separate from the state
 * machine so that one stays renderer-free and unit-testable without a GL context.
 *
 * <p>This is the first thing in VoxelCam to draw during gameplay rather than inside a {@code
 * Screen}. {@code HudMixin} calls it from the tail of {@code Hud.extractRenderState}, which fits the
 * same retained-mode extraction model the rest of the GUI uses — the HUD hands out the very same
 * {@code GuiGraphicsExtractor} the manager's screens extract into. It was a Fabric {@code
 * HudElement} until 2.5.0. Those are extracted inside {@code Hud}'s F1 branch, and this method is
 * also the only thing that feeds {@link CaptureMenu#setAimOffset}, so with the HUD hidden the menu
 * opened unseen and every release took a plain screenshot. The tail runs last, so the dial still
 * sits over the hotbar and bars.
 *
 * <p>The dial is rasterised on a {@link #CELL}-pixel grid rather than drawn as smooth geometry: the
 * extractor fills axis-aligned rectangles and nothing else, and stepping in visible chunks is what
 * makes it read as part of the game rather than as an overlay drawn on top of it. Each row emits
 * one fill per run of like-coloured cells, so a whole dial costs a couple of hundred rectangles.
 */
public final class CaptureMenuHud {

	static final int RADIUS = 58;
	/** Grid step. Larger reads chunkier; the dial is quantised to this in both axes. */
	private static final int CELL = 3;
	private static final int RING_THICKNESS = 4;
	static final int LABEL_GAP = 12;

	/** Thinner than the main dial's ring: the outer ring is a second, lesser signal, not
	 * another thing competing for the eye with the mode the player already committed to. */
	private static final int OPTION_RING_THICKNESS = 3;

	private static final int TRANSPARENT = 0;
	private static final int SECTOR = 0x88101010;
	private static final int SECTOR_AIMED = 0xAA4A90E2;
	private static final int RING = 0xFFE8E8E8;
	private static final int DIVIDER = 0xBB000000;
	private static final int LABEL_PLATE = 0xCC101010;
	private static final int LABEL_PLATE_AIMED = 0xEE4A90E2;
	private static final int LABEL_TEXT = 0xFFBBBBBB;
	private static final int LABEL_TEXT_AIMED = 0xFFFFFFFF;

	private CaptureMenuHud() {
	}

	public static void extractRenderState(GuiGraphicsExtractor graphics) {
		if (!CaptureMenu.isOpen()) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		int centerX = graphics.guiWidth() / 2;
		int centerY = graphics.guiHeight() / 2;

		// Scaled positions, so the aim offset lands in the same space the wedges are laid out in.
		double mouseX = client.mouseHandler.getScaledXPos(client.getWindow());
		double mouseY = client.mouseHandler.getScaledYPos(client.getWindow());
		CaptureMenu.Mode[] modes = CaptureMenu.Mode.values();
		// Laid out before the aim is read, from the same widths and screen the labels below are
		// placed with, so the ring a release commits is the ring that is drawn.
		int[][] optionRadii = new int[modes.length][];
		for (CaptureMenu.Mode mode : modes) {
			int[] widths = optionLabelsFor(mode).stream().mapToInt(client.font::width).toArray();
			optionRadii[mode.ordinal()] = CaptureMenuLabels.optionRadii(modes.length, mode.ordinal(), widths,
					graphics.guiWidth(), graphics.guiHeight());
		}
		CaptureMenu.setAimOffset(mouseX - centerX, mouseY - centerY, optionRadii);

		CaptureMenu.Mode aimedMode = CaptureMenu.aimedMode();
		int aimed = aimedMode.ordinal();

		extractDial(graphics, centerX, centerY, modes.length, aimed);

		List<int[]> obstacles = new ArrayList<>();
		for (int i = 0; i < modes.length; i++) {
			List<String> options = optionLabelsFor(modes[i]);
			for (int o = 0; o < options.size(); o++) {
				obstacles.add(CaptureMenuLabels.ringPlate(
						CaptureMenuLabels.optionAngle(modes.length, i, options.size(), o),
						client.font.width(options.get(o)), graphics.guiWidth(), graphics.guiHeight()));
			}
		}
		for (int i = 0; i < modes.length; i++) {
			Component label = Component.translatable(labelKey(modes[i]));
			int[] plate = CaptureMenuLabels.modePlate(modes.length, i, client.font.width(label),
					obstacles.toArray(int[][]::new), graphics.guiWidth(), graphics.guiHeight());
			obstacles.add(plate);
			boolean lit = i == aimed;
			graphics.fill(plate[0], plate[1], plate[2], plate[3], lit ? LABEL_PLATE_AIMED : LABEL_PLATE);
			graphics.centeredText(client.font, label, (plate[0] + plate[2]) / 2, plate[1] + 3,
					lit ? LABEL_TEXT_AIMED : LABEL_TEXT);
		}

		// Only drawn once the cursor has actually reached the aimed option's radius — aimedOption
		// returns -1 both short of that and for a mode with no options, so this single check
		// covers both without the HUD needing to know which one applies.
		int aimedOption = CaptureMenu.aimedOption();
		if (aimedOption >= 0) {
			extractOptionRing(graphics, client, centerX, centerY, aimedMode, aimedOption,
					optionRadii[aimedMode.ordinal()]);
		}
	}

	/**
	 * The dial itself: sector fills, the aimed sector picked out, the outer ring and the dividers
	 * between wedges, all decided per cell and emitted as runs. There is deliberately no marker on
	 * the dead zone — the selection is already shown by which sector is lit, and a hub circle in
	 * the middle of a two-wedge dial just reads as a button.
	 */
	private static void extractDial(GuiGraphicsExtractor graphics, int centerX, int centerY,
			int wedges, int aimed) {
		for (int top = -RADIUS; top <= RADIUS; top += CELL) {
			int runStart = 0;
			int runColor = TRANSPARENT;

			for (int left = -RADIUS; left <= RADIUS; left += CELL) {
				int color = cellColor(left + CELL / 2.0, top + CELL / 2.0, wedges, aimed);
				if (color != runColor) {
					emitRun(graphics, centerX, centerY, runStart, left, top, runColor);
					runStart = left;
					runColor = color;
				}
			}
			emitRun(graphics, centerX, centerY, runStart, RADIUS + CELL, top, runColor);
		}
	}

	private static void emitRun(GuiGraphicsExtractor graphics, int centerX, int centerY,
			int from, int to, int top, int color) {
		if (color != TRANSPARENT && to > from) {
			graphics.fill(centerX + from, centerY + top, centerX + to, centerY + top + CELL, color);
		}
	}

	private static int cellColor(double dx, double dy, int wedges, int aimed) {
		double distance = Math.sqrt(dx * dx + dy * dy);
		if (distance > RADIUS) {
			return TRANSPARENT;
		}
		if (distance > RADIUS - RING_THICKNESS) {
			return RING;
		}

		double wedge = Math.PI * 2 / wedges;
		// Same convention CaptureMenu resolves by: 0 points up and wedge 0 is centred on it.
		double angle = Math.atan2(dx, -dy);

		// Boundaries sit half a wedge off the mid-angles. Scaling the angular gap by the radius
		// keeps a divider the same width all the way out instead of fanning open.
		double past = (((angle + wedge / 2) % wedge) + wedge) % wedge;
		if (distance * Math.min(past, wedge - past) < CELL) {
			return DIVIDER;
		}

		return CaptureMenu.wedgeForAngle(angle, wedges) == aimed ? SECTOR_AIMED : SECTOR;
	}

	/**
	 * The aimed mode's own sub-option arc, rasterised the same run-per-row way {@link
	 * #extractDial} is — but only that one wedge's slice of the ring, not the full circle:
	 * showing options at this radius for every mode at once would read as though all three had
	 * them, when only {@code BIG_SCREENSHOT} and {@code BURST} do. Bounded to {@link
	 * CaptureMenu#OPTION_RADIUS}, the largest any option's {@code radii} entry can be, rather than
	 * the dial's own {@code RADIUS}, so this is a second,
	 * separate scan rather than widening the main dial's — paid only while actually aimed past
	 * it, not on every open-menu frame.
	 */
	private static void extractOptionRing(GuiGraphicsExtractor graphics, Minecraft client,
			int centerX, int centerY, CaptureMenu.Mode aimedMode, int aimedOption, int[] radii) {
		List<String> options = optionLabelsFor(aimedMode);
		if (options.isEmpty()) {
			return;
		}
		int wedgeCount = CaptureMenu.Mode.values().length;
		int wedgeIndex = aimedMode.ordinal();

		int radius = CaptureMenu.OPTION_RADIUS;
		for (int top = -radius; top <= radius; top += CELL) {
			int runStart = 0;
			int runColor = TRANSPARENT;
			for (int left = -radius; left <= radius; left += CELL) {
				int color = optionCellColor(left + CELL / 2.0, top + CELL / 2.0,
						wedgeCount, wedgeIndex, radii, aimedOption);
				if (color != runColor) {
					emitRun(graphics, centerX, centerY, runStart, left, top, runColor);
					runStart = left;
					runColor = color;
				}
			}
			emitRun(graphics, centerX, centerY, runStart, radius + CELL, top, runColor);
		}

		for (int i = 0; i < options.size(); i++) {
			Component label = Component.literal(options.get(i));
			int[] plate = CaptureMenuLabels.ringPlate(
					CaptureMenuLabels.optionAngle(wedgeCount, wedgeIndex, options.size(), i),
					client.font.width(label), graphics.guiWidth(), graphics.guiHeight());
			boolean aimed = i == aimedOption;
			graphics.fill(plate[0], plate[1], plate[2], plate[3], aimed ? LABEL_PLATE_AIMED : LABEL_PLATE);
			graphics.centeredText(client.font, label, (plate[0] + plate[2]) / 2, plate[1] + 3,
					aimed ? LABEL_TEXT_AIMED : LABEL_TEXT);
		}
	}

	private static int optionCellColor(double dx, double dy, int wedgeCount, int wedgeIndex,
			int[] radii, int aimedOption) {
		double angle = Math.atan2(dx, -dy);
		if (CaptureMenu.wedgeForAngle(angle, wedgeCount) != wedgeIndex) {
			// Only the aimed wedge's own arc is drawn; elsewhere at this radius stays blank
			// rather than implying every mode has options here.
			return TRANSPARENT;
		}

		// Each option's segment sits at that option's own radius, the one CaptureMenu selects it
		// from: OPTION_RADIUS, or closer in where its label had to be pulled off the hotbar.
		int optionCount = radii.length;
		int option = CaptureMenu.subOptionForAngle(angle, wedgeCount, wedgeIndex, optionCount);
		double distance = Math.sqrt(dx * dx + dy * dy);
		int radius = radii[option];
		if (distance > radius || distance < radius - OPTION_RING_THICKNESS) {
			return TRANSPARENT;
		}

		double wedgeWidth = Math.PI * 2 / wedgeCount;
		double wedgeCenter = wedgeIndex * wedgeWidth;
		double optionWidth = wedgeWidth / optionCount;
		for (int boundary = 1; boundary < optionCount; boundary++) {
			double boundaryAngle = wedgeCenter - wedgeWidth / 2 + optionWidth * boundary;
			double boundaryDiff = angularDifference(angle, boundaryAngle);
			if (distance * Math.abs(boundaryDiff) < CELL) {
				return DIVIDER;
			}
		}

		return option == aimedOption ? SECTOR_AIMED : SECTOR;
	}

	/** The signed angular distance from {@code b} to {@code a}, normalised to {@code (-pi, pi]}
	 * — sin/cos rather than a modulo, so it never has to reason about which side of a
	 * wrap-around point either angle sits on. */
	private static double angularDifference(double a, double b) {
		double diff = a - b;
		return Math.atan2(Math.sin(diff), Math.cos(diff));
	}

	/** The ring's option labels for {@code mode} — empty for {@code SCREENSHOT}, which has
	 * none. Reads {@code Burst}/{@code BigScreenshotSize}'s own {@code DIAL_OPTIONS} directly
	 * rather than a copy, so the ring can never show a value the mode itself would not apply. */
	private static List<String> optionLabelsFor(CaptureMenu.Mode mode) {
		return switch (mode) {
			case SCREENSHOT -> List.of();
			case BIG_SCREENSHOT -> BigScreenshotSize.DIAL_OPTIONS.stream().map(BigScreenshotSize::token).toList();
			case BURST -> Arrays.stream(Burst.DIAL_OPTIONS)
					.mapToObj(seconds -> Component.translatable("voxelcam.burst.seconds", seconds).getString()).toList();
			case TIMELAPSE -> Timelapse.isRunning() ? List.of()
					: Arrays.stream(Timelapse.DIAL_OPTIONS)
							.mapToObj(ticks -> Component.translatable("voxelcam.timelapse.ticks", ticks).getString())
							.toList();
		};
	}

	/**
	 * Labels float outside the ring on their wedge's mid-angle, on a plate cut to the text rather
	 * than to a fixed box — a box sized in advance is what let longer names spill past their own
	 * edges. {@link CaptureMenuLabels#plate} decides where, including keeping it on screen and off
	 * vanilla's hotbar. {@code radius} is the mode dial's own {@code RADIUS + LABEL_GAP} for a mode
	 * label, or {@link CaptureMenuLabels#OPTION_LABEL_RADIUS} for one of the ring's.
	 */
	private static void extractLabel(GuiGraphicsExtractor graphics, Minecraft client, double angle,
			Component label, boolean aimed, int radius) {
		int[] plate = CaptureMenuLabels.plate(angle, radius, client.font.width(label),
				graphics.guiWidth(), graphics.guiHeight());
		graphics.fill(plate[0], plate[1], plate[2], plate[3], aimed ? LABEL_PLATE_AIMED : LABEL_PLATE);
		graphics.centeredText(client.font, label, (plate[0] + plate[2]) / 2, plate[1] + 3,
				aimed ? LABEL_TEXT_AIMED : LABEL_TEXT);
	}

	private static String labelKey(CaptureMenu.Mode mode) {
		return switch (mode) {
			case SCREENSHOT -> "voxelcam.capturemenu.screenshot";
			case BIG_SCREENSHOT -> "voxelcam.capturemenu.bigscreenshot";
			case BURST -> "voxelcam.capturemenu.burst";
			case TIMELAPSE -> Timelapse.isRunning()
					? "voxelcam.capturemenu.timelapse.stop"
					: "voxelcam.capturemenu.timelapse";
		};
	}
}

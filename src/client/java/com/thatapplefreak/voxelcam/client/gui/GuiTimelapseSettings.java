package com.thatapplefreak.voxelcam.client.gui;

import com.thatapplefreak.voxelcam.client.VoxelCamConfig;
import com.thatapplefreak.voxelcam.client.screenshot.Timelapse;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * The interval and count the capture menu starts a timelapse with. Its own screen rather than
 * two more rows on {@link GuiSettings}: that screen is already at the height a fifth row can
 * spare, and these two belong together the way the automatic-capture toggles do.
 *
 * <p>The command still takes any interval and count in range. These steppers cover the same
 * range, five ticks and one frame at a time, so a value the command set is still reachable
 * and still shown.
 */
public class GuiTimelapseSettings extends Screen {

	private static final int ROW_WIDTH = 200;
	private static final int ROW_HEIGHT = 20;
	/** Wider than the burst steppers: these labels are "-5" and "+1", and a game test finds a
	 * button by its translated label. Two rows both labelled "+" would make the count click
	 * land on the interval button. */
	private static final int STEP_BUTTON_SIZE = 28;
	private static final int ROW_GAP = 28;
	/** One quarter-second. Fine enough to land on the ring's options, coarse enough that the
	 * hour-long maximum is not thousands of clicks away from the default. */
	private static final int INTERVAL_STEP = 5;

	private final Screen parent;

	private Button intervalMinusButton;
	private Button intervalPlusButton;
	private Button countMinusButton;
	private Button countPlusButton;
	private int intervalRowY;
	private int countRowY;

	public GuiTimelapseSettings(Screen parent) {
		super(Component.translatable("voxelcam.timelapse.settings"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int centerX = width / 2;
		intervalRowY = height / 2 - ROW_GAP;
		countRowY = intervalRowY + ROW_GAP;
		int doneY = countRowY + ROW_GAP + 16;

		intervalMinusButton = addRenderableWidget(
				Button.builder(Component.translatable("voxelcam.settings.timelapseintervalminus"),
								b -> adjustInterval(-INTERVAL_STEP))
						.bounds(centerX - ROW_WIDTH / 2, intervalRowY, STEP_BUTTON_SIZE, ROW_HEIGHT).build());
		intervalMinusButton.setTooltip(Tooltip.create(Component.translatable("voxelcam.tooltip.timelapseintervaldown")));
		intervalPlusButton = addRenderableWidget(
				Button.builder(Component.translatable("voxelcam.settings.timelapseintervalplus"),
								b -> adjustInterval(INTERVAL_STEP))
						.bounds(centerX + ROW_WIDTH / 2 - STEP_BUTTON_SIZE, intervalRowY, STEP_BUTTON_SIZE, ROW_HEIGHT)
						.build());
		intervalPlusButton.setTooltip(Tooltip.create(Component.translatable("voxelcam.tooltip.timelapseintervalup")));

		countMinusButton = addRenderableWidget(
				Button.builder(Component.translatable("voxelcam.settings.timelapsecountminus"), b -> adjustCount(-1))
						.bounds(centerX - ROW_WIDTH / 2, countRowY, STEP_BUTTON_SIZE, ROW_HEIGHT).build());
		countMinusButton.setTooltip(Tooltip.create(Component.translatable("voxelcam.tooltip.timelapsecountdown")));
		countPlusButton = addRenderableWidget(
				Button.builder(Component.translatable("voxelcam.settings.timelapsecountplus"), b -> adjustCount(1))
						.bounds(centerX + ROW_WIDTH / 2 - STEP_BUTTON_SIZE, countRowY, STEP_BUTTON_SIZE, ROW_HEIGHT)
						.build());
		countPlusButton.setTooltip(Tooltip.create(Component.translatable("voxelcam.tooltip.timelapsecountup")));

		addRenderableWidget(Button.builder(Component.translatable("voxelcam.done"), b -> onClose())
				.bounds(centerX - ROW_WIDTH / 2, doneY, ROW_WIDTH, ROW_HEIGHT).build());

		updateButtons();
	}

	private void adjustInterval(int delta) {
		Timelapse.setIntervalTicks(Timelapse.getIntervalTicks() + delta);
		VoxelCamConfig.saveCurrent();
		updateButtons();
	}

	private void adjustCount(int delta) {
		Timelapse.setCount(Timelapse.getCount() + delta);
		VoxelCamConfig.saveCurrent();
		updateButtons();
	}

	private void updateButtons() {
		intervalMinusButton.active = Timelapse.getIntervalTicks() > Timelapse.MIN_INTERVAL_TICKS;
		intervalPlusButton.active = Timelapse.getIntervalTicks() < Timelapse.MAX_INTERVAL_TICKS;
		countMinusButton.active = Timelapse.getCount() > 1;
		countPlusButton.active = Timelapse.getCount() < Timelapse.MAX_COUNT;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor context) {
		super.extractRenderState(context);

		context.centeredText(font, title, width / 2, 14, 0xFFFFFFFF);
		context.centeredText(font,
				Component.translatable("voxelcam.settings.timelapseinterval", Timelapse.getIntervalTicks()),
				width / 2, intervalRowY + 6, 0xFFFFFFFF);
		context.centeredText(font, Component.translatable("voxelcam.settings.timelapsecount", Timelapse.getCount()),
				width / 2, countRowY + 6, 0xFFFFFFFF);
	}

	@Override
	public void onClose() {
		minecraft.setScreenAndShow(parent);
	}
}

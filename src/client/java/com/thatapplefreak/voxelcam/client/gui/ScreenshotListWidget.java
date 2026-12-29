package com.thatapplefreak.voxelcam.client.gui;

import com.thatapplefreak.voxelcam.client.VoxelCamClient;
import com.thatapplefreak.voxelcam.client.screenshot.ScreenshotImageCache;
import com.thatapplefreak.voxelcam.client.screenshot.VoxelCamIO;
import java.io.File;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Scrolling screenshot list. Extends the vanilla entry list so scrollbar,
 * mouse wheel, and keyboard navigation come for free rather than being
 * hand-rolled with paging buttons.
 */
public class ScreenshotListWidget extends ObjectSelectionList<ScreenshotListWidget.ScreenshotEntry> {

	public static final int ROW_HEIGHT = 32;
	private static final int THUMBNAIL_WIDTH = 44;
	private static final Identifier STAR_TEXTURE = Identifier.fromNamespaceAndPath(VoxelCamClient.MOD_ID, "textures/star.png");
	private static final int BADGE_SIZE = 10;
	private static final int BADGE_TEXTURE_SIZE = 16;
	private static final int BADGE_GOLD = 0xFFFFD700;
	// Compiled once rather than per String.replaceFirst call: an entry is built for every
	// file in the folder, and rebuildWidgets() rebuilds the lot on resize and on every
	// popup return. Case-sensitive, unlike ScreenshotMetadata's (?i) version — narration
	// has always read a "shot.PNG" out with its extension and this is not the change that
	// should alter that.
	private static final Pattern PNG_SUFFIX = Pattern.compile("\\.png$");

	private final Consumer<File> onSelected;
	private final Consumer<File> onOpen;

	public ScreenshotListWidget(Minecraft client, int width, int height, int y, Consumer<File> onSelected,
			Consumer<File> onOpen) {
		super(client, width, height, y, ROW_HEIGHT);
		this.onSelected = onSelected;
		this.onOpen = onOpen;
	}

	public void setScreenshots(List<File> files, File selected) {
		clearEntries();
		ScreenshotEntry toSelect = null;
		for (File file : files) {
			ScreenshotEntry entry = new ScreenshotEntry(file);
			addEntry(entry);
			if (file.equals(selected)) {
				toSelect = entry;
			}
		}
		if (toSelect != null) {
			setSelected(toSelect);
		}
	}

	@Override
	public void setSelected(ScreenshotEntry entry) {
		super.setSelected(entry);
		onSelected.accept(entry == null ? null : entry.file);
	}

	@Override
	public int getRowWidth() {
		return getWidth() - 12;
	}

	public class ScreenshotEntry extends ObjectSelectionList.Entry<ScreenshotEntry> {

		private final File file;
		private final String displayName;

		ScreenshotEntry(File file) {
			this.file = file;
			this.displayName = PNG_SUFFIX.matcher(file.getName()).replaceFirst("");
		}

		@Override
		public Component getNarration() {
			return Component.literal(displayName);
		}

		@Override
		public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent click, boolean doubled) {
			ScreenshotListWidget.this.setSelected(this);
			// A second click opens the run. The first click only selects, so a player
			// can preview the folder without leaving the main list.
			if (doubled && VoxelCamIO.isTimelapseFolder(file)) {
				onOpen.accept(file);
			}
			return true;
		}

		@Override
		public void extractContent(GuiGraphicsExtractor context, boolean hovered) {
			int x = getContentX();
			int y = getContentY();
			int rowWidth = getContentWidth();

			int thumbHeight = ROW_HEIGHT - CONTENT_PADDING * 2;
			int thumbX = x + CONTENT_PADDING;
			int thumbY = y + CONTENT_PADDING;

			File image = VoxelCamIO.isTimelapseFolder(file) ? VoxelCamIO.folderCover(file) : file;
			ScreenshotImageCache.Loaded thumb = image == null ? null : ScreenshotImageCache.get(image, true);
			// Dark plate behind every thumbnail so loading, failed, and letterboxed
			// images all occupy the same footprint instead of the row jumping around.
			context.fill(thumbX, thumbY, thumbX + THUMBNAIL_WIDTH, thumbY + thumbHeight, 0xFF1A1A1A);
			if (thumb != null) {
				float scale = Math.min((float) THUMBNAIL_WIDTH / thumb.width(), (float) thumbHeight / thumb.height());
				int drawWidth = Math.max(1, Math.round(thumb.width() * scale));
				int drawHeight = Math.max(1, Math.round(thumb.height() * scale));
				context.blit(GuiPipeline.TEXTURED, thumb.id(),
						thumbX + (THUMBNAIL_WIDTH - drawWidth) / 2, thumbY + (thumbHeight - drawHeight) / 2,
						0F, 0F, drawWidth, drawHeight, thumb.width(), thumb.height(), thumb.width(), thumb.height());
			}
			// Badge only appears when starred — an empty corner already reads as "not
			// starred" without a dim placeholder cluttering every other row.
			if (ScreenshotMetadata.isStarred(file)) {
				// blit's params are (u, v, width, height, srcWidth, srcHeight, texW, texH):
				// the draw size comes before the sampled region size, not after — swapping
				// them samples a corner of the icon and stretches it, not the whole star.
				context.blit(GuiPipeline.TEXTURED, STAR_TEXTURE,
						thumbX + THUMBNAIL_WIDTH - BADGE_SIZE - 1, thumbY + 1,
						0F, 0F, BADGE_SIZE, BADGE_SIZE, BADGE_TEXTURE_SIZE, BADGE_TEXTURE_SIZE,
						BADGE_TEXTURE_SIZE, BADGE_TEXTURE_SIZE, BADGE_GOLD);
			}
			// The star owns the top-right corner, so the burst count takes the opposite one.
			// Text on a fill plate rather than a texture: it needs to say how many, which an
			// icon cannot, and it ships nothing new to the texture atlas. Counts the whole
			// group (the key plus its frames), matching the length a burst announces in chat.
			int frameCount = VoxelCamIO.isTimelapseFolder(file)
					? VoxelCamIO.timelapseFrameCount(file)
					: VoxelCamIO.burstFrameCount(file);
			if (frameCount > 0) {
				var font = Minecraft.getInstance().font;
				// A burst badge counts the key plus its frames. A timelapse folder's count
				// is already every frame, because the folder itself is not a screenshot.
				String label = Integer.toString(VoxelCamIO.isTimelapseFolder(file) ? frameCount : frameCount + 1);
				int labelWidth = font.width(label);
				int plateLeft = thumbX + THUMBNAIL_WIDTH - labelWidth - 3;
				int plateTop = thumbY + thumbHeight - BADGE_SIZE + 1;
				context.fill(plateLeft, plateTop, thumbX + THUMBNAIL_WIDTH, thumbY + thumbHeight, 0xCC101010);
				context.text(font, Component.literal(label), plateLeft + 1, plateTop + 1, 0xFFFFFFFF);
			}

			int textX = thumbX + THUMBNAIL_WIDTH + 6;
			int textWidth = Math.max(0, x + rowWidth - textX - CONTENT_PADDING);
			var textRenderer = Minecraft.getInstance().font;

			// Fitted by whole facts rather than cut at the pixel: a cut that lands mid-fact turned
			// "95 KB" into "95", and the narrowest row is the default window's.
			ScreenshotMetadata.DisplayName displayName = ScreenshotMetadata.displayNameParts(file);
			String name = CaptionFit.fit(CaptionFit.rowName(displayName.day(), displayName.name()),
					CaptionFit.NAME_SEPARATOR, textWidth, textRenderer::width);
			context.text(textRenderer, Component.literal(name), textX, y + 6, 0xFFFFFFFF);

			ScreenshotMetadata.Dimensions size = ScreenshotMetadata.dimensions(file);
			String subtitle = CaptionFit.fit(CaptionFit.rowFacts(
							size == null ? null : size.width() + "×" + size.height(), ScreenshotMetadata.fileSize(file)),
					CaptionFit.ROW_SEPARATOR, textWidth, textRenderer::width);
			context.text(textRenderer,
					Component.literal(subtitle).withStyle(ChatFormatting.GRAY),
					textX, y + 18, 0xFFA0A0A0);
		}
	}
}

package com.thatapplefreak.voxelcam.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.thatapplefreak.voxelcam.client.gui.GuiScreenShotManager;
import com.thatapplefreak.voxelcam.client.screenshot.VoxelCamIO;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.contents.TranslatableContents;

/**
 * A timelapse run is one folder row. Enter opens it, Escape returns, and the Folder button
 * stays the screenshots folder on disk while that row is selected.
 */
public class TimelapseFolderTest implements FabricClientGameTest {

	@Override
	public void runTest(ClientGameTestContext context) {
		context.waitForScreen(TitleScreen.class);

		File dir = context.computeOnClient(client ->
				new File(client.gameDirectory, "voxelcam-timelapse-folder-shots"));
		File run = writeRun(dir);

		GuiScreenShotManager manager = context.computeOnClient(client -> new GuiScreenShotManager(dir));
		context.runOnClient(client -> VoxelCamIO.selectPhoto(run));
		context.setScreen(() -> manager);
		context.waitForScreen(GuiScreenShotManager.class);
		// The folder preview decodes its thumbnails off-thread; a frame of the grid is what
		// catches a preview that throws while they are still loading.
		context.waitTicks(20);

		String listed = context.computeOnClient(client -> {
			List<File> files = VoxelCamIO.getScreenShotFiles();
			if (files.size() != 2 || !files.contains(run)) {
				return "the main list should show the run folder and the plain screenshot, listed " + files;
			}
			Button folder = button(client.gui.screen(), "voxelcam.openscreenshotsfolder.short");
			if (!folder.isVisible()) {
				return "selecting a timelapse folder should leave the Folder button on the screenshots folder";
			}
			Button back = button(client.gui.screen(), "voxelcam.timelapse.back");
			if (back.isVisible()) {
				return "Back should stay hidden until the folder is open";
			}
			return null;
		});
		if (listed != null) {
			throw new AssertionError(listed);
		}

		context.getInput().pressKey(InputConstants.KEY_RETURN);
		context.waitTicks(5);
		String opened = context.computeOnClient(client -> {
			List<File> files = VoxelCamIO.getScreenShotFiles();
			if (files.size() != 2 || files.stream().anyMatch(VoxelCamIO::isTimelapseFolder)) {
				return "opening the folder should list its frames, listed " + files;
			}
			if (!button(client.gui.screen(), "voxelcam.timelapse.back").isVisible()) {
				return "opening the folder should show Back";
			}
			if (button(client.gui.screen(), "voxelcam.openscreenshotsfolder.short").isVisible()) {
				return "the Folder button should give way to Back while the folder is open";
			}
			return null;
		});
		if (opened != null) {
			throw new AssertionError(opened);
		}

		context.getInput().pressKey(InputConstants.KEY_ESCAPE);
		context.waitTicks(5);
		String back = context.computeOnClient(client -> {
			if (!(client.gui.screen() instanceof GuiScreenShotManager)) {
				return "Escape inside a timelapse folder should return to the main list, not close the manager";
			}
			List<File> files = VoxelCamIO.getScreenShotFiles();
			if (files.size() != 2 || !files.contains(run)) {
				return "leaving the folder should list the run folder again, listed " + files;
			}
			if (!run.equals(VoxelCamIO.getSelectedPhoto())) {
				return "leaving the folder should select the folder that was open";
			}
			return null;
		});
		if (back != null) {
			throw new AssertionError(back);
		}

		context.runOnClient(client -> VoxelCamIO.selectPhoto(null));
		context.setScreen(TitleScreen::new);
		context.waitForScreen(TitleScreen.class);
	}

	private static Button button(Screen screen, String translationKey) {
		for (GuiEventListener child : screen.children()) {
			if (child instanceof Button button
					&& button.getMessage().getContents() instanceof TranslatableContents contents
					&& contents.getKey().equals(translationKey)) {
				return button;
			}
		}
		throw new AssertionError("the manager should have a " + translationKey + " button");
	}

	private static File writeRun(File dir) {
		try {
			if (dir.isDirectory()) {
				deleteTree(dir);
			}
			Files.createDirectories(dir.toPath());
			writePng(new File(dir, "plain.png"), 80, 40);
			File run = new File(new File(dir, "timelapse"), "2026-12-29_15.26.11");
			Files.createDirectories(run.toPath());
			writePng(new File(run, "2026-12-29_15.26.12.png"), 80, 40);
			writePng(new File(run, "2026-12-29_15.26.13.png"), 80, 40);
			return run;
		} catch (IOException e) {
			throw new AssertionError("could not write the timelapse folder fixture", e);
		}
	}

	private static void deleteTree(File dir) throws IOException {
		File[] children = dir.listFiles();
		if (children != null) {
			for (File child : children) {
				if (child.isDirectory()) {
					deleteTree(child);
				} else {
					Files.deleteIfExists(child.toPath());
				}
			}
		}
		Files.deleteIfExists(dir.toPath());
	}

	private static void writePng(File file, int width, int height) throws IOException {
		java.awt.image.BufferedImage image =
				new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				image.setRGB(x, y, (x * 255 / width) << 16 | (y * 255 / height) << 8 | 0x80);
			}
		}
		javax.imageio.ImageIO.write(image, "png", file);
	}
}

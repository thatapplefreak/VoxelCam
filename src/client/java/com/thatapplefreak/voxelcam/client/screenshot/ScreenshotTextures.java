package com.thatapplefreak.voxelcam.client.screenshot;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

/**
 * Uploads a decoded screenshot as a GUI texture. 26.4 replaced {@code DynamicTexture} and
 * {@code TextureManager.register} with providers: {@link TextureResources#from2dImage} copies the
 * pixels onto the GPU and does <em>not</em> close the image, so the caller still owns it.
 */
final class ScreenshotTextures {

	private ScreenshotTextures() {
	}

	static void register(Identifier id, Supplier<String> debugName, NativeImage image) {
		TextureResources resources = TextureResources.from2dImage(debugName, image);
		try {
			Minecraft.getInstance().getTextureManager()
					.registerProvider(id, new ExternalTextureProvider(resources));
		} catch (RuntimeException e) {
			resources.close();
			throw e;
		}
	}
}

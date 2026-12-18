/* SPDX-License-Identifier: AGPL-3.0-only */

package com.fexl.circumnavigate;

import com.fexl.circumnavigate.client.storage.TransformersStorage;
import com.fexl.circumnavigate.core.DimensionTransformer;
import com.fexl.circumnavigate.network.packet.DimensionWrappingPayload;
import dev.worldgen.tectonic.Tectonic;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.minecraft.world.level.ChunkPos;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;

import static com.fexl.circumnavigate.Circumnavigate.LOGGER;

@Mod(value = Tectonic.MOD_ID, dist = Dist.CLIENT)
public class CircumnavigateClient {
	public static HashMap<ChunkPos, Integer> chunkLoadingLevels = new HashMap<>();

	public CircumnavigateClient() {
		copyShader();

		/**
		ClientPlayNetworking.registerGlobalReceiver(ChunkLoadingLevelsPayload.TYPE, (((payload, context) -> {
			HashMap<ChunkPos, Integer> newLevels = payload.getLevels();
			for(ChunkPos serverPos : newLevels.keySet()) {
				chunkLoadingLevels.put(serverPos, newLevels.get(serverPos));
			}
		})));**/
	}

	/**
	 * Reads an incoming transformer from the server. Received during server configuration.
	 */
	public static void receiveWrappingData(DimensionWrappingPayload payload) {
		TransformersStorage.setTransformer(payload.levelKey(), new DimensionTransformer(payload.wrappingSettings(), true));
	}

	private void copyShader() {
		//Check if Iris is installed
		if(!ModList.get().isLoaded("iris")) return;

		String shaderName = "Circumnavigate Curvature Shader.zip";

		Path shaderDir = FMLPaths.GAMEDIR.get().resolve("shaderpacks");
		Path shaderPath = shaderDir.resolve(shaderName);

		//Only copy the shader over if it doesn't exist
		if(shaderPath.toFile().exists()) {
			LOGGER.info("Default shader already exists in \"shaderpacks\", skipping...");
			return;
		}

		//Create "shaderpacks" directory if it doesn't exist
		try {
			if(!Files.exists(shaderDir)) Files.createDirectory(shaderDir);
		} catch (IOException e) {

			LOGGER.error("Couldn't create a \"shaderpacks\" folder!");
		}

		//Copy default shader if it doesn't exist.
		try (InputStream in = getClass().getResourceAsStream("/" + shaderName)){
			Files.copy(in, shaderPath, StandardCopyOption.REPLACE_EXISTING);
			LOGGER.info("Copied default shader to \"shaderpacks\"!");
		} catch (IOException e) {
			LOGGER.error("Couldn't copy the default shader to \"shaderpacks\"!");
		}

	}
}

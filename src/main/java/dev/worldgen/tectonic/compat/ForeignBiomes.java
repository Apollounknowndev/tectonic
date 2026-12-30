package dev.worldgen.tectonic.compat;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;

import java.util.Map;

public interface ForeignBiomes {
	Map<String, ResourceKey<Biome>> VOLCANO_CAVES = Map.of(
		"terralith", key("terralith", "cave/mantle_caves"),
		"clifftree", key("clifftree", "inferno")
	);
	
	static ResourceKey<Biome> key(String namespace, String path) {
		return ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath(namespace, path));
	}
}

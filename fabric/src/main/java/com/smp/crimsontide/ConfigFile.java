package com.smp.crimsontide;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import net.fabricmc.loader.api.FabricLoader;

/** config/crimson_tide.properties */
final class ConfigFile {
	private ConfigFile() {
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("crimson_tide.properties");
	}

	static Settings load() {
		Settings settings = new Settings();
		try {
			if (Files.exists(path())) {
				settings.read(Files.readString(path())).forEach(problem -> CrimsonTide.LOGGER.warn("{}", problem));
			} else {
				save(settings);
			}
		} catch (IOException e) {
			CrimsonTide.LOGGER.error("Could not read {}; using defaults", path(), e);
		}
		return settings;
	}

	static void save(Settings settings) {
		try {
			Files.createDirectories(path().getParent());
			Files.writeString(path(), settings.write());
		} catch (IOException e) {
			CrimsonTide.LOGGER.error("Could not save {}", path(), e);
		}
	}
}

package com.smp.bloodmoon;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import net.fabricmc.loader.api.FabricLoader;

/** config/bloodmoon.json */
public final class Config {
	public int groupRadius = 96;
	public int cooldownNights = 2;
	public List<Rules.Tier> tiers = List.of(
			new Rules.Tier(3, 0.15, 2, 0.25, 0.05),
			new Rules.Tier(5, 0.25, 3, 0.50, 0.10),
			new Rules.Tier(8, 0.35, 4, 1.00, 0.15));
	public int spawnIntervalTicks = 200;
	public int extraMobsPerPlayer = 8;
	public int maxExtraMobs = 80;
	public boolean creepers = true;
	public boolean blockSleep = true;

	public static Config load() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		Path path = FabricLoader.getInstance().getConfigDir().resolve("bloodmoon.json");
		try {
			if (Files.notExists(path)) {
				Config config = new Config();
				Files.createDirectories(path.getParent());
				Files.writeString(path, gson.toJson(config));
				return config;
			}
			try (Reader reader = Files.newBufferedReader(path)) {
				Config config = gson.fromJson(reader, Config.class);
				if (config != null) return config.sanitize();
			}
		} catch (IOException | RuntimeException e) {
			Bloodmoon.LOGGER.error("Could not read {}; using defaults", path, e);
		}
		return new Config();
	}

	private Config sanitize() {
		groupRadius = Math.clamp(groupRadius, 16, 512);
		cooldownNights = Math.max(cooldownNights, 0);
		spawnIntervalTicks = Math.max(spawnIntervalTicks, 20);
		extraMobsPerPlayer = Math.clamp(extraMobsPerPlayer, 0, 64);
		maxExtraMobs = Math.clamp(maxExtraMobs, 0, 500);
		if (tiers == null || tiers.isEmpty()) tiers = new Config().tiers;
		tiers = tiers.stream().map(t -> new Rules.Tier(Math.max(t.minPlayers(), 1), Math.clamp(t.chance(), 0, 1),
				Math.clamp(t.spawnMultiplier(), 0, 16), Math.clamp(t.strengthBonus(), 0, 10),
				Math.clamp(t.rareChance(), 0, 1))).toList();
		return this;
	}
}

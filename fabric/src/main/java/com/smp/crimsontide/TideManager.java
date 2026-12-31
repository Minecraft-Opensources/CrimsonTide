package com.smp.crimsontide;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;

/** All crimson tides on one server. State is kept in memory: a restart ends them. */
final class TideManager {
	private final Settings config;
	private final List<TideEvent> events = new ArrayList<>();
	private final Map<UUID, Long> lastMoonDay = new HashMap<>();
	private final List<Mob> loaded = new ArrayList<>();
	private long rolledDay = Long.MIN_VALUE;

	TideManager(Settings config) {
		this.config = config;
	}

	Settings config() {
		return config;
	}

	void onLoad(Mob mob) {
		if (mob.entityTags().contains(Mobs.BUFFED)) loaded.add(mob);
	}

	void tick(ServerLevel level) {
		// Leftovers from a finished moon (unloaded chunk or restart).
		for (Mob mob : loaded) {
			if (events.stream().noneMatch(e -> e.owns(mob.getUUID()))) {
				if (mob.entityTags().contains(Mobs.EXTRA)) mob.discard();
				else Mobs.strip(mob, config);
			}
		}
		loaded.clear();

		if (level.getGameTime() % 20 != 0) return;
		events.removeIf(event -> {
			if (!event.expired(level)) return false;
			event.end(level);
			return true;
		});
		long time = level.getOverworldClockTime();
		// Roll once per night, at nightfall only.
		int start = config.integer("night_start");
		if (config.bool("enabled") && Rules.isNight(time, start, config.integer("night_end"))
				&& Rules.sinceStart(time, start) < 1000 && rolledDay != Rules.day(time)) {
			rolledDay = Rules.day(time);
			roll(level, rolledDay);
		}
		events.forEach(event -> event.update(level));
	}

	private void roll(ServerLevel level, long today) {
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator()).toList();
		List<Rules.Pos> positions = players.stream().map(p -> new Rules.Pos(p.getX(), p.getZ())).toList();
		for (List<Integer> indexes : Rules.groups(positions, config.integer("group_radius"))) {
			List<ServerPlayer> group = indexes.stream().map(players::get).toList();
			Rules.Tier tier = Rules.tierFor(config.tiers(), group.size());
			if (tier == null || group.stream().anyMatch(p -> eventFor(p) != null
					|| !Rules.offCooldown(lastMoonDay.get(p.getUUID()), today, config.integer("cooldown_nights")))) {
				continue;
			}
			if (level.getRandom().nextDouble() < tier.chance()) start(level, group, false);
		}
	}

	void start(ServerLevel level, List<ServerPlayer> group, boolean forced) {
		long today = Rules.day(level.getOverworldClockTime());
		group.forEach(p -> lastMoonDay.put(p.getUUID(), today));
		events.add(new TideEvent(config, level, group, forced));
		CrimsonTide.LOGGER.info("Crimson tide started for {} player(s)", group.size());
	}

	TideEvent eventFor(ServerPlayer player) {
		return events.stream().filter(e -> e.covers(player)).findFirst().orElse(null);
	}

	int stopAll(ServerLevel level) {
		int count = events.size();
		events.forEach(e -> e.end(level));
		events.clear();
		return count;
	}

	int count() {
		return events.size();
	}
}

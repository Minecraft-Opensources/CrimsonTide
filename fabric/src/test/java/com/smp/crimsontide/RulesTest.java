package com.smp.crimsontide;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class RulesTest {
	private static final Rules.Tier SMALL = new Rules.Tier(3, 0.15, 2, 0.25, 0.05);
	private static final Rules.Tier BIG = new Rules.Tier(8, 0.35, 4, 1.0, 0.15);

	@Test
	void tierNeedsEnoughPlayers() {
		List<Rules.Tier> tiers = List.of(BIG, SMALL);
		assertNull(Rules.tierFor(tiers, 2));
		assertEquals(SMALL, Rules.tierFor(tiers, 7));
		assertEquals(BIG, Rules.tierFor(tiers, 8));
	}

	@Test
	void playersGroupByDistance() {
		var groups = Rules.groups(List.of(new Rules.Pos(0, 0), new Rules.Pos(1000, 0), new Rules.Pos(90, 0), new Rules.Pos(180, 0)), 96);
		assertEquals(List.of(List.of(0, 2, 3), List.of(1)), groups);
	}

	@Test
	void nightWindowAndCooldown() {
		assertFalse(Rules.isNight(12999, 13000, 23000));
		assertTrue(Rules.isNight(24000 + 13000, 13000, 23000));
		assertFalse(Rules.isNight(23000, 13000, 23000));
		assertFalse(Rules.offCooldown(5L, 7, 2));
		assertTrue(Rules.offCooldown(5L, 8, 2));
		assertTrue(Rules.offCooldown(null, 0, 2));
	}

	@Test
	void rarity() {
		assertEquals(Rules.Rarity.NONE, Rules.rarity(0.5, 0.0, 0.1, true, 0.1, 0.25));
		assertEquals(Rules.Rarity.NIGHTLORD, Rules.rarity(0.0, 0.05, 0.1, true, 0.1, 0.25));
		assertEquals(Rules.Rarity.CHAMPION, Rules.rarity(0.0, 0.05, 0.1, false, 0.1, 0.25));
		assertEquals(Rules.Rarity.ELITE, Rules.rarity(0.0, 0.9, 0.1, true, 0.1, 0.25));
	}

	@Test
	void settingsValidateSaveAndReload() {
		Settings settings = new Settings();
		assertNull(settings.set("tier1_players", "2"));
		assertFalse(settings.set("tier1_chance", "2") == null);
		assertFalse(settings.set("elite_loot", "emerald:5-1") == null);
		assertFalse(settings.apply("general", "true|96") == null);
		assertNull(settings.apply("general", "false|64|1|13000|23000|false"));
		Settings copy = new Settings();
		assertTrue(copy.read(settings.write()).isEmpty());
		assertEquals(2, copy.integer("tier1_players"));
		assertFalse(copy.bool("enabled"));
		assertEquals(2, copy.drops("champion_loot").size());
	}
}

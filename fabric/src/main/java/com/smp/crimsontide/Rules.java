package com.smp.crimsontide;

import java.util.ArrayList;
import java.util.List;

/** Game-independent rules, so they can be unit tested. */
public final class Rules {
	private Rules() {
	}

	public record Tier(int minPlayers, double chance, int spawnMultiplier, double strengthBonus, double rareChance) {
	}

	public enum Rarity {
		NONE, ELITE, CHAMPION, NIGHTLORD
	}

	public record Pos(double x, double z) {
	}

	/** The highest tier whose player requirement is met, or null. */
	public static Tier tierFor(List<Tier> tiers, int players) {
		Tier best = null;
		for (Tier tier : tiers) {
			if (players >= tier.minPlayers() && (best == null || tier.minPlayers() > best.minPlayers())) {
				best = tier;
			}
		}
		return best;
	}

	/** Groups players linked by chains no longer than radius. Returns lists of indexes. */
	public static List<List<Integer>> groups(List<Pos> players, double radius) {
		List<List<Integer>> groups = new ArrayList<>();
		boolean[] seen = new boolean[players.size()];
		for (int i = 0; i < players.size(); i++) {
			if (seen[i]) continue;
			List<Integer> group = new ArrayList<>(List.of(i));
			seen[i] = true;
			for (int next = 0; next < group.size(); next++) {
				Pos a = players.get(group.get(next));
				for (int j = 0; j < players.size(); j++) {
					Pos b = players.get(j);
					if (!seen[j] && Math.hypot(a.x() - b.x(), a.z() - b.z()) <= radius) {
						seen[j] = true;
						group.add(j);
					}
				}
			}
			groups.add(group);
		}
		return groups;
	}

	/** The window may wrap past midnight of the game day. */
	public static boolean isNight(long clockTime, int start, int end) {
		return sinceStart(clockTime, start) < sinceStart(end, start);
	}

	public static long sinceStart(long clockTime, int start) {
		return Math.floorMod(clockTime - start, 24000L);
	}

	public static long day(long clockTime) {
		return Math.floorDiv(clockTime, 24000L);
	}

	/** cooldownNights quiet nights must pass after a crimson tide. */
	public static boolean offCooldown(Long lastDay, long today, int cooldownNights) {
		return lastDay == null || today < lastDay || today - lastDay > cooldownNights;
	}

	/** Both rolls are in [0, 1). */
	public static Rarity rarity(double rareRoll, double kindRoll, double rareChance, boolean nightlordAvailable,
			double nightlordShare, double championShare) {
		if (rareRoll >= rareChance) return Rarity.NONE;
		if (nightlordAvailable && kindRoll < nightlordShare) return Rarity.NIGHTLORD;
		return kindRoll < nightlordShare + championShare ? Rarity.CHAMPION : Rarity.ELITE;
	}
}

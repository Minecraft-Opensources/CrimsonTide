package com.smp.crimsontide;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Every setting, its default and its range. The Horizon version uses the same keys. */
public final class Settings {
	public enum Type {
		INT, DECIMAL, BOOL, TEXT, IDS, EFFECTS, LOOT
	}

	public record Setting(String category, String key, Type type, String fallback, double min, double max) {
	}

	public static final Map<String, Setting> ALL = new LinkedHashMap<>();
	public static final List<String> CATEGORIES = List.of("general", "tiers", "spawning", "elite", "champion", "nightlord", "messages");

	static {
		add("general", "enabled", Type.BOOL, "true", 0, 0);
		add("general", "group_radius", Type.INT, "96", 16, 512);
		add("general", "cooldown_nights", Type.INT, "2", 0, 100);
		add("general", "night_start", Type.INT, "13000", 0, 23999);
		add("general", "night_end", Type.INT, "23000", 0, 23999);
		add("general", "block_sleep", Type.BOOL, "true", 0, 0);
		String[][] tiers = {{"3", "0.15", "2", "0.25", "0.05"}, {"5", "0.25", "3", "0.5", "0.1"}, {"8", "0.35", "4", "1.0", "0.15"}};
		for (int i = 0; i < tiers.length; i++) {
			String p = "tier" + (i + 1) + "_";
			add("tiers", p + "players", Type.INT, tiers[i][0], 1, 500);
			add("tiers", p + "chance", Type.DECIMAL, tiers[i][1], 0, 1);
			add("tiers", p + "wave_mobs", Type.INT, tiers[i][2], 0, 16);
			add("tiers", p + "strength_bonus", Type.DECIMAL, tiers[i][3], 0, 10);
			add("tiers", p + "rare_chance", Type.DECIMAL, tiers[i][4], 0, 1);
		}
		add("spawning", "mobs", Type.IDS, "zombie,skeleton,spider,creeper", 0, 0);
		add("spawning", "wave_seconds", Type.INT, "10", 1, 600);
		add("spawning", "mobs_per_player", Type.INT, "8", 0, 64);
		add("spawning", "max_mobs", Type.INT, "80", 0, 500);
		add("spawning", "min_distance", Type.INT, "24", 8, 96);
		add("spawning", "max_distance", Type.INT, "48", 16, 128);
		rarity("elite", "Elite", "0.25", "speed,strength,glowing", "", "emerald:1-2:1", "10");
		rarity("champion", "Champion", "0.5", "speed,strength,resistance,glowing", "poison:5,slowness:3", "diamond:1-2:1,golden_apple:1-1:0.5", "30");
		add("champion", "champion_share", Type.DECIMAL, "0.25", 0, 1);
		rarity("nightlord", "Nightlord", "3.0", "strength,resistance,glowing", "darkness:5,wither:4",
				"diamond:3-6:1,netherite_scrap:1-2:1,enchanted_golden_apple:1-1:1", "100");
		add("nightlord", "nightlord_share", Type.DECIMAL, "0.1", 0, 1);
		add("nightlord", "nightlords_per_tide", Type.INT, "1", 0, 20);
		add("messages", "event_name", Type.TEXT, "Crimson Tide", 0, 0);
		add("messages", "start_title", Type.TEXT, "The Crimson Tide rises", 0, 0);
		add("messages", "end_message", Type.TEXT, "The Crimson Tide recedes.", 0, 0);
		add("messages", "sleep_message", Type.TEXT, "You cannot sleep during the Crimson Tide", 0, 0);
	}

	private static void rarity(String name, String label, String health, String effects, String hit, String loot, String xp) {
		add(name, name + "_name", Type.TEXT, label, 0, 0);
		add(name, name + "_strength_bonus", Type.DECIMAL, health, 0, 50);
		add(name, name + "_effects", Type.EFFECTS, effects, 0, 0);
		add(name, name + "_hit_effects", Type.EFFECTS, hit, 0, 0);
		add(name, name + "_loot", Type.LOOT, loot, 0, 0);
		add(name, name + "_xp", Type.INT, xp, 0, 10000);
	}

	private static void add(String category, String key, Type type, String fallback, double min, double max) {
		ALL.put(key, new Setting(category, key, type, fallback, min, max));
	}

	public static List<Setting> in(String category) {
		return ALL.values().stream().filter(s -> s.category().equals(category)).toList();
	}

	public record Effect(String id, int seconds) {
	}

	public record Loot(String id, int min, int max, double chance) {
	}

	private final Map<String, String> values = new LinkedHashMap<>();

	public Settings() {
		ALL.values().forEach(s -> values.put(s.key(), s.fallback()));
	}

	/** Returns why the value was refused, or null if it was stored. */
	public String set(String key, String value) {
		Setting setting = ALL.get(key);
		if (setting == null) return "Unknown setting " + key;
		value = value.strip();
		String problem = check(setting, value);
		if (problem == null) values.put(key, value);
		return problem;
	}

	/** Saves one category from the menu: values separated by |. All or nothing. */
	public String apply(String category, String joined) {
		List<Setting> entries = in(category);
		String[] parts = joined.split("\\|", -1);
		if (entries.isEmpty() || parts.length != entries.size()) return "Wrong number of values for " + category;
		for (int i = 0; i < parts.length; i++) {
			String problem = check(entries.get(i), parts[i].strip());
			if (problem != null) return problem;
		}
		for (int i = 0; i < parts.length; i++) values.put(entries.get(i).key(), parts[i].strip());
		return null;
	}

	public void reset() {
		ALL.values().forEach(s -> values.put(s.key(), s.fallback()));
	}

	private static String check(Setting s, String value) {
		String range = s.key() + " must be from " + s.min() + " to " + s.max();
		try {
			switch (s.type()) {
				case INT, DECIMAL -> {
					double number = s.type() == Type.INT ? Integer.parseInt(value) : Double.parseDouble(value);
					if (!(number >= s.min() && number <= s.max())) return range;
				}
				case BOOL -> {
					if (!value.equals("true") && !value.equals("false")) return s.key() + " must be true or false";
				}
				case TEXT -> {
					if (value.length() > 100 || value.contains("|")) return s.key() + " must be at most 100 characters without |";
				}
				case IDS, EFFECTS, LOOT -> {
					for (String part : split(value)) {
						String[] fields = part.split(":");
						if (s.type() == Type.IDS && fields.length != 1) return s.key() + " is a list like zombie,spider";
						if (!fields[0].matches("[a-z0-9_]+")) return s.key() + " has a bad id: " + fields[0];
						if (s.type() == Type.EFFECTS && fields.length > 1) Integer.parseInt(fields[1]);
						if (s.type() == Type.LOOT) loot(part);
					}
				}
			}
			return null;
		} catch (RuntimeException e) {
			return s.key() + " has a bad value: " + value;
		}
	}

	private static List<String> split(String value) {
		List<String> parts = new ArrayList<>();
		for (String part : value.split(",")) {
			if (!part.isBlank()) parts.add(part.strip());
		}
		return parts;
	}

	private static Loot loot(String part) {
		String[] fields = part.split(":");
		String[] count = fields[1].split("-");
		int min = Integer.parseInt(count[0]);
		int max = Integer.parseInt(count[count.length - 1]);
		double chance = fields.length > 2 ? Double.parseDouble(fields[2]) : 1;
		if (min < 1 || max < min || max > 64 || !(chance >= 0 && chance <= 1)) throw new IllegalArgumentException(part);
		return new Loot(fields[0], min, max, chance);
	}

	public String text(String key) {
		return values.get(key);
	}

	public int integer(String key) {
		return Integer.parseInt(values.get(key));
	}

	public double decimal(String key) {
		return Double.parseDouble(values.get(key));
	}

	public boolean bool(String key) {
		return Boolean.parseBoolean(values.get(key));
	}

	public List<String> ids(String key) {
		return split(values.get(key));
	}

	/** A missing duration means permanent on the mob itself, 5 seconds on a hit. */
	public List<Effect> effects(String key) {
		return split(values.get(key)).stream().map(part -> {
			String[] fields = part.split(":");
			return new Effect(fields[0], fields.length > 1 ? Integer.parseInt(fields[1]) : 0);
		}).toList();
	}

	public List<Loot> drops(String key) {
		return split(values.get(key)).stream().map(Settings::loot).toList();
	}

	public List<Rules.Tier> tiers() {
		List<Rules.Tier> tiers = new ArrayList<>();
		for (int i = 1; i <= 3; i++) {
			String p = "tier" + i + "_";
			tiers.add(new Rules.Tier(integer(p + "players"), decimal(p + "chance"), integer(p + "wave_mobs"),
					decimal(p + "strength_bonus"), decimal(p + "rare_chance")));
		}
		return tiers;
	}

	/** key=value lines; bad lines keep the default and are reported. */
	public List<String> read(String file) {
		List<String> problems = new ArrayList<>();
		for (String line : file.split("\\R")) {
			int eq = line.indexOf('=');
			if (line.startsWith("#") || eq < 0) continue;
			String problem = set(line.substring(0, eq).strip(), line.substring(eq + 1));
			if (problem != null) problems.add(problem);
		}
		return problems;
	}

	public String write() {
		StringBuilder out = new StringBuilder("# Crimson Tide. Edit here or in game with /crimsontide config\n");
		values.forEach((key, value) -> out.append(key).append('=').append(value).append('\n'));
		return out.toString();
	}
}

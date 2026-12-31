package com.smp.crimsontide;

import java.util.List;
import java.util.stream.Collectors;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

/** The admin menu as vanilla dialogs, so no client mod is needed. */
final class Menu {
	private Menu() {
	}

	/** The list of categories. */
	static String main(boolean active) {
		JsonObject dialog = dialog("Crimson Tide settings" + (active ? " (tide active)" : ""));
		JsonArray actions = new JsonArray();
		for (String category : Settings.CATEGORIES) {
			actions.add(button(title(category), "crimsontide config open " + category));
		}
		actions.add(button("Start a tide here", "crimsontide start"));
		actions.add(button("Stop all tides", "crimsontide stop"));
		actions.add(button("Reset to defaults", "crimsontide config reset"));
		dialog.add("actions", actions);
		dialog.add("exit_action", label("Close"));
		return dialog.toString();
	}

	/** One text box per setting and a save button. */
	static String category(Settings settings, String category) {
		List<Settings.Setting> entries = Settings.in(category);
		JsonObject dialog = dialog(title(category));
		JsonArray inputs = new JsonArray();
		for (Settings.Setting setting : entries) {
			JsonObject input = new JsonObject();
			input.addProperty("type", "minecraft:text");
			input.addProperty("key", setting.key());
			input.addProperty("label", setting.key().replace('_', ' '));
			input.addProperty("initial", settings.text(setting.key()));
			input.addProperty("max_length", 256);
			input.addProperty("width", 300);
			inputs.add(input);
		}
		dialog.add("inputs", inputs);
		JsonObject save = label("Save");
		JsonObject action = new JsonObject();
		action.addProperty("type", "minecraft:dynamic/run_command");
		action.addProperty("template", "crimsontide config apply " + category + " "
				+ entries.stream().map(s -> "$(" + s.key() + ")").collect(Collectors.joining("|")));
		save.add("action", action);
		JsonArray actions = new JsonArray();
		actions.add(save);
		actions.add(button("Back", "crimsontide config"));
		dialog.add("actions", actions);
		dialog.add("exit_action", label("Close"));
		return dialog.toString();
	}

	private static String title(String category) {
		return Character.toUpperCase(category.charAt(0)) + category.substring(1);
	}

	private static JsonObject dialog(String title) {
		JsonObject dialog = new JsonObject();
		dialog.addProperty("type", "minecraft:multi_action");
		dialog.addProperty("title", title);
		dialog.addProperty("columns", 2);
		return dialog;
	}

	private static JsonObject label(String text) {
		JsonObject button = new JsonObject();
		button.addProperty("label", text);
		return button;
	}

	private static JsonObject button(String text, String command) {
		JsonObject button = label(text);
		JsonObject action = new JsonObject();
		action.addProperty("type", "minecraft:run_command");
		action.addProperty("command", "/" + command);
		button.add("action", action);
		return button;
	}
}

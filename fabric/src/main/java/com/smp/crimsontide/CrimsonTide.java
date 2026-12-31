package com.smp.crimsontide;

import java.util.List;

import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

public class CrimsonTide implements ModInitializer {
	public static final String MOD_ID = "crimson_tide";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private TideManager manager;

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> manager = new TideManager(ConfigFile.load()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (manager != null) manager.stopAll(server.overworld());
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> manager = null);
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (manager != null && level.dimension() == Level.OVERWORLD) manager.tick(level);
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (manager != null && entity instanceof Mob mob) manager.onLoad(mob);
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (manager != null && !blocked && entity instanceof ServerPlayer player && source.getEntity() instanceof Mob attacker) {
				Mobs.onPlayerHit(player, attacker, manager.config());
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (manager != null && source.getEntity() instanceof Player && entity.level() instanceof ServerLevel level) {
				Mobs.dropLoot(level, entity, manager.config());
			}
		});
		EntitySleepEvents.ALLOW_SLEEPING.register((player, pos) -> {
			if (manager != null && manager.config().bool("block_sleep") && player instanceof ServerPlayer serverPlayer
					&& serverPlayer.level().dimension() == Level.OVERWORLD && manager.eventFor(serverPlayer) != null) {
				return new Player.BedSleepingProblem(Component.literal(manager.config().text("sleep_message")));
			}
			return null;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> dispatcher.register(
				Commands.literal("crimsontide")
						.then(configCommand())
						.then(Commands.literal("status").executes(c -> status(c.getSource())))
						.then(Commands.literal("start").requires(admin()).executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							return start(c.getSource(), player);
						}))
						.then(Commands.literal("stop").requires(admin()).executes(c -> {
							int count = manager.stopAll(c.getSource().getServer().overworld());
							c.getSource().sendSuccess(() -> Component.literal("Stopped " + count + " crimson tide(s)"), true);
							return count;
						}))));
	}

	/** /crimsontide config: the admin menu, plus the commands its buttons run. */
	private LiteralArgumentBuilder<CommandSourceStack> configCommand() {
		return Commands.literal("config").requires(admin())
				.executes(c -> show(c.getSource(), Menu.main(manager.count() > 0)))
				.then(Commands.literal("open").then(Commands.argument("category", StringArgument.word()).executes(c -> {
					String category = StringArgument.getString(c, "category");
					return Settings.CATEGORIES.contains(category) ? show(c.getSource(), Menu.category(manager.config(), category)) : 0;
				})))
				.then(Commands.literal("set").then(Commands.argument("key", StringArgument.word())
						.then(Commands.argument("value", StringArgument.greedyString()).executes(c -> save(c.getSource(),
								manager.config().set(StringArgument.getString(c, "key"), StringArgument.getString(c, "value")))))))
				.then(Commands.literal("apply").then(Commands.argument("category", StringArgument.word())
						.then(Commands.argument("values", StringArgument.greedyString()).executes(c -> {
							String category = StringArgument.getString(c, "category");
							save(c.getSource(), manager.config().apply(category, StringArgument.getString(c, "values")));
							return show(c.getSource(), Menu.main(manager.count() > 0));
						}))))
				.then(Commands.literal("reset").executes(c -> {
					manager.config().reset();
					return save(c.getSource(), null);
				}));
	}

	private int save(CommandSourceStack source, String problem) {
		if (problem != null) {
			source.sendFailure(Component.literal(problem));
			return 0;
		}
		ConfigFile.save(manager.config());
		source.sendSuccess(() -> Component.literal("Crimson Tide settings saved"), true);
		return 1;
	}

	private static int show(CommandSourceStack source, String dialog) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		source.getServer().getCommands().performPrefixedCommand(source.getServer().createCommandSourceStack().withSuppressedOutput(),
				"dialog show " + player.getScoreboardName() + " " + dialog);
		return 1;
	}

	private static java.util.function.Predicate<CommandSourceStack> admin() {
		return Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER));
	}

	private int start(CommandSourceStack source, ServerPlayer player) {
		ServerLevel level = source.getServer().overworld();
		if (player.level() != level || manager.eventFor(player) != null) {
			source.sendFailure(Component.literal("Stand in the Overworld, outside an active crimson tide"));
			return 0;
		}
		List<ServerPlayer> group = level.players().stream()
				.filter(p -> !p.isSpectator() && p.distanceTo(player) <= manager.config().integer("group_radius")).toList();
		manager.start(level, group.contains(player) ? group : List.of(player), true);
		return 1;
	}

	private int status(CommandSourceStack source) {
		source.sendSuccess(() -> Component.literal("Active crimson tides: " + manager.count()), false);
		return manager.count();
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}

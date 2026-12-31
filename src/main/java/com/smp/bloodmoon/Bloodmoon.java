package com.smp.bloodmoon;

import java.util.List;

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

public class Bloodmoon implements ModInitializer {
	public static final String MOD_ID = "bloodmoon";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private BloodMoonManager manager;

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> manager = new BloodMoonManager(Config.load()));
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
			if (!blocked && entity instanceof ServerPlayer player && source.getEntity() instanceof Mob attacker) {
				Mobs.onPlayerHit(player, attacker);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof Player && entity.level() instanceof ServerLevel level) {
				Mobs.dropLoot(level, entity);
			}
		});
		EntitySleepEvents.ALLOW_SLEEPING.register((player, pos) -> {
			if (manager != null && manager.config().blockSleep && player instanceof ServerPlayer serverPlayer
					&& serverPlayer.level().dimension() == Level.OVERWORLD && manager.eventFor(serverPlayer) != null) {
				return new Player.BedSleepingProblem(Component.literal("You cannot sleep under a Blood Moon"));
			}
			return null;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> dispatcher.register(
				Commands.literal(MOD_ID)
						.then(Commands.literal("status").executes(c -> status(c.getSource())))
						.then(Commands.literal("start").requires(admin()).executes(c -> {
							ServerPlayer player = c.getSource().getPlayerOrException();
							return start(c.getSource(), player);
						}))
						.then(Commands.literal("stop").requires(admin()).executes(c -> {
							int count = manager.stopAll(c.getSource().getServer().overworld());
							c.getSource().sendSuccess(() -> Component.literal("Stopped " + count + " blood moon(s)"), true);
							return count;
						}))));
	}

	private static java.util.function.Predicate<CommandSourceStack> admin() {
		return Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER));
	}

	private int start(CommandSourceStack source, ServerPlayer player) {
		ServerLevel level = source.getServer().overworld();
		if (player.level() != level || manager.eventFor(player) != null) {
			source.sendFailure(Component.literal("Stand in the Overworld, outside an active blood moon"));
			return 0;
		}
		List<ServerPlayer> group = level.players().stream()
				.filter(p -> !p.isSpectator() && p.distanceTo(player) <= manager.config().groupRadius).toList();
		manager.start(level, group.contains(player) ? group : List.of(player), true);
		return 1;
	}

	private int status(CommandSourceStack source) {
		source.sendSuccess(() -> Component.literal("Active blood moons: " + manager.count()), false);
		return manager.count();
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}

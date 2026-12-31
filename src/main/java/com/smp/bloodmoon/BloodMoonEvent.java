package com.smp.bloodmoon;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One blood moon over one area. */
final class BloodMoonEvent {
	private static final int FORCED_DURATION = 10000;

	private final Config config;
	private final double x;
	private final double z;
	private final double radius;
	/** Game time at which a command-started moon ends; -1 means it ends at dawn. */
	private final long endsAt;
	private final Set<UUID> mobs = new HashSet<>();
	private final Set<UUID> extras = new HashSet<>();
	private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(),
			Component.literal("Blood Moon").withStyle(ChatFormatting.RED), BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
	private final ServerBossEvent lordBar = new ServerBossEvent(UUID.randomUUID(),
			Component.literal("Nightlord").withStyle(ChatFormatting.DARK_RED), BossEvent.BossBarColor.PURPLE, BossEvent.BossBarOverlay.NOTCHED_10);
	private UUID nightlord;
	private boolean nightlordUsed;

	BloodMoonEvent(Config config, ServerLevel level, List<ServerPlayer> group, boolean forced) {
		this.config = config;
		this.x = group.stream().mapToDouble(ServerPlayer::getX).average().orElse(0);
		this.z = group.stream().mapToDouble(ServerPlayer::getZ).average().orElse(0);
		double spread = group.stream().mapToDouble(p -> Math.hypot(p.getX() - x, p.getZ() - z)).max().orElse(0);
		this.radius = Math.max(config.groupRadius, spread + 16);
		this.endsAt = forced ? level.getGameTime() + FORCED_DURATION : -1;
		for (ServerPlayer player : group) {
			player.connection.send(new ClientboundSetTitleTextPacket(
					Component.literal("The Blood Moon rises").withStyle(ChatFormatting.DARK_RED)));
			level.playSound(null, player.blockPosition(), SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 0.6F, 0.6F);
		}
	}

	boolean covers(ServerPlayer player) {
		return Math.hypot(player.getX() - x, player.getZ() - z) <= radius;
	}

	boolean owns(UUID mob) {
		return mobs.contains(mob);
	}

	int players(ServerLevel level) {
		return inArea(level).size();
	}

	boolean expired(ServerLevel level) {
		return endsAt < 0 ? !Rules.isNight(level.getOverworldClockTime()) : level.getGameTime() >= endsAt;
	}

	private List<ServerPlayer> inArea(ServerLevel level) {
		return level.players().stream().filter(p -> !p.isSpectator() && p.isAlive() && covers(p)).toList();
	}

	/** Called once a second. */
	void update(ServerLevel level) {
		List<ServerPlayer> players = inArea(level);
		bar.removeAllPlayers();
		players.forEach(bar::addPlayer);
		long left = endsAt < 0 ? 23000 - Math.floorMod(level.getOverworldClockTime(), 24000L) : endsAt - level.getGameTime();
		bar.setProgress(Math.clamp(left / (float) FORCED_DURATION, 0, 1));
		updateNightlordBar(level, players);
		if (players.isEmpty() || level.getDifficulty() == Difficulty.PEACEFUL) return;

		// Too few players left to reach a tier: fall back to the weakest one.
		Rules.Tier tier = Rules.tierFor(config.tiers, players.size());
		if (tier == null) {
			tier = config.tiers.stream().min(java.util.Comparator.comparingInt(Rules.Tier::minPlayers)).orElseThrow();
		}
		buffNearby(level, players, tier);
		if ((level.getGameTime() / 20) % Math.max(1, config.spawnIntervalTicks / 20) == 0
				&& level.getGameRules().get(GameRules.SPAWN_MONSTERS)) {
			spawn(level, players, tier);
		}
	}

	private void updateNightlordBar(ServerLevel level, List<ServerPlayer> players) {
		lordBar.removeAllPlayers();
		if (nightlord != null && level.getEntity(nightlord) instanceof Mob lord && lord.isAlive()) {
			lordBar.setProgress(Math.clamp(lord.getHealth() / lord.getMaxHealth(), 0, 1));
			players.forEach(lordBar::addPlayer);
		}
	}

	private void buffNearby(ServerLevel level, List<ServerPlayer> players, Rules.Tier tier) {
		for (ServerPlayer player : players) {
			AABB box = player.getBoundingBox().inflate(48, 24, 48);
			for (Mob mob : level.getEntitiesOfClass(Mob.class, box, m -> isTarget(m) && !m.entityTags().contains(Mobs.BUFFED))) {
				apply(level, mob, tier);
			}
		}
	}

	private static boolean isTarget(Mob mob) {
		EntityType<?> type = mob.getType();
		return mob.isAlive() && (type == EntityTypes.ZOMBIE || type == EntityTypes.SKELETON
				|| type == EntityTypes.SPIDER || type == EntityTypes.CREEPER);
	}

	private void apply(ServerLevel level, Mob mob, Rules.Tier tier) {
		RandomSource random = level.getRandom();
		// A player's name tag is never overwritten.
		Rules.Rarity rarity = mob.hasCustomName() ? Rules.Rarity.NONE
				: Rules.rarity(random.nextDouble(), random.nextDouble(), tier.rareChance(), !nightlordUsed);
		mobs.add(mob.getUUID());
		Mobs.buff(mob, tier.strengthBonus(), rarity);
		if (rarity == Rules.Rarity.NIGHTLORD) {
			nightlordUsed = true;
			nightlord = mob.getUUID();
		}
	}

	private void spawn(ServerLevel level, List<ServerPlayer> players, Rules.Tier tier) {
		extras.removeIf(id -> {
			Entity entity = level.getEntity(id);
			return entity == null || !entity.isAlive();
		});
		int cap = Math.min(config.maxExtraMobs, config.extraMobsPerPlayer * players.size());
		for (ServerPlayer player : players) {
			for (int i = 0; i < tier.spawnMultiplier() && extras.size() < cap; i++) {
				spawnNear(level, player, players, tier);
			}
		}
	}

	private void spawnNear(ServerLevel level, ServerPlayer player, List<ServerPlayer> players, Rules.Tier tier) {
		RandomSource random = level.getRandom();
		List<EntityType<? extends Mob>> types = config.creepers
				? List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.SPIDER, EntityTypes.CREEPER)
				: List.of(EntityTypes.ZOMBIE, EntityTypes.SKELETON, EntityTypes.SPIDER);
		EntityType<? extends Mob> type = types.get(random.nextInt(types.size()));
		for (int attempt = 0; attempt < 10; attempt++) {
			double angle = random.nextDouble() * Math.PI * 2;
			double distance = 24 + random.nextDouble() * 24;
			int bx = (int) Math.floor(player.getX() + Math.cos(angle) * distance);
			int bz = (int) Math.floor(player.getZ() + Math.sin(angle) * distance);
			if (!level.hasChunk(bx >> 4, bz >> 4)) continue;
			BlockPos pos = new BlockPos(bx, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz), bz);
			Vec3 at = Vec3.atBottomCenterOf(pos);
			// Vanilla spawn rules apply, so torches and other light still protect a base.
			if (!SpawnPlacements.isSpawnPositionOk(type, level, pos)
					|| !SpawnPlacements.checkSpawnRules(type, level, EntitySpawnReason.EVENT, pos, random)
					|| !level.noCollision(type.getSpawnAABB(at))
					|| players.stream().anyMatch(p -> p.position().distanceToSqr(at) < 20 * 20)) {
				continue;
			}
			Mob mob = type.create(level, EntitySpawnReason.EVENT);
			if (mob == null) return;
			mob.snapTo(at, random.nextFloat() * 360, 0);
			mob.finalizeSpawn(level, level.getCurrentDifficultyAt(pos), EntitySpawnReason.EVENT, null);
			mob.addTag(Mobs.EXTRA);
			apply(level, mob, tier);
			extras.add(mob.getUUID());
			level.addFreshEntity(mob);
			return;
		}
	}

	void end(ServerLevel level) {
		for (UUID id : mobs) {
			if (level.getEntity(id) instanceof Mob mob) {
				if (mob.entityTags().contains(Mobs.EXTRA)) mob.discard();
				else Mobs.strip(mob);
			}
		}
		mobs.clear();
		extras.clear();
		bar.removeAllPlayers();
		lordBar.removeAllPlayers();
		for (ServerPlayer player : inArea(level)) {
			player.sendSystemMessage(Component.literal("The Blood Moon has passed.").withStyle(ChatFormatting.GRAY));
		}
	}
}

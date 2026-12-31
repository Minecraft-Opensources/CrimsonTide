package com.smp.crimsontide;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Buffs, hit effects and loot. State lives in entity tags. */
public final class Mobs {
	public static final String BUFFED = "crimson_tide.buffed";
	public static final String EXTRA = "crimson_tide.extra";
	private static final Identifier TIER = CrimsonTide.id("tier");
	private static final Identifier RARITY = CrimsonTide.id("rarity");

	private Mobs() {
	}

	private static String tag(Rules.Rarity rarity) {
		return "crimson_tide." + rarity.name().toLowerCase(Locale.ROOT);
	}

	public static Rules.Rarity rarityOf(LivingEntity mob) {
		for (Rules.Rarity rarity : Rules.Rarity.values()) {
			if (rarity != Rules.Rarity.NONE && mob.entityTags().contains(tag(rarity))) return rarity;
		}
		return Rules.Rarity.NONE;
	}

	public static void buff(Mob mob, Settings settings, double strengthBonus, Rules.Rarity rarity) {
		mob.addTag(BUFFED);
		scale(mob, TIER, strengthBonus);
		if (rarity != Rules.Rarity.NONE) {
			String key = key(rarity);
			mob.addTag(tag(rarity));
			scale(mob, RARITY, settings.decimal(key + "_strength_bonus"));
			for (Settings.Effect effect : settings.effects(key + "_effects")) {
				effect(effect.id()).ifPresent(holder -> mob.addEffect(
						new MobEffectInstance(holder, MobEffectInstance.INFINITE_DURATION, 0)));
			}
			mob.setCustomName(Component.literal(settings.text(key + "_name") + " ").append(mob.getType().getDescription())
					.withStyle(color(rarity)));
			mob.setCustomNameVisible(true);
			if (rarity == Rules.Rarity.NIGHTLORD) mob.setPersistenceRequired();
		}
		mob.setHealth(mob.getMaxHealth());
	}

	/** Undoes buff() on a mob that outlived its tide. */
	public static void strip(Mob mob, Settings settings) {
		for (Holder<Attribute> attribute : List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
			AttributeInstance instance = mob.getAttribute(attribute);
			if (instance != null) {
				instance.removeModifier(TIER);
				instance.removeModifier(RARITY);
			}
		}
		Rules.Rarity rank = rarityOf(mob);
		if (rank != Rules.Rarity.NONE) {
			for (Settings.Effect effect : settings.effects(key(rank) + "_effects")) {
				effect(effect.id()).ifPresent(mob::removeEffect);
			}
			mob.setCustomName(null);
			mob.setCustomNameVisible(false);
		}
		for (Rules.Rarity rarity : Rules.Rarity.values()) mob.removeTag(tag(rarity));
		mob.removeTag(BUFFED);
		mob.setHealth(Math.min(mob.getHealth(), mob.getMaxHealth()));
	}

	public static void onPlayerHit(ServerPlayer victim, LivingEntity attacker, Settings settings) {
		Rules.Rarity rarity = rarityOf(attacker);
		if (rarity == Rules.Rarity.NONE) return;
		for (Settings.Effect effect : settings.effects(key(rarity) + "_hit_effects")) {
			int seconds = effect.seconds() > 0 ? effect.seconds() : 5;
			effect(effect.id()).ifPresent(holder -> victim.addEffect(new MobEffectInstance(holder, seconds * 20)));
		}
	}

	public static void dropLoot(ServerLevel level, LivingEntity mob, Settings settings) {
		Rules.Rarity rarity = rarityOf(mob);
		if (rarity == Rules.Rarity.NONE) return;
		RandomSource random = level.getRandom();
		for (Settings.Loot loot : settings.drops(key(rarity) + "_loot")) {
			Optional<Item> item = BuiltInRegistries.ITEM.getOptional(Identifier.withDefaultNamespace(loot.id()));
			if (item.isPresent() && random.nextDouble() < loot.chance()) {
				mob.spawnAtLocation(level, new ItemStack(item.get(), loot.min() + random.nextInt(loot.max() - loot.min() + 1)));
			}
		}
		ExperienceOrb.award(level, mob.position(), settings.integer(key(rarity) + "_xp"));
	}

	private static String key(Rules.Rarity rarity) {
		return rarity.name().toLowerCase(Locale.ROOT);
	}

	private static Optional<Holder.Reference<MobEffect>> effect(String id) {
		return BuiltInRegistries.MOB_EFFECT.get(Identifier.withDefaultNamespace(id));
	}

	private static ChatFormatting color(Rules.Rarity rarity) {
		return switch (rarity) {
			case ELITE -> ChatFormatting.YELLOW;
			case CHAMPION -> ChatFormatting.LIGHT_PURPLE;
			default -> ChatFormatting.DARK_RED;
		};
	}

	private static void scale(Mob mob, Identifier id, double bonus) {
		for (Holder<Attribute> attribute : List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
			AttributeInstance instance = mob.getAttribute(attribute);
			if (instance != null && bonus > 0) {
				instance.addOrUpdateTransientModifier(new AttributeModifier(id, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
	}

}

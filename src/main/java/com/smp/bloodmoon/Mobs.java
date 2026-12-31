package com.smp.bloodmoon;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Buffs, hit effects and loot. State lives in entity tags. */
public final class Mobs {
	public static final String BUFFED = "bloodmoon.buffed";
	public static final String EXTRA = "bloodmoon.extra";
	private static final Identifier TIER = Bloodmoon.id("tier");
	private static final Identifier RARITY = Bloodmoon.id("rarity");

	private Mobs() {
	}

	private static String tag(Rules.Rarity rarity) {
		return "bloodmoon." + rarity.name().toLowerCase();
	}

	public static Rules.Rarity rarityOf(LivingEntity mob) {
		for (Rules.Rarity rarity : Rules.Rarity.values()) {
			if (rarity != Rules.Rarity.NONE && mob.entityTags().contains(tag(rarity))) return rarity;
		}
		return Rules.Rarity.NONE;
	}

	public static void buff(Mob mob, double strengthBonus, Rules.Rarity rarity) {
		mob.addTag(BUFFED);
		scale(mob, TIER, strengthBonus);
		if (rarity != Rules.Rarity.NONE) {
			mob.addTag(tag(rarity));
			switch (rarity) {
				case ELITE -> {
					scale(mob, RARITY, 0.25);
					give(mob, MobEffects.SPEED);
					give(mob, MobEffects.STRENGTH);
					name(mob, "Elite", ChatFormatting.YELLOW);
				}
				case CHAMPION -> {
					scale(mob, RARITY, 0.5);
					give(mob, MobEffects.SPEED);
					give(mob, MobEffects.STRENGTH);
					give(mob, MobEffects.RESISTANCE);
					name(mob, "Champion", ChatFormatting.LIGHT_PURPLE);
				}
				case NIGHTLORD -> {
					scale(mob, RARITY, 3.0);
					give(mob, MobEffects.STRENGTH);
					give(mob, MobEffects.RESISTANCE);
					name(mob, "Nightlord", ChatFormatting.DARK_RED);
					mob.setPersistenceRequired();
				}
				default -> {
				}
			}
			give(mob, MobEffects.GLOWING);
		}
		mob.setHealth(mob.getMaxHealth());
	}

	/** Undoes buff() on a mob that outlived its blood moon. */
	public static void strip(Mob mob) {
		for (Holder<Attribute> attribute : List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
			AttributeInstance instance = mob.getAttribute(attribute);
			if (instance != null) {
				instance.removeModifier(TIER);
				instance.removeModifier(RARITY);
			}
		}
		if (rarityOf(mob) != Rules.Rarity.NONE) {
			for (Holder<MobEffect> effect : List.of(MobEffects.SPEED, MobEffects.STRENGTH, MobEffects.RESISTANCE, MobEffects.GLOWING)) {
				mob.removeEffect(effect);
			}
			mob.setCustomName(null);
			mob.setCustomNameVisible(false);
		}
		for (Rules.Rarity rarity : Rules.Rarity.values()) mob.removeTag(tag(rarity));
		mob.removeTag(BUFFED);
		mob.setHealth(Math.min(mob.getHealth(), mob.getMaxHealth()));
	}

	public static void onPlayerHit(ServerPlayer victim, LivingEntity attacker) {
		switch (rarityOf(attacker)) {
			case CHAMPION -> {
				victim.addEffect(new MobEffectInstance(MobEffects.POISON, 100));
				victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 60));
			}
			case NIGHTLORD -> {
				victim.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 100));
				victim.addEffect(new MobEffectInstance(MobEffects.WITHER, 80));
			}
			default -> {
			}
		}
	}

	public static void dropLoot(ServerLevel level, LivingEntity mob) {
		RandomSource random = level.getRandom();
		switch (rarityOf(mob)) {
			case ELITE -> {
				drop(level, mob, new ItemStack(Items.EMERALD, 1 + random.nextInt(2)));
				ExperienceOrb.award(level, mob.position(), 10);
			}
			case CHAMPION -> {
				drop(level, mob, new ItemStack(Items.DIAMOND, 1 + random.nextInt(2)));
				if (random.nextFloat() < 0.5F) drop(level, mob, new ItemStack(Items.GOLDEN_APPLE));
				ExperienceOrb.award(level, mob.position(), 30);
			}
			case NIGHTLORD -> {
				drop(level, mob, new ItemStack(Items.DIAMOND, 3 + random.nextInt(4)));
				drop(level, mob, new ItemStack(Items.NETHERITE_SCRAP, 1 + random.nextInt(2)));
				drop(level, mob, new ItemStack(Items.ENCHANTED_GOLDEN_APPLE));
				ExperienceOrb.award(level, mob.position(), 100);
			}
			default -> {
			}
		}
	}

	private static void drop(ServerLevel level, LivingEntity mob, ItemStack stack) {
		mob.spawnAtLocation(level, stack);
	}

	private static void scale(Mob mob, Identifier id, double bonus) {
		for (Holder<Attribute> attribute : List.of(Attributes.MAX_HEALTH, Attributes.ATTACK_DAMAGE)) {
			AttributeInstance instance = mob.getAttribute(attribute);
			if (instance != null && bonus > 0) {
				instance.addOrUpdateTransientModifier(new AttributeModifier(id, bonus, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
			}
		}
	}

	private static void give(Mob mob, Holder<MobEffect> effect) {
		mob.addEffect(new MobEffectInstance(effect, MobEffectInstance.INFINITE_DURATION, 0));
	}

	private static void name(Mob mob, String rank, ChatFormatting color) {
		mob.setCustomName(Component.literal(rank + " ").append(mob.getType().getDescription()).withStyle(color));
		mob.setCustomNameVisible(true);
	}
}

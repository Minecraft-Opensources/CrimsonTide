package com.smp.crimsontide;

import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Items;

public class CrimsonTideGameTest {
	private static final BlockPos POS = new BlockPos(2, 2, 2);

	@GameTest
	public void buffAndStrip(GameTestHelper helper) {
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, POS);
		float normal = zombie.getMaxHealth();
		Mobs.buff(zombie, new Settings(), 0.5, Rules.Rarity.CHAMPION);
		helper.assertTrue(Math.abs(zombie.getMaxHealth() - normal * 2.25F) < 0.01F, "champion health");
		helper.assertTrue(zombie.hasEffect(MobEffects.GLOWING), "glows");
		Mobs.strip(zombie, new Settings());
		helper.assertTrue(zombie.getMaxHealth() == normal, "health restored");
		helper.assertTrue(!zombie.hasEffect(MobEffects.GLOWING) && !zombie.hasCustomName(), "rarity removed");
		helper.succeed();
	}

	@GameTest
	public void rareMobsPoisonAndDropLoot(GameTestHelper helper) {
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, POS);
		Mobs.buff(zombie, new Settings(), 0, Rules.Rarity.CHAMPION);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		Mobs.onPlayerHit(player, zombie, new Settings());
		helper.assertTrue(player.hasEffect(MobEffects.POISON), "poisoned");
		zombie.hurtServer(helper.getLevel(), helper.getLevel().damageSources().playerAttack(player), 10000);
		helper.assertItemEntityPresent(Items.DIAMOND);
		player.discard();
		helper.succeed();
	}

	@GameTest
	public void moonBuffsNearbyMobsThenCleansUp(GameTestHelper helper) {
		Zombie zombie = helper.spawnWithNoFreeWill(EntityTypes.ZOMBIE, POS);
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		player.snapTo(zombie.position());
		TideEvent event = new TideEvent(new Settings(), helper.getLevel(), List.of(player), true);
		event.update(helper.getLevel());
		helper.assertTrue(zombie.entityTags().contains(Mobs.BUFFED), "buffed");
		event.end(helper.getLevel());
		helper.assertTrue(!zombie.entityTags().contains(Mobs.BUFFED), "cleaned up");
		player.discard();
		helper.succeed();
	}

	/** Every dialog must be accepted by the game's own parser. */
	@GameTest
	public void adminMenusAreValidDialogs(GameTestHelper helper) {
		ServerPlayer player = helper.makeMockServerPlayerInLevel();
		var server = helper.getLevel().getServer();
		List<String> dialogs = new java.util.ArrayList<>(List.of(Menu.main(true)));
		Settings.CATEGORIES.forEach(c -> dialogs.add(Menu.category(new Settings(), c)));
		for (String dialog : dialogs) {
			boolean[] shown = {false};
			var source = server.createCommandSourceStack().withCallback((success, result) -> shown[0] = success);
			server.getCommands().performPrefixedCommand(source, "dialog show " + player.getScoreboardName() + " " + dialog);
			helper.assertTrue(shown[0], "dialog refused: " + dialog);
		}
		player.discard();
		helper.succeed();
	}
}

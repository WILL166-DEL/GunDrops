package dev.gundrops.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;

import dev.gundrops.GunDrops;
import dev.gundrops.config.GunDropsConfig;
import dev.gundrops.deathmatch.Deathmatch;

/**
 * Plays a whole short match with two simulated players, started by the timer. The test server has no extra dimensions,
 * so this covers matches on normal land. {@link ArenaClientTest} covers the custom arena.
 */
public final class DeathmatchGameTest {
	private ServerPlayer loser;
	private ServerPlayer winner;
	private Vec3 loserHome;
	private Vec3 winnerHome;
	private double normalSize;

	@GameTest(maxTicks = 700)
	public void fullMatch(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerLevel overworld = server.overworld();
		WorldBorder border = overworld.getWorldBorder();
		normalSize = border.getSize();

		// Wait a moment, because the loot tests swap the config on the first tick.
		helper.startSequence().thenExecuteAfter(20, () -> {
			GunDropsConfig.Deathmatch config = GunDropsConfig.get().deathmatch;
			config.graceSeconds = 2;
			config.arenaSize = 100;
			config.shrinkMinutes = 0.5;
			loser = helper.makeMockServerPlayerInLevel();
			winner = helper.makeMockServerPlayerInLevel();
			loser.setGameMode(GameType.CREATIVE);
			winner.setGameMode(GameType.SURVIVAL);
			loserHome = loser.position();
			winnerHome = winner.position();
			Deathmatch.setSecondsLeft(2);
		}).thenExecuteAfter(20, () -> check(helper, !Deathmatch.isRunning(), "Started before the timer ran out")
		).thenWaitUntil(() -> check(helper, Deathmatch.isRunning(), "The timer did not start the match")
		).thenExecuteAfter(5, () -> {
			check(helper, border.getSize() == 100, "Arena is " + border.getSize() + " wide, expected 100");

			for (ServerPlayer player : new ServerPlayer[] {loser, winner}) {
				check(helper, player.level() == overworld && border.isWithinBounds(player.blockPosition()), "Player is outside the arena");
				check(helper, mode(player) == GameType.SURVIVAL, "Player is in " + mode(player));
			}

			check(helper, loser.position().distanceTo(loserHome) > 1000, "Player was not teleported");
			check(helper, loser.position().distanceTo(winner.position()) > 20, "Players are too close together");
			loser.hurtServer(overworld, overworld.damageSources().generic(), 5);
			check(helper, loser.getHealth() == loser.getMaxHealth(), "Hurt during the safe seconds");
		}).thenExecuteAfter(140, () -> {
			double size = border.getSize();
			GunDrops.LOGGER.info("TEST: border is {} wide after about 5 seconds of fighting", size);
			check(helper, size < 95 && size > 60, "Border is " + size + " wide, expected it to be shrinking from 100");
			loser.hurtServer(overworld, overworld.damageSources().playerAttack(winner), 1000);
			check(helper, mode(loser) == GameType.SPECTATOR, "The loser is in " + mode(loser));
			check(helper, loser.isAlive(), "The loser really died");
		}).thenExecuteAfter(150, () -> {
			check(helper, !Deathmatch.isRunning(), "The match did not end");
			check(helper, border.getSize() == normalSize, "Border was not restored, it is " + border.getSize());
			check(helper, loser.position().distanceTo(loserHome) < 5, "The loser was not sent back");
			check(helper, winner.position().distanceTo(winnerHome) < 5, "The winner was not sent back");
			check(helper, mode(loser) == GameType.CREATIVE && mode(winner) == GameType.SURVIVAL, "Game modes were not restored");
			check(helper, Deathmatch.secondsLeft() > 29 * 60, "The timer did not start again");
			server.getPlayerList().remove(loser);
			server.getPlayerList().remove(winner);
		}).thenSucceed();
	}

	private static GameType mode(ServerPlayer player) {
		return player.gameMode.getGameModeForPlayer();
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		helper.assertTrue(condition, Component.literal(message));
	}
}

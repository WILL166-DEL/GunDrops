package dev.gundrops.test;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.phys.Vec3;

import dev.gundrops.GunDrops;
import dev.gundrops.config.GunDropsConfig;
import dev.gundrops.deathmatch.Deathmatch;
import dev.gundrops.deathmatch.arena.ArenaBlueprint;
import dev.gundrops.deathmatch.arena.ArenaBuilder;

/** Plays a whole short match with two simulated players, started by the timer. */
public final class DeathmatchGameTest {
	private ServerPlayer loser;
	private ServerPlayer winner;
	private Vec3 loserHome;
	private Vec3 winnerHome;
	private double normalSize;
	private WorldBorder border;

	@GameTest(maxTicks = 6000)
	public void fullMatch(GameTestHelper helper) {
		MinecraftServer server = helper.getLevel().getServer();
		ServerLevel overworld = server.overworld();
		normalSize = ArenaBuilder.level(server).getWorldBorder().getSize();

		// Wait a moment, because the loot tests swap the config on the first tick.
		helper.startSequence().thenExecuteAfter(20, () -> {
			GunDropsConfig.Deathmatch config = GunDropsConfig.get().deathmatch;
			config.graceSeconds = 2;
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
			ServerLevel arena = ArenaBuilder.level(server);
			border = arena.getWorldBorder();
			check(helper, border.getSize() == 200, "Arena is " + border.getSize() + " wide, expected 200");
			checkArena(helper, arena);

			for (ServerPlayer player : new ServerPlayer[] {loser, winner}) {
				check(helper, player.level() == arena && border.isWithinBounds(player.blockPosition()), "Player is outside the arena");
				check(helper, mode(player) == GameType.ADVENTURE, "Player is in " + mode(player));
			}

			check(helper, loser.position().distanceTo(winner.position()) > 20, "Players are too close together");
			loser.hurtServer(arena, arena.damageSources().generic(), 5);
			check(helper, loser.getHealth() == loser.getMaxHealth(), "Hurt during the safe seconds");
		}).thenExecuteAfter(140, () -> {
			double size = border.getSize();
			GunDrops.LOGGER.info("TEST: border is {} wide after about 5 seconds of fighting", size);
			check(helper, size < 190 && size > 120, "Border is " + size + " wide, expected it to be shrinking from 200");
			loser.hurtServer(loser.level(), loser.level().damageSources().playerAttack(winner), 1000);
			check(helper, mode(loser) == GameType.SPECTATOR, "The loser is in " + mode(loser));
			check(helper, loser.isAlive(), "The loser really died");
		}).thenExecuteAfter(150, () -> {
			check(helper, !Deathmatch.isRunning(), "The match did not end");
			check(helper, border.getSize() == normalSize, "Border was not restored, it is " + border.getSize());
			check(helper, loser.level() == overworld && winner.level() == overworld, "Players are still in the arena");
			check(helper, loser.position().distanceTo(loserHome) < 5, "The loser was not sent back");
			check(helper, winner.position().distanceTo(winnerHome) < 5, "The winner was not sent back");
			check(helper, mode(loser) == GameType.CREATIVE && mode(winner) == GameType.SURVIVAL, "Game modes were not restored");
			check(helper, Deathmatch.secondsLeft() > 29 * 60, "The timer did not start again");
			server.getPlayerList().remove(loser);
			server.getPlayerList().remove(winner);
		}).thenSucceed();
	}

	/** Spot checks that the design ended up in the world, and that the chests have something in them. */
	private static void checkArena(GameTestHelper helper, ServerLevel arena) {
		ArenaBlueprint blueprint = new ArenaBlueprint();
		BlockState[] states = ArenaBuilder.parse(arena.getServer(), blueprint.palette());
		int wrong = 0;
		int chests = 0;
		int filled = 0;

		for (int x = -ArenaBlueprint.RADIUS; x <= ArenaBlueprint.RADIUS; x++) {
			for (int z = -ArenaBlueprint.RADIUS; z <= ArenaBlueprint.RADIUS; z++) {
				for (int y = ArenaBlueprint.MIN_Y; y <= ArenaBlueprint.MAX_Y; y++) {
					BlockPos pos = new BlockPos(x, ArenaBuilder.FLOOR_Y + y, z);
					BlockState actual = arena.getBlockState(pos);

					if (actual != states[blueprint.cell(x, y, z)] && wrong++ < 10) {
						GunDrops.LOGGER.warn("TEST: {} should be {} but is {}", pos, states[blueprint.cell(x, y, z)], actual);
					}

					if (arena.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity chest) {
						chests++;
						chest.unpackLootTable(null);
						if (!chest.isEmpty()) filled++;
					}
				}
			}
		}

		GunDrops.LOGGER.info("TEST: arena has {} wrong blocks, {} of {} chests filled", wrong, filled, chests);
		check(helper, wrong < 50, wrong + " blocks of the arena are wrong");
		check(helper, chests == 30 && filled == chests, filled + " of " + chests + " chests have loot, expected 30");
	}

	private static GameType mode(ServerPlayer player) {
		return player.gameMode.getGameModeForPlayer();
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		helper.assertTrue(condition, Component.literal(message));
	}
}

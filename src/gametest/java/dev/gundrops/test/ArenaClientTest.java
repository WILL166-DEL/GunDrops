package dev.gundrops.test;

import java.awt.Image;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Set;

import javax.imageio.ImageIO;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import dev.gundrops.GunDrops;
import dev.gundrops.compat.PointBlank;
import dev.gundrops.config.GunDropsConfig;
import dev.gundrops.deathmatch.Deathmatch;
import dev.gundrops.deathmatch.arena.ArenaBlueprint;
import dev.gundrops.deathmatch.arena.ArenaBuilder;

/** Opens the real game, builds the arena, checks it, photographs it and plays a match in it. */
public final class ArenaClientTest implements FabricClientGameTest {
	private record View(String name, double x, double y, double z, double lookX, double lookY, double lookZ) {
	}

	private static final View[] VIEWS = {
			new View("overview", 84, 58, 84, 0, 6, 0),
			new View("avenue", 0, 6, 72, 0, 15, 0),
			new View("reactor", 9, 7, 13, 0, 17, 0),
			new View("inferno", 66, 12, -14, 40, 7, -44),
			new View("frost", 66, 12, 14, 40, 9, 44),
			new View("jungle", -66, 12, 14, -40, 11, 44),
			new View("void", -18, 9, -18, -42, 11, -42),
			new View("gate", 0, 7, -58, 0, 17, -84),
	};

	@Override
	public void runTest(ClientGameTestContext context) {
		context.runOnClient(client -> {
			client.options.renderDistance().set(18);
			client.options.hideGui = true;
		});

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			for (int i = 0; i < 2000; i++) {
				if (world.getServer().computeOnServer(ArenaBuilder::work)) break;
				context.waitTick();
			}

			world.getServer().runOnServer(ArenaClientTest::checkArena);

			for (View view : VIEWS) {
				world.getServer().runOnServer(server -> {
					ServerPlayer player = server.getPlayerList().getPlayers().get(0);
					double dx = view.lookX - view.x;
					double dy = view.lookY - view.y;
					double dz = view.lookZ - view.z;
					float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
					float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
					player.setGameMode(GameType.SPECTATOR);
					player.teleportTo(ArenaBuilder.level(server), view.x + 0.5, ArenaBuilder.FLOOR_Y + view.y - 1.6, view.z + 0.5,
							Set.of(), yaw, pitch, true);
				});
				context.waitTicks(view == VIEWS[0] ? 600 : 160);
				Path file = context.takeScreenshot(TestScreenshotOptions.of(view.name).disableCounterPrefix().withSize(1600, 900));
				if (System.getenv("PRINT_SCREENSHOTS") != null) print(view.name, file);
			}

			playMatch(context, world);
		}
	}

	/** The whole design is in the world, and every chest has loot. */
	private static void checkArena(MinecraftServer server) {
		ServerLevel arena = ArenaBuilder.level(server);
		ArenaBlueprint blueprint = new ArenaBlueprint();
		BlockState[] states = ArenaBuilder.parse(server, blueprint.palette());
		int wrong = 0;
		int chests = 0;
		int filled = 0;
		int guns = 0;

		for (int x = -ArenaBlueprint.RADIUS; x <= ArenaBlueprint.RADIUS; x++) {
			for (int z = -ArenaBlueprint.RADIUS; z <= ArenaBlueprint.RADIUS; z++) {
				for (int y = ArenaBlueprint.MIN_Y; y <= ArenaBlueprint.MAX_Y; y++) {
					BlockPos pos = new BlockPos(x, ArenaBuilder.FLOOR_Y + y, z);
					BlockState wanted = states[blueprint.cell(x, y, z)];

					if (!ArenaBuilder.matches(arena.getBlockState(pos), wanted) && wrong++ < 15) {
						GunDrops.LOGGER.warn("TEST: {} should be {} but is {}", pos, wanted, arena.getBlockState(pos));
					}

					if (arena.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity chest) {
						chests++;
						chest.unpackLootTable(null);
						if (!chest.isEmpty()) filled++;

						for (int slot = 0; slot < chest.getContainerSize(); slot++) {
							if (PointBlank.isGun(chest.getItem(slot).getItem())) guns++;
						}
					}
				}
			}
		}

		GunDrops.LOGGER.info("TEST: arena has {} wrong blocks, {} of {} chests filled, {} guns in them", wrong, filled, chests, guns);
		check(wrong < 50, wrong + " blocks of the arena are wrong");
		check(chests == 30 && filled == chests, filled + " of " + chests + " chests have loot, expected 30");

		if (FabricLoader.getInstance().isModLoaded("pointblank")) check(guns >= 60, "Only " + guns + " guns in the chests");
	}

	private static void playMatch(ClientGameTestContext context, TestSingleplayerContext world) {
		Vec3 home = world.getServer().computeOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().get(0);
			player.teleportTo(server.overworld(), 0.5, 200, 0.5, Set.of(), 0, 0, true);
			player.setGameMode(GameType.CREATIVE);
			GunDropsConfig.Deathmatch config = GunDropsConfig.get().deathmatch;
			config.graceSeconds = 2;
			config.shrinkMinutes = 0.5;
			ArenaBuilder.reset();
			check(Deathmatch.start(server), "The match was refused");
			return player.position();
		});

		for (int i = 0; i < 2000 && !world.getServer().computeOnServer(server -> Deathmatch.isRunning()); i++) context.waitTick();
		context.waitTicks(10);

		world.getServer().runOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().get(0);
			check(player.level() == ArenaBuilder.level(server), "The player is not in the arena");
			check(player.gameMode.getGameModeForPlayer() == GameType.ADVENTURE, "The player is not in adventure mode");
			check(player.level().getBlockState(player.blockPosition().below()).is(Blocks.GOLD_BLOCK), "The player is not on a spawn pad");
			check(player.level().getWorldBorder().getSize() == ArenaBlueprint.BORDER_SIZE, "The border has the wrong size");
		});
		context.waitTicks(160);

		world.getServer().runOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().get(0);
			double size = player.level().getWorldBorder().getSize();
			GunDrops.LOGGER.info("TEST: border is {} wide after a few seconds of fighting", size);
			check(size < 195, "The border is not shrinking");
			player.hurtServer(player.level(), player.level().damageSources().generic(), 1000);
			check(player.gameMode.getGameModeForPlayer() == GameType.SPECTATOR, "The player is not watching after losing");
		});
		context.waitTicks(150);

		world.getServer().runOnServer(server -> {
			ServerPlayer player = server.getPlayerList().getPlayers().get(0);
			check(!Deathmatch.isRunning(), "The match did not end");
			check(player.level() == server.overworld() && player.position().distanceTo(home) < 5, "The player was not sent home");
			check(player.gameMode.getGameModeForPlayer() == GameType.CREATIVE, "The game mode was not restored");
			GunDrops.LOGGER.info("TEST: a full match in the custom arena works");
		});
	}

	private static void check(boolean condition, String message) {
		if (!condition) throw new AssertionError(message);
	}

	/** Writes a small copy to the log, for places where only the log can be downloaded. */
	private static void print(String name, Path file) {
		try {
			Image small = ImageIO.read(file.toFile()).getScaledInstance(1280, 720, Image.SCALE_SMOOTH);
			BufferedImage image = new BufferedImage(1280, 720, BufferedImage.TYPE_INT_RGB);
			image.getGraphics().drawImage(small, 0, 0, null);
			ByteArrayOutputStream bytes = new ByteArrayOutputStream();
			ImageIO.write(image, "jpg", bytes);
			String text = Base64.getEncoder().encodeToString(bytes.toByteArray());

			for (int i = 0; i < text.length(); i += 4000) {
				System.out.println("SCREENSHOT " + name + " " + text.substring(i, Math.min(text.length(), i + 4000)));
			}
		} catch (IOException e) {
			throw new RuntimeException(e);
		}
	}
}

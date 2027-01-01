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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

import dev.gundrops.deathmatch.arena.ArenaBuilder;

/** Opens the real game, builds the arena and photographs it. The pictures end up in the screenshots folder. */
public final class ArenaScreenshots implements FabricClientGameTest {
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
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			context.runOnClient(client -> {
				client.options.renderDistance().set(16);
				client.options.hideGui = true;
			});

			for (int i = 0; i < 2000; i++) {
				if (world.getServer().computeOnServer(ArenaBuilder::work)) break;
				context.waitTick();
			}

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
				context.waitTicks(view == VIEWS[0] ? 300 : 120);
				Path file = context.takeScreenshot(TestScreenshotOptions.of(view.name).disableCounterPrefix().withSize(1600, 900));
				if (System.getenv("PRINT_SCREENSHOTS") != null) print(view.name, file);
			}
		}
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

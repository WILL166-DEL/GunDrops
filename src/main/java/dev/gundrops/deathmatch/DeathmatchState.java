package dev.gundrops.deathmatch;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import dev.gundrops.GunDrops;

/**
 * Saved in the world folder as gundrops-deathmatch.json. Holds everything needed to put the world and the players
 * back, so a crash or a disconnect in the middle of a match never leaves anyone stuck in the arena.
 */
final class DeathmatchState {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Where a player was, and in which game mode, before the match. */
	static final class SavedPlayer {
		String dimension;
		double x;
		double y;
		double z;
		float yaw;
		float pitch;
		String gameMode;
	}

	/** The world settings a match changes. */
	static final class SavedWorld {
		String dimension;
		double centerX;
		double centerZ;
		double size;
		double safeZone;
		double damagePerBlock;
		boolean pvp;
	}

	/** Ticks played since the last match. Only counts while someone is online. */
	long playedTicks;
	/** Not null only while a match is running, or if the game crashed during one. */
	SavedWorld world;
	/** By player UUID. An entry stays until that player has been put back. */
	Map<String, SavedPlayer> players = new HashMap<>();

	private static Path path(MinecraftServer server) {
		return server.getWorldPath(LevelResource.ROOT).resolve("gundrops-deathmatch.json");
	}

	static DeathmatchState load(MinecraftServer server) {
		Path path = path(server);

		if (Files.exists(path)) {
			try (Reader reader = Files.newBufferedReader(path)) {
				DeathmatchState state = GSON.fromJson(reader, DeathmatchState.class);

				if (state != null) {
					if (state.players == null) state.players = new HashMap<>();
					return state;
				}
			} catch (IOException | JsonParseException e) {
				GunDrops.LOGGER.error("Could not read {}, starting the deathmatch timer from zero", path, e);
			}
		}

		return new DeathmatchState();
	}

	void save(MinecraftServer server) {
		try (Writer writer = Files.newBufferedWriter(path(server))) {
			GSON.toJson(this, writer);
		} catch (IOException e) {
			GunDrops.LOGGER.error("Could not save the deathmatch state", e);
		}
	}
}

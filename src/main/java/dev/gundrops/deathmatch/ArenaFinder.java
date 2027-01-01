package dev.gundrops.deathmatch;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

import dev.gundrops.GunDrops;
import dev.gundrops.config.GunDropsConfig;
import dev.gundrops.deathmatch.arena.ArenaBlueprint;
import dev.gundrops.deathmatch.arena.ArenaBuilder;

/** Picks the arena and safe places to stand in it. */
final class ArenaFinder {
	private static final int MIN_DISTANCE = 2000;
	private static final int MAX_DISTANCE = 5000;
	private static final int PLATFORM_Y = 100;

	/** {@code custom} is true for the purpose-built arena, false for an area of normal terrain. */
	record Arena(ServerLevel level, double x, double z, int size, boolean custom) {
	}

	private ArenaFinder() {
	}

	static boolean usesCustomArena(MinecraftServer server, GunDropsConfig.Deathmatch settings) {
		return settings.customArena && settings.arena == null && ArenaBuilder.level(server) != null;
	}

	static Arena find(MinecraftServer server, GunDropsConfig.Deathmatch settings) {
		if (usesCustomArena(server, settings)) {
			return new Arena(ArenaBuilder.level(server), 0.5, 0.5, ArenaBlueprint.BORDER_SIZE, true);
		}

		if (settings.arena != null) {
			ServerLevel level = levelById(server, settings.arena.dimension);

			if (level != null) return new Arena(level, settings.arena.x + 0.5, settings.arena.z + 0.5, settings.arenaSize, false);

			GunDrops.LOGGER.warn("Unknown arena dimension '{}', picking an arena automatically", settings.arena.dimension);
		}

		ServerLevel level = server.overworld();
		BlockPos spawn = server.getRespawnData().pos();
		RandomSource random = level.getRandom();
		double x = spawn.getX();
		double z = spawn.getZ();

		// Reading biomes does not generate chunks, so trying many places is cheap.
		for (int attempt = 0; attempt < 64; attempt++) {
			double angle = random.nextDouble() * Math.PI * 2;
			double distance = MIN_DISTANCE + random.nextDouble() * (MAX_DISTANCE - MIN_DISTANCE);
			x = Math.floor(spawn.getX() + Math.cos(angle) * distance) + 0.5;
			z = Math.floor(spawn.getZ() + Math.sin(angle) * distance) + 0.5;

			if (isLand(level, x, z, settings.arenaSize / 2.0)) break;
		}

		return new Arena(level, x, z, settings.arenaSize, false);
	}

	private static boolean isLand(ServerLevel level, double centerX, double centerZ, double radius) {
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				int x = (int) (centerX + dx * radius * 0.7);
				int z = (int) (centerZ + dz * radius * 0.7);
				Holder<Biome> biome = level.getUncachedNoiseBiome(x >> 2, level.getSeaLevel() >> 2, z >> 2);

				if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_RIVER)) return false;
			}
		}

		return true;
	}

	/** One of the spawn pads of the custom arena. */
	static BlockPos spawnPad(int pad) {
		double angle = ArenaBlueprint.spawnAngle(pad);
		return new BlockPos((int) Math.round(Math.cos(angle) * ArenaBlueprint.SPAWN_RADIUS), ArenaBuilder.FLOOR_Y + 1,
				(int) Math.round(Math.sin(angle) * ArenaBlueprint.SPAWN_RADIUS));
	}

	/** A spot on the ground, on a ring around the center. Avoids water and lava where it can. */
	static BlockPos standingSpot(Arena arena, double angle, double radius) {
		BlockPos spot = null;

		for (int attempt = 0; attempt < 8; attempt++) {
			double distance = radius * (1.0 - attempt * 0.1);
			spot = surface(arena.level(), (int) Math.floor(arena.x() + Math.cos(angle) * distance),
					(int) Math.floor(arena.z() + Math.sin(angle) * distance));

			if (arena.level().getFluidState(spot.below()).isEmpty()) return spot;
		}

		return spot;
	}

	private static BlockPos surface(ServerLevel level, int x, int z) {
		level.getChunk(x >> 4, z >> 4);
		int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);

		if (y > level.getMinY() + 1) return new BlockPos(x, y, z);

		// Void worlds have no ground, so build a small platform.
		BlockPos spot = new BlockPos(x, PLATFORM_Y, z);

		for (BlockPos floor : BlockPos.betweenClosed(spot.offset(-2, -1, -2), spot.offset(2, -1, 2))) {
			level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
		}

		return spot;
	}

	static ServerLevel levelById(MinecraftServer server, String id) {
		for (ServerLevel level : server.getAllLevels()) {
			Identifier key = level.dimension().identifier();

			if (key.toString().equals(id)) return level;
		}

		return null;
	}
}

package dev.gundrops.deathmatch.arena;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.storage.loot.LootTable;

import dev.gundrops.GunDrops;

/**
 * Puts the {@link ArenaBlueprint} into the arena dimension, a little every tick so the game keeps running smoothly.
 * Before every match it runs again: only blocks that changed are replaced, and the chests are refilled.
 */
public final class ArenaBuilder {
	public static final ResourceKey<Level> DIMENSION = ResourceKey.create(Registries.DIMENSION, GunDrops.id("arena"));
	public static final ResourceKey<LootTable> CHEST_LOOT = ResourceKey.create(Registries.LOOT_TABLE, GunDrops.id("chests/arena"));
	/** World height of the arena floor. */
	public static final int FLOOR_Y = 100;

	/** Building time per tick. A tick has 50 ms, so this leaves most of it for the game. */
	private static final long NANOS_PER_TICK = 15_000_000;
	/** Blocks go in exactly as designed: no neighbour reactions, no item drops. */
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
	private static final int MIN_CHUNK = -ArenaBlueprint.RADIUS >> 4;
	private static final int CHUNKS = (ArenaBlueprint.RADIUS >> 4) - MIN_CHUNK + 1;

	private static CompletableFuture<ArenaBlueprint> design;
	private static BlockState[] states;
	private static int step;
	private static int changed;
	private static boolean ready;
	private static final List<BlockPos> chests = new ArrayList<>();
	/** Bars, walls and stairs, which change shape to fit their neighbours once everything is in place. */
	private static final List<BlockPos> joined = new ArrayList<>();

	private ArenaBuilder() {
	}

	public static ServerLevel level(MinecraftServer server) {
		return server.getLevel(DIMENSION);
	}

	public static boolean isReady() {
		return ready;
	}

	/** Forget the current state, so the next match gets a fresh arena. */
	public static void reset() {
		design = null;
		states = null;
		step = 0;
		changed = 0;
		ready = false;
		chests.clear();
		joined.clear();
	}

	/** From 0 to 100. */
	public static int percent() {
		return ready ? 100 : Math.min(99, step * 100 / (CHUNKS * CHUNKS * 2));
	}

	/** Call every tick while the arena is needed. Returns true once it is finished. */
	public static boolean work(MinecraftServer server) {
		if (ready) return true;

		if (design == null) {
			design = CompletableFuture.supplyAsync(ArenaBlueprint::new);
			return false;
		}

		if (!design.isDone()) return false;

		ArenaBlueprint blueprint = design.join();
		ServerLevel level = level(server);
		if (states == null) states = parse(server, blueprint.palette());

		long deadline = System.nanoTime() + NANOS_PER_TICK;

		// First every solid block, then the lava, so it never has anywhere to flow.
		while (step < CHUNKS * CHUNKS * 2) {
			buildChunk(level, blueprint, step % (CHUNKS * CHUNKS), step >= CHUNKS * CHUNKS);
			step++;
			if (System.nanoTime() > deadline) return false;
		}

		for (BlockPos pos : joined) {
			BlockState state = level.getBlockState(pos);
			BlockState fitted = Block.updateFromNeighbourShapes(state, level, pos);
			if (fitted != state && !fitted.isAir()) level.setBlock(pos, fitted, FLAGS);
		}

		removeLooseEntities(level);
		for (BlockPos pos : chests) fillChest(level, pos);

		GunDrops.LOGGER.info("The arena is ready: {} blocks placed, {} chests filled", changed, chests.size());
		ready = true;
		design = null;
		states = null;
		return true;
	}

	private static void buildChunk(ServerLevel level, ArenaBlueprint blueprint, int index, boolean lavaPass) {
		int chunkX = MIN_CHUNK + index / CHUNKS;
		int chunkZ = MIN_CHUNK + index % CHUNKS;
		LevelChunk chunk = level.getChunk(chunkX, chunkZ);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

		for (int x = chunkX << 4; x < (chunkX << 4) + 16; x++) {
			if (Math.abs(x) > ArenaBlueprint.RADIUS) continue;

			for (int z = chunkZ << 4; z < (chunkZ << 4) + 16; z++) {
				if (Math.abs(z) > ArenaBlueprint.RADIUS) continue;

				for (int y = ArenaBlueprint.MIN_Y; y <= ArenaBlueprint.MAX_Y; y++) {
					BlockState wanted = states[blueprint.cell(x, y, z)];
					if (wanted.is(Blocks.LAVA) != lavaPass) continue;

					pos.set(x, FLOOR_Y + y, z);

					if (!matches(chunk.getBlockState(pos), wanted)) {
						level.setBlock(pos, wanted, FLAGS);
						changed++;
					}

					if (wanted.is(Blocks.CHEST)) chests.add(pos.immutable());
					if (joins(wanted)) joined.add(pos.immutable());
				}
			}
		}
	}

	private static boolean joins(BlockState state) {
		return state.getBlock() instanceof IronBarsBlock || state.getBlock() instanceof WallBlock || state.getBlock() instanceof StairBlock;
	}

	/** True if the block in the world is the one from the design, whatever shape it took to join its neighbours. */
	public static boolean matches(BlockState actual, BlockState wanted) {
		return actual == wanted || joins(wanted) && actual.is(wanted.getBlock());
	}

	private static void fillChest(ServerLevel level, BlockPos pos) {
		if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity chest) {
			chest.setLootTable(null);
			chest.clearContent();
			chest.setLootTable(CHEST_LOOT, level.getRandom().nextLong());
			chest.setChanged();
		}
	}

	/** Items, arrows and the like left over from the last match. */
	public static void removeLooseEntities(ServerLevel level) {
		List<Entity> loose = new ArrayList<>();
		level.getAllEntities().forEach(loose::add);

		for (Entity entity : loose) {
			if (!(entity instanceof Player)) entity.discard();
		}
	}

	/** Turns names such as {@code ladder[facing=north]} into block states. */
	public static BlockState[] parse(MinecraftServer server, List<String> palette) {
		BlockState[] parsed = new BlockState[palette.size()];

		for (int i = 0; i < parsed.length; i++) {
			try {
				parsed[i] = BlockStateParser.parseForBlock(server.registryAccess().lookupOrThrow(Registries.BLOCK), palette.get(i), false).blockState();
			} catch (CommandSyntaxException e) {
				throw new IllegalStateException("The arena uses an unknown block: " + palette.get(i), e);
			}
		}

		return parsed;
	}
}

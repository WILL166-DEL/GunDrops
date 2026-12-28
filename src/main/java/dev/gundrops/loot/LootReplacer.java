package dev.gundrops.loot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import dev.gundrops.config.GunDropsConfig;
import dev.gundrops.config.GunDropsConfig.Fallback;
import dev.gundrops.mixin.LootContextAccessor;

/** Swaps the result of a finished loot roll for guns. Always runs on the server thread. */
public final class LootReplacer {
	private enum Source { BLOCK, MOB, CHEST, FISHING, BARTERING }

	private record TierOverride<T>(IdMatcher<T> matcher, int tier) {
	}

	private static IdMatcher<Block> excludedBlocks;
	private static IdMatcher<EntityType<?>> excludedMobs;
	private static IdMatcher<Item> keptItems;
	private static List<TierOverride<Block>> blockTiers = List.of();
	private static List<TierOverride<EntityType<?>>> mobTiers = List.of();

	private static long budgetTick = Long.MIN_VALUE;
	private static int gunsThisTick;

	private LootReplacer() {
	}

	/** Re-parses the ID lists after the config changes. */
	public static void reloadFilters() {
		GunDropsConfig config = GunDropsConfig.get();
		excludedBlocks = new IdMatcher<>(Registries.BLOCK, config.excludedBlocks);
		excludedMobs = new IdMatcher<>(Registries.ENTITY_TYPE, config.excludedMobs);
		keptItems = new IdMatcher<>(Registries.ITEM, config.keepProgressionItems ? config.progressionItems : List.of());

		List<TierOverride<Block>> blocks = new ArrayList<>();
		for (Map.Entry<String, Integer> entry : config.progression.blockTiers.entrySet()) {
			blocks.add(new TierOverride<>(new IdMatcher<>(Registries.BLOCK, List.of(entry.getKey())), clampTier(entry.getValue())));
		}
		blockTiers = blocks;

		List<TierOverride<EntityType<?>>> mobs = new ArrayList<>();
		for (Map.Entry<String, Integer> entry : config.progression.mobTiers.entrySet()) {
			mobs.add(new TierOverride<>(new IdMatcher<>(Registries.ENTITY_TYPE, List.of(entry.getKey())), clampTier(entry.getValue())));
		}
		mobTiers = mobs;
	}

	public static void onDrops(Holder<LootTable> table, LootContext context, List<ItemStack> drops) {
		if (excludedBlocks == null || GunPool.size() == 0) return;

		Source source = table.unwrapKey().map(LootReplacer::classify).orElse(null);
		if (source == null) return;

		GunDropsConfig config = GunDropsConfig.get();
		GunDropsConfig.Rule rule = switch (source) {
			case BLOCK -> config.blocks;
			case MOB -> config.mobs;
			case CHEST -> config.chests;
			case FISHING -> config.fishing;
			case BARTERING -> config.bartering;
		};

		if (!rule.enabled || drops.isEmpty() && !rule.includeEmpty) return;

		// Nested inside another table: the outer one gets replaced, so skip this and avoid rolling twice.
		if (!((LootContextAccessor) (Object) context).gundrops$getVisitedElements().isEmpty()) return;

		BlockState block = source == Source.BLOCK ? context.getOptionalParameter(LootContextParams.BLOCK_STATE) : null;
		Entity mob = source == Source.MOB ? (Entity) context.getOptionalParameter(LootContextParams.THIS_ENTITY) : null;

		if (block != null && matches(excludedBlocks, block)) return;
		if (mob != null && matches(excludedMobs, mob)) return;

		List<ItemStack> kept = drops.stream().filter(LootReplacer::isKept).toList();
		if (!drops.isEmpty() && kept.size() == drops.size()) return;

		RandomSource random = context.getLevel().getRandom();

		if (random.nextDouble() >= rule.chance) {
			fallBack(rule.onMiss, drops, kept);
			return;
		}

		if ((source == Source.BLOCK || source == Source.MOB)
				&& !takeFromBudget(context.getLevel().getGameTime(), config.performance.maxGunsPerTick)) {
			fallBack(config.performance.overCap, drops, kept);
			return;
		}

		int guns = source == Source.CHEST
				? config.gunsPerChestMin + random.nextInt(config.gunsPerChestMax - config.gunsPerChestMin + 1)
				: 1;
		int tier = config.progression.enabled ? tierOf(source, block, mob, context, config.progression) : 0;

		drops.clear();
		drops.addAll(kept);

		for (int i = 0; i < guns; i++) {
			GunPool.addRandomGun(random, tier, drops);
		}
	}

	/** Goes by the table's folder, so tables from other mods and data packs are covered as well. */
	private static Source classify(ResourceKey<LootTable> key) {
		String path = key.identifier().getPath();

		if (path.startsWith("blocks/")) return Source.BLOCK;
		if (path.startsWith("entities/")) return Source.MOB;
		if (path.startsWith("chests/")) return Source.CHEST;
		if (path.equals("gameplay/fishing")) return Source.FISHING;
		if (path.equals("gameplay/piglin_bartering")) return Source.BARTERING;
		return null;
	}

	private static void fallBack(Fallback mode, List<ItemStack> drops, List<ItemStack> kept) {
		if (mode == Fallback.NOTHING) {
			drops.clear();
			drops.addAll(kept);
		}
	}

	private static boolean takeFromBudget(long tick, int max) {
		if (tick != budgetTick) {
			budgetTick = tick;
			gunsThisTick = 0;
		}

		return gunsThisTick++ < max;
	}

	private static boolean isKept(ItemStack stack) {
		return keptItems.matches(BuiltInRegistries.ITEM.getKey(stack.getItem()), stack::is);
	}

	private static boolean matches(IdMatcher<Block> matcher, BlockState state) {
		return matcher.matches(BuiltInRegistries.BLOCK.getKey(state.getBlock()), state::is);
	}

	private static boolean matches(IdMatcher<EntityType<?>> matcher, Entity entity) {
		EntityType<?> type = entity.getType();
		return matcher.matches(BuiltInRegistries.ENTITY_TYPE.getKey(type), tag -> type.builtInRegistryHolder().is(tag));
	}

	// ---- progression ----

	private static int tierOf(Source source, BlockState block, Entity mob, LootContext context,
			GunDropsConfig.Progression progression) {
		return switch (source) {
			case BLOCK -> block == null ? 1 : blockTier(block, context, progression);
			case MOB -> mob == null ? 1 : mobTier(mob, progression);
			case CHEST -> clampTier(progression.chestTier);
			case FISHING -> clampTier(progression.fishingTier);
			case BARTERING -> clampTier(progression.barteringTier);
		};
	}

	private static int blockTier(BlockState block, LootContext context, GunDropsConfig.Progression progression) {
		for (TierOverride<Block> override : blockTiers) {
			if (matches(override.matcher(), block)) return override.tier();
		}

		Vec3 origin = context.getOptionalParameter(LootContextParams.ORIGIN);
		BlockPos pos = origin == null ? BlockPos.ZERO : BlockPos.containing(origin);
		return tierFromThresholds(block.getDestroySpeed(context.getLevel(), pos), progression.blockHardness);
	}

	private static int mobTier(Entity mob, GunDropsConfig.Progression progression) {
		for (TierOverride<EntityType<?>> override : mobTiers) {
			if (matches(override.matcher(), mob)) return override.tier();
		}

		return mob instanceof LivingEntity living ? tierFromThresholds(living.getMaxHealth(), progression.mobHealth) : 1;
	}

	static int tierFromThresholds(double value, double[] thresholds) {
		int tier = 1;

		for (double threshold : thresholds) {
			if (value >= threshold) tier++;
		}

		return clampTier(tier);
	}

	private static int clampTier(Integer tier) {
		return tier == null ? 1 : Math.clamp(tier, 1, 5);
	}
}

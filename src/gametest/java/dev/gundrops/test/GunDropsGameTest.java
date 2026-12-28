package dev.gundrops.test;

import java.util.ArrayList;
import java.util.List;

import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;

import dev.gundrops.GunDrops;
import dev.gundrops.compat.PointBlank;
import dev.gundrops.config.GunDropsConfig;
import dev.gundrops.loot.GunPool;
import dev.gundrops.loot.LootReplacer;

/** Rolls real loot tables on a real server. Uses Point Blank's guns if it is installed, otherwise a crossbow. */
public final class GunDropsGameTest {
	private static final String STAND_IN_GUN = "minecraft:crossbow";

	@GameTest
	public void gunPoolIsFilled(GameTestHelper helper) {
		setUp();

		if (hasPointBlank()) {
			long guns = BuiltInRegistries.ITEM.stream().filter(PointBlank::isGun).count();
			long withoutAmmo = BuiltInRegistries.ITEM.stream().filter(PointBlank::isGun)
					.filter(gun -> PointBlank.ammoFor(gun).isEmpty())
					.peek(gun -> GunDrops.LOGGER.warn("TEST: no ammo found for {}", gun))
					.count();
			GunDrops.LOGGER.info("TEST: Point Blank has {} guns, {} without readable ammo", guns, withoutAmmo);
			check(helper, guns > 0, "Point Blank is installed but no guns were found");
			check(helper, withoutAmmo < guns, "Could not read the ammo of any Point Blank gun");
		}

		check(helper, GunPool.size() > 0, "The gun pool is empty");
		helper.succeed();
	}

	@GameTest
	public void dirtDropsGun(GameTestHelper helper) {
		setUp();

		for (int i = 0; i < 200; i++) {
			checkGunWithAmmo(helper, rollBlock(helper, Blocks.DIRT));
		}

		helper.succeed();
	}

	@GameTest
	public void mobsDropGuns(GameTestHelper helper) {
		setUp();
		checkGunWithAmmo(helper, rollEntity(helper, EntityType.ZOMBIE));
		// A sheep's wool comes from a second table inside its own. That must not add a second gun.
		checkGunWithAmmo(helper, rollEntity(helper, EntityType.SHEEP));
		helper.succeed();
	}

	@GameTest
	public void capStopsExtraDrops(GameTestHelper helper) {
		setUp();
		GunDropsConfig.get().performance.maxGunsPerTick = 0;
		List<ItemStack> drops = rollBlock(helper, Blocks.DIRT);
		check(helper, drops.isEmpty(), "Expected nothing over the cap, got " + drops);
		helper.succeed();
	}

	@GameTest
	public void progressionItemsAreKept(GameTestHelper helper) {
		setUp();
		GunDropsConfig.get().keepProgressionItems = true;
		LootReplacer.reloadFilters();
		List<ItemStack> drops = rollBlock(helper, Blocks.OAK_LOG);
		check(helper, drops.size() == 1 && drops.get(0).is(Items.OAK_LOG), "Expected one oak log, got " + drops);
		helper.succeed();
	}

	/** Every test starts from the default settings. */
	private static void setUp() {
		GunDropsConfig config = GunDropsConfig.resetToDefaults();
		config.performance.maxGunsPerTick = 100_000;

		if (!hasPointBlank()) {
			GunDropsConfig.GunOverride override = new GunDropsConfig.GunOverride();
			override.ammo = "minecraft:arrow";
			config.extraGuns.add(STAND_IN_GUN);
			config.gunOverrides.put(STAND_IN_GUN, override);
		}

		GunPool.rebuild();
		LootReplacer.reloadFilters();
	}

	private static boolean hasPointBlank() {
		return FabricLoader.getInstance().isModLoaded("pointblank");
	}

	private static void checkGunWithAmmo(GameTestHelper helper, List<ItemStack> drops) {
		check(helper, !drops.isEmpty() && drops.size() <= 2, "Expected a gun and maybe ammo, got " + drops);
		ItemStack gun = drops.get(0);

		if (hasPointBlank()) {
			check(helper, PointBlank.isGun(gun.getItem()), "Expected a Point Blank gun, got " + drops);

			if (PointBlank.ammoFor(gun.getItem()).isEmpty()) return;

			check(helper, drops.size() == 2 && PointBlank.ammoFor(gun.getItem()).contains(drops.get(1).getItem()),
					"Expected ammo that fits the gun, got " + drops);
		} else {
			check(helper, drops.size() == 2 && gun.is(Items.CROSSBOW) && drops.get(1).is(Items.ARROW),
					"Expected a crossbow and arrows, got " + drops);
		}
	}

	private static void check(GameTestHelper helper, boolean condition, String message) {
		helper.assertTrue(condition, Component.literal(message));
	}

	private static List<ItemStack> rollBlock(GameTestHelper helper, Block block) {
		return block.defaultBlockState().getDrops(new LootParams.Builder(helper.getLevel())
				.withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
				.withParameter(LootContextParams.TOOL, ItemStack.EMPTY));
	}

	private static List<ItemStack> rollEntity(GameTestHelper helper, EntityType<?> type) {
		ServerLevel level = helper.getLevel();
		Entity entity = helper.spawn(type, BlockPos.ZERO);
		ResourceKey<LootTable> key = type.getDefaultLootTable().orElseThrow();
		LootParams params = new LootParams.Builder(level)
				.withParameter(LootContextParams.THIS_ENTITY, entity)
				.withParameter(LootContextParams.ORIGIN, Vec3.ZERO)
				.withParameter(LootContextParams.DAMAGE_SOURCE, level.damageSources().generic())
				.create(LootContextParamSets.ENTITY);
		return new ArrayList<>(level.getServer().reloadableRegistries().getLootTable(key).getRandomItems(params, 0L));
	}
}

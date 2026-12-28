package dev.gundrops.loot;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import dev.gundrops.GunDrops;
import dev.gundrops.compat.PointBlank;
import dev.gundrops.config.GunDropsConfig;

/** The guns that can drop. Built once at server start and again on /gundrops reload. */
public final class GunPool {
	/** Point Blank's own creative ammo. Its guns list it next to their normal ammo. */
	private static final String CREATIVE_AMMO = "pointblank:ammocreative";

	/** One gun, its tier, the normal ammo that can drop with it, and whether it also accepts creative ammo. */
	public record Gun(Item item, int tier, int weight, List<Item> ammo, boolean takesCreativeAmmo) {
	}

	private record Group(List<Gun> guns, int totalWeight) {
		static Group of(List<Gun> guns) {
			return new Group(List.copyOf(guns), guns.stream().mapToInt(Gun::weight).sum());
		}
	}

	private static final Group EMPTY = new Group(List.of(), 0);
	private static Group all = EMPTY;
	/** Index = tier (1-5). Holds that tier's guns, or the nearest tier's if it has none. */
	private static Group[] byTier = {EMPTY, EMPTY, EMPTY, EMPTY, EMPTY, EMPTY};

	private GunPool() {
	}

	public static int size() {
		return all.guns().size();
	}

	public static void rebuild() {
		GunDropsConfig config = GunDropsConfig.get();
		List<Gun> everything = new ArrayList<>();

		for (Item item : BuiltInRegistries.ITEM) {
			Identifier id = BuiltInRegistries.ITEM.getKey(item);
			boolean automatic = config.gunNamespaces.contains(id.getNamespace()) && PointBlank.isGun(item);

			if ((automatic || config.extraGuns.contains(id.toString())) && isAllowed(config, id.toString())) {
				Gun gun = createGun(config, item, id.toString());
				if (gun.weight() > 0) everything.add(gun);
			}
		}

		List<List<Gun>> tiers = new ArrayList<>();

		for (int tier = 0; tier <= 5; tier++) {
			int wanted = tier;
			tiers.add(everything.stream().filter(gun -> gun.tier() == wanted).toList());
		}

		Group[] groups = new Group[6];

		for (int tier = 0; tier <= 5; tier++) {
			groups[tier] = Group.of(nearestTier(tiers, tier));
		}

		all = Group.of(everything);
		byTier = groups;

		if (everything.isEmpty()) {
			GunDrops.LOGGER.warn("No guns found, so normal drops stay on. Is Vic's Point Blank installed?");
		} else {
			GunDrops.LOGGER.info("Loaded {} guns. Per tier 1-5: {} {} {} {} {}", everything.size(), tiers.get(1).size(),
					tiers.get(2).size(), tiers.get(3).size(), tiers.get(4).size(), tiers.get(5).size());
		}
	}

	private static boolean isAllowed(GunDropsConfig config, String id) {
		return !config.gunBlacklist.contains(id) && (config.gunWhitelist.isEmpty() || config.gunWhitelist.contains(id));
	}

	private static Gun createGun(GunDropsConfig config, Item item, String id) {
		GunDropsConfig.GunOverride override = config.gunOverrides.getOrDefault(id, new GunDropsConfig.GunOverride());
		List<Item> compatible = PointBlank.ammoFor(item);
		boolean takesCreative = compatible.stream().anyMatch(GunPool::isCreativeAmmo);
		List<Item> ammo = override.ammo.isBlank()
				? compatible
				: findItem(override.ammo).map(List::of).orElse(List.of());

		// Creative ammo says nothing about the gun's tier and has its own drop chance, so keep it out of this list.
		// Unregistered items report the ID minecraft:air.
		ammo = ammo.stream()
				.filter(it -> !isCreativeAmmo(it) && !BuiltInRegistries.ITEM.getKey(it).toString().equals("minecraft:air"))
				.toList();

		int tier = override.tier > 0 ? override.tier : tierFromAmmo(config.progression, ammo);
		return new Gun(item, tier, override.weight, ammo, takesCreative);
	}

	private static boolean isCreativeAmmo(Item item) {
		return BuiltInRegistries.ITEM.getKey(item).toString().equals(CREATIVE_AMMO);
	}

	private static int tierFromAmmo(GunDropsConfig.Progression progression, List<Item> ammo) {
		int tier = 0;
		int longest = 0;

		if (!ammo.isEmpty()) {
			String name = BuiltInRegistries.ITEM.getKey(ammo.get(0)).getPath();

			for (Map.Entry<String, Integer> entry : progression.ammoTiers.entrySet()) {
				if (entry.getValue() != null && name.startsWith(entry.getKey()) && entry.getKey().length() > longest) {
					longest = entry.getKey().length();
					tier = Math.clamp(entry.getValue(), 1, 5);
				}
			}
		}

		return tier == 0 ? progression.unknownAmmoTier : tier;
	}

	private static List<Gun> nearestTier(List<List<Gun>> tiers, int wanted) {
		for (int distance = 0; distance <= 5; distance++) {
			// Look down first, so a missing tier never hands out something stronger than it should.
			if (wanted - distance >= 1 && !tiers.get(wanted - distance).isEmpty()) return tiers.get(wanted - distance);
			if (wanted + distance <= 5 && !tiers.get(wanted + distance).isEmpty()) return tiers.get(wanted + distance);
		}

		return List.of();
	}

	private static Optional<Item> findItem(String id) {
		try {
			return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id));
		} catch (RuntimeException e) {
			GunDrops.LOGGER.warn("Ignoring invalid ammo ID '{}' in gundrops.json", id);
			return Optional.empty();
		}
	}

	/**
	 * Adds one random gun, plus ammo if enabled, to {@code drops}.
	 *
	 * @param tier 1-5, or 0 to pick from every gun
	 */
	public static void addRandomGun(RandomSource random, int tier, List<ItemStack> drops) {
		Group group = tier == 0 ? all : byTier[tier];

		if (group.totalWeight() <= 0) return;

		int roll = random.nextInt(group.totalWeight());

		for (Gun gun : group.guns()) {
			roll -= gun.weight();

			if (roll < 0) {
				addGun(random, gun, drops);
				return;
			}
		}
	}

	private static void addGun(RandomSource random, Gun gun, List<ItemStack> drops) {
		GunDropsConfig.Ammo settings = GunDropsConfig.get().ammo;
		drops.add(new ItemStack(gun.item()));

		if (!settings.dropWithGun || random.nextDouble() >= settings.dropChance) return;

		int min = settings.minByTier[gun.tier() - 1];
		int max = settings.maxByTier[gun.tier() - 1];
		int count = min + random.nextInt(max - min + 1);

		if (count <= 0) return;

		if (gun.takesCreativeAmmo() && random.nextDouble() < settings.creativeAmmoChance) {
			findItem(CREATIVE_AMMO).ifPresent(creative -> drops.add(new ItemStack(creative, count)));
		} else if (!gun.ammo().isEmpty()) {
			drops.add(new ItemStack(gun.ammo().get(random.nextInt(gun.ammo().size())), count));
		}
	}
}

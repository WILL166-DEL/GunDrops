package dev.gundrops.compat;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import dev.gundrops.GunDrops;

/**
 * Reads guns from Vic's Point Blank. Uses reflection because Point Blank publishes no API or source, so GunDrops
 * builds without its jar. It only runs at server start and on /gundrops reload, never while loot is rolling.
 */
public final class PointBlank {
	private static final String GUN_CLASS = "com.vicmatskiv.pointblank.item.GunItem";

	private PointBlank() {
	}

	public static boolean isGun(Item item) {
		return gunClass(item) != null;
	}

	/** Every ammo item the gun can fire. Empty if it has none, or Point Blank changed how it stores this. */
	public static List<Item> ammoFor(Item gun) {
		Class<?> gunClass = gunClass(gun);
		List<Item> found = new ArrayList<>();

		if (gunClass == null) return found;

		try {
			collectItems(gunClass.getMethod("getCompatibleAmmo").invoke(gun), found);

			// Launchers and similar guns set their ammo on the fire mode instead.
			if (found.isEmpty()
					&& gunClass.getMethod("getFireModes", ItemStack.class).invoke(null, new ItemStack(gun)) instanceof Iterable<?> modes) {
				for (Object mode : modes) {
					collectItems(List.of(mode.getClass().getMethod("getAmmo").invoke(mode)), found);
				}
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			GunDrops.LOGGER.warn("Could not read the ammo of {}: {}", gun, e.toString());
		}

		return found;
	}

	private static void collectItems(Object values, List<Item> into) {
		if (values instanceof Iterable<?> iterable) {
			for (Object value : iterable) {
				if (value instanceof Item item && !into.contains(item)) into.add(item);
			}
		}
	}

	private static Class<?> gunClass(Item item) {
		for (Class<?> type = item.getClass(); type != null; type = type.getSuperclass()) {
			if (type.getName().equals(GUN_CLASS)) return type;
		}

		return null;
	}
}

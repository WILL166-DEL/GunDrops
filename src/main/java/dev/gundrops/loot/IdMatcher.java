package dev.gundrops.loot;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;

import dev.gundrops.GunDrops;

/** A config list such as {@code ["minecraft:stone", "#minecraft:logs"]}, parsed once so checks are cheap. */
final class IdMatcher<T> {
	private final Set<Identifier> ids = new HashSet<>();
	private final List<TagKey<T>> tags = new ArrayList<>();

	IdMatcher(ResourceKey<? extends Registry<T>> registry, Collection<String> entries) {
		for (String entry : entries) {
			if (entry == null || entry.isBlank()) continue;

			try {
				if (entry.startsWith("#")) {
					tags.add(TagKey.create(registry, Identifier.parse(entry.substring(1))));
				} else {
					ids.add(Identifier.parse(entry));
				}
			} catch (RuntimeException e) {
				GunDrops.LOGGER.warn("Ignoring invalid ID '{}' in gundrops.json", entry);
			}
		}
	}

	boolean matches(Identifier id, Predicate<TagKey<T>> hasTag) {
		if (ids.contains(id)) return true;

		for (TagKey<T> tag : tags) {
			if (hasTag.test(tag)) return true;
		}

		return false;
	}
}

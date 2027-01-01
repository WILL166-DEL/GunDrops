package dev.gundrops;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.gundrops.command.GunDropsCommand;
import dev.gundrops.config.GunDropsConfig;
import dev.gundrops.deathmatch.Deathmatch;
import dev.gundrops.loot.GunPool;
import dev.gundrops.loot.LootReplacer;

public final class GunDrops implements ModInitializer {
	public static final String MOD_ID = "gundrops";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	@Override
	public void onInitialize() {
		GunDropsConfig.load();

		// Runs after a loot table has rolled, so nothing in the loot tables themselves is edited.
		LootTableEvents.MODIFY_DROPS.register(LootReplacer::onDrops);

		// Resolve the gun pool once every mod has registered its items.
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			GunPool.rebuild();
			LootReplacer.reloadFilters();
		});

		Deathmatch.register();
		GunDropsCommand.register();
	}
}

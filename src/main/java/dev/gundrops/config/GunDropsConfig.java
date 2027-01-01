package dev.gundrops.config;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;

import dev.gundrops.GunDrops;

/** Plain-JSON config, stored at {@code config/gundrops.json}. Reload in game with {@code /gundrops reload}. */
public final class GunDropsConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().serializeNulls().disableHtmlEscaping().create();

	private static final Map<String, Integer> DEFAULT_AMMO_TIERS = Map.ofEntries(
			Map.entry("ammo9mm", 1), Map.entry("ammo45acp", 1), Map.entry("ammo40sw", 1),
			Map.entry("ammo357", 2), Map.entry("ammo46", 2), Map.entry("ammo57", 2), Map.entry("ammo50ae", 2),
			Map.entry("ammo50actionexpress", 2),
			Map.entry("ammo12gauge", 3), Map.entry("ammo545", 3), Map.entry("ammo556", 3),
			Map.entry("ammo68", 4), Map.entry("ammo762", 4),
			Map.entry("ammo338", 5), Map.entry("ammo50bmg", 5), Map.entry("grenade", 5), Map.entry("rocket", 5));

	// Keep this below the constants above: creating a config reads them.
	private static GunDropsConfig instance = new GunDropsConfig();

	/** What happens to the original drops when the chance roll fails, or the per-tick cap is reached. */
	public enum Fallback { VANILLA, NOTHING }

	/** One switchable category of loot. */
	public static final class Rule {
		public boolean enabled = true;
		/** 1.0 = every drop becomes a gun, 0.2 = about 1 gun per 5 blocks. */
		public double chance = 1.0;
		/** What drops when the chance roll fails. */
		public Fallback onMiss = Fallback.VANILLA;
		/** Also give a gun when the loot table rolled nothing (glass, a zombie with no flesh...). */
		public boolean includeEmpty = false;

		public Rule() {
		}

		Rule(boolean includeEmpty) {
			this.includeEmpty = includeEmpty;
		}
	}

	/** Manual settings for one gun. Point Blank guns are found automatically, so this is only for changes. */
	public static final class GunOverride {
		/** 1 (weak) to 5 (heavy), or 0 to work it out from the gun's ammo. */
		public int tier = 0;
		/** Higher drops more often. The default for every gun is 10. */
		public int weight = 10;
		/** Ammo item ID, or "" to use the gun's own ammo. */
		public String ammo = "";
	}

	public static final class Ammo {
		/** Drop a stack of matching ammo next to the gun. */
		public boolean dropWithGun = true;
		public double dropChance = 1.0;
		/**
		 * How often the ammo is Point Blank's Creative Ammo: 1.0 = always, 0.0 = never.
		 * A gun that does not accept Creative Ammo always gets its own ammo.
		 */
		public double creativeAmmoChance = 1.0;
		/** Smallest and largest ammo stack for guns of tier 1, 2, 3, 4 and 5. */
		public int[] minByTier = {16, 20, 16, 16, 3};
		public int[] maxByTier = {32, 40, 32, 32, 8};
	}

	public static final class Progression {
		public boolean enabled = false;
		/** Hardness at which a block moves up to tier 2, 3, 4 and 5. */
		public double[] blockHardness = {1.0, 2.5, 4.0, 20.0};
		/** Max health at which a mob moves up to tier 2, 3, 4 and 5. */
		public double[] mobHealth = {15, 25, 60, 150};
		/** Exact tiers for blocks/mobs whose hardness or health is misleading. "#" = tag. First match wins. */
		public Map<String, Integer> blockTiers = new LinkedHashMap<>(Map.of(
				"#minecraft:diamond_ores", 5,
				"#minecraft:emerald_ores", 5));
		public Map<String, Integer> mobTiers = new LinkedHashMap<>(Map.of(
				"minecraft:elder_guardian", 5,
				"minecraft:evoker", 4,
				"minecraft:wither_skeleton", 4));
		/**
		 * Gun tier by the ammo it fires. Keys are matched against the start of the ammo's name and the longest
		 * match wins, so "ammo762x51" beats "ammo762".
		 */
		public Map<String, Integer> ammoTiers = new LinkedHashMap<>(DEFAULT_AMMO_TIERS);
		/** Tier for guns whose ammo is not listed above. */
		public int unknownAmmoTier = 3;
		public int chestTier = 3;
		public int fishingTier = 2;
		public int barteringTier = 3;
	}

	/** A fixed place for matches. Set it in game with /gundrops deathmatch setarena. */
	public static final class Arena {
		public String dimension = "minecraft:overworld";
		public int x;
		public int z;
	}

	public static final class Deathmatch {
		public boolean enabled = true;
		/** Minutes of play before each match. The timer pauses while nobody is online. */
		public double minutesUntilStart = 30;
		/** The match waits until at least this many players are online. */
		public int minPlayers = 2;
		/** Seconds after teleporting in which nobody can be hurt, so slower devices can load the arena. */
		public int graceSeconds = 20;
		/** Fight in the purpose-built arena. When false, matches take place on normal land in the Overworld. */
		public boolean customArena = true;
		/** Players cannot break or place blocks in the custom arena. Chests still open. */
		public boolean protectArena = true;
		/** Width on normal land when the fight starts. The custom arena is always 200 wide. */
		public int arenaSize = 200;
		/** Width when the border stops shrinking. */
		public int finalSize = 5;
		/** How long the border takes to close in. */
		public double shrinkMinutes = 8;
		/** Seconds after the border stops before the match is called a draw. */
		public int overtimeSeconds = 120;
		/** When false, players keep their items after losing. When true, they drop everything in the arena. */
		public boolean dropItemsWhenEliminated = false;
		/**
		 * A fixed place to use instead of the custom arena. With this null and customArena false, every match picks a
		 * new area on land, 2000 to 5000 blocks from spawn.
		 */
		public Arena arena = null;
	}

	public static final class Performance {
		/** Most guns created per game tick from blocks and mobs together. Stops TNT flooding the world. */
		public int maxGunsPerTick = 16;
		/** What drops once the cap is reached. */
		public Fallback overCap = Fallback.NOTHING;
	}

	// ---- top-level settings ----

	public Rule blocks = new Rule(false);
	public Rule mobs = new Rule(true);
	public Rule chests = new Rule(false);
	public Rule fishing = new Rule(false);
	public Rule bartering = new Rule(false);

	public int gunsPerChestMin = 2;
	public int gunsPerChestMax = 4;

	public Ammo ammo = new Ammo();

	/** When true, everything in progressionItems still drops as normal, so the game can be finished. */
	public boolean keepProgressionItems = false;
	public List<String> progressionItems = new ArrayList<>(List.of(
			"#minecraft:logs",
			"minecraft:cobblestone",
			"minecraft:cobbled_deepslate",
			"minecraft:raw_iron",
			"minecraft:coal",
			"minecraft:flint",
			"minecraft:obsidian",
			"minecraft:blaze_rod",
			"minecraft:ender_pearl"));

	/** Blocks/mobs that always keep their normal drops. IDs, or "#namespace:tag". */
	public List<String> excludedBlocks = new ArrayList<>(List.of("#minecraft:shulker_boxes"));
	public List<String> excludedMobs = new ArrayList<>(List.of("minecraft:player", "minecraft:armor_stand"));

	/** If not empty, only these gun IDs can drop. */
	public List<String> gunWhitelist = new ArrayList<>();
	/** These gun IDs never drop. */
	public List<String> gunBlacklist = new ArrayList<>();

	/** Every gun from these mods is added to the pool. Point Blank content packs also use "pointblank". */
	public List<String> gunNamespaces = new ArrayList<>(List.of("pointblank"));
	/** Extra items to treat as guns, for example from another mod. Give each its ammo in gunOverrides. */
	public List<String> extraGuns = new ArrayList<>();
	/** Changes for single guns: {"pointblank:ak47": {"tier": 4, "weight": 30, "ammo": ""}} */
	public Map<String, GunOverride> gunOverrides = new LinkedHashMap<>();

	public Progression progression = new Progression();
	public Performance performance = new Performance();
	public Deathmatch deathmatch = new Deathmatch();

	// ---- loading ----

	public static GunDropsConfig get() {
		return instance;
	}

	/** Switches to the default settings in memory only. Used by the in-game tests. */
	public static GunDropsConfig resetToDefaults() {
		instance = new GunDropsConfig();
		return instance;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("gundrops.json");
	}

	/** @return false if the file exists but could not be read; the previous settings then stay active. */
	public static boolean load() {
		Path path = path();

		try {
			if (Files.exists(path)) {
				instance = read(path);
			} else {
				Files.createDirectories(path.getParent());
			}

			// Write back, so settings added by newer versions show up in the file.
			write(path);
			return true;
		} catch (IOException | JsonParseException e) {
			GunDrops.LOGGER.error("Could not read {}. Keeping the previous settings and leaving the file alone.", path, e);
			return false;
		}
	}

	/** Saves settings changed by a command. */
	public static void save() {
		try {
			write(path());
		} catch (IOException e) {
			GunDrops.LOGGER.error("Could not save gundrops.json", e);
		}
	}

	private static void write(Path path) throws IOException {
		try (Writer writer = Files.newBufferedWriter(path)) {
			GSON.toJson(instance, writer);
		}
	}

	static GunDropsConfig read(Path path) throws IOException {
		try (Reader reader = Files.newBufferedReader(path)) {
			GunDropsConfig loaded = GSON.fromJson(reader, GunDropsConfig.class);

			if (loaded == null) {
				loaded = new GunDropsConfig();
			}

			loaded.sanitize();
			return loaded;
		}
	}

	/** Replaces nulls and out-of-range numbers, so the loot code never has to check for them. */
	private void sanitize() {
		GunDropsConfig defaults = new GunDropsConfig();
		blocks = sanitize(blocks, defaults.blocks);
		mobs = sanitize(mobs, defaults.mobs);
		chests = sanitize(chests, defaults.chests);
		fishing = sanitize(fishing, defaults.fishing);
		bartering = sanitize(bartering, defaults.bartering);

		gunsPerChestMin = Math.clamp(gunsPerChestMin, 0, 27);
		gunsPerChestMax = Math.clamp(gunsPerChestMax, gunsPerChestMin, 27);

		if (ammo == null) ammo = defaults.ammo;
		if (progression == null) progression = defaults.progression;
		if (performance == null) performance = defaults.performance;
		if (deathmatch == null) deathmatch = defaults.deathmatch;
		deathmatch.minutesUntilStart = Math.clamp(deathmatch.minutesUntilStart, 0.1, 10_000);
		deathmatch.minPlayers = Math.max(1, deathmatch.minPlayers);
		deathmatch.graceSeconds = Math.clamp(deathmatch.graceSeconds, 1, 600);
		deathmatch.arenaSize = Math.clamp(deathmatch.arenaSize, 20, 2000);
		deathmatch.finalSize = Math.clamp(deathmatch.finalSize, 1, deathmatch.arenaSize);
		deathmatch.shrinkMinutes = Math.clamp(deathmatch.shrinkMinutes, 0.1, 600);
		deathmatch.overtimeSeconds = Math.clamp(deathmatch.overtimeSeconds, 0, 3600);
		if (progressionItems == null) progressionItems = defaults.progressionItems;
		if (excludedBlocks == null) excludedBlocks = defaults.excludedBlocks;
		if (excludedMobs == null) excludedMobs = defaults.excludedMobs;
		if (gunWhitelist == null) gunWhitelist = defaults.gunWhitelist;
		if (gunBlacklist == null) gunBlacklist = defaults.gunBlacklist;
		if (gunNamespaces == null) gunNamespaces = defaults.gunNamespaces;
		if (extraGuns == null) extraGuns = defaults.extraGuns;
		if (gunOverrides == null) gunOverrides = defaults.gunOverrides;
		if (ammo.minByTier == null || ammo.minByTier.length != 5) ammo.minByTier = defaults.ammo.minByTier;
		if (ammo.maxByTier == null || ammo.maxByTier.length != 5) ammo.maxByTier = defaults.ammo.maxByTier;

		if (progression.blockHardness == null) progression.blockHardness = defaults.progression.blockHardness;
		if (progression.mobHealth == null) progression.mobHealth = defaults.progression.mobHealth;
		if (progression.blockTiers == null) progression.blockTiers = defaults.progression.blockTiers;
		if (progression.mobTiers == null) progression.mobTiers = defaults.progression.mobTiers;
		if (progression.ammoTiers == null) progression.ammoTiers = defaults.progression.ammoTiers;
		progression.unknownAmmoTier = Math.clamp(progression.unknownAmmoTier, 1, 5);
		if (performance.overCap == null) performance.overCap = Fallback.NOTHING;
		performance.maxGunsPerTick = Math.max(0, performance.maxGunsPerTick);

		ammo.creativeAmmoChance = Math.clamp(ammo.creativeAmmoChance, 0.0, 1.0);

		for (int i = 0; i < 5; i++) {
			ammo.minByTier[i] = Math.clamp(ammo.minByTier[i], 0, 64);
			ammo.maxByTier[i] = Math.clamp(ammo.maxByTier[i], ammo.minByTier[i], 64);
		}

		gunOverrides.values().removeIf(override -> override == null);

		for (GunOverride override : gunOverrides.values()) {
			override.tier = Math.clamp(override.tier, 0, 5);
			override.weight = Math.max(0, override.weight);
			if (override.ammo == null) override.ammo = "";
		}
	}

	private static Rule sanitize(Rule rule, Rule fallback) {
		if (rule == null) return fallback;
		if (rule.onMiss == null) rule.onMiss = Fallback.VANILLA;
		rule.chance = Math.clamp(rule.chance, 0.0, 1.0);
		return rule;
	}
}

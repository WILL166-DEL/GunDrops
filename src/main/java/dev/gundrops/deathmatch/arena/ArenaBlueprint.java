package dev.gundrops.deathmatch.arena;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The design of the deathmatch arena: a floating colosseum with a reactor in the middle and four themed battlegrounds
 * around it. This class only draws into a grid of block names. {@link ArenaBuilder} puts the blocks in the world.
 *
 * <p>Coordinates are relative to the center. The floor is at y = 0, so players stand at y = 1. North is -z, east is +x.
 */
public final class ArenaBlueprint {
	public static final int RADIUS = 112;
	public static final int MIN_Y = -34;
	public static final int MAX_Y = 62;
	public static final int SIZE = RADIUS * 2 + 1;
	public static final int HEIGHT = MAX_Y - MIN_Y + 1;
	/** Width of the world border when the fight starts. Encloses the outer wall. */
	public static final int BORDER_SIZE = 200;
	public static final int SPAWN_PADS = 16;
	public static final int SPAWN_RADIUS = 74;

	private static final double TAU = Math.PI * 2;

	/** One of the four battlegrounds. They sit between the avenues, which run along the x and z axes. */
	private enum Zone {
		INFERNO(1, -1, "shroomlight", "orange_stained_glass", "orange", "red"),
		FROST(1, 1, "sea_lantern", "light_blue_stained_glass", "light_blue", "white"),
		JUNGLE(-1, 1, "verdant_froglight", "lime_stained_glass", "lime", "green"),
		VOID(-1, -1, "pearlescent_froglight", "magenta_stained_glass", "magenta", "purple");

		final int sx;
		final int sz;
		final String light;
		final String glass;
		final String bright;
		final String dark;

		Zone(int sx, int sz, String light, String glass, String bright, String dark) {
			this.sx = sx;
			this.sz = sz;
			this.light = light;
			this.glass = glass;
			this.bright = bright;
			this.dark = dark;
		}

		static Zone at(double x, double z) {
			if (x >= 0) return z < 0 ? INFERNO : FROST;
			return z < 0 ? VOID : JUNGLE;
		}
	}

	/** Index into {@link #palette()} for every cell. 0 is air. */
	private final short[] cells = new short[SIZE * SIZE * HEIGHT];
	private final List<String> palette = new ArrayList<>(List.of("air"));
	private final Map<String, Short> paletteIndex = new HashMap<>(Map.of("air", (short) 0));

	public ArenaBlueprint() {
		rockUnderside();
		floor();
		moat();
		dais();
		reactor();
		grandstand();
		gates();
		skyRing();
		towers();
		inferno();
		frost();
		jungle();
		voidlands();
		cover();
		spawnPads();
		supplyChests();
		skyIslands();
	}

	public List<String> palette() {
		return palette;
	}

	public short cell(int x, int y, int z) {
		return cells[index(x, y, z)];
	}

	public static double spawnAngle(int pad) {
		return (pad + 0.5) * TAU / SPAWN_PADS;
	}

	// ---- ground ----

	/** A hollow shell of rock that hangs below the arena, so it looks like a floating island from the side. */
	private void rockUnderside() {
		for (int x = -98; x <= 98; x++) {
			for (int z = -98; z <= 98; z++) {
				double r = Math.hypot(x, z);
				if (r > 97) continue;

				int bottom = -3 - rockDepth(x, z);
				int neighbours = Math.max(Math.max(rockDepth(x + 1, z), rockDepth(x - 1, z)), Math.max(rockDepth(x, z + 1), rockDepth(x, z - 1)));
				int lowest = Math.min(bottom, -3);
				int top = Math.min(-3, lowest + 2 + Math.max(0, neighbours - rockDepth(x, z)));

				for (int y = lowest; y <= top; y++) {
					double n = noise(x * 0.13, y * 0.2, z * 0.13);
					set(x, y, z, n > 0.66 ? "blackstone" : n > 0.34 ? "deepslate" : "tuff");
				}

				if (hash(x, 7, z) > 0.992) {
					int length = 3 + (int) (hash(x, 8, z) * 6);
					for (int i = 1; i <= length; i++) set(x, lowest - i, z, "iron_chain[axis=y]");
					set(x, lowest - length - 1, z, "soul_lantern[hanging=true]");
				}
			}
		}
	}

	private static int rockDepth(int x, int z) {
		double r = Math.hypot(x, z) / 97;
		if (r >= 1) return 0;
		return (int) (20 * Math.pow(1 - r * r, 0.8) * (0.55 + 0.75 * noise(x * 0.06, 3, z * 0.06)));
	}

	private void floor() {
		for (int x = -97; x <= 97; x++) {
			for (int z = -97; z <= 97; z++) {
				double r = Math.hypot(x, z);
				if (r > 96.5) continue;

				set(x, -3, z, "bedrock");
				set(x, -2, z, "deepslate_bricks");
				set(x, -1, z, "deepslate_bricks");
				set(x, 0, z, floorBlock(x, z, r));
			}
		}

		// Ground cover that players can walk through.
		for (int x = -80; x <= 80; x++) {
			for (int z = -80; z <= 80; z++) {
				double r = Math.hypot(x, z);
				if (r < 24 || r > 69 || avenue(x, z) < 6 || Zone.at(x, z) != Zone.JUNGLE) continue;
				double h = hash(x, 21, z);
				if (!get(x, 0, z).equals("moss_block")) continue;
				if (h > 0.86) set(x, 1, z, "moss_carpet");
				else if (h > 0.83) set(x, 1, z, "azalea");
				else if (h > 0.81) set(x, 1, z, "flowering_azalea");
			}
		}
	}

	private String floorBlock(int x, int z, double r) {
		Zone zone = Zone.at(x, z);
		double angle = Math.atan2(z, x);
		double path = avenue(x, z);

		// Outer ring road with a light in every eighth tile.
		if (r > 69.5 && r <= 79) {
			if (r <= 70.5 || r > 78) return "polished_blackstone";
			if (Math.abs(r - 74) < 0.6) return segment(angle, 64) % 4 == 0 ? zone.light : "chiseled_polished_blackstone";
			return (Math.floorDiv(x, 2) + Math.floorDiv(z, 2)) % 2 == 0 ? "deepslate_tiles" : "polished_deepslate";
		}

		// The four avenues, edged with lights.
		if (path <= 4.5 && r > 21) {
			int along = (int) Math.max(Math.abs(x), Math.abs(z));
			if (path > 3.5) return along % 6 == 0 ? "ochre_froglight" : "polished_blackstone";
			if (path == 0) return along % 3 == 0 ? "gilded_blackstone" : "chiseled_polished_blackstone";
			double h = hash(x, 1, z);
			return h > 0.9 ? "cracked_polished_blackstone_bricks" : "polished_blackstone_bricks";
		}

		// Thin rings of color across the battlegrounds.
		if (Math.abs(r - 32) < 0.55 || Math.abs(r - 55) < 0.55) return segment(angle, 72) % 3 == 0 ? zone.light : "polished_basalt[axis=y]";

		if (r <= 16.5) return innerCourt(x, z, r, angle);
		if (r <= 22.5) return "polished_blackstone";

		double n = noise(x * 0.11, 0, z * 0.11);
		double h = hash(x, 2, z);

		return switch (zone) {
			case INFERNO -> {
				if (n > 0.62) yield h > 0.55 ? "magma_block" : "netherrack";
				if (n > 0.5) yield h > 0.5 ? "basalt[axis=y]" : "blackstone";
				yield h > 0.85 ? "cracked_nether_bricks" : h > 0.5 ? "blackstone" : "nether_bricks";
			}
			case FROST -> {
				if (n > 0.63) yield "blue_ice";
				if (n > 0.48) yield "packed_ice";
				yield h > 0.9 ? "calcite" : h > 0.8 ? "polished_diorite" : "snow_block";
			}
			case JUNGLE -> {
				if (n > 0.47) yield "moss_block";
				if (n > 0.38) yield h > 0.5 ? "mossy_cobblestone" : "mossy_stone_bricks";
				yield h > 0.8 ? "cracked_stone_bricks" : h > 0.45 ? "stone_bricks" : "mossy_stone_bricks";
			}
			case VOID -> {
				if (n > 0.64) yield h > 0.8 ? "crying_obsidian" : "obsidian";
				if (n > 0.52) yield "purpur_block";
				yield h > 0.55 ? "end_stone_bricks" : "end_stone";
			}
		};
	}

	/** A star pattern around the dais. */
	private static String innerCourt(int x, int z, double r, double angle) {
		double star = 12.5 + 3.5 * Math.cos(angle * 8);
		if (Math.abs(r - star) < 0.7) return "gold_block";
		return r < star ? "polished_deepslate" : "polished_blackstone_bricks";
	}

	// ---- center ----

	private void moat() {
		for (int x = -22; x <= 22; x++) {
			for (int z = -22; z <= 22; z++) {
				double r = Math.hypot(x, z);
				if (r <= 16.5 || r > 21.2) continue;

				// Eight bridges: wide ones on the avenues, narrow ones between them.
				double diagonal = Math.abs(Math.abs(x) - Math.abs(z)) / Math.sqrt(2);
				if (avenue(x, z) <= 3 || diagonal <= 1.6) {
					set(x, 0, z, avenue(x, z) == 0 ? "gilded_blackstone" : "polished_blackstone_bricks");
					continue;
				}

				set(x, 0, z, "lava");
				set(x, -1, z, "lava");
				set(x, -2, z, "magma_block");
			}
		}
	}

	private void dais() {
		for (int step = 1; step <= 3; step++) {
			double radius = 12.5 - step * 1.6;

			for (int x = -13; x <= 13; x++) {
				for (int z = -13; z <= 13; z++) {
					double r = Math.hypot(x, z);
					if (r > radius) continue;

					if (r > radius - 1.1) set(x, step, z, "polished_blackstone_brick_stairs[facing=" + inward(x, z) + "]");
					else set(x, step, z, step == 3 ? daisTop(x, z, r) : "polished_blackstone_bricks");
				}
			}
		}
	}

	private static String daisTop(int x, int z, double r) {
		if (r < 0.5) return "ochre_froglight";
		if (x == 0 || z == 0) return "gold_block";
		if (Math.abs(x) == Math.abs(z)) return "crying_obsidian";
		if (Math.abs(r - 4.5) < 0.55) return "shroomlight";
		return r < 4.5 ? "polished_deepslate" : "chiseled_polished_blackstone";
	}

	/** Eight claws holding a glowing core over the dais. A beacon on top marks the center from everywhere. */
	private void reactor() {
		for (int i = 0; i < 8; i++) {
			double angle = (i + 0.5) * TAU / 8;
			double[] r = {14, 23, 20, 6.2};
			double[] y = {0, 9, 28, 31};

			for (double t = 0; t <= 1; t += 0.01) {
				double pr = bezier(r, t);
				double py = bezier(y, t);
				double thickness = 1.7 - t * 1.15;
				ball(Math.cos(angle) * pr, py, Math.sin(angle) * pr, thickness, t > 0.86 ? "gold_block" : "polished_blackstone");
			}

			// A vein of light up the inside of every claw.
			for (double t = 0.08; t < 0.84; t += 0.01) {
				double pr = bezier(r, t) - (1.9 - t * 1.15);
				put(Math.cos(angle) * pr, bezier(y, t), Math.sin(angle) * pr, "shroomlight");
			}
		}

		for (int x = -6; x <= 6; x++) {
			for (int dy = -6; dy <= 6; dy++) {
				for (int z = -6; z <= 6; z++) {
					double d = Math.sqrt(x * x + dy * dy + z * z);
					if (d > 5.6) continue;
					if (d <= 3) set(x, 27 + dy, z, "shroomlight");
					else if (d > 4.5) {
						boolean frame = dy == 0 || x == 0 || z == 0;
						set(x, 27 + dy, z, frame ? "crying_obsidian" : (x + dy + z) % 3 == 0 ? "orange_stained_glass" : "red_stained_glass");
					}
				}
			}
		}

		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) set(x, 32, z, "gold_block");
		}

		set(0, 33, 0, "beacon");
		set(0, 34, 0, "red_stained_glass");

		// Two tilted halos.
		for (double a = 0; a < TAU; a += 0.008) {
			halo(a, 10.5, 0.35, 0, a * 24 / TAU % 2 < 1 ? "waxed_oxidized_cut_copper" : "waxed_copper_block");
			halo(a, 13, -0.3, 1.2, a * 40 / TAU % 5 < 1 ? "end_rod[facing=up]" : "gold_block");
		}
	}

	private void halo(double a, double radius, double tilt, double turn, String block) {
		double x = Math.cos(a) * radius;
		double z = Math.sin(a) * radius;
		put(x, 27 + (Math.cos(a - turn)) * radius * tilt, z, block);
	}

	// ---- colosseum ----

	private void grandstand() {
		for (int x = -98; x <= 98; x++) {
			for (int z = -98; z <= 98; z++) {
				double r = Math.hypot(x, z);
				if (r <= 79 || r > 97.5) continue;

				double angle = Math.atan2(z, x);
				Zone zone = Zone.at(x, z);
				boolean aisle = Math.abs(wrap(angle, TAU / 32)) * r < 1.3;

				if (r <= 81) innerWall(x, z, r, angle, zone);
				else if (r <= 92) seats(x, z, r, angle, zone, aisle);
				else outerWall(x, z, r, angle, zone);
			}
		}

		for (int i = 0; i < 32; i++) {
			double angle = (i + 0.5) * TAU / 32;
			if (i % 2 == 0) pylon(angle);
			else banner(angle);
		}
	}

	/** Too high to jump, so nobody can climb into the seats. */
	private void innerWall(int x, int z, double r, double angle, Zone zone) {
		boolean pillar = Math.abs(wrap(angle + TAU / 96, TAU / 48)) * r < 1.1;

		for (int y = 1; y <= 8; y++) {
			String block = y == 8 ? "polished_blackstone_slab[type=bottom]"
					: y == 1 || y == 7 ? "polished_blackstone"
					: y == 5 && r <= 80 && !pillar ? zone.light
					: y == 4 || y == 6 ? "chiseled_polished_blackstone"
					: pillar ? "polished_basalt[axis=y]" : "polished_blackstone_bricks";
			set(x, y, z, block);
		}

		if (r > 80) set(x, 8, z, "iron_bars");
	}

	private void seats(int x, int z, double r, double angle, Zone zone, boolean aisle) {
		double depth = r - 81;
		int tier = (int) (depth / 1.1);
		int y = 7 + tier;

		set(x, y - 2, z, "deepslate_bricks");
		set(x, y - 1, z, "deepslate_bricks");

		if (aisle) {
			set(x, y, z, tier % 3 == 0 ? zone.light : "polished_blackstone_bricks");
			return;
		}

		boolean backRow = depth - tier * 1.1 > 0.55;
		String seat = tier % 2 == 0 ? zone.dark : "black";
		set(x, y, z, backRow ? seat + "_concrete" : "polished_deepslate");
		if (hash(x, 5, z) > 0.985) set(x, y + 1, z, zone == Zone.JUNGLE || zone == Zone.FROST ? "soul_lantern[hanging=false]" : "lantern[hanging=false]");
	}

	private void outerWall(int x, int z, double r, double angle, Zone zone) {
		double slice = wrap(angle, TAU / 64) * r;
		boolean outer = r > 95.8;
		double across = Math.abs(slice);

		for (int y = 0; y <= 32; y++) {
			if (r > 96.6 && y % 11 != 0 && across < 3.4) continue;

			// Two rows of arches.
			boolean lowArch = y >= 2 && y <= 9 && outer && across < archWidth(y - 2, 8, 3.1);
			boolean highArch = y >= 20 && y <= 28 && across < archWidth(y - 20, 9, 3.1);
			if (highArch) {
				if (r > 93.6 && r <= 94.6) set(x, y, z, y == 20 ? "polished_blackstone" : zone.glass);
				continue;
			}
			if (lowArch) {
				if (r <= 96.2) set(x, y, z, y > 7 ? zone.light : "black_concrete");
				continue;
			}

			double h = hash(x, y, z);
			String block = y % 11 == 0 || y == 31 ? "polished_blackstone"
					: y == 30 ? "chiseled_polished_blackstone"
					: across > 3.9 ? "polished_basalt[axis=y]"
					: h > 0.92 ? "cracked_deepslate_bricks" : h > 0.84 ? "cobbled_deepslate" : "deepslate_bricks";
			set(x, y, z, block);
		}

		boolean merlon = across < 2.4;
		if (r > 95.4 && r <= 96.6 && merlon) {
			set(x, 33, z, "polished_blackstone_bricks");
			set(x, 34, z, "polished_blackstone_slab[type=bottom]");
		}
	}

	/** A tower on the outer wall with a floodlight leaning in over the seats. */
	private void pylon(double angle) {
		double cx = Math.cos(angle);
		double cz = Math.sin(angle);
		Zone zone = Zone.at(cx, cz);

		for (int y = 0; y <= 46; y++) {
			double half = y < 34 ? 2.6 : 2.6 - (y - 34) * 0.09;
			double lean = y < 34 ? 94.5 : 94.5 - (y - 34) * (y - 34) * 0.045;

			for (int x = -4; x <= 4; x++) {
				for (int z = -4; z <= 4; z++) {
					if (Math.max(Math.abs(x), Math.abs(z)) > half) continue;
					int px = (int) Math.round(cx * lean) + x;
					int pz = (int) Math.round(cz * lean) + z;
					boolean corner = Math.abs(x) + Math.abs(z) > half * 1.55;
					set(px, y, pz, corner ? "polished_basalt[axis=y]" : y % 8 == 7 ? zone.light : "polished_blackstone_bricks");
				}
			}
		}

		// Floodlight.
		for (double along = 0; along < 7; along += 0.5) {
			for (double side = -3; side <= 3; side += 0.5) {
				double lx = cx * (88.5 - along * 0.55) - cz * side;
				double lz = cz * (88.5 - along * 0.55) + cx * side;
				put(lx, 48 - along * 0.7, lz, Math.abs(side) > 2.4 || along < 0.6 || along > 6 ? "polished_blackstone" : "sea_lantern");
			}
		}
	}

	private void banner(double angle) {
		Zone zone = Zone.at(Math.cos(angle), Math.sin(angle));

		// A long cloth hanging over the high arches, with a pale stripe down the middle.
		for (double side = -2; side <= 2; side += 0.5) {
			for (int y = 15 + (int) Math.abs(side); y <= 31; y++) {
				double x = Math.cos(angle) * 91.8 - Math.sin(angle) * side;
				double z = Math.sin(angle) * 91.8 + Math.cos(angle) * side;
				if (y < 19 && !get((int) Math.round(x), y, (int) Math.round(z)).equals("air")) continue;
				put(x, y, z, Math.abs(side) < 0.6 ? zone.bright + "_wool" : Math.abs(side) > 1.6 ? "black_wool" : zone.dark + "_wool");
			}
		}
	}

	/** A sealed gate at the end of every avenue with a giant golden gun above it. */
	private void gates() {
		String[] gun = {
				"..#######################.",
				".##=====================##",
				"##########################",
				".#######################..",
				"......##..##.########.....",
				"......##...##.#######.....",
				"..........##...#######....",
				"................#######...",
				"................#######...",
				".................######...",
		};

		for (int side = 0; side < 4; side++) {
			for (int across = -9; across <= 9; across++) {
				for (int y = 1; y <= 15; y++) {
					double arch = Math.hypot(across, Math.max(0, y - 7) * 1.1);

					for (int out = 77; out <= 92; out++) {
						if (arch <= 5.5) {
							// The tunnel, closed off by bars.
							if (out < 80) turn(side, across, y, out, "air");
							else if (out == 80) turn(side, across, y, out, y % 4 == 0 ? "iron_block" : "iron_bars");
							else if (out == 84) turn(side, across, y, out, "black_concrete");
							else if (out < 84) turn(side, across, y, out, "air");
						} else if (arch <= 7.6 && out >= 77 && out <= 82) {
							boolean light = out == 78 && arch <= 6.5 && (y + Math.abs(across)) % 2 == 0;
							turn(side, across, y, out, light ? "ochre_froglight" : arch > 6.8 ? "gold_block" : "polished_blackstone_bricks");
						} else if (arch <= 9 && out >= 78 && out <= 81) {
							turn(side, across, y, out, "polished_blackstone");
						}
					}
				}
			}

			// Sign board.
			for (int across = -16; across <= 16; across++) {
				for (int y = 17; y <= 32; y++) {
					boolean frame = Math.abs(across) >= 15 || y <= 18 || y >= 31;
					turn(side, across, y, 84, frame ? "polished_blackstone" : "black_concrete");
					turn(side, across, y, 85, "polished_blackstone");
					if (frame && (across + y) % 4 == 0 && !(Math.abs(across) == 15 && y > 18 && y < 31)) turn(side, across, y, 84, "ochre_froglight");
				}
			}

			for (int row = 0; row < gun.length; row++) {
				for (int column = 0; column < gun[row].length(); column++) {
					char c = gun[row].charAt(column);
					if (c == '.') continue;
					turn(side, column - 13, 29 - row, 83, c == '=' ? "shroomlight" : "gold_block");
				}
			}

			// Legs for the board.
			for (int y = 8; y <= 17; y++) {
				for (int across : new int[] {-14, -13, 13, 14}) turn(side, across, y, 85, "polished_basalt[axis=y]");
			}
		}
	}

	// ---- high ground ----

	/** A raised walkway all the way round, broken in the middle of every battleground. */
	private void skyRing() {
		for (int x = -50; x <= 50; x++) {
			for (int z = -50; z <= 50; z++) {
				double r = Math.hypot(x, z);
				if (r < 44.5 || r > 49.5) continue;

				double angle = Math.atan2(z, x);
				double fromMiddle = Math.abs(wrap(angle - TAU / 8, TAU / 4)) * 47;
				double ragged = 5 + hash(x, 30, z) * 2.5;
				if (fromMiddle < ragged) continue;

				boolean edge = r < 45.4 || r > 48.6;
				set(x, 14, z, edge ? "waxed_cut_copper" : (segment(angle, 96) % 4 == 0) ? "waxed_copper_bulb[lit=true]" : "waxed_copper_grate");
				if (edge) set(x, 13, z, "polished_blackstone_slab[type=top]");
				if (edge && fromMiddle > 8.5) set(x, 15, z, segment(angle, 48) % 4 == 0 ? "polished_blackstone_wall" : "iron_bars");
			}
		}

		for (int i = 0; i < 24; i++) {
			double angle = (i + 0.5) * TAU / 24;
			if (Math.abs(wrap(angle - TAU / 8, TAU / 4)) * 47 < 8) continue;

			for (int y = 1; y <= 13; y++) {
				double flare = y > 10 ? (y - 10) * 0.7 : 0;
				double size = y <= 1 ? 1.6 : 1.0 + flare;
				disc(Math.cos(angle) * 47, y, Math.sin(angle) * 47, size, y == 7 ? "waxed_exposed_cut_copper" : "polished_basalt[axis=y]");
			}
		}

		// Ramps up to the walkway, two in every battleground, hugging its inner edge.
		for (Zone zone : Zone.values()) {
			for (int side = 0; side < 2; side++) {
				for (int i = 0; i <= 27; i++) {
					double height = 0.5 + i * 0.5;
					double base = Math.toRadians(13) + i * Math.toRadians(1.02);
					double angle = side == 0 ? base : TAU / 4 - base;

					for (double r = 41.2; r <= 44.4; r += 0.5) {
						for (double a = -0.5; a <= 0.5; a += 0.25) {
							double at = angle + a * Math.toRadians(1.2);
							int x = (int) Math.round(Math.cos(at) * r) * zone.sx;
							int z = (int) Math.round(Math.sin(at) * r) * zone.sz;
							int y = (int) Math.ceil(height);
							boolean half = height < y;
							set(x, y, z, "waxed_cut_copper_slab[type=" + (half ? "bottom" : "top") + "]");
							if (y > 1) set(x, y - 1, z, "polished_blackstone_bricks");
							for (int clear = 1; clear <= 3; clear++) set(x, y + clear, z, "air");
						}
					}
				}

				// Landing between the last step and the walkway.
				double top = Math.toRadians(13 + 28 * 1.02);
				for (double a = top - 0.1; a < top + 0.03; a += 0.008) {
					double angle = side == 0 ? a : TAU / 4 - a;
					for (double r = 41.2; r <= 46; r += 0.5) {
						int x = (int) Math.round(Math.cos(angle) * r) * zone.sx;
						int z = (int) Math.round(Math.sin(angle) * r) * zone.sz;
						if (a > top - 0.02) set(x, 14, z, "waxed_cut_copper");
						if (a > top - 0.06 && get(x, 15, z).matches("iron_bars|polished_blackstone_wall")) set(x, 15, z, "air");
					}
				}
			}
		}
	}

	/** A gatehouse over every avenue: an open arch below, a sniper floor and a lookout above, and a pier to the center. */
	private void towers() {
		for (int side = 0; side < 4; side++) {
			for (int a = -7; a <= 7; a++) {
				for (int b = -7; b <= 7; b++) {
					int out = 47 + b;
					int far = Math.max(Math.abs(a), Math.abs(b));
					boolean leg = Math.abs(a) >= 5 && Math.abs(b) >= 5 && far <= 7;

					for (int y = 1; y <= 30; y++) {
						String block = null;

						if (y <= 13 && leg) {
							boolean shaft = Math.abs(a) == 6 && Math.abs(b) == 6;
							boolean corner = Math.abs(a) == 7 && Math.abs(b) == 7;
							block = shaft ? "polished_blackstone" : corner ? "polished_basalt[axis=y]" : y % 6 == 0 ? "ochre_froglight" : "deepslate_tiles";
						} else if (y >= 9 && y <= 13 && far >= 5 && far <= 6) {
							// Arches between the legs.
							int inside = Math.abs(a) >= 5 ? Math.abs(b) : Math.abs(a);
							if (y - 9 >= 4 - inside * inside / 5.0) block = y == 13 ? "chiseled_deepslate" : "deepslate_bricks";
						} else if (y == 14) {
							block = far == 7 ? "polished_blackstone" : (a + b) % 2 == 0 ? "polished_deepslate" : "deepslate_tiles";
						} else if (y == 15 && far == 7) {
							// Battlements, open where the walkway and the pier pass through.
							boolean opening = Math.abs(b) <= 1 && Math.abs(a) == 7 || Math.abs(a) <= 1 && b == -7;
							if (!opening) block = (a + b) % 2 == 0 ? "polished_blackstone_brick_wall" : "polished_blackstone_bricks";
						} else if (y > 14 && y <= 22 && Math.abs(a) == 5 && Math.abs(b) == 5) {
							block = y == 18 ? "waxed_copper_bulb[lit=true]" : "polished_basalt[axis=y]";
						} else if (y == 23 && far <= 6) {
							block = far == 6 ? "waxed_cut_copper" : "polished_deepslate";
						} else if (y == 24 && far == 6) {
							block = (a + b) % 2 == 0 ? "waxed_cut_copper" : null;
						}

						if (block != null) turn(side, a, y, out, block);
					}
				}
			}

			// Ladders: ground to sniper floor to lookout.
			for (int y = 1; y <= 23; y++) {
				int a = 4;
				int b = y <= 14 ? -5 : 5;
				if (y > 14) turn(side, 5, y, 47 + b, "polished_basalt[axis=y]");
				else turn(side, 5, y, 47 + b, "deepslate_tiles");
				turn(side, a, y, 47 + b, "ladder[facing=" + facing(side, -1, 0) + "]");
			}

			spire(side);
			pier(side);
		}
	}

	private void spire(int side) {
		for (int a : new int[] {-5, 5}) {
			for (int b : new int[] {-5, 5}) {
				for (int y = 24; y <= 29; y++) turn(side, a, y, 47 + b, y == 29 ? "end_rod[facing=up]" : y == 28 ? "gold_block" : "polished_basalt[axis=y]");
			}
		}
	}

	/** A narrow balcony from the sniper floor towards the reactor. */
	private void pier(int side) {
		for (int out = 24; out <= 40; out++) {
			for (int a = -2; a <= 2; a++) {
				boolean edge = Math.abs(a) == 2;
				turn(side, a, 14, out, edge ? "waxed_cut_copper" : out % 4 == 0 ? "waxed_copper_bulb[lit=true]" : "waxed_copper_grate");
				if (edge || out == 24) turn(side, a, 15, out, out % 4 == 0 ? "polished_blackstone_wall" : "iron_bars");
				int depth = (int) Math.round((out - 24) * (out - 24) / 46.0);
				for (int y = 13; y > 13 - depth && Math.abs(a) <= 1; y--) turn(side, a, y, out, "polished_blackstone_bricks");
			}

			if (out % 5 == 1) {
				turn(side, 0, 13, out, "polished_blackstone_bricks");
				int depth = Math.max(1, (int) Math.round((out - 24) * (out - 24) / 46.0));
				for (int i = 0; i < 3; i++) turn(side, 0, 13 - depth - i, out, "iron_chain[axis=y]");
				turn(side, 0, 10 - depth, out, "lantern[hanging=true]");
			}
		}
	}

	// ---- battlegrounds ----

	/** A volcano with a lava crater and glowing cracks, surrounded by basalt columns. */
	private void inferno() {
		int cx = 42;
		int cz = -42;

		for (int x = -17; x <= 17; x++) {
			for (int z = -17; z <= 17; z++) {
				double angle = Math.atan2(z, x);
				double r = Math.hypot(x, z) * (1 + 0.13 * Math.sin(angle * 5) + 0.08 * Math.sin(angle * 11));
				if (r > 15) continue;
				double slope = r <= 4 ? 17 : 17 * Math.pow(1 - (r - 4) / 11, 1.35);
				int top = (int) Math.round(slope + noise(x * 0.3, 9, z * 0.3) * 1.5 * Math.min(1, slope));
				boolean crack = Math.abs(Math.sin(angle * 3.5 + Math.sin(r * 0.7) * 0.5)) < 0.13 + 0.02 * r;

				for (int y = 1; y <= top; y++) {
					if (r < 3.2 && y > 15) continue;
					if (r < 3.2 && y >= 14) {
						set(cx + x, y, cz + z, "lava");
						continue;
					}
					if (y < top - 3 && r > 4.5) continue;
					double h = hash(x, y, z);
					set(cx + x, y, cz + z, crack && y >= top - 1 && r > 3.8 ? (h > 0.45 ? "shroomlight" : "magma_block")
							: h > 0.7 ? "basalt[axis=y]" : h > 0.35 ? "blackstone" : "smooth_basalt");
				}
			}
		}

		for (int i = 0; i < 4; i++) set(cx + (i < 2 ? 4 : -4), 18, cz + (i % 2 == 0 ? 2 : -2), "campfire[lit=true,signal_fire=true]");

		for (int i = 0; i < 26; i++) {
			double angle = hash(i, 50, 0) * TAU;
			double r = 17 + hash(i, 51, 0) * 7;
			int x = (int) Math.round(cx + Math.cos(angle) * r);
			int z = (int) Math.round(cz + Math.sin(angle) * r);
			if (!buildable(x, z)) continue;
			int height = 2 + (int) (hash(i, 52, 0) * 6);
			column(x, z, height, "basalt[axis=y]", "polished_basalt[axis=y]");
			column(x + 1, z, height - 1, "basalt[axis=y]", "magma_block");
			column(x, z + 1, Math.max(1, height - 2), "blackstone", "blackstone");
		}
	}

	/** A cluster of leaning ice spires. */
	private void frost() {
		double[][] spires = {
				{42, 42, 27, 4.6, 0.05, -0.03}, {35, 45, 17, 3.2, -0.3, 0.12}, {49, 39, 19, 3.4, 0.28, -0.1},
				{45, 50, 15, 3, 0.1, 0.32}, {38, 35, 14, 2.9, -0.12, -0.32}, {51, 47, 10, 2.4, 0.35, 0.25},
				{32, 38, 9, 2.2, -0.35, -0.15}, {28, 53, 8, 2, -0.1, 0.2}, {55, 29, 8, 2, 0.2, -0.1}, {60, 38, 11, 2.3, 0.15, -0.2},
		};

		for (double[] s : spires) {
			for (double y = 0.5; y <= s[2]; y += 0.5) {
				double size = s[3] * Math.pow(1 - y / (s[2] + 1), 0.8);
				double x = s[0] + s[4] * y;
				double z = s[1] + s[5] * y;
				disc(x, (int) Math.round(y), z, size, y > s[2] * 0.72 ? "blue_ice" : hash((int) y, 60, (int) s[0]) > 0.6 ? "packed_ice" : "blue_ice");
				if ((int) (y * 2) % 7 == 0 && size > 1.4) put(x, y, z + size * 0.9, "sea_lantern");
			}
		}

		for (int x = 22; x <= 66; x++) {
			for (int z = 22; z <= 66; z++) {
				double d = Math.hypot(x - 42, z - 43);
				if (d > 15 || !buildable(x, z)) continue;
				int top = (int) Math.round((1 - d / 15) * 3.4 + noise(x * 0.25, 2, z * 0.25) * 1.5 - 0.5);
				for (int y = 1; y <= top; y++) if (get(x, y, z).equals("air")) set(x, y, z, "snow_block");
			}
		}
	}

	/** An overgrown temple with a huge tree growing through it. */
	private void jungle() {
		int cx = -42;
		int cz = 42;

		// Temple steps.
		for (int x = -11; x <= 11; x++) {
			for (int z = -11; z <= 11; z++) {
				int far = Math.max(Math.abs(x), Math.abs(z));
				int top = far <= 7 ? 3 : far <= 9 ? 2 : 1;
				for (int y = 1; y <= top; y++) {
					double h = hash(x, y + 70, z);
					if (h > 0.97 && y == top) continue;
					set(cx + x, y, cz + z, h > 0.6 ? "mossy_stone_bricks" : h > 0.35 ? "stone_bricks" : h > 0.2 ? "cracked_stone_bricks" : "moss_block");
				}
			}
		}

		// Broken columns.
		for (int i = 0; i < 12; i++) {
			double angle = i * TAU / 12;
			int x = cx + (int) Math.round(Math.cos(angle) * 9);
			int z = cz + (int) Math.round(Math.sin(angle) * 9);
			int height = 5 + (int) (hash(i, 71, 0) * 8);
			for (int y = 1; y <= height; y++) disc(x, y, z, y == 3 || y == height && height > 9 ? 1.5 : 1, hash(i, y, 72) > 0.5 ? "mossy_stone_bricks" : "chiseled_stone_bricks");
			if (height > 9) disc(x, height + 1, z, 1.5, "moss_carpet");
		}

		// Trunk and roots.
		for (double y = 1; y <= 21; y += 0.5) {
			disc(cx + Math.sin(y * 0.22) * 1.6, (int) y, cz + Math.cos(y * 0.18) * 1.2, 2.5 - y * 0.05 + (y < 6 ? (6 - y) * 0.3 : 0), "dark_oak_wood[axis=y]");
		}

		for (int i = 0; i < 7; i++) {
			double angle = i * TAU / 7 + 0.3;
			for (double t = 0; t < 1; t += 0.03) {
				ball(cx + Math.cos(angle) * (2 + t * 9), 5.5 - t * 4.5 + Math.sin(t * Math.PI) * 1.5, cz + Math.sin(angle) * (2 + t * 9), 0.9 - t * 0.3, "dark_oak_wood[axis=y]");
			}
		}

		// Canopy, with lights hidden inside and vines below.
		double[][] leaves = {{0, 23, 0, 7.5}, {7, 21, 3, 5}, {-6, 21, 5, 5.5}, {2, 21, -8, 5}, {-7, 22, -5, 5}, {5, 25, -3, 5}, {-1, 20, 9, 4.5}};
		for (double[] blob : leaves) {
			for (int x = -8; x <= 8; x++) {
				for (int y = -5; y <= 5; y++) {
					for (int z = -8; z <= 8; z++) {
						double d = Math.sqrt(x * x + y * y * 2.4 + z * z) / blob[3];
						double h = hash(x + (int) blob[0], y, z + (int) blob[2]);
						if (d > 1 || d > 0.85 && h > 0.55) continue;
						int px = cx + (int) blob[0] + x;
						int py = (int) blob[1] + y;
						int pz = cz + (int) blob[2] + z;
						if (get(px, py, pz).startsWith("dark_oak")) continue;
						set(px, py, pz, h > 0.975 ? "verdant_froglight" : h > 0.3 ? "jungle_leaves[persistent=true]" : "flowering_azalea_leaves[persistent=true]");
					}
				}
			}
		}

		for (int x = -14; x <= 14; x++) {
			for (int z = -14; z <= 14; z++) {
				if (hash(x, 73, z) < 0.9) continue;
				for (int y = 24; y > 12; y--) {
					if (!get(cx + x, y, cz + z).contains("leaves") || !get(cx + x, y - 1, cz + z).equals("air")) continue;
					int length = 2 + (int) (hash(x, 74, z) * 5);
					for (int i = 1; i <= length; i++) {
						set(cx + x, y - i, cz + z, i == length ? "cave_vines[age=25,berries=true]" : "cave_vines_plant[berries=" + (i % 2 == 0) + "]");
					}
					break;
				}
			}
		}
	}

	/** A giant broken portal with crystals and floating rocks. */
	private void voidlands() {
		int cx = -42;
		int cz = -42;
		double facingX = Math.sqrt(0.5);

		// The ring faces the center of the arena.
		for (double a = 0; a < TAU; a += 0.01) {
			for (double r = 8.6; r <= 11; r += 0.4) {
				for (double depth = -1.2; depth <= 1.2; depth += 0.4) {
					double along = Math.cos(a) * r;
					double up = Math.sin(a) * r + 11;
					if (up < 1) continue;
					boolean rune = r > 9.4 && r < 10.2 && (int) Math.floor(a * 24 / TAU) % 3 == 0;
					put(cx + along * facingX + depth * facingX, up, cz - along * facingX + depth * facingX, rune ? "crying_obsidian" : r > 10.4 ? "purpur_block" : "obsidian");
				}
			}
			for (double r = 0; r < 8.6; r += 0.4) {
				double swirl = Math.sin(a * 3 + r * 0.9);
				double up = Math.sin(a) * r + 11;
				if (up < 1) continue;
				put(cx + Math.cos(a) * r * facingX, up, cz - Math.cos(a) * r * facingX, swirl > 0.55 ? "pearlescent_froglight" : swirl > -0.2 ? "magenta_stained_glass" : "purple_stained_glass");
			}
		}

		double[][] crystals = {
				{-31, -50, 11, 1.9, 0.22, -0.2}, {-34, -54, 7, 1.5, -0.1, -0.35}, {-50, -31, 12, 2, -0.2, 0.2}, {-54, -35, 7, 1.5, -0.35, -0.05},
				{-28, -45, 6, 1.3, 0.35, 0.1}, {-46, -27, 6, 1.3, 0.1, 0.35}, {-55, -52, 13, 2.2, -0.15, -0.15}, {-51, -57, 8, 1.6, 0.1, -0.3}, {-24, -58, 7, 1.5, 0.1, -0.1}, {-60, -24, 7, 1.5, -0.1, 0.1},
		};

		for (double[] c : crystals) {
			for (double y = 0.5; y <= c[2]; y += 0.5) {
				double size = y < c[2] * 0.7 ? c[3] : c[3] * (1 - (y - c[2] * 0.7) / (c[2] * 0.32));
				disc(c[0] + c[4] * y, (int) Math.round(y), c[1] + c[5] * y, Math.max(0.3, size), (int) y % 4 == 2 ? "pearlescent_froglight" : "amethyst_block");
			}
		}

		// Rocks that float above the battleground. Some can be reached from the walkway.
		double[][] rocks = {{-27, 17, -27, 3.4}, {-22, 21, -35, 2.6}, {-36, 21, -21, 2.6}, {-60, 19, -47, 3}, {-47, 23, -60, 3.2}, {-30, 27, -30, 2.2}};
		for (double[] rock : rocks) {
			for (int x = -5; x <= 5; x++) {
				for (int z = -5; z <= 5; z++) {
					double r = Math.hypot(x, z);
					if (r > rock[3] + hash(x, 80, z) * 0.6) continue;
					int depth = (int) ((rock[3] - r) * 1.3) + 1;
					for (int y = 0; y < depth; y++) set((int) rock[0] + x, (int) rock[1] - y, (int) rock[2] + z, y == 0 ? "end_stone_bricks" : y == depth - 1 && hash(x, 81, z) > 0.7 ? "crying_obsidian" : "end_stone");
				}
			}
			set((int) rock[0], (int) rock[1] + 1, (int) rock[2], "end_rod[facing=up]");
		}
	}

	/** Low walls, pillars and crates, so there is always something to hide behind. */
	private void cover() {
		for (Zone zone : Zone.values()) {
			for (int i = 0; i < 4; i++) ruin(zone, 27 + (i % 2) * 2, Math.toRadians(19 + i * 17.5), 5, 3);
			ruin(zone, 64, Math.toRadians(17), 7, 4);
			ruin(zone, 64, Math.toRadians(73), 7, 4);
			ruin(zone, 62, Math.toRadians(45), 9, 3);
			ruin(zone, 57, Math.toRadians(11), 4, 3);
			ruin(zone, 57, Math.toRadians(79), 4, 3);

			for (double[] spot : new double[][] {{36, 14}, {36, 76}, {58, 28}, {58, 62}, {67, 33}, {67, 57}}) {
				crates(zone, spot[0], Math.toRadians(spot[1]));
			}

			// Lamp posts at the corners of the avenues.
			for (int out : new int[] {27, 36, 58, 67}) {
				lamp(zone, out * zone.sx, 6 * zone.sz);
				lamp(zone, 6 * zone.sx, out * zone.sz);
			}
		}
	}

	private void ruin(Zone zone, double radius, double angle, double length, int height) {
		String wall = switch (zone) {
			case INFERNO -> "red_nether_bricks";
			case FROST -> "polished_diorite";
			case JUNGLE -> "mossy_stone_bricks";
			case VOID -> "end_stone_bricks";
		};

		for (double along = -length / 2; along <= length / 2; along += 0.4) {
			double at = angle + along / radius;
			for (double thick = 0; thick <= 1; thick += 0.5) {
				int x = (int) Math.round(Math.cos(at) * (radius + thick)) * zone.sx;
				int z = (int) Math.round(Math.sin(at) * (radius + thick)) * zone.sz;
				int top = height - (int) (hash(x, 90, z) * 2.2);
				for (int y = 1; y <= top; y++) if (get(x, y, z).matches("air|moss_carpet|azalea|flowering_azalea")) set(x, y, z, hash(x, y + 91, z) > 0.93 ? zone.light : wall);
			}
		}
	}

	private void crates(Zone zone, double radius, double angle) {
		int x = (int) Math.round(Math.cos(angle) * radius) * zone.sx;
		int z = (int) Math.round(Math.sin(angle) * radius) * zone.sz;
		String crate = switch (zone) {
			case INFERNO -> "waxed_cut_copper";
			case FROST -> "iron_block";
			case JUNGLE -> "stripped_dark_oak_wood[axis=y]";
			case VOID -> "purpur_pillar[axis=y]";
		};

		for (int dx = 0; dx < 2; dx++) {
			for (int dz = 0; dz < 2; dz++) {
				for (int y = 1; y <= (dx == 0 && dz == 0 ? 3 : 2); y++) if (get(x + dx, y, z + dz).equals("air")) set(x + dx, y, z + dz, crate);
			}
		}
		if (get(x + 2, 1, z).equals("air")) set(x + 2, 1, z, crate);
	}

	private void lamp(Zone zone, int x, int z) {
		for (int y = 1; y <= 4; y++) set(x, y, z, y == 1 ? "polished_blackstone" : "polished_blackstone_wall");
		set(x, 5, z, zone.light);
		set(x, 6, z, "polished_blackstone_slab[type=bottom]");
	}

	// ---- gameplay ----

	private void spawnPads() {
		for (int i = 0; i < SPAWN_PADS; i++) {
			int cx = (int) Math.round(Math.cos(spawnAngle(i)) * SPAWN_RADIUS);
			int cz = (int) Math.round(Math.sin(spawnAngle(i)) * SPAWN_RADIUS);
			Zone zone = Zone.at(cx, cz);

			for (int x = -3; x <= 3; x++) {
				for (int z = -3; z <= 3; z++) {
					double r = Math.hypot(x, z);
					if (r > 3.3) continue;
					set(cx + x, 0, cz + z, r < 1 ? "gold_block" : r < 2.3 ? "polished_deepslate" : zone.light);
					for (int y = 1; y <= 5; y++) set(cx + x, y, cz + z, "air");
				}
			}
		}
	}

	/** Refilled with guns before every match. */
	private void supplyChests() {
		for (int side = 0; side < 4; side++) {
			turn(side, -3, 15, 49, "chest[facing=" + facing(side, 0, -1) + "]");
			turn(side, 0, 24, 48, "chest[facing=" + facing(side, 0, -1) + "]");
			turn(side, 0, 1, 13, "chest[facing=" + facing(side, 0, 1) + "]");
		}

		for (Zone zone : Zone.values()) {
			for (double[] spot : new double[][] {{25, 45}, {60, 19}, {60, 71}, {38, 45}}) {
				int x = (int) Math.round(Math.cos(Math.toRadians(spot[1])) * spot[0]) * zone.sx;
				int z = (int) Math.round(Math.sin(Math.toRadians(spot[1])) * spot[0]) * zone.sz;
				for (int y = 1; y <= 3; y++) set(x, y, z, "air");
				set(x, 1, z, "chest[facing=" + inward(x, z) + "]");
			}
		}

		// The best view costs a climb: one chest in the temple and one on a floating rock.
		set(-42 + 6, 4, 42 - 6, "chest[facing=north]");
		set(-26, 18, -27, "chest[facing=east]");
	}

	/** Small islands in the distance, outside the border. */
	private void skyIslands() {
		for (Zone zone : Zone.values()) {
			int cx = 95 * zone.sx;
			int cz = 95 * zone.sz;

			for (int x = -14; x <= 14; x++) {
				for (int z = -14; z <= 14; z++) {
					double r = Math.hypot(x, z) + noise(x * 0.3, 40, z * 0.3) * 4;
					if (r > 13 || Math.abs(cx + x) > RADIUS || Math.abs(cz + z) > RADIUS) continue;
					int depth = (int) ((13 - r) * 1.5) + 1;
					String top = switch (zone) {
						case INFERNO -> "netherrack";
						case FROST -> "snow_block";
						case JUNGLE -> "moss_block";
						case VOID -> "end_stone";
					};
					for (int y = 0; y < depth; y++) set(cx + x, 12 - y, cz + z, y == 0 ? top : y < 3 ? "blackstone" : "deepslate");
				}
			}

			String crystal = switch (zone) {
				case INFERNO -> "magma_block";
				case FROST -> "blue_ice";
				case JUNGLE -> "emerald_block";
				case VOID -> "amethyst_block";
			};
			for (int y = 0; y <= 22; y++) {
				double size = y < 15 ? 2.6 + y * 0.05 : 3.35 * (1 - (y - 15) / 8.0);
				disc(cx, 13 + y, cz, Math.max(0.3, size), y % 5 == 2 ? zone.light : crystal);
			}
		}
	}

	// ---- drawing ----

	private static int index(int x, int y, int z) {
		return ((x + RADIUS) * SIZE + z + RADIUS) * HEIGHT + y - MIN_Y;
	}

	private static boolean inside(int x, int y, int z) {
		return Math.abs(x) <= RADIUS && Math.abs(z) <= RADIUS && y >= MIN_Y && y <= MAX_Y;
	}

	private void set(int x, int y, int z, String block) {
		if (!inside(x, y, z)) return;

		Short id = paletteIndex.get(block);

		if (id == null) {
			id = (short) palette.size();
			palette.add(block);
			paletteIndex.put(block, id);
		}

		cells[index(x, y, z)] = id;
	}

	private String get(int x, int y, int z) {
		return inside(x, y, z) ? palette.get(cells[index(x, y, z)]) : "air";
	}

	private void put(double x, double y, double z, String block) {
		set((int) Math.round(x), (int) Math.round(y), (int) Math.round(z), block);
	}

	/** Places a block relative to one of the four avenues: {@code across} it, and {@code out} from the center. */
	private void turn(int side, int across, int y, int out, String block) {
		switch (side) {
			case 0 -> set(across, y, -out, block);
			case 1 -> set(out, y, across, block);
			case 2 -> set(-across, y, out, block);
			default -> set(-out, y, -across, block);
		}
	}

	/** The compass direction of a step across or out along an avenue. */
	private static String facing(int side, int across, int out) {
		int turns = across > 0 ? 1 : across < 0 ? 3 : out > 0 ? 0 : 2;
		return new String[] {"north", "east", "south", "west"}[(side + turns) % 4];
	}

	private static String inward(int x, int z) {
		if (Math.abs(x) > Math.abs(z)) return x > 0 ? "west" : "east";
		return z > 0 ? "north" : "south";
	}

	private void disc(double cx, int y, double cz, double radius, String block) {
		int reach = (int) Math.ceil(radius);
		int x0 = (int) Math.round(cx);
		int z0 = (int) Math.round(cz);

		for (int x = -reach; x <= reach; x++) {
			for (int z = -reach; z <= reach; z++) {
				if (Math.hypot(x0 + x - cx, z0 + z - cz) <= Math.max(radius, 0.71)) set(x0 + x, y, z0 + z, block);
			}
		}
	}

	private void ball(double cx, double cy, double cz, double radius, String block) {
		int reach = (int) Math.ceil(radius);

		for (int y = -reach; y <= reach; y++) {
			double slice = radius * radius - y * y;
			if (slice >= 0) disc(cx, (int) Math.round(cy) + y, cz, Math.sqrt(slice), block);
		}
	}

	private void column(int x, int z, int height, String block, String top) {
		if (!buildable(x, z)) return;
		for (int y = 1; y <= height; y++) set(x, y, z, y == height ? top : block);
	}

	/** True if a ground-level decoration here would not block an avenue, the ring road or the moat. */
	private static boolean buildable(int x, int z) {
		double r = Math.hypot(x, z);
		return avenue(x, z) > 8 && r > 24 && r < 69;
	}

	/** Distance to the middle line of the nearest avenue. */
	private static double avenue(int x, int z) {
		return Math.min(Math.abs(x), Math.abs(z));
	}

	private static double archWidth(int y, int height, double half) {
		double straight = height - half;
		if (y <= straight) return half;
		double up = (y - straight) / half;
		return up >= 1 ? 0 : half * Math.sqrt(1 - up * up);
	}

	private static double bezier(double[] p, double t) {
		double u = 1 - t;
		return u * u * u * p[0] + 3 * u * u * t * p[1] + 3 * u * t * t * p[2] + t * t * t * p[3];
	}

	private static int segment(double angle, int count) {
		return Math.floorMod((int) Math.floor(angle * count / TAU), count);
	}

	/** Signed distance from the middle of the repeating slice that the angle falls in. */
	private static double wrap(double angle, double step) {
		return angle - Math.round(angle / step) * step;
	}

	/** A fixed random number from 0 to 1 for a position, so the arena is the same every time. */
	private static double hash(int x, int y, int z) {
		long h = x * 3129871L ^ z * 116129781L ^ y * 42317861L;
		h = h * h * 42317861L + h * 11L;
		h ^= h >>> 29;
		h *= 0x9E3779B97F4A7C15L;
		return (h >>> 40 & 0xFFFF) / 65536.0;
	}

	private static double noise(double x, double y, double z) {
		int x0 = (int) Math.floor(x);
		int y0 = (int) Math.floor(y);
		int z0 = (int) Math.floor(z);
		double fx = smooth(x - x0);
		double fy = smooth(y - y0);
		double fz = smooth(z - z0);
		double total = 0;

		for (int i = 0; i < 8; i++) {
			int dx = i & 1;
			int dy = i >> 1 & 1;
			int dz = i >> 2;
			total += hash(x0 + dx, y0 + dy + 1000, z0 + dz) * (dx == 0 ? 1 - fx : fx) * (dy == 0 ? 1 - fy : fy) * (dz == 0 ? 1 - fz : fz);
		}

		return total;
	}

	private static double smooth(double t) {
		return t * t * (3 - 2 * t);
	}
}

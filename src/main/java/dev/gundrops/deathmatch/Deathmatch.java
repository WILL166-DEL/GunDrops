package dev.gundrops.deathmatch;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gamerules.GameRules;

import dev.gundrops.GunDrops;
import dev.gundrops.config.GunDropsConfig;
import dev.gundrops.deathmatch.arena.ArenaBlueprint;
import dev.gundrops.deathmatch.arena.ArenaBuilder;

/**
 * After a set play time, everyone online is teleported into an arena closed off by the world border. The border shrinks
 * towards the center, each player has one life, and the last one alive wins. Afterwards everyone goes back to where
 * they were.
 *
 * <p>Runs entirely on the server, so players joining do not need anything extra for it.
 */
public final class Deathmatch {
	private static final int TICKS_PER_SECOND = 20;
	private static final int BAR_SECONDS = 300;
	private static final int CELEBRATION_TICKS = 6 * TICKS_PER_SECOND;
	private static final Set<Integer> ANNOUNCE_AT = Set.of(600, 300, 60, 30, 10, 5, 4, 3, 2, 1);

	private enum Phase { COUNTDOWN, GRACE, FIGHT, CELEBRATION }

	private static DeathmatchState state = new DeathmatchState();
	private static ServerBossEvent bar;
	private static Phase phase = Phase.COUNTDOWN;
	private static int phaseTicks;
	private static boolean waitingAnnounced;
	private static boolean startRequested;

	// Only used while a match is running.
	private static GunDropsConfig.Deathmatch settings;
	private static ArenaFinder.Arena arena;
	private static int startingPlayers;
	private static final Set<UUID> alive = new LinkedHashSet<>();
	private static final Map<UUID, Integer> kills = new HashMap<>();

	private Deathmatch() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(Deathmatch::onServerStarted);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (isRunning()) finish(server);
			state.save(server);
			bar.removeAllPlayers();
			ArenaBuilder.reset();
		});
		ServerTickEvents.END_SERVER_TICK.register(Deathmatch::tick);
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(server, handler.player));
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> onLeave(server, handler.player));
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> allowDamage(entity, source));
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> allowDeath(entity, source));
	}

	// ---- used by the commands ----

	public static boolean isRunning() {
		return phase != Phase.COUNTDOWN;
	}

	public static int secondsLeft() {
		long total = Math.round(GunDropsConfig.get().deathmatch.minutesUntilStart * 60 * TICKS_PER_SECOND);
		return (int) Math.max(0, Math.ceilDiv(total - state.playedTicks, TICKS_PER_SECOND));
	}

	/** Makes the next match start after this many seconds. */
	public static void setSecondsLeft(int seconds) {
		long total = Math.round(GunDropsConfig.get().deathmatch.minutesUntilStart * 60 * TICKS_PER_SECOND);
		state.playedTicks = total - (long) seconds * TICKS_PER_SECOND;
		waitingAnnounced = false;
	}

	/** Stops the match early and puts everyone back. */
	public static void stop(MinecraftServer server) {
		if (isRunning()) finish(server);
	}

	// ---- ticking ----

	private static void onServerStarted(MinecraftServer server) {
		phase = Phase.COUNTDOWN;
		phaseTicks = 0;
		waitingAnnounced = false;
		startRequested = false;
		ArenaBuilder.reset();
		alive.clear();
		state = DeathmatchState.load(server);
		bar = new ServerBossEvent(UUID.randomUUID(), Component.literal("Deathmatch"),
				BossEvent.BossBarColor.RED, BossEvent.BossBarOverlay.PROGRESS);
		bar.setVisible(false);

		// Only set if the game crashed during a match. Players are put back when they join.
		if (state.world != null) {
			GunDrops.LOGGER.warn("A deathmatch was interrupted, restoring the world border");
			restoreWorld(server);
			state.save(server);
		}
	}

	private static void tick(MinecraftServer server) {
		phaseTicks++;

		switch (phase) {
			case COUNTDOWN -> tickCountdown(server);
			case GRACE -> tickGrace(server);
			case FIGHT -> tickFight(server);
			case CELEBRATION -> {
				if (phaseTicks >= CELEBRATION_TICKS) finish(server);
			}
		}
	}

	private static void tickCountdown(MinecraftServer server) {
		GunDropsConfig.Deathmatch config = GunDropsConfig.get().deathmatch;
		int online = server.getPlayerList().getPlayerCount();

		if (startRequested && online > 0) {
			launchWhenReady(server, config);
			return;
		}

		if (!config.enabled || online == 0) {
			bar.setVisible(false);
			return;
		}

		int before = secondsLeft();
		state.playedTicks++;
		int seconds = secondsLeft();

		if (state.playedTicks % (60 * TICKS_PER_SECOND) == 0) state.save(server);

		if (seconds == 0) {
			if (online >= config.minPlayers) {
				launchWhenReady(server, config);
				return;
			}

			bar.setVisible(true);
			bar.setProgress(1.0F);
			bar.setName(Component.literal("Deathmatch waiting for players (" + online + "/" + config.minPlayers + ")"));

			if (!waitingAnnounced) {
				waitingAnnounced = true;
				broadcast(server, Component.literal("The deathmatch starts as soon as " + config.minPlayers + " players are online."));
			}

			return;
		}

		bar.setVisible(seconds <= BAR_SECONDS);

		// Get the arena ready well before it is needed.
		if (seconds <= BAR_SECONDS && ArenaFinder.usesCustomArena(server, config)) ArenaBuilder.work(server);

		if (seconds == before) return;

		bar.setName(Component.literal("Deathmatch in " + formatTime(seconds)));
		bar.setProgress(Math.clamp(seconds / (float) BAR_SECONDS, 0.0F, 1.0F));

		if (ANNOUNCE_AT.contains(seconds)) {
			broadcast(server, Component.literal("Deathmatch in " + formatTime(seconds) + "!").withStyle(ChatFormatting.GOLD));
		}
	}

	private static void launchWhenReady(MinecraftServer server, GunDropsConfig.Deathmatch config) {
		if (ArenaFinder.usesCustomArena(server, config) && !ArenaBuilder.work(server)) {
			bar.setVisible(true);
			bar.setProgress(ArenaBuilder.percent() / 100.0F);
			bar.setName(Component.literal("Preparing the arena... " + ArenaBuilder.percent() + "%"));
			return;
		}

		launch(server);
	}

	private static void tickGrace(MinecraftServer server) {
		int left = settings.graceSeconds - phaseTicks / TICKS_PER_SECOND;

		if (checkForWinner(server)) return;

		if (left > 0) {
			bar.setName(Component.literal("Get ready! Fight in " + left));
			bar.setProgress(Math.clamp(left / (float) settings.graceSeconds, 0.0F, 1.0F));
			return;
		}

		setPhase(Phase.FIGHT);
		title(server, "FIGHT!", "Last one alive wins");
		arena.level().getWorldBorder().lerpSizeBetween(arena.size(), settings.finalSize, shrinkTicks(),
				arena.level().getGameTime());
	}

	private static void tickFight(MinecraftServer server) {
		if (checkForWinner(server)) return;

		if (phaseTicks % TICKS_PER_SECOND != 0) return;

		// Nobody leaves through a portal.
		for (ServerPlayer player : fighters(server)) {
			if (player.level() != arena.level()) placeInMiddle(player, false);
		}

		// Someone who was on the death screen when the match began would respawn outside the border and be hurt by it.
		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			if (player.isAlive() && !state.players.containsKey(player.getUUID().toString())) spectate(server, player);
		}

		int width = (int) Math.ceil(arena.level().getWorldBorder().getSize());
		bar.setName(Component.literal(alive.size() + (alive.size() == 1 ? " player" : " players") + " left - border "
				+ width + " blocks wide"));
		bar.setProgress(Math.clamp(width / (float) arena.size(), 0.0F, 1.0F));

		if (phaseTicks >= shrinkTicks() + (long) settings.overtimeSeconds * TICKS_PER_SECOND) {
			broadcast(server, Component.literal("Time is up. The deathmatch is a draw!").withStyle(ChatFormatting.GOLD));
			title(server, "DRAW", "Nobody won this time");
			setPhase(Phase.CELEBRATION);
		}
	}

	private static long shrinkTicks() {
		return Math.max(1, Math.round(settings.shrinkMinutes * 60 * TICKS_PER_SECOND));
	}

	private static void setPhase(Phase next) {
		phase = next;
		phaseTicks = 0;
	}

	// ---- the match ----

	/** Starts a match as soon as the arena is ready. Returns false if one is running or nobody is online. */
	public static boolean start(MinecraftServer server) {
		if (isRunning() || server.getPlayerList().getPlayerCount() == 0) return false;

		startRequested = true;
		return true;
	}

	private static void launch(MinecraftServer server) {
		List<ServerPlayer> players = new ArrayList<>(server.getPlayerList().getPlayers());
		players.removeIf(LivingEntity::isDeadOrDying);

		// Everyone is on the death screen. Try again next tick.
		if (players.isEmpty()) return;

		settings = GunDropsConfig.get().deathmatch;
		arena = ArenaFinder.find(server, settings);
		alive.clear();
		kills.clear();
		startingPlayers = players.size();
		startRequested = false;
		state.playedTicks = 0;
		waitingAnnounced = false;

		// Write down how everything was before changing any of it.
		players.forEach(Deathmatch::remember);
		saveWorld(server);
		state.save(server);
		GunDrops.LOGGER.info("Deathmatch with {} players in {} at {}, {}", startingPlayers,
				arena.level().dimension().identifier(), (int) arena.x(), (int) arena.z());

		WorldBorder border = arena.level().getWorldBorder();
		border.setCenter(arena.x(), arena.z());
		border.setSize(arena.size());
		border.setSafeZone(0);
		border.setDamagePerBlock(1);
		server.getGameRules().set(GameRules.PVP, true, server);

		RandomSource random = arena.level().getRandom();
		double firstAngle = random.nextDouble() * Math.PI * 2;
		int firstPad = random.nextInt(ArenaBlueprint.SPAWN_PADS);

		for (int i = 0; i < players.size(); i++) {
			ServerPlayer player = players.get(i);
			alive.add(player.getUUID());
			player.setGameMode(arena.custom() && settings.protectArena ? GameType.ADVENTURE : GameType.SURVIVAL);

			if (arena.custom()) {
				placeAt(player, ArenaFinder.spawnPad((firstPad + i * ArenaBlueprint.SPAWN_PADS / players.size()) % ArenaBlueprint.SPAWN_PADS));
			} else {
				placeAt(player, ArenaFinder.standingSpot(arena, firstAngle + Math.PI * 2 * i / players.size(), arena.size() * 0.35));
			}

			refresh(player);
			player.getFoodData().setFoodLevel(20);
			player.getFoodData().setSaturation(10);
		}

		setPhase(Phase.GRACE);
		bar.setVisible(true);
		title(server, "DEATHMATCH", "Stay inside the border");
		broadcast(server, Component.literal("Deathmatch! You have one life, and the border keeps closing in. Nobody can be hurt for the first "
				+ settings.graceSeconds + " seconds.").withStyle(ChatFormatting.GOLD));
	}

	private static boolean checkForWinner(MinecraftServer server) {
		// A match started with one player (for testing) runs until that player dies.
		if (alive.size() > (startingPlayers > 1 ? 1 : 0)) return false;

		ServerPlayer winner = alive.isEmpty() ? null : server.getPlayerList().getPlayer(alive.iterator().next());

		if (winner == null) {
			title(server, "GAME OVER", "Nobody survived");
			broadcast(server, Component.literal("Nobody survived the deathmatch.").withStyle(ChatFormatting.GOLD));
		} else {
			int count = kills.getOrDefault(winner.getUUID(), 0);
			String name = winner.getName().getString();
			title(server, name + " WINS!", count + (count == 1 ? " kill" : " kills"));
			broadcast(server, Component.literal(name + " won the deathmatch!").withStyle(ChatFormatting.GREEN));
		}

		bar.setName(Component.literal("Deathmatch over"));
		setPhase(Phase.CELEBRATION);
		return true;
	}

	private static void eliminate(MinecraftServer server, ServerPlayer player, DamageSource source) {
		alive.remove(player.getUUID());

		if (source.getEntity() instanceof ServerPlayer killer && killer != player) {
			kills.merge(killer.getUUID(), 1, Integer::sum);
		}

		broadcast(server, source.getLocalizedDeathMessage(player));
		broadcast(server, Component.literal(player.getName().getString() + " is out! " + alive.size() + " left.")
				.withStyle(ChatFormatting.RED));

		if (settings.dropItemsWhenEliminated) player.getInventory().dropAll();

		refresh(player);
		player.setGameMode(GameType.SPECTATOR);
	}

	/** Ends the match and puts the world and everyone online back the way they were. */
	private static void finish(MinecraftServer server) {
		setPhase(Phase.COUNTDOWN);
		alive.clear();
		restoreWorld(server);

		for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
			putBack(server, player);
		}

		// The next match gets a repaired arena with full chests.
		if (arena.custom()) ArenaBuilder.removeLooseEntities(arena.level());
		ArenaBuilder.reset();

		state.playedTicks = 0;
		state.save(server);
		bar.setVisible(false);
	}

	// ---- events ----

	private static void onJoin(MinecraftServer server, ServerPlayer player) {
		bar.addPlayer(player);

		if (!isRunning()) {
			// Left or crashed during an earlier match.
			putBack(server, player);
			return;
		}

		spectate(server, player);
	}

	private static void spectate(MinecraftServer server, ServerPlayer player) {
		remember(player);
		state.save(server);
		player.setGameMode(GameType.SPECTATOR);
		placeInMiddle(player, true);
		player.sendSystemMessage(Component.literal("A deathmatch is running. You can watch until it ends."));
	}

	private static void onLeave(MinecraftServer server, ServerPlayer player) {
		bar.removePlayer(player);

		if (alive.remove(player.getUUID()) && isRunning()) {
			broadcast(server, Component.literal(player.getName().getString() + " left the deathmatch. " + alive.size() + " left.")
					.withStyle(ChatFormatting.RED));
		}
	}

	private static boolean allowDamage(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof ServerPlayer player) || !state.players.containsKey(player.getUUID().toString())) return true;

		return phase == Phase.FIGHT || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
	}

	private static boolean allowDeath(LivingEntity entity, DamageSource source) {
		if (!isRunning() || !(entity instanceof ServerPlayer player) || !alive.contains(player.getUUID())) return true;

		// Let a totem of undying do its job.
		if (player.isHolding(Items.TOTEM_OF_UNDYING) && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return true;

		eliminate(player.level().getServer(), player, source);
		return false;
	}

	// ---- saving and restoring ----

	private static void remember(ServerPlayer player) {
		String id = player.getUUID().toString();

		// Someone rejoining mid-match is standing in the arena, so keep the place saved at the start.
		if (state.players.containsKey(id)) return;

		DeathmatchState.SavedPlayer saved = new DeathmatchState.SavedPlayer();
		saved.dimension = player.level().dimension().identifier().toString();
		saved.x = player.getX();
		saved.y = player.getY();
		saved.z = player.getZ();
		saved.yaw = player.getYRot();
		saved.pitch = player.getXRot();
		saved.gameMode = player.gameMode.getGameModeForPlayer().getName();
		state.players.put(id, saved);
	}

	private static void putBack(MinecraftServer server, ServerPlayer player) {
		DeathmatchState.SavedPlayer saved = state.players.remove(player.getUUID().toString());

		if (saved == null) return;

		ServerLevel level = ArenaFinder.levelById(server, saved.dimension);
		if (level == null) level = server.overworld();

		player.setCamera(player);
		player.stopRiding();
		player.teleportTo(level, saved.x, saved.y, saved.z, Set.of(), saved.yaw, saved.pitch, true);
		player.setGameMode(GameType.byName(saved.gameMode, GameType.SURVIVAL));
		refresh(player);
	}

	private static void saveWorld(MinecraftServer server) {
		WorldBorder border = arena.level().getWorldBorder();
		DeathmatchState.SavedWorld saved = new DeathmatchState.SavedWorld();
		saved.dimension = arena.level().dimension().identifier().toString();
		saved.centerX = border.getCenterX();
		saved.centerZ = border.getCenterZ();
		saved.size = border.getLerpTarget();
		saved.safeZone = border.getSafeZone();
		saved.damagePerBlock = border.getDamagePerBlock();
		saved.pvp = server.getGameRules().get(GameRules.PVP);
		state.world = saved;
	}

	private static void restoreWorld(MinecraftServer server) {
		DeathmatchState.SavedWorld saved = state.world;
		state.world = null;

		if (saved == null) return;

		server.getGameRules().set(GameRules.PVP, saved.pvp, server);
		ServerLevel level = ArenaFinder.levelById(server, saved.dimension);

		if (level == null) return;

		WorldBorder border = level.getWorldBorder();
		border.setCenter(saved.centerX, saved.centerZ);
		border.setSize(saved.size);
		border.setSafeZone(saved.safeZone);
		border.setDamagePerBlock(saved.damagePerBlock);
	}

	// ---- helpers ----

	private static List<ServerPlayer> fighters(MinecraftServer server) {
		return server.getPlayerList().getPlayers().stream().filter(player -> alive.contains(player.getUUID())).toList();
	}

	private static void placeInMiddle(ServerPlayer player, boolean watching) {
		// In the custom arena, fighters stand on the dais and spectators hover above it.
		placeAt(player, arena.custom() ? new BlockPos(0, ArenaBuilder.FLOOR_Y + (watching ? 12 : 4), 0) : ArenaFinder.standingSpot(arena, 0, 0));
	}

	/** Puts the player on this block, facing the center. */
	private static void placeAt(ServerPlayer player, BlockPos spot) {
		double x = spot.getX() + 0.5;
		double z = spot.getZ() + 0.5;
		float yaw = (float) Math.toDegrees(Math.atan2(-(arena.x() - x), arena.z() - z));

		player.stopRiding();
		player.teleportTo(arena.level(), x, spot.getY(), z, Set.of(), yaw, 0, true);
	}

	/** Full health, no fire, no effects and no fall damage carried over. */
	private static void refresh(ServerPlayer player) {
		player.removeAllEffects();
		player.setHealth(player.getMaxHealth());
		player.clearFire();
		player.resetFallDistance();
		player.setDeltaMovement(0, 0, 0);
	}

	private static void broadcast(MinecraftServer server, Component message) {
		server.getPlayerList().broadcastSystemMessage(message, false);
	}

	private static void title(MinecraftServer server, String title, String subtitle) {
		server.getPlayerList().broadcastAll(new ClientboundSetTitlesAnimationPacket(5, 50, 15));
		server.getPlayerList().broadcastAll(new ClientboundSetSubtitleTextPacket(Component.literal(subtitle)));
		server.getPlayerList().broadcastAll(new ClientboundSetTitleTextPacket(Component.literal(title).withStyle(ChatFormatting.RED)));
	}

	public static String formatTime(int seconds) {
		if (seconds >= 60 && seconds % 60 == 0) return seconds / 60 + (seconds == 60 ? " minute" : " minutes");
		if (seconds > 60) return seconds / 60 + ":" + String.format("%02d", seconds % 60);
		return seconds + (seconds == 1 ? " second" : " seconds");
	}
}

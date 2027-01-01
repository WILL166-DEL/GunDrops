package dev.gundrops.command;

import java.util.ArrayList;
import java.util.List;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;

import dev.gundrops.config.GunDropsConfig;
import dev.gundrops.deathmatch.Deathmatch;
import dev.gundrops.loot.GunPool;
import dev.gundrops.loot.LootReplacer;

/** {@code /gundrops reload}, {@code /gundrops kit} (five random guns, one per tier) and {@code /gundrops deathmatch ...}. */
public final class GunDropsCommand {
	private GunDropsCommand() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
				dispatcher.register(Commands.literal("gundrops")
						.requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
						.then(Commands.literal("reload").executes(GunDropsCommand::reload))
						.then(Commands.literal("kit").executes(GunDropsCommand::kit))
						.then(Commands.literal("deathmatch")
								.then(Commands.literal("time").executes(GunDropsCommand::time))
								.then(Commands.literal("start").executes(GunDropsCommand::start))
								.then(Commands.literal("stop").executes(GunDropsCommand::stop))
								.then(Commands.literal("in")
										.then(Commands.argument("seconds", IntegerArgumentType.integer(1, 86400))
												.executes(GunDropsCommand::startIn)))
								.then(Commands.literal("setarena").executes(GunDropsCommand::setArena))
								.then(Commands.literal("cleararena").executes(GunDropsCommand::clearArena)))));
	}

	private static int reload(CommandContext<CommandSourceStack> context) {
		CommandSourceStack source = context.getSource();

		if (!GunDropsConfig.load()) {
			source.sendFailure(Component.literal("gundrops.json has an error, so the old settings stay on. See the log for the line."));
			return 0;
		}

		GunPool.rebuild();
		LootReplacer.reloadFilters();
		source.sendSuccess(() -> Component.literal("GunDrops reloaded: " + GunPool.size() + " guns in the pool."), true);
		return 1;
	}

	private static int kit(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();
		List<ItemStack> items = new ArrayList<>();

		for (int tier = 1; tier <= 5; tier++) {
			GunPool.addRandomGun(player.level().getRandom(), tier, items);
		}

		items.forEach(player.getInventory()::add);
		return items.size();
	}

	private static int time(CommandContext<CommandSourceStack> context) {
		if (Deathmatch.isRunning()) return reply(context, "A deathmatch is running now.");
		if (!GunDropsConfig.get().deathmatch.enabled) return reply(context, "Deathmatches are turned off in gundrops.json.");
		return reply(context, "Next deathmatch in " + Deathmatch.formatTime(Deathmatch.secondsLeft()) + ".");
	}

	private static int start(CommandContext<CommandSourceStack> context) {
		if (Deathmatch.start(context.getSource().getServer())) return reply(context, "The deathmatch starts as soon as the arena is ready.");

		context.getSource().sendFailure(Component.literal("A deathmatch is already running, or nobody is online."));
		return 0;
	}

	private static int stop(CommandContext<CommandSourceStack> context) {
		if (!Deathmatch.isRunning()) {
			context.getSource().sendFailure(Component.literal("No deathmatch is running."));
			return 0;
		}

		Deathmatch.stop(context.getSource().getServer());
		return reply(context, "Deathmatch stopped. Everyone is back where they were.");
	}

	private static int startIn(CommandContext<CommandSourceStack> context) {
		int seconds = IntegerArgumentType.getInteger(context, "seconds");
		Deathmatch.setSecondsLeft(seconds);
		return reply(context, "Next deathmatch in " + Deathmatch.formatTime(seconds) + ".");
	}

	private static int setArena(CommandContext<CommandSourceStack> context) throws CommandSyntaxException {
		ServerPlayer player = context.getSource().getPlayerOrException();

		if (player.level().dimensionType().hasCeiling()) {
			context.getSource().sendFailure(Component.literal("The arena needs open sky, so it can't be in the Nether."));
			return 0;
		}

		GunDropsConfig.Arena arena = new GunDropsConfig.Arena();
		arena.dimension = player.level().dimension().identifier().toString();
		arena.x = player.getBlockX();
		arena.z = player.getBlockZ();
		GunDropsConfig.get().deathmatch.arena = arena;
		GunDropsConfig.save();
		return reply(context, "Deathmatches now take place here, around " + arena.x + ", " + arena.z + ". Use cleararena to go back.");
	}

	private static int clearArena(CommandContext<CommandSourceStack> context) {
		GunDropsConfig.get().deathmatch.arena = null;
		GunDropsConfig.save();
		return reply(context, GunDropsConfig.get().deathmatch.customArena
				? "Deathmatches are back in the custom arena." : "Every deathmatch now picks its own area on land.");
	}

	private static int reply(CommandContext<CommandSourceStack> context, String message) {
		context.getSource().sendSuccess(() -> Component.literal(message), true);
		return 1;
	}
}

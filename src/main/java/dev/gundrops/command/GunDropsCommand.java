package dev.gundrops.command;

import java.util.ArrayList;
import java.util.List;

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
import dev.gundrops.loot.GunPool;
import dev.gundrops.loot.LootReplacer;

/** {@code /gundrops reload} re-reads the config; {@code /gundrops kit} gives five random guns, one per tier. */
public final class GunDropsCommand {
	private GunDropsCommand() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) ->
				dispatcher.register(Commands.literal("gundrops")
						.requires(source -> source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
						.then(Commands.literal("reload").executes(GunDropsCommand::reload))
						.then(Commands.literal("kit").executes(GunDropsCommand::kit))));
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
}

package dev.gundrops.mixin;

import java.util.Set;

import net.minecraft.world.level.storage.loot.LootContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Loot tables currently being rolled. Not empty after a table has finished means it was nested in another one
 * (for example fishing -> fish), and only the outermost table should be replaced.
 */
@Mixin(LootContext.class)
public interface LootContextAccessor {
	@Accessor("visitedElements")
	Set<?> gundrops$getVisitedElements();
}

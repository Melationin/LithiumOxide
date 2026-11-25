package com.lithiumoxide.mixin.shape;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Level.class)
public interface LevelNeighborUpdaterAccessor {
	@Accessor("neighborUpdater")
	CollectingNeighborUpdater lithiumoxide$getNeighborUpdater();
}

package com.lithiumoxide.mixin.palette;

import net.minecraft.world.level.chunk.Strategy;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Strategy.class)
public interface StrategyAccess {
	@Accessor("globalPaletteBitsInMemory")
	int lithiumoxide$getGlobalPaletteBitsInMemory();
}

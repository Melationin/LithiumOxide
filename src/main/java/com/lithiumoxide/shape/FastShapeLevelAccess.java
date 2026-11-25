package com.lithiumoxide.shape;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Direct integer-coordinate block lookups and fast shape-update entry point on {@code ServerLevel}.
 */
public interface FastShapeLevelAccess {
	BlockState lithiumoxide$getBlockStateXYZ(int x, int y, int z);

	void lithiumoxide$updateNeighbourShapes(BlockState state, BlockPos pos, int flags, int limit);
}

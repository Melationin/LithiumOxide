package com.lithiumoxide.shape;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Entry point exposed on {@code CollectingNeighborUpdater} for zero-{@code BlockPos}
 * six-way neighbor shape updates.
 */
public interface FastShapeUpdaterAccess {
	void lithiumoxide$updateNeighbourShapesXYZ(BlockState srcState, BlockPos srcPos, int flags, int limit);
}

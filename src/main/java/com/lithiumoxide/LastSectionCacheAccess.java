package com.lithiumoxide;

import net.minecraft.world.level.block.state.BlockState;

public interface LastSectionCacheAccess {
	void lithiumoxide$invalidateLastSection();

	BlockState lithiumoxide$getBlockStateXYZCached(int x, int y, int z);

	/**
	 * Non-loading block state lookup for collision queries.
	 * Returns {@code null} if the target chunk is not loaded for collisions (matching {@code Level.getChunkForCollisions}).
	 */
	BlockState lithiumoxide$getBlockStateForCollisions(int x, int y, int z);
}

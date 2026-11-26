package com.lithiumoxide.entity;

/**
 * Lazily caches axis-aligned box decompositions of immutable {@link net.minecraft.world.phys.shapes.VoxelShape}
 * instances so collision &amp; intersection checks run in pure scalar math without {@code VoxelShape.move}
 * or {@code OffsetDoubleList} allocations.
 */
public interface VoxelShapeBoxCacheAccess {
	byte STATE_UNKNOWN = 0;
	byte STATE_SINGLE_BOX = 1;
	byte STATE_SMALL_MULTI_BOX = 2;
	byte STATE_LARGE_MULTI_BOX = 3;
	byte STATE_EMPTY = 4;

	/**
	 * Returns {@link #STATE_SINGLE_BOX}, {@link #STATE_SMALL_MULTI_BOX},
	 * {@link #STATE_LARGE_MULTI_BOX}, or {@link #STATE_EMPTY}.
	 */
	byte lithiumoxide$ensureBoxCache();

	double lithiumoxide$getSingleMinX();

	double lithiumoxide$getSingleMinY();

	double lithiumoxide$getSingleMinZ();

	double lithiumoxide$getSingleMaxX();

	double lithiumoxide$getSingleMaxY();

	double lithiumoxide$getSingleMaxZ();

	/**
	 * Flat array of {@code 6 * boxCount} doubles ({@code [minX, minY, minZ, maxX, maxY, maxZ, ...]})
	 * when {@link #lithiumoxide$ensureBoxCache()} returns {@link #STATE_SMALL_MULTI_BOX}.
	 */
	double[] lithiumoxide$getMultiBoxes();
}

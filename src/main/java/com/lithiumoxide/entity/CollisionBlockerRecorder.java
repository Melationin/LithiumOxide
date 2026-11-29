package com.lithiumoxide.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Static hand-off used to learn which block produced an absorbing {@code 0.0} clamp while the
 * vanilla or Lithium implementation runs the real collision sweep.
 *
 * <p>{@code Shapes.collide} returns {@code 0.0} right after a shape reports
 * {@code |dist| < 1e-7}, so the last recorded shape is the clamping one. A moved shape stays inside
 * a single cell, hence {@code floor(bounds.min)} recovers its block position.
 *
 * <p>Main thread only, no synchronization.
 */
public final class CollisionBlockerRecorder {
	public static final long UNSET = Long.MIN_VALUE;

	private static final long[] SLOTS = {UNSET, UNSET, UNSET}; // X, Y, Z
	private static boolean active;
	private static EntityCollisionCacheAccess target;

	private CollisionBlockerRecorder() {
	}

	public static void begin(EntityCollisionCacheAccess cache) {
		SLOTS[0] = UNSET;
		SLOTS[1] = UNSET;
		SLOTS[2] = UNSET;
		target = cache;
		active = true;
	}

	public static boolean isActive() {
		return active;
	}

	/** @return the cache recording was armed for, or {@code null} when it was not armed. */
	public static EntityCollisionCacheAccess end() {
		if (!active) {
			return null;
		}
		final EntityCollisionCacheAccess cache = target;
		active = false;
		target = null;
		return cache;
	}

	public static void record(Direction.Axis axis, VoxelShape shape) {
		final AABB bounds = shape.bounds();
		// Entity and world border shapes span more than one cell; only blocks are useful here.
		if (bounds.maxX - bounds.minX > 1.0 + 1.0E-7
				|| bounds.maxY - bounds.minY > 1.0 + 1.0E-7
				|| bounds.maxZ - bounds.minZ > 1.0 + 1.0E-7) {
			return;
		}
		SLOTS[axis.ordinal()] = BlockPos.asLong(
				Mth.floor(bounds.minX), Mth.floor(bounds.minY), Mth.floor(bounds.minZ));
	}

	public static void flush(EntityCollisionCacheAccess cache) {
		final long[] blockers = cache.lithiumoxide$blockerSlots();
		for (int i = 0; i < SLOTS.length; i++) {
			if (SLOTS[i] != UNSET) {
				blockers[i] = SLOTS[i];
			}
		}
	}
}

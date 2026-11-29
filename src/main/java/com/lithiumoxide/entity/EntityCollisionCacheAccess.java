package com.lithiumoxide.entity;

/**
 * Per-entity packed blocker coordinates used by the collision fast path.
 *
 * <p>Slot order is {@code X, Y, Z}; each value is a
 * {@link net.minecraft.core.BlockPos#asLong(int, int, int)} of the block that clamped that axis to
 * exactly {@code 0.0}, or {@code Long.MIN_VALUE} when unknown.
 */
public interface EntityCollisionCacheAccess {
	long[] lithiumoxide$blockerSlots();
}

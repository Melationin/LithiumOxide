package com.lithiumoxide.entity;

/**
 * Per-entity compact blocker cache storing packed {@link net.minecraft.core.BlockPos#asLong(int, int, int)}
 * coordinates ({@link Long#MIN_VALUE} = none). Every cached position is verified against live world state
 * before use.
 */
public interface EntityCollisionCacheAccess {
	long lithiumoxide$getLastBlockerY();

	void lithiumoxide$setLastBlockerY(long packedPos);

	long lithiumoxide$getLastBlockerX();

	void lithiumoxide$setLastBlockerX(long packedPos);

	long lithiumoxide$getLastHeadBlockerX();

	void lithiumoxide$setLastHeadBlockerX(long packedPos);

	long lithiumoxide$getLastBlockerZ();

	void lithiumoxide$setLastBlockerZ(long packedPos);

	long lithiumoxide$getLastHeadBlockerZ();

	void lithiumoxide$setLastHeadBlockerZ(long packedPos);

	long lithiumoxide$getLastCeilingBlocker();

	void lithiumoxide$setLastCeilingBlocker(long packedPos);
}

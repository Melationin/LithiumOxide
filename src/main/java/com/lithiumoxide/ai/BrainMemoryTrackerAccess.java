package com.lithiumoxide.ai;

import net.minecraft.world.entity.ai.memory.MemorySlot;

/**
 * Exposes a {@code Brain}'s memory-presence / registration bitmasks and timed memory tracking.
 */
public interface BrainMemoryTrackerAccess {
	void lithiumoxide$onMemoryPresenceChanged(int memBitId, boolean present);

	void lithiumoxide$addTimedSlot(MemorySlot<?> slot);

	long lithiumoxide$getPresentLo();

	long lithiumoxide$getPresentHi();

	long lithiumoxide$getRegisteredLo();

	long lithiumoxide$getRegisteredHi();
}

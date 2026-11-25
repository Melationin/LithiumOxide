package com.lithiumoxide.ai;

import net.minecraft.world.entity.ai.memory.MemorySlot;

/**
 * Exposes memory-presence bitmasks, timed memory tracking, and verification on {@code Brain}.
 */
public interface BrainMemoryTrackerAccess {
	void lithiumoxide$onMemoryPresenceChanged(int memBitId, boolean present);

	void lithiumoxide$addTimedSlot(MemorySlot<?> slot);

	boolean lithiumoxide$verifyMemoryMasks();
}

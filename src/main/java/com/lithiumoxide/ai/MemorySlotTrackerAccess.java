package com.lithiumoxide.ai;

/**
 * Tracks owning {@code Brain}, memory bit ID, and timed-slot membership on {@code MemorySlot}.
 */
public interface MemorySlotTrackerAccess {
	void lithiumoxide$bindToBrain(BrainMemoryTrackerAccess brain, int memBitId);

	void lithiumoxide$setInTimedList(boolean inTimedList);

	boolean lithiumoxide$isInTimedList();
}

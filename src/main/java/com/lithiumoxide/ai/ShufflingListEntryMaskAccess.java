package com.lithiumoxide.ai;

/**
 * Direct weight/random access on {@code ShufflingList$WeightedEntry}, plus the lazily built
 * memory-requirement mask of the entry's behavior.
 */
public interface ShufflingListEntryMaskAccess {
	void lithiumoxide$setRandom(float r);

	double lithiumoxide$getRandWeight();

	MemoryRequirementMask lithiumoxide$requirements();
}

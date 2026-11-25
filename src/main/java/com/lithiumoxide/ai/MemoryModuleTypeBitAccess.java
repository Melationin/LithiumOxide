package com.lithiumoxide.ai;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Assigns each {@link net.minecraft.world.entity.ai.memory.MemoryModuleType} a stable sequential bit index.
 */
public interface MemoryModuleTypeBitAccess {
	AtomicInteger NEXT_MEM_BIT_ID = new AtomicInteger();

	int lithiumoxide$getMemBitId();
}

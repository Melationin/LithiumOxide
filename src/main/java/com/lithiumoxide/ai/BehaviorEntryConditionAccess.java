package com.lithiumoxide.ai;

import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;

import java.util.Map;

/**
 * Direct accessor for {@code entryCondition} on {@code Behavior} and {@code GateBehavior}.
 */
public interface BehaviorEntryConditionAccess {
	Map<MemoryModuleType<?>, MemoryStatus> lithiumoxide$getEntryCondition();
}

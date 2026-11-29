package com.lithiumoxide.ai;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;

import java.util.Map;
import java.util.Set;

/**
 * {@link OneShot} base class exposing its exact {@link MemoryStatus} entry conditions to
 * {@link BrainTaskCompiler} for 128-bit memory bitmask pruning.
 */
public abstract class ConditionalOneShot<E extends LivingEntity> extends OneShot<E>
		implements BehaviorEntryConditionAccess {
	private final Map<MemoryModuleType<?>, MemoryStatus> entryCondition;
	private final Set<MemoryModuleType<?>> requiredMemories;
	private final String debugName;

	protected ConditionalOneShot(
			Map<MemoryModuleType<?>, MemoryStatus> entryCondition,
			Set<MemoryModuleType<?>> requiredMemories,
			String debugName
	) {
		this.entryCondition = entryCondition;
		this.requiredMemories = requiredMemories;
		this.debugName = debugName;
	}

	@Override
	public Map<MemoryModuleType<?>, MemoryStatus> lithiumoxide$getEntryCondition() {
		return this.entryCondition;
	}

	@Override
	public Set<MemoryModuleType<?>> getRequiredMemories() {
		return this.requiredMemories;
	}

	@Override
	public String debugString() {
		return this.debugName;
	}
}

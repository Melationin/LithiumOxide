package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.BehaviorEntryConditionAccess;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.util.Map;

@Mixin(Behavior.class)
public abstract class BehaviorEntryConditionMixin<E extends LivingEntity> implements BehaviorEntryConditionAccess {
	@Shadow
	@Final
	protected Map<MemoryModuleType<?>, MemoryStatus> entryCondition;

	@Override
	public Map<MemoryModuleType<?>, MemoryStatus> lithiumoxide$getEntryCondition() {
		return this.entryCondition;
	}
}

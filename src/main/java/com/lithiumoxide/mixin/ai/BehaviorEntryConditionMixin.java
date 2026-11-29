package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.BehaviorEntryConditionAccess;
import com.lithiumoxide.ai.BrainMemoryTrackerAccess;
import com.lithiumoxide.ai.MemoryRequirementMask;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.Behavior;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

import java.util.Map;

/**
 * Exposes {@code Behavior.entryCondition} and turns {@code hasRequiredMemories} into a fixed-cost
 * bitmask test against the owning brain's memory-presence bitmasks.
 *
 * <p>The mask is built once per behavior instance from the immutable {@code entryCondition} map.
 * Subclasses that override {@code hasRequiredMemories} are untouched, because their override runs
 * instead of the base method this injects into.
 */
@Mixin(Behavior.class)
public abstract class BehaviorEntryConditionMixin<E extends LivingEntity>
		implements BehaviorEntryConditionAccess {
	@Shadow
	@Final
	protected Map<MemoryModuleType<?>, MemoryStatus> entryCondition;

	@Unique
	private static final boolean LITHIUMOXIDE$VERIFY_REQUIREMENTS =
			Boolean.getBoolean("lithiumoxide.verifyRequirements");

	@Unique
	private static final org.slf4j.Logger LITHIUMOXIDE$LOGGER =
			org.slf4j.LoggerFactory.getLogger("lithiumoxide");

	@Unique
	private MemoryRequirementMask lithiumoxide$mask;

	@Unique
	private boolean lithiumoxide$maskBuilt;

	@Override
	public Map<MemoryModuleType<?>, MemoryStatus> lithiumoxide$getEntryCondition() {
		return this.entryCondition;
	}

	@WrapMethod(method = "hasRequiredMemories(Lnet/minecraft/world/entity/LivingEntity;)Z")
	private boolean lithiumoxide$wrapHasRequiredMemories(E body, Operation<Boolean> original) {
		final MemoryRequirementMask mask = lithiumoxide$requirementMask();
		if (mask == null) {
			return original.call(body);
		}
		final Brain<?> brain = body.getBrain();
		if (!(brain instanceof BrainMemoryTrackerAccess tracker)) {
			return original.call(body);
		}
		final boolean fast = mask.matches(
				tracker.lithiumoxide$getPresentLo(),
				tracker.lithiumoxide$getPresentHi(),
				tracker.lithiumoxide$getRegisteredLo(),
				tracker.lithiumoxide$getRegisteredHi()
		);
		if (LITHIUMOXIDE$VERIFY_REQUIREMENTS) {
			final boolean vanilla = original.call(body);
			if (fast != vanilla) {
				LITHIUMOXIDE$LOGGER.error(
						"LithiumOxide memory requirement mask mismatch (mask={}, vanilla={}) on {}",
						fast, vanilla, body.getClass().getSimpleName());
			}
			return vanilla;
		}
		return fast;
	}

	@Unique
	private MemoryRequirementMask lithiumoxide$requirementMask() {
		if (!this.lithiumoxide$maskBuilt) {
			this.lithiumoxide$maskBuilt = true;
			this.lithiumoxide$mask = MemoryRequirementMask.build(this.entryCondition);
		}
		return this.lithiumoxide$mask;
	}
}

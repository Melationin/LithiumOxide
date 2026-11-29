package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.MemoryRequirementMask;
import com.lithiumoxide.ai.ShufflingListEntryMaskAccess;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.ShufflingList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ShufflingList.WeightedEntry.class)
public abstract class ShufflingListEntryMaskMixin implements ShufflingListEntryMaskAccess {
	@Shadow
	private double randWeight;

	@Shadow
	private void setRandom(float r) {
		throw new AssertionError();
	}

	@Unique
	private MemoryRequirementMask lithiumoxide$mask;

	@Unique
	private boolean lithiumoxide$maskBuilt;

	@Override
	public void lithiumoxide$setRandom(float r) {
		this.setRandom(r);
	}

	@Override
	public double lithiumoxide$getRandWeight() {
		return this.randWeight;
	}

	@SuppressWarnings("unchecked")
	@Override
	public MemoryRequirementMask lithiumoxide$requirements() {
		if (!this.lithiumoxide$maskBuilt) {
			this.lithiumoxide$maskBuilt = true;
			this.lithiumoxide$mask = MemoryRequirementMask.of(
					((ShufflingList.WeightedEntry<BehaviorControl<?>>) (Object) this).getData());
		}
		return this.lithiumoxide$mask;
	}
}

package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.BrainMemoryTrackerAccess;
import com.lithiumoxide.ai.MemorySlotTrackerAccess;
import net.minecraft.world.entity.ai.memory.MemorySlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = MemorySlot.class, priority = 1500)
public abstract class MemorySlotTrackerMixin<T> implements MemorySlotTrackerAccess {
	@Shadow
	private long timeToLive;

	@Unique
	private BrainMemoryTrackerAccess lithiumoxide$ownerBrain;

	@Unique
	private int lithiumoxide$memBitId = -1;

	@Unique
	private boolean lithiumoxide$inTimedList;

	@Override
	public void lithiumoxide$bindToBrain(BrainMemoryTrackerAccess brain, int memBitId) {
		this.lithiumoxide$ownerBrain = brain;
		this.lithiumoxide$memBitId = memBitId;
	}

	@Override
	public void lithiumoxide$setInTimedList(boolean inTimedList) {
		this.lithiumoxide$inTimedList = inTimedList;
	}

	@Override
	public boolean lithiumoxide$isInTimedList() {
		return this.lithiumoxide$inTimedList;
	}

	@Inject(method = "set(Ljava/lang/Object;J)V", at = @At("RETURN"))
	private void lithiumoxide$onSet(T value, long ttl, CallbackInfo ci) {
		final BrainMemoryTrackerAccess brain = this.lithiumoxide$ownerBrain;
		if (brain == null) {
			return;
		}
		brain.lithiumoxide$onMemoryPresenceChanged(this.lithiumoxide$memBitId, value != null);
		if (value != null && this.timeToLive != Long.MAX_VALUE && !this.lithiumoxide$inTimedList) {
			this.lithiumoxide$inTimedList = true;
			brain.lithiumoxide$addTimedSlot((MemorySlot<?>) (Object) this);
		}
	}

	@Inject(method = "clear()V", at = @At("RETURN"))
	private void lithiumoxide$onClear(CallbackInfo ci) {
		final BrainMemoryTrackerAccess brain = this.lithiumoxide$ownerBrain;
		if (brain == null) {
			return;
		}
		brain.lithiumoxide$onMemoryPresenceChanged(this.lithiumoxide$memBitId, false);
	}
}

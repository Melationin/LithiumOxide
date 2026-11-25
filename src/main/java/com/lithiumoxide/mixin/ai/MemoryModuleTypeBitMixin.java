package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.MemoryModuleTypeBitAccess;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

@Mixin(MemoryModuleType.class)
public abstract class MemoryModuleTypeBitMixin implements MemoryModuleTypeBitAccess {
	@Unique
	private int lithiumoxide$memBitId;

	@Inject(method = "<init>(Ljava/util/Optional;)V", at = @At("RETURN"))
	private void lithiumoxide$assignMemBitId(Optional<?> codec, CallbackInfo ci) {
		this.lithiumoxide$memBitId = MemoryModuleTypeBitAccess.NEXT_MEM_BIT_ID.getAndIncrement();
	}

	@Override
	public int lithiumoxide$getMemBitId() {
		return this.lithiumoxide$memBitId;
	}
}

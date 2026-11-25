package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityConfig;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

@Mixin(LivingEntity.class)
public abstract class LivingEntityClimbableCacheMixin {
	@Unique
	private static final byte LITHIUMOXIDE$KIND_NEVER = 1;
	@Unique
	private static final byte LITHIUMOXIDE$KIND_CLIMBABLE = 2;
	@Unique
	private static final byte LITHIUMOXIDE$KIND_TRAPDOOR = 3;

	@Shadow
	private Optional<BlockPos> lastClimbablePos;

	@Shadow
	protected abstract boolean trapdoorUsableAsLadder(BlockPos pos, BlockState state);

	@Unique
	private BlockState lithiumoxide$climbableCheckedState;
	@Unique
	private byte lithiumoxide$climbableKind;

	@Inject(method = "baseTick()V", at = @At("HEAD"))
	private void lithiumoxide$resetClimbableCache(CallbackInfo ci) {
		this.lithiumoxide$climbableCheckedState = null;
	}

	@WrapMethod(method = "onClimbable")
	private boolean lithiumoxide$fastOnClimbable(Operation<Boolean> original) {
		if (!EntityConfig.isSynchedDataCacheEnabled()) {
			return original.call();
		}
		final LivingEntity self = (LivingEntity) (Object) this;
		if (self.isSpectator()) {
			return false;
		}
		final BlockState state = self.getInBlockState();
		byte kind;
		if (state == this.lithiumoxide$climbableCheckedState) {
			kind = this.lithiumoxide$climbableKind;
		} else {
			if (state.is(BlockTags.CLIMBABLE)) {
				kind = LITHIUMOXIDE$KIND_CLIMBABLE;
			} else if (state.getBlock() instanceof TrapDoorBlock) {
				kind = LITHIUMOXIDE$KIND_TRAPDOOR;
			} else {
				kind = LITHIUMOXIDE$KIND_NEVER;
			}
			this.lithiumoxide$climbableCheckedState = state;
			this.lithiumoxide$climbableKind = kind;
		}
		if (kind == LITHIUMOXIDE$KIND_NEVER) {
			return false;
		}
		if (self.isFallFlying() && state.is(BlockTags.CAN_GLIDE_THROUGH)) {
			return false;
		}
		if (kind == LITHIUMOXIDE$KIND_CLIMBABLE) {
			this.lastClimbablePos = Optional.of(self.blockPosition());
			return true;
		}
		final BlockPos pos = self.blockPosition();
		if (this.trapdoorUsableAsLadder(pos, state)) {
			this.lastClimbablePos = Optional.of(pos);
			return true;
		}
		return false;
	}
}

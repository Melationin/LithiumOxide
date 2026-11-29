package com.lithiumoxide.mixin.push;

import com.lithiumoxide.push.EntityPushClassifier;
import com.lithiumoxide.push.EntityPushStateAccess;
import com.lithiumoxide.push.PushSectionSoA;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityPushMixin implements EntityPushStateAccess {
	@Shadow
	private BlockState inBlockState;

	@Unique
	private PushSectionSoA lithiumoxide$pushSection;
	@Unique
	private int lithiumoxide$pushSlot = -1;

	@Override
	public PushSectionSoA lithiumoxide$getPushSection() {
		return this.lithiumoxide$pushSection;
	}

	@Override
	public int lithiumoxide$getPushSlot() {
		return this.lithiumoxide$pushSlot;
	}

	@Override
	public void lithiumoxide$setPushSection(PushSectionSoA section, int slot) {
		this.lithiumoxide$pushSection = section;
		this.lithiumoxide$pushSlot = slot;
	}

	@Override
	public boolean lithiumoxide$isCachedClimbable() {
		final BlockState state = this.inBlockState;
		return state != null && state.is(BlockTags.CLIMBABLE);
	}

	@Inject(method = "setPosRaw(DDD)V", at = @At("RETURN"))
	private void lithiumoxide$onSetPosRaw(double x, double y, double z, CallbackInfo ci) {
		final PushSectionSoA soa = this.lithiumoxide$pushSection;
		if (soa != null) {
			final int slot = this.lithiumoxide$pushSlot;
			if (slot >= 0) {
				soa.updatePos(slot, x, z);
				if (!soa.isSlotVisible(slot) && this.inBlockState == null) {
					soa.setClimbHidden(slot, false);
				}
			}
		}
	}

	@Inject(method = "baseTick()V", at = @At("HEAD"))
	private void lithiumoxide$onBaseTick(CallbackInfo ci) {
		final PushSectionSoA soa = this.lithiumoxide$pushSection;
		if (soa != null) {
			final int slot = this.lithiumoxide$pushSlot;
			if (slot >= 0 && !soa.isSlotVisible(slot)) {
				soa.setClimbHidden(slot, false);
			}
		}
	}

	@Inject(
			method = "getInBlockState()Lnet/minecraft/world/level/block/state/BlockState;",
			at = @At(
					value = "INVOKE_ASSIGN",
					target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",
					shift = At.Shift.AFTER
			)
	)
	private void lithiumoxide$onInBlockStateCached(CallbackInfoReturnable<BlockState> cir) {
		final PushSectionSoA soa = this.lithiumoxide$pushSection;
		if (soa != null) {
			final int slot = this.lithiumoxide$pushSlot;
			if (slot >= 0 && soa.pushKinds[slot] == EntityPushClassifier.KIND_STANDARD_LIVING) {
				final BlockState state = this.inBlockState;
				soa.setClimbHidden(slot, state != null && state.is(BlockTags.CLIMBABLE));
			}
		}
	}

	@Inject(method = "setBoundingBox(Lnet/minecraft/world/phys/AABB;)V", at = @At("RETURN"))
	private void lithiumoxide$onSetBoundingBox(AABB bb, CallbackInfo ci) {
		final PushSectionSoA soa = this.lithiumoxide$pushSection;
		if (soa != null) {
			final int slot = this.lithiumoxide$pushSlot;
			if (slot >= 0) {
				soa.updateBounds(slot, bb);
			}
		}
	}
}
package com.lithiumoxide.mixin.piston;

import com.lithiumoxide.piston.PistonConfig;
import com.lithiumoxide.piston.PistonMovingEntityBridge;
import com.lithiumoxide.piston.PistonMovingEntityHelper;
import com.lithiumoxide.piston.PistonStateCache;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Eliminates per-tick {@code AABB}, {@code ArrayList}, {@code Vec3}, and predicate allocations
 * and cached block-state mutations in {@link PistonMovingBlockEntity} when entity sweeps find
 * zero or full-block targets.
 */
@Mixin(PistonMovingBlockEntity.class)
public abstract class PistonMovingBlockEntityAllocMixin implements PistonMovingEntityBridge {
	@Shadow
	private BlockState movedState;

	@Shadow
	private boolean extending;

	@Shadow
	private boolean isSourcePiston;

	@Shadow
	private float progress;

	@Shadow
	private float getExtendedProgress(float progress) {
		throw new AssertionError();
	}

	@Shadow
	private BlockState getCollisionRelatedBlockState() {
		throw new AssertionError();
	}

	@Shadow
	private boolean isStickyForEntities() {
		throw new AssertionError();
	}

	@Shadow
	private static void moveEntityByPiston(Direction noclipDir, Entity entity, double dist, Direction moveDir) {
		throw new AssertionError();
	}

	@Shadow
	private static void fixEntityWithinPistonBase(BlockPos pistonPos, Entity entity, Direction moveDir, double delta) {
		throw new AssertionError();
	}

	@Override
	public BlockState lithiumoxide$getMovedState() {
		return this.movedState;
	}

	@Override
	public float lithiumoxide$getProgress() {
		return this.progress;
	}

	@Override
	public float lithiumoxide$getExtendedProgress(float p) {
		return this.getExtendedProgress(p);
	}

	@Override
	public BlockState lithiumoxide$getCollisionRelatedBlockState() {
		return this.getCollisionRelatedBlockState();
	}

	@Override
	public boolean lithiumoxide$isStickyForEntities() {
		return this.isStickyForEntities();
	}

	@Override
	public boolean lithiumoxide$isSourcePiston() {
		return this.isSourcePiston;
	}

	@Override
	public boolean lithiumoxide$isExtending() {
		return this.extending;
	}

	@Override
	public void lithiumoxide$moveEntityByPiston(Direction noclipDir, Entity entity, double dist, Direction moveDir) {
		moveEntityByPiston(noclipDir, entity, dist, moveDir);
	}

	@Override
	public void lithiumoxide$fixEntityWithinPistonBase(BlockPos pistonPos, Entity entity, Direction moveDir, double delta) {
		fixEntityWithinPistonBase(pistonPos, entity, moveDir, delta);
	}

	@WrapMethod(method = "getCollisionRelatedBlockState()Lnet/minecraft/world/level/block/state/BlockState;")
	private BlockState lithiumoxide$wrapGetCollisionRelatedBlockState(Operation<BlockState> original) {
		if (!PistonConfig.isPistonEntityAllocEnabled()) {
			return original.call();
		}
		if (!this.extending && this.isSourcePiston && this.movedState.getBlock() instanceof PistonBaseBlock) {
			return PistonStateCache.getPistonHead(
					this.progress > 0.25F,
					this.movedState.is(Blocks.STICKY_PISTON),
					this.movedState.getValue(PistonBaseBlock.FACING)
			);
		}
		return this.movedState;
	}

	@WrapMethod(method = "moveCollidedEntities(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;FLnet/minecraft/world/level/block/piston/PistonMovingBlockEntity;)V")
	private static void lithiumoxide$wrapMoveCollidedEntities(
			Level level,
			BlockPos pos,
			float newProgress,
			PistonMovingBlockEntity self,
			Operation<Void> original
	) {
		if (PistonConfig.isPistonEntityAllocEnabled()
				&& PistonMovingEntityHelper.moveCollidedEntities(level, pos, newProgress, self)) {
			return;
		}
		original.call(level, pos, newProgress, self);
	}

	@WrapMethod(method = "moveStuckEntities(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;FLnet/minecraft/world/level/block/piston/PistonMovingBlockEntity;)V")
	private static void lithiumoxide$wrapMoveStuckEntities(
			Level level,
			BlockPos pos,
			float newProgress,
			PistonMovingBlockEntity self,
			Operation<Void> original
	) {
		if (PistonConfig.isPistonEntityAllocEnabled()
				&& PistonMovingEntityHelper.moveStuckEntities(level, pos, newProgress, self)) {
			return;
		}
		original.call(level, pos, newProgress, self);
	}
}

package com.lithiumoxide.mixin.piston;

import com.lithiumoxide.piston.PistonMovingEntityHelper;
import com.lithiumoxide.piston.PistonStateCache;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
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
public abstract class PistonMovingBlockEntityAllocMixin {
	@Shadow
	private BlockState movedState;

	@Shadow
	private boolean extending;

	@Shadow
	private boolean isSourcePiston;

	@Shadow
	private float progress;

	@WrapMethod(method = "getCollisionRelatedBlockState()Lnet/minecraft/world/level/block/state/BlockState;")
	private BlockState lithiumoxide$wrapGetCollisionRelatedBlockState(Operation<BlockState> original) {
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
		if (PistonMovingEntityHelper.moveCollidedEntities(level, pos, newProgress, self)) {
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
		if (PistonMovingEntityHelper.moveStuckEntities(level, pos, newProgress, self)) {
			return;
		}
		original.call(level, pos, newProgress, self);
	}
}

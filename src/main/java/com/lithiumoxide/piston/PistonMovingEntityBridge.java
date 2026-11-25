package com.lithiumoxide.piston;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Bridge interface implemented by {@code PistonMovingBlockEntityAllocMixin} to avoid
 * heap allocations while invoking exact vanilla B36 methods/fields.
 */
public interface PistonMovingEntityBridge {
	BlockState lithiumoxide$getMovedState();

	float lithiumoxide$getProgress();

	float lithiumoxide$getExtendedProgress(float progress);

	BlockState lithiumoxide$getCollisionRelatedBlockState();

	boolean lithiumoxide$isStickyForEntities();

	boolean lithiumoxide$isSourcePiston();

	boolean lithiumoxide$isExtending();

	void lithiumoxide$moveEntityByPiston(Direction noclipDir, Entity entity, double dist, Direction moveDir);

	void lithiumoxide$fixEntityWithinPistonBase(BlockPos pistonPos, Entity entity, Direction moveDir, double delta);
}

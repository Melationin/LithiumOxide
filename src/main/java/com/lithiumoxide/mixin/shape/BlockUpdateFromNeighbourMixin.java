package com.lithiumoxide.mixin.shape;

import com.lithiumoxide.shape.BlockShapeClassifier;
import com.lithiumoxide.shape.ShapeConfig;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(Block.class)
public abstract class BlockUpdateFromNeighbourMixin {
	@WrapMethod(method = "updateFromNeighbourShapes(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;")
	private static BlockState lithiumoxide$wrapUpdateFromNeighbourShapes(
			BlockState currentState,
			LevelAccessor level,
			BlockPos pos,
			Operation<BlockState> original
	) {
		if (ShapeConfig.FAST_SHAPE_UPDATE_ENABLED && !BlockShapeClassifier.needsShapeUpdate(currentState.getBlock())) {
			return currentState;
		}
		return original.call(currentState, level, pos);
	}
}

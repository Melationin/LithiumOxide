package com.lithiumoxide.mixin.shape;

import com.lithiumoxide.shape.FastShapeLevelAccess;
import com.lithiumoxide.shape.ShapeConfig;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseShapeMixin {
	@Shadow
	protected abstract BlockState asState();

	@WrapMethod(method = "updateNeighbourShapes(Lnet/minecraft/world/level/LevelAccessor;Lnet/minecraft/core/BlockPos;II)V")
	private void lithiumoxide$wrapUpdateNeighbourShapes(
			LevelAccessor level,
			BlockPos pos,
			int updateFlags,
			int updateLimit,
			Operation<Void> original
	) {
		if (ShapeConfig.FAST_SHAPE_UPDATE_ENABLED && level instanceof FastShapeLevelAccess fastLevel) {
			fastLevel.lithiumoxide$updateNeighbourShapes(this.asState(), pos, updateFlags, updateLimit);
			return;
		}
		original.call(level, pos, updateFlags, updateLimit);
	}
}

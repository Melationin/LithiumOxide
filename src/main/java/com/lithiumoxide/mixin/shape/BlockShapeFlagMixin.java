package com.lithiumoxide.mixin.shape;

import com.lithiumoxide.shape.BlockShapeFlagAccess;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockBehaviour.class)
public abstract class BlockShapeFlagMixin implements BlockShapeFlagAccess {
	@Unique
	private byte lithiumoxide$shapeUpdateFlag;

	@Override
	public byte lithiumoxide$getShapeUpdateFlag() {
		return this.lithiumoxide$shapeUpdateFlag;
	}

	@Override
	public void lithiumoxide$setShapeUpdateFlag(byte flag) {
		this.lithiumoxide$shapeUpdateFlag = flag;
	}
}

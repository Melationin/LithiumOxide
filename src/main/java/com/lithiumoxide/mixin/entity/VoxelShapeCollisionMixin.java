package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.CollisionBlockerRecorder;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Records which shape produced an absorbing {@code 0.0} clamp while vanilla or Lithium runs the
 * collision sweep. Moved shapes stay inside one cell, so the block position is recoverable from the
 * shape bounds.
 */
@Mixin(VoxelShape.class)
public abstract class VoxelShapeCollisionMixin {
	@Inject(
			method = "collide(Lnet/minecraft/core/Direction$Axis;Lnet/minecraft/world/phys/AABB;D)D",
			at = @At("RETURN")
	)
	private void lithiumoxide$recordBlockClamp(
			Direction.Axis axis,
			AABB box,
			double dist,
			CallbackInfoReturnable<Double> cir
	) {
		if (!CollisionBlockerRecorder.isActive()) {
			return;
		}
		if (Math.abs(cir.getReturnValueD()) >= 1.0E-7) {
			return;
		}
		CollisionBlockerRecorder.record(axis, (VoxelShape) (Object) this);
	}
}
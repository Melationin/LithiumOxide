package com.lithiumoxide.mixin.explosion;

import com.lithiumoxide.explosion.ExplosionCollisionGrid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Invalidates the active explosion collision grid cell in O(1) when a block changes
 * during {@code ServerExplosion.hurtEntities()} (e.g., from {@code Entity.hurtServer}
 * side-effects).
 */
@Mixin(Level.class)
public abstract class LevelSetBlockMixin {
	@Inject(
			method = "setBlock(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;II)Z",
			at = @At("HEAD")
	)
	private void lithiumoxide$onSetBlock(
			BlockPos pos,
			BlockState state,
			int flags,
			int recursionLeft,
			CallbackInfoReturnable<Boolean> cir
	) {
		final ExplosionCollisionGrid grid = ExplosionCollisionGrid.current;
		if (grid != null) {
			grid.onBlockChanged((Level) (Object) this, pos.getX(), pos.getY(), pos.getZ());
		}
	}
}
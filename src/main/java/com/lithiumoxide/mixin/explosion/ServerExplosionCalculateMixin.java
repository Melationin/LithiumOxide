package com.lithiumoxide.mixin.explosion;

import com.lithiumoxide.explosion.ExplosionConfig;
import com.lithiumoxide.explosion.ExplosionRayCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * Replaces explosion block raycasting with a precomputed 1352-ray step table and
 * a 2048-slot direct-mapped resistance cache.
 *
 * <p>Priority 1100 ensures this applies after Lithium's {@code block_raycast.ServerExplosionMixin}
 * (priority 1000) so Lithium's {@code @At("RETURN")} injector does not attach to this HEAD early return.
 */
@Mixin(value = ServerExplosion.class, priority = 1100)
public abstract class ServerExplosionCalculateMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@Shadow
	@Final
	private Vec3 center;

	@Shadow
	@Final
	private float radius;

	@Shadow
	@Final
	private boolean fire;

	@Shadow
	@Final
	private ExplosionDamageCalculator damageCalculator;

	@Inject(method = "calculateExplodedPositions()Ljava/util/List;", at = @At("HEAD"), cancellable = true)
	private void lithiumoxide$calculateExplodedPositions(CallbackInfoReturnable<List<BlockPos>> cir) {
		if (!ExplosionConfig.isEnabled()) {
			return;
		}
		cir.setReturnValue(ExplosionRayCache.calculateExplodedPositions(
				(ServerExplosion) (Object) this,
				this.level,
				this.center,
				this.radius,
				this.fire,
				this.damageCalculator
		));
	}
}

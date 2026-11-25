package com.lithiumoxide.mixin.explosion;

import com.lithiumoxide.explosion.ExplosionCollisionGrid;
import com.lithiumoxide.explosion.ExplosionConfig;
import com.lithiumoxide.explosion.ExplosionGridManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Shares a single L1-resident 2-bit collision grid across all entities in {@code hurtEntities()}
 * and short-circuits / DDA-accelerates {@code getSeenPercent()}.
 *
 * <p>Priority 900 ensures {@code lithiumoxide$getSeenPercent} runs before Lithium's
 * {@code entity_raycast.ServerExplosionMixin} (priority 1000) HEAD injector, avoiding
 * per-entity allocation of {@code BlockHitFactory.EntityExplosion} and per-entity cache invalidation.
 */
@Mixin(value = ServerExplosion.class, priority = 900)
public abstract class ServerExplosionEntitiesMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@Shadow
	@Final
	private Vec3 center;

	@Shadow
	@Final
	private float radius;

	@Unique
	private boolean lithiumoxide$pushedGrid;

	@Inject(method = "hurtEntities()V", at = @At("HEAD"))
	private void lithiumoxide$onHurtEntitiesEnter(CallbackInfo ci) {
		if (!ExplosionConfig.isEnabled() || this.radius < 1.0E-5F) {
			return;
		}
		this.lithiumoxide$pushedGrid = ExplosionGridManager.pushGrid(
				this.level,
				this.center.x,
				this.center.y,
				this.center.z
		);
	}

	@Inject(method = "hurtEntities()V", at = @At("RETURN"))
	private void lithiumoxide$onHurtEntitiesExit(CallbackInfo ci) {
		if (this.lithiumoxide$pushedGrid) {
			this.lithiumoxide$pushedGrid = false;
			ExplosionGridManager.popGrid(this.level);
		}
	}

	@Inject(
			method = "getSeenPercent(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/entity/Entity;)F",
			at = @At("HEAD"),
			cancellable = true
	)
	private static void lithiumoxide$getSeenPercent(Vec3 explosionCenter, Entity entity, CallbackInfoReturnable<Float> cir) {
		if (!ExplosionConfig.isEnabled()) {
			return;
		}
		if (entity.level() instanceof ServerLevel serverLevel) {
			final ExplosionCollisionGrid grid = ExplosionGridManager.getActiveGrid(serverLevel);
			if (grid != null) {
				cir.setReturnValue(grid.getSeenPercent(serverLevel, explosionCenter, entity));
			}
		}
	}
}

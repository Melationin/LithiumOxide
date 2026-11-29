package com.lithiumoxide.mixin.explosion;

import com.lithiumoxide.explosion.ExplosionCollisionGrid;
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
 * Shares a single L1-resident 2-bit collision grid across all entities of one
 * {@code hurtEntities()} call and short-circuits {@code getSeenPercent()}.
 *
 * <p>The grid is created in {@code hurtEntities()} and published on
 * {@link ExplosionCollisionGrid#current}; the static {@code getSeenPercent} reads it back.
 * The previous occupant is saved per explosion so a nested explosion (end crystal, TNT chain)
 * restores the outer grid on return. Main thread only, no synchronization.
 *
 * <p>Priority 900 ensures {@code lithiumoxide$getSeenPercent} runs before Lithium's
 * {@code entity_raycast.ServerExplosionMixin} (priority 1000) HEAD injector, avoiding
 * per-entity allocation of {@code BlockHitFactory.EntityExplosion} and per-entity cache
 * invalidation.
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
	private ExplosionCollisionGrid lithiumoxide$grid;

	@Unique
	private ExplosionCollisionGrid lithiumoxide$previousGrid;

	@Inject(method = "hurtEntities()V", at = @At("HEAD"))
	private void lithiumoxide$onHurtEntitiesEnter(CallbackInfo ci) {
		if (this.radius < 1.0E-5F) {
			return;
		}
		this.lithiumoxide$previousGrid = ExplosionCollisionGrid.current;
		final ExplosionCollisionGrid grid = new ExplosionCollisionGrid();
		grid.bind(this.level, this.center.x, this.center.y, this.center.z);
		this.lithiumoxide$grid = grid;
		ExplosionCollisionGrid.current = grid;
	}

	@Inject(method = "hurtEntities()V", at = @At("RETURN"))
	private void lithiumoxide$onHurtEntitiesExit(CallbackInfo ci) {
		final ExplosionCollisionGrid grid = this.lithiumoxide$grid;
		if (grid == null) {
			return;
		}
		ExplosionCollisionGrid.current = this.lithiumoxide$previousGrid;
		grid.unbind();
		this.lithiumoxide$grid = null;
		this.lithiumoxide$previousGrid = null;
	}

	@Inject(
			method = "getSeenPercent(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/entity/Entity;)F",
			at = @At("HEAD"),
			cancellable = true
	)
	private static void lithiumoxide$getSeenPercent(Vec3 explosionCenter, Entity entity, CallbackInfoReturnable<Float> cir) {
		if (!(entity.level() instanceof ServerLevel serverLevel)) {
			return;
		}
		final ExplosionCollisionGrid grid = ExplosionCollisionGrid.current;
		if (grid != null && grid.isBoundTo(serverLevel)) {
			cir.setReturnValue(grid.getSeenPercent(serverLevel, explosionCenter, entity));
		}
	}
}
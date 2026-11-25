package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.LivingEntityVisibilityAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(TargetingConditions.class)
public abstract class TargetingConditionsMixin {
	private static final double MIN_VISIBILITY_DISTANCE_SQ = 4.0;

	@Shadow
	@Final
	private boolean isCombat;

	@Shadow
	private double range;

	@Shadow
	private boolean checkLineOfSight;

	@Shadow
	private boolean testInvisible;

	@Shadow
	private TargetingConditions.Selector selector;

	@WrapMethod(method = "test")
	private boolean lithiumoxide$fastTest(
			ServerLevel level,
			LivingEntity attacker,
			LivingEntity target,
			Operation<Boolean> original
	) {
		if (!AiConfig.isFastTargetingConditionsEnabled()) {
			return original.call(level, attacker, target);
		}
		if (attacker == target) {
			return false;
		}
		if (!target.canBeSeenByAnyone()) {
			return false;
		}
		if (this.selector != null && !this.selector.test(target, level)) {
			return false;
		}
		if (attacker == null) {
			return !this.isCombat || (target.canBeSeenAsEnemy() && level.getDifficulty() != Difficulty.PEACEFUL);
		}
		if (this.isCombat && (!attacker.canAttack(target) || attacker.isAlliedTo(target))) {
			return false;
		}
		if (this.range > 0.0) {
			final double distSq = attacker.distanceToSqr(target.getX(), target.getY(), target.getZ());
			if (!this.testInvisible) {
				final double effectiveRange = Math.max(this.range, 2.0);
				if (distSq > effectiveRange * effectiveRange) {
					return false;
				}
			} else if (distSq > MIN_VISIBILITY_DISTANCE_SQ) {
				final double maxRange = Math.max(this.range, 2.0);
				if (distSq > maxRange * maxRange
						&& !((LivingEntityVisibilityAccess) target).lithiumoxide$mayHaveMobVisibility()) {
					return false;
				}
				final double visibility = target.getVisibilityPercent(level, attacker);
				final double effectiveRange = Math.max(this.range * visibility, 2.0);
				if (distSq > effectiveRange * effectiveRange) {
					return false;
				}
			}
		}
		return !this.checkLineOfSight || !(attacker instanceof Mob mob) || mob.getSensing().hasLineOfSight(target);
	}
}

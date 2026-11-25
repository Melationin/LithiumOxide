package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.config.LithiumOxideConfig;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.WakeUp;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.schedule.Activity;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(WakeUp.class)
public abstract class WakeUpMixin {
	@WrapMethod(method = "create()Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;")
	private static BehaviorControl<LivingEntity> lithiumoxide$wrapCreate(
			Operation<BehaviorControl<LivingEntity>> original
	) {
		final BehaviorControl<LivingEntity> fallback = LithiumOxideConfig.DEBUG_MODE ? original.call() : null;
		return BehaviorBuilder.create(instance -> instance.point((level, body, timestamp) -> {
			if (!AiConfig.isFastBrainSchedulerEnabled() && fallback != null) {
				final boolean started = fallback.tryStart(level, body, timestamp);
				if (started) {
					fallback.doStop(level, body, timestamp);
				}
				return started;
			}
			if (!body.isSleeping() || body.getBrain().isActive(Activity.REST)) {
				return false;
			}
			body.stopSleeping();
			return true;
		}));
	}
}

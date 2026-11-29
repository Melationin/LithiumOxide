package com.lithiumoxide.ai;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;

/**
 * Fast-path tick/stop access on {@link net.minecraft.world.entity.ai.behavior.GateBehavior}
 * (avoids {@code CallbackInfo} allocation when invoked from {@code BrainSchedulerMixin} or nested gates).
 */
public interface GateBehaviorFastAccess<E extends LivingEntity> {
	void lithiumoxide$tickOrStopFast(ServerLevel level, E body, long timestamp);

	void lithiumoxide$doStopFast(ServerLevel level, E body, long timestamp);
}

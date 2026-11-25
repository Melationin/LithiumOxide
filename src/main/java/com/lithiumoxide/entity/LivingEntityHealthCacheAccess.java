package com.lithiumoxide.entity;

/**
 * Direct primitive cache accessor for {@code LivingEntity.DATA_HEALTH_ID}.
 */
public interface LivingEntityHealthCacheAccess {
	void lithiumoxide$setCachedHealth(float health);

	void lithiumoxide$setCachedSleeping(boolean sleeping);
}

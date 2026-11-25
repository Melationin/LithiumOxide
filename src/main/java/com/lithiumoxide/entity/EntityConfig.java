package com.lithiumoxide.entity;

import com.lithiumoxide.config.LithiumOxideConfig;

/**
 * Configuration helpers for LithiumOxide general entity optimizations.
 */
public final class EntityConfig {
	public static final boolean DIRECT_SECTION_ITERATION_ENABLED = LithiumOxideConfig.DIRECT_SECTION_ITERATION_ENABLED;
	public static final boolean FAST_LINE_OF_SIGHT_ENABLED = LithiumOxideConfig.FAST_LINE_OF_SIGHT_ENABLED;
	public static final boolean SYNCHED_DATA_CACHE_ENABLED = LithiumOxideConfig.SYNCHED_DATA_CACHE_ENABLED;
	public static final boolean VEHICLE_PUSH_SOA_ENABLED = LithiumOxideConfig.VEHICLE_PUSH_SOA_ENABLED;

	private EntityConfig() {
	}

	public static boolean isDirectSectionIterationEnabled() {
		return LithiumOxideConfig.isDirectSectionIterationEnabled();
	}

	public static boolean isFastLineOfSightEnabled() {
		return LithiumOxideConfig.isFastLineOfSightEnabled();
	}

	public static boolean isSynchedDataCacheEnabled() {
		return LithiumOxideConfig.isSynchedDataCacheEnabled();
	}

	public static boolean isVehiclePushSoaEnabled() {
		return LithiumOxideConfig.isVehiclePushSoaEnabled();
	}
}

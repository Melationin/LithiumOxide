package com.lithiumoxide.ai;

import com.lithiumoxide.config.LithiumOxideConfig;

/**
 * Configuration helpers for LithiumOxide AI optimizations.
 */
public final class AiConfig {
	public static final boolean POI_COMPETITOR_INDEX_ENABLED = LithiumOxideConfig.POI_COMPETITOR_INDEX_ENABLED;
	public static final boolean LAZY_NEAREST_ENTITIES_ENABLED = LithiumOxideConfig.LAZY_NEAREST_ENTITIES_ENABLED;
	public static final boolean SET_LOOK_AND_INTERACT_ENABLED = LithiumOxideConfig.SET_LOOK_AND_INTERACT_ENABLED;
	public static final boolean PLAYER_SPATIAL_LOOKUP_ENABLED = LithiumOxideConfig.PLAYER_SPATIAL_LOOKUP_ENABLED;
	public static final boolean FAST_TARGETING_CONDITIONS_ENABLED = LithiumOxideConfig.FAST_TARGETING_CONDITIONS_ENABLED;
	public static final boolean FAST_PIGLIN_SENSOR_ENABLED = LithiumOxideConfig.FAST_PIGLIN_SENSOR_ENABLED;
	public static final boolean POI_BITMASK_INDEX_ENABLED = LithiumOxideConfig.POI_BITMASK_INDEX_ENABLED;
	public static final boolean FAST_BRAIN_SCHEDULER_ENABLED = LithiumOxideConfig.FAST_BRAIN_SCHEDULER_ENABLED;
	public static final boolean FAST_VILLAGER_SENSORS_ENABLED = LithiumOxideConfig.FAST_VILLAGER_SENSORS_ENABLED;
	public static final boolean SOA_NEAREST_ENTITY_SCAN_ENABLED = LithiumOxideConfig.SOA_NEAREST_ENTITY_SCAN_ENABLED;

	private AiConfig() {
	}

	public static boolean isPoiCompetitorIndexEnabled() {
		return LithiumOxideConfig.isPoiCompetitorIndexEnabled();
	}

	public static boolean isLazyNearestEntitiesEnabled() {
		return LithiumOxideConfig.isLazyNearestEntitiesEnabled();
	}

	public static boolean isSetLookAndInteractEnabled() {
		return LithiumOxideConfig.isSetLookAndInteractEnabled();
	}

	public static boolean isPlayerSpatialLookupEnabled() {
		return LithiumOxideConfig.isPlayerSpatialLookupEnabled();
	}

	public static boolean isFastTargetingConditionsEnabled() {
		return LithiumOxideConfig.isFastTargetingConditionsEnabled();
	}

	public static boolean isFastPiglinSensorEnabled() {
		return LithiumOxideConfig.isFastPiglinSensorEnabled();
	}

	public static boolean isPoiBitmaskIndexEnabled() {
		return LithiumOxideConfig.isPoiBitmaskIndexEnabled();
	}

	public static boolean isFastBrainSchedulerEnabled() {
		return LithiumOxideConfig.isFastBrainSchedulerEnabled();
	}

	public static boolean isFastVillagerSensorsEnabled() {
		return LithiumOxideConfig.isFastVillagerSensorsEnabled();
	}

	public static boolean isSoaNearestEntityScanEnabled() {
		return LithiumOxideConfig.isSoaNearestEntityScanEnabled();
	}
}

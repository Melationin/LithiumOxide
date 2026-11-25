package com.lithiumoxide.push;

import com.lithiumoxide.config.LithiumOxideConfig;

public final class PushConfig {
	public static final boolean DISABLE_ENTITY_PUSH = !LithiumOxideConfig.ENTITY_PUSH_ENABLED;
	public static final boolean FAST_PUSH_SINGLE_DIV = LithiumOxideConfig.ENTITY_PUSH_SINGLE_DIV_ENABLED;

	public static final double PUSH_DISTANCE_THRESHOLD = (double) 0.01F;
	public static final double PUSH_STRENGTH = (double) 0.05F;

	private PushConfig() {
	}

	public static boolean isEntityPushEnabled() {
		return LithiumOxideConfig.isEntityPushEnabled();
	}

	public static boolean isSingleDivEnabled() {
		return LithiumOxideConfig.isEntityPushSingleDivEnabled();
	}
}

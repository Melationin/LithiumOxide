package com.lithiumoxide.explosion;

import com.lithiumoxide.config.LithiumOxideConfig;

/**
 * Runtime configuration toggles for LithiumOxide explosion optimizations.
 */
public final class ExplosionConfig {
	public static final boolean DISABLED = !LithiumOxideConfig.EXPLOSION_ENABLED;
	public static final boolean ENABLED = LithiumOxideConfig.EXPLOSION_ENABLED;

	private ExplosionConfig() {
	}

	public static boolean isEnabled() {
		return LithiumOxideConfig.isExplosionEnabled();
	}
}

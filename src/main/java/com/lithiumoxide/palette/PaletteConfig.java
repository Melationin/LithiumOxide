package com.lithiumoxide.palette;

import com.lithiumoxide.config.LithiumOxideConfig;

/**
 * Runtime configuration toggles for LithiumOxide power-of-two palette optimizations.
 */
public final class PaletteConfig {
	public static final boolean DISABLED = !LithiumOxideConfig.POW2_PALETTE_ENABLED;
	public static final boolean ENABLED = LithiumOxideConfig.POW2_PALETTE_ENABLED;

	private PaletteConfig() {
	}

	public static boolean isEnabled() {
		return LithiumOxideConfig.isPow2PaletteEnabled();
	}
}

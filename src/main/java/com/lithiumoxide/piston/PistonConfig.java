package com.lithiumoxide.piston;

import com.lithiumoxide.config.LithiumOxideConfig;

/**
 * Runtime and load-time configuration helpers for LithiumOxide piston optimizations.
 */
public final class PistonConfig {
	public static final boolean PISTON_ALLOC_INLINE_ENABLED = LithiumOxideConfig.PISTON_ALLOC_INLINE_ENABLED;
	public static final boolean PISTON_ENTITY_ALLOC_ENABLED = LithiumOxideConfig.PISTON_ENTITY_ALLOC_ENABLED;

	private PistonConfig() {
	}

	public static boolean isPistonAllocInlineEnabled() {
		return LithiumOxideConfig.isPistonAllocInlineEnabled();
	}

	public static boolean isPistonEntityAllocEnabled() {
		return LithiumOxideConfig.isPistonEntityAllocEnabled();
	}
}

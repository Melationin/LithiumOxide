package com.lithiumoxide.shape;

import com.lithiumoxide.config.LithiumOxideConfig;

/**
 * Compile-time / Mixin-load-time configuration for zero-{@code BlockPos} shape updates.
 * Intentionally static (non-hot-togglable) so disabled paths constant-fold out cleanly in C2.
 */
public final class ShapeConfig {
	public static final boolean FAST_SHAPE_UPDATE_ENABLED = LithiumOxideConfig.FAST_SHAPE_UPDATE_ENABLED;

	private ShapeConfig() {
	}
}

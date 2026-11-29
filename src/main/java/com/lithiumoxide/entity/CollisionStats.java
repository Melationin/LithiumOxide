package com.lithiumoxide.entity;

import com.lithiumoxide.LithiumOxideMod;
import com.lithiumoxide.config.LithiumOxideConfig;

/** Counters for the collision fast path, only active with {@code -Dlithiumoxide.debugStats=true}. */
public final class CollisionStats {
	private static final boolean ENABLED = LithiumOxideConfig.DEBUG_STATS_ENABLED;

	private static long proven;
	private static long delegated;

	private CollisionStats() {
	}

	public static void proven() {
		if (ENABLED) {
			proven++;
		}
	}

	public static void delegated() {
		if (ENABLED) {
			delegated++;
		}
	}

	public static void log() {
		if (!ENABLED) {
			return;
		}
		final long total = proven + delegated;
		final double rate = total == 0 ? 0.0 : (100.0 * proven / total);
		LithiumOxideMod.LOGGER.info(
				"[LithiumOxide] collision fast-path: proven={}, delegated={}, total={}, hitRate={}%",
				proven, delegated, total, String.format("%.2f", rate));
	}
}
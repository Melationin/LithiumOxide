package com.lithiumoxide.blockentity;

import com.lithiumoxide.config.LithiumOxideConfig;

/**
 * Runtime configuration toggles for LithiumOxide block entity ticker compaction.
 */
public final class BlockEntityConfig {
	public static final boolean DISABLED = !LithiumOxideConfig.BLOCK_ENTITY_COMPACTION_ENABLED;
	public static final boolean ENABLED = LithiumOxideConfig.BLOCK_ENTITY_COMPACTION_ENABLED;

	private BlockEntityConfig() {
	}

	public static boolean isEnabled() {
		return LithiumOxideConfig.isBlockEntityCompactionEnabled();
	}
}

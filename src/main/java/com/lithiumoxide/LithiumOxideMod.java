package com.lithiumoxide;

import com.lithiumoxide.config.LithiumOxideConfig;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class LithiumOxideMod implements ModInitializer {
	public static final String MOD_ID = "lithiumoxide";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	public static final boolean DEBUG_STATS = LithiumOxideConfig.DEBUG_STATS_ENABLED;

	@Override
	public void onInitialize() {
		LithiumOxideConfig.init();
		LOGGER.info(
				"LithiumOxide initialized (debug={}, debugStats={})",
				LithiumOxideConfig.DEBUG_MODE,
				LithiumOxideConfig.DEBUG_STATS_ENABLED
		);
	}
}

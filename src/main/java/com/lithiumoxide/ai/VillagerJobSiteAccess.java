package com.lithiumoxide.ai;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Accessor interface implemented by {@link net.minecraft.world.entity.npc.villager.Villager}
 * via Mixin to track its currently indexed {@code JOB_SITE} entry and tracking state.
 */
public interface VillagerJobSiteAccess {
	GlobalPos lithiumoxide$getIndexedJobSite();

	ServerLevel lithiumoxide$getIndexedJobSiteLevel();

	void lithiumoxide$setIndexedJobSite(GlobalPos pos, ServerLevel level);

	boolean lithiumoxide$isJobSiteTrackingActive();

	void lithiumoxide$setJobSiteTrackingActive(boolean active);
}

package com.lithiumoxide.ai;

import net.minecraft.core.GlobalPos;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Accessor interface implemented by {@link net.minecraft.world.entity.ai.Brain}
 * via Mixin to associate a villager owner and read its {@code JOB_SITE} slot directly.
 */
public interface BrainOwnerAccess {
	void lithiumoxide$setOwnerVillager(Villager villager);

	GlobalPos lithiumoxide$getJobSiteMemory();
}

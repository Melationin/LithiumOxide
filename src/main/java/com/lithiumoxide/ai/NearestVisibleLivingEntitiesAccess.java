package com.lithiumoxide.ai;

import net.minecraft.world.entity.LivingEntity;

public interface NearestVisibleLivingEntitiesAccess {
	boolean lithiumoxide$testLineOfSight(LivingEntity target);

	boolean lithiumoxide$testLineOfSightReadOnly(LivingEntity target);

	boolean lithiumoxide$isEmpty();

	boolean lithiumoxide$hasSensorSummary();

	boolean lithiumoxide$hasBabyVillager();

	boolean lithiumoxide$hasVillagerHostile();
}

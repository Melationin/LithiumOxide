package com.lithiumoxide.ai;

import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * Synchronization helpers keeping {@link JobSiteClaimIndex} exact across brain memory updates,
 * tracking start/end, brain refreshes, and self-healing lookups.
 */
public final class JobSiteIndexHelper {
	private JobSiteIndexHelper() {
	}

	public static void syncVillagerJobSite(Villager villager, GlobalPos newPos) {
		final VillagerJobSiteAccess access = (VillagerJobSiteAccess) villager;
		if (!access.lithiumoxide$isJobSiteTrackingActive() || villager.isRemoved()
				|| !(villager.level() instanceof ServerLevel level)) {
			clearVillagerJobSite(villager);
			return;
		}
		syncVillagerJobSite(level, villager, access, newPos);
	}

	public static void syncVillagerJobSite(ServerLevel level, Villager villager, GlobalPos newPos) {
		final VillagerJobSiteAccess access = (VillagerJobSiteAccess) villager;
		if (!access.lithiumoxide$isJobSiteTrackingActive() || villager.isRemoved()) {
			clearVillagerJobSite(villager);
			return;
		}
		syncVillagerJobSite(level, villager, access, newPos);
	}

	private static void syncVillagerJobSite(
			ServerLevel level,
			Villager villager,
			VillagerJobSiteAccess access,
			GlobalPos newPos
	) {
		final GlobalPos oldPos = access.lithiumoxide$getIndexedJobSite();
		final ServerLevel oldLevel = access.lithiumoxide$getIndexedJobSiteLevel();
		if (oldLevel == level && (oldPos == newPos || (oldPos != null && oldPos.equals(newPos)))) {
			return;
		}
		if (oldPos != null && oldLevel != null) {
			((ServerLevelJobSiteAccess) oldLevel).lithiumoxide$getJobSiteClaimIndex().remove(oldPos, villager);
		}
		if (newPos != null) {
			((ServerLevelJobSiteAccess) level).lithiumoxide$getJobSiteClaimIndex().add(newPos, villager);
			access.lithiumoxide$setIndexedJobSite(newPos, level);
		} else {
			access.lithiumoxide$setIndexedJobSite(null, null);
		}
	}

	public static void clearVillagerJobSite(Villager villager) {
		final VillagerJobSiteAccess access = (VillagerJobSiteAccess) villager;
		final GlobalPos oldPos = access.lithiumoxide$getIndexedJobSite();
		final ServerLevel oldLevel = access.lithiumoxide$getIndexedJobSiteLevel();
		if (oldPos != null) {
			if (oldLevel != null) {
				((ServerLevelJobSiteAccess) oldLevel).lithiumoxide$getJobSiteClaimIndex().remove(oldPos, villager);
			}
			access.lithiumoxide$setIndexedJobSite(null, null);
		}
	}
}

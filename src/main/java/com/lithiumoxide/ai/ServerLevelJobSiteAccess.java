package com.lithiumoxide.ai;

/**
 * Accessor interface implemented by {@link net.minecraft.server.level.ServerLevel}
 * via Mixin to expose its per-level {@link JobSiteClaimIndex}.
 */
public interface ServerLevelJobSiteAccess {
	JobSiteClaimIndex lithiumoxide$getJobSiteClaimIndex();
}

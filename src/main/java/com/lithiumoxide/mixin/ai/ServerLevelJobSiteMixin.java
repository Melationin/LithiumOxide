package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.JobSiteClaimIndex;
import com.lithiumoxide.ai.ServerLevelJobSiteAccess;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class ServerLevelJobSiteMixin implements ServerLevelJobSiteAccess {
	@Unique
	private JobSiteClaimIndex lithiumoxide$jobSiteClaimIndex;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void lithiumoxide$onInitJobSiteIndex(CallbackInfo ci) {
		this.lithiumoxide$jobSiteClaimIndex = new JobSiteClaimIndex(((ServerLevel) (Object) this).dimension());
	}

	@Override
	public JobSiteClaimIndex lithiumoxide$getJobSiteClaimIndex() {
		return this.lithiumoxide$jobSiteClaimIndex;
	}

	@Inject(method = "close()V", at = @At("HEAD"))
	private void lithiumoxide$onCloseJobSiteIndex(CallbackInfo ci) {
		if (this.lithiumoxide$jobSiteClaimIndex != null) {
			this.lithiumoxide$jobSiteClaimIndex.clear();
		}
	}
}

package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.BrainOwnerAccess;
import com.lithiumoxide.ai.JobSiteIndexHelper;
import com.lithiumoxide.ai.VillagerJobSiteAccess;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Villager.class)
public abstract class VillagerJobSiteMixin implements VillagerJobSiteAccess {
	@Unique
	private GlobalPos lithiumoxide$indexedJobSite;
	@Unique
	private ServerLevel lithiumoxide$indexedJobSiteLevel;
	@Unique
	private boolean lithiumoxide$jobSiteTrackingActive;

	@Override
	public GlobalPos lithiumoxide$getIndexedJobSite() {
		return this.lithiumoxide$indexedJobSite;
	}

	@Override
	public ServerLevel lithiumoxide$getIndexedJobSiteLevel() {
		return this.lithiumoxide$indexedJobSiteLevel;
	}

	@Override
	public void lithiumoxide$setIndexedJobSite(GlobalPos pos, ServerLevel level) {
		this.lithiumoxide$indexedJobSite = pos;
		this.lithiumoxide$indexedJobSiteLevel = level;
	}

	@Override
	public boolean lithiumoxide$isJobSiteTrackingActive() {
		return this.lithiumoxide$jobSiteTrackingActive;
	}

	@Override
	public void lithiumoxide$setJobSiteTrackingActive(boolean active) {
		this.lithiumoxide$jobSiteTrackingActive = active;
	}

	@Inject(
			method = "makeBrain(Lnet/minecraft/world/entity/ai/Brain$Packed;)Lnet/minecraft/world/entity/ai/Brain;",
			at = @At("RETURN")
	)
	private void lithiumoxide$onMakeBrain(Brain.Packed packed, CallbackInfoReturnable<Brain<Villager>> cir) {
		final Brain<Villager> brain = cir.getReturnValue();
		if (brain != null) {
			((BrainOwnerAccess) brain).lithiumoxide$setOwnerVillager((Villager) (Object) this);
		}
	}

	@Inject(method = "refreshBrain(Lnet/minecraft/server/level/ServerLevel;)V", at = @At("HEAD"))
	private void lithiumoxide$onBeforeRefreshBrain(ServerLevel level, CallbackInfo ci) {
		final Brain<Villager> oldBrain = ((Villager) (Object) this).getBrain();
		if (oldBrain != null) {
			((BrainOwnerAccess) oldBrain).lithiumoxide$setOwnerVillager(null);
		}
	}

	@Inject(method = "refreshBrain(Lnet/minecraft/server/level/ServerLevel;)V", at = @At("RETURN"))
	private void lithiumoxide$onAfterRefreshBrain(ServerLevel level, CallbackInfo ci) {
		final Villager self = (Villager) (Object) this;
		final Brain<Villager> newBrain = self.getBrain();
		if (newBrain != null) {
			((BrainOwnerAccess) newBrain).lithiumoxide$setOwnerVillager(self);
			JobSiteIndexHelper.syncVillagerJobSite(level, self, ((BrainOwnerAccess) newBrain).lithiumoxide$getJobSiteMemory());
		}
	}
}

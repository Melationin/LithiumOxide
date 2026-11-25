package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.BrainOwnerAccess;
import com.lithiumoxide.ai.JobSiteIndexHelper;
import com.lithiumoxide.ai.VillagerJobSiteAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "net.minecraft.server.level.ServerLevel$EntityCallbacks")
public abstract class ServerLevelEntityCallbacksJobSiteMixin {
	@Inject(method = "onTrackingStart(Lnet/minecraft/world/entity/Entity;)V", at = @At("RETURN"))
	private void lithiumoxide$onTrackingStartJobSite(Entity entity, CallbackInfo ci) {
		if (entity instanceof Villager villager) {
			((VillagerJobSiteAccess) villager).lithiumoxide$setJobSiteTrackingActive(true);
			final Brain<?> brain = villager.getBrain();
			((BrainOwnerAccess) brain).lithiumoxide$setOwnerVillager(villager);
			if (villager.level() instanceof ServerLevel level) {
				JobSiteIndexHelper.syncVillagerJobSite(
						level,
						villager,
						((BrainOwnerAccess) brain).lithiumoxide$getJobSiteMemory()
				);
			}
		}
	}

	@Inject(method = "onTrackingEnd(Lnet/minecraft/world/entity/Entity;)V", at = @At("HEAD"))
	private void lithiumoxide$onTrackingEndJobSite(Entity entity, CallbackInfo ci) {
		if (entity instanceof Villager villager) {
			((VillagerJobSiteAccess) villager).lithiumoxide$setJobSiteTrackingActive(false);
			JobSiteIndexHelper.clearVillagerJobSite(villager);
		}
	}
}

package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.BrainOwnerAccess;
import com.lithiumoxide.ai.JobSiteClaimIndex;
import com.lithiumoxide.ai.JobSiteIndexHelper;
import com.lithiumoxide.ai.ServerLevelJobSiteAccess;
import com.lithiumoxide.ai.VillagerJobSiteAccess;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.PoiCompetitorScan;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

@Mixin(PoiCompetitorScan.class)
public abstract class PoiCompetitorScanMixin {
	@Shadow
	private static Villager selectWinner(Villager first, Villager second) {
		throw new AssertionError();
	}

	@Shadow
	private static boolean competesForSameJobsite(GlobalPos pos, Holder<PoiType> poiType, Villager villager) {
		throw new AssertionError();
	}

	@Inject(
			method = "create()Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;",
			at = @At("HEAD"),
			cancellable = true
	)
	private static void lithiumoxide$createFast(CallbackInfoReturnable<BehaviorControl<Villager>> cir) {
		cir.setReturnValue(lithiumoxide$buildFastBehavior());
	}

	@Unique
	private static BehaviorControl<Villager> lithiumoxide$buildFastBehavior() {
		return BehaviorBuilder.create(instance ->
				instance.group(
						instance.present(MemoryModuleType.JOB_SITE),
						instance.present(MemoryModuleType.NEAREST_LIVING_ENTITIES)
				).apply(instance, (jobSite, nearestEntities) -> (level, body, timestamp) -> {
					final GlobalPos pos = instance.get(jobSite);
					if (!AiConfig.isPoiCompetitorIndexEnabled()) {
						return lithiumoxide$runVanillaFallback(level, body, pos, instance.get(nearestEntities));
					}

					// Self-healing sync if villager was loaded/toggled without an up-to-date index entry
					final VillagerJobSiteAccess bodyAccess = (VillagerJobSiteAccess) body;
					final GlobalPos indexedPos = bodyAccess.lithiumoxide$getIndexedJobSite();
					final ServerLevel indexedLevel = bodyAccess.lithiumoxide$getIndexedJobSiteLevel();
					if (indexedLevel != level || (indexedPos != pos && !pos.equals(indexedPos))) {
						if (!bodyAccess.lithiumoxide$isJobSiteTrackingActive()) {
							bodyAccess.lithiumoxide$setJobSiteTrackingActive(true);
							((BrainOwnerAccess) body.getBrain()).lithiumoxide$setOwnerVillager(body);
						}
						JobSiteIndexHelper.syncVillagerJobSite(level, body, pos);
					}

					final JobSiteClaimIndex index = ((ServerLevelJobSiteAccess) level).lithiumoxide$getJobSiteClaimIndex();
					final Object entry = index.get(pos);
					if (entry == null || entry == body) {
						return true;
					}

					final Optional<Holder<PoiType>> poiTypeOpt = level.getPoiManager().getType(pos.pos());
					if (poiTypeOpt.isEmpty()) {
						return true;
					}
					final Holder<PoiType> poiType = poiTypeOpt.get();
					final List<LivingEntity> nearby = instance.get(nearestEntities);

					if (entry instanceof Villager singleOther) {
						if (singleOther != body && singleOther.isAlive()
								&& competesForSameJobsite(pos, poiType, singleOther)
								&& lithiumoxide$containsIdentity(nearby, singleOther)) {
							selectWinner(body, singleOther);
						}
						return true;
					}

					@SuppressWarnings("unchecked")
					final ArrayList<Villager> claimants = (ArrayList<Villager>) entry;
					Villager firstValid = null;
					ArrayList<Villager> validComps = null;
					for (int i = 0, n = claimants.size(); i < n; i++) {
						final Villager candidate = claimants.get(i);
						if (candidate != body && candidate.isAlive() && competesForSameJobsite(pos, poiType, candidate)) {
							if (firstValid == null) {
								firstValid = candidate;
							} else {
								if (validComps == null) {
									validComps = new ArrayList<>(4);
									validComps.add(firstValid);
								}
								validComps.add(candidate);
							}
						}
					}

					if (firstValid == null) {
						return true;
					}
					if (validComps == null) {
						if (lithiumoxide$containsIdentity(nearby, firstValid)) {
							selectWinner(body, firstValid);
						}
						return true;
					}

					// Preserve exact vanilla encounter order from NEAREST_LIVING_ENTITIES for tie-breaking
					Villager winner = body;
					int remaining = validComps.size();
					for (int i = 0, len = nearby.size(); i < len && remaining > 0; i++) {
						final LivingEntity entity = nearby.get(i);
						if (entity instanceof Villager v) {
							for (int j = 0; j < validComps.size(); j++) {
								if (validComps.get(j) == v) {
									validComps.set(j, null);
									remaining--;
									winner = selectWinner(winner, v);
									break;
								}
							}
						}
					}
					return true;
				})
		);
	}

	@Unique
	private static boolean lithiumoxide$containsIdentity(List<LivingEntity> list, Villager target) {
		for (int i = 0, len = list.size(); i < len; i++) {
			if (list.get(i) == target) {
				return true;
			}
		}
		return false;
	}

	@Unique
	private static boolean lithiumoxide$runVanillaFallback(
			ServerLevel level,
			Villager body,
			GlobalPos pos,
			List<LivingEntity> nearby
	) {
		final Optional<Holder<PoiType>> poiTypeOpt = level.getPoiManager().getType(pos.pos());
		if (poiTypeOpt.isPresent()) {
			final Holder<PoiType> poiType = poiTypeOpt.get();
			Villager winner = body;
			for (int i = 0, len = nearby.size(); i < len; i++) {
				final LivingEntity entity = nearby.get(i);
				if (entity instanceof Villager other && other != body && other.isAlive()
						&& competesForSameJobsite(pos, poiType, other)) {
					winner = selectWinner(winner, other);
				}
			}
		}
		return true;
	}
}

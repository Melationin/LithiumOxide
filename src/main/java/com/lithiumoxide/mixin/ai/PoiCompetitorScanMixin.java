package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PoiRecordAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.datafixers.kinds.IdF;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.behavior.PoiCompetitorScan;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.behavior.declarative.MemoryAccessor;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import org.spongepowered.asm.mixin.Mixin;

import java.util.UUID;

@Mixin(PoiCompetitorScan.class)
public abstract class PoiCompetitorScanMixin {
	@WrapMethod(method = "lambda$create$2")
	private static boolean lithiumoxide$scan(
			BehaviorBuilder.Instance<Villager> instance, MemoryAccessor<IdF.Mu, GlobalPos> jobSite,
			MemoryAccessor<?, ?> nearby, ServerLevel level, Villager body, long time, Operation<Boolean> original
	) {
		GlobalPos pos = instance.get(jobSite);
		PoiRecordAccess site = PoiRecordAccess.find(level, pos);
		UUID owner = site == null ? null : site.lithiumoxide$getClaimant();
		if (body.getUUID().equals(owner)) return true;

		boolean result = original.call(instance, jobSite, nearby, level, body, time);
		if (site != null && body.getBrain().isMemoryValue(MemoryModuleType.JOB_SITE, pos)) {
			// Both can keep the site when out of sensor range. Let either scan again.
			boolean contested = owner != null && level.getEntity(owner) instanceof Villager other
					&& other.isAlive() && other.getBrain().isMemoryValue(MemoryModuleType.JOB_SITE, pos);
			site.lithiumoxide$setClaimant(contested ? null : body.getUUID());
		}
		return result;
	}
}

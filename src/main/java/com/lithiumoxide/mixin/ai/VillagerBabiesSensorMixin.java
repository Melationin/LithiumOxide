package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.NearestVisibleLivingEntitiesAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.sensing.VillagerBabiesSensor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Optional;

@Mixin(VillagerBabiesSensor.class)
public abstract class VillagerBabiesSensorMixin {
	@Inject(
			method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastDoTick(ServerLevel level, LivingEntity body, CallbackInfo ci) {
		if (!AiConfig.isFastVillagerSensorsEnabled()) {
			return;
		}
		final Optional<NearestVisibleLivingEntities> opt =
				body.getBrain().getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES);
		if (opt.isEmpty()) {
			body.getBrain().setMemory(MemoryModuleType.VISIBLE_VILLAGER_BABIES, List.of());
			ci.cancel();
			return;
		}
		final NearestVisibleLivingEntitiesAccess access = (NearestVisibleLivingEntitiesAccess) opt.get();
		if (access.lithiumoxide$isEmpty()
				|| (access.lithiumoxide$hasSensorSummary() && !access.lithiumoxide$hasBabyVillager())) {
			body.getBrain().setMemory(MemoryModuleType.VISIBLE_VILLAGER_BABIES, List.of());
			ci.cancel();
		}
	}
}

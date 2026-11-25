package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.LazySortedLivingEntityList;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.sensing.GolemSensor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.Optional;

@Mixin(GolemSensor.class)
public abstract class GolemSensorMixin {
	@Inject(method = "checkForNearbyGolem(Lnet/minecraft/world/entity/LivingEntity;)V", at = @At("HEAD"), cancellable = true)
	private static void lithiumoxide$fastCheckForNearbyGolem(LivingEntity body, CallbackInfo ci) {
		if (!AiConfig.isFastVillagerSensorsEnabled()) {
			return;
		}
		final Optional<List<LivingEntity>> optional = body.getBrain().getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES);
		if (optional.isEmpty()) {
			ci.cancel();
			return;
		}
		final List<LivingEntity> list = optional.get();
		if (list.isEmpty()) {
			ci.cancel();
			return;
		}
		if (list instanceof LazySortedLivingEntityList lazy) {
			if (lazy.hasSensorSummary() && !lazy.hasIronGolem()) {
				ci.cancel();
				return;
			}
			final List<LivingEntity> raw = lazy.rawBacking();
			for (int i = 0, n = raw.size(); i < n; i++) {
				if (raw.get(i).is(EntityTypes.IRON_GOLEM)) {
					GolemSensor.golemDetected(body);
					break;
				}
			}
			ci.cancel();
		}
	}
}

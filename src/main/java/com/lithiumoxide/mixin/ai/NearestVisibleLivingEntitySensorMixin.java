package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.NearestVisibleLivingEntitiesAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.sensing.NearestVisibleLivingEntitySensor;
import net.minecraft.world.entity.ai.sensing.VillagerHostilesSensor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

@Mixin(NearestVisibleLivingEntitySensor.class)
public abstract class NearestVisibleLivingEntitySensorMixin {
	@Shadow
	protected abstract MemoryModuleType<LivingEntity> getMemoryToSet();

	@Shadow
	protected abstract Optional<NearestVisibleLivingEntities> getVisibleEntities(LivingEntity body);

	@Inject(
			method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$fastHostilesDoTick(ServerLevel level, LivingEntity body, CallbackInfo ci) {
		if (!AiConfig.isFastVillagerSensorsEnabled() || !((Object) this instanceof VillagerHostilesSensor)) {
			return;
		}
		final Optional<NearestVisibleLivingEntities> opt = this.getVisibleEntities(body);
		if (opt.isEmpty()) {
			body.getBrain().eraseMemory(this.getMemoryToSet());
			ci.cancel();
			return;
		}
		final NearestVisibleLivingEntitiesAccess access = (NearestVisibleLivingEntitiesAccess) opt.get();
		if (access.lithiumoxide$isEmpty()
				|| (access.lithiumoxide$hasSensorSummary() && !access.lithiumoxide$hasVillagerHostile())) {
			body.getBrain().eraseMemory(this.getMemoryToSet());
			ci.cancel();
		}
	}
}

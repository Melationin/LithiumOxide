package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.LazySortedLivingEntityList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.sensing.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

import static com.lithiumoxide.ai.VillagerNearbyList.*;

@Mixin(Sensor.class)
public abstract class VillagerSensorMixin {
	// Let tick reset the scan interval before skipping doTick.
	@Inject(method = "tick", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/entity/ai/sensing/Sensor;doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V"),
			cancellable = true)
	private void lithiumoxide$skipEmptyScan(ServerLevel level, LivingEntity body, CallbackInfo ci) {
		byte flag = switch ((Object) this) {
			case VillagerHostilesSensor ignored -> HOSTILE;
			case VillagerBabiesSensor ignored -> BABY;
			case GolemSensor ignored -> GOLEM;
			default -> 0;
		};
		if (flag == 0) return;

		var brain = body.getBrain();
		if (!(brain.getMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES).orElse(null)
				instanceof LazySortedLivingEntityList nearby) || nearby.mayContain(flag)) return;

		if (flag == HOSTILE) brain.eraseMemory(MemoryModuleType.NEAREST_HOSTILE);
		if (flag == BABY) brain.setMemory(MemoryModuleType.VISIBLE_VILLAGER_BABIES, List.of());
		ci.cancel();
	}
}

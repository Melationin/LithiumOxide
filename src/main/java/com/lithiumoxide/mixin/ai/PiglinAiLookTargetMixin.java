package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PlayerLookTargets;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

@Mixin(PiglinAi.class)
public abstract class PiglinAiLookTargetMixin {
	@WrapOperation(
			method = {"initIdleActivity", "initCelebrateActivity", "initRideHoglinActivity"},
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/entity/ai/behavior/SetEntityLookTarget;create(Ljava/util/function/Predicate;F)Lnet/minecraft/world/entity/ai/behavior/OneShot;"
			)
	)
	private static OneShot<LivingEntity> lithiumoxide$wrapLovedItemLookTarget(
			Predicate<LivingEntity> predicate,
			float maxDist,
			Operation<OneShot<LivingEntity>> original
	) {
		return PlayerLookTargets.createFiltered(
				maxDist, predicate, "OneShot[PiglinAiLookTarget(player_spatial_fast)]");
	}
}

package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PlayerLookTargets;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.SetEntityLookTarget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SetEntityLookTarget.class)
public abstract class SetEntityLookTargetMixin {
	@Inject(
			method = "create(Lnet/minecraft/world/entity/EntityType;F)Lnet/minecraft/world/entity/ai/behavior/OneShot;",
			at = @At("HEAD"),
			cancellable = true
	)
	private static void lithiumoxide$createPlayerFast(
			EntityType<?> type,
			float maxDist,
			CallbackInfoReturnable<OneShot<LivingEntity>> cir
	) {
		if (type != EntityTypes.PLAYER) {
			return;
		}
		cir.setReturnValue(PlayerLookTargets.create(
				maxDist, true, "OneShot[SetEntityLookTarget(player_fast)]"));
	}
}

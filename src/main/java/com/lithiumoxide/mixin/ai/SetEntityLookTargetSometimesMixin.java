package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PlayerLookTargets;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.SetEntityLookTargetSometimes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@SuppressWarnings("deprecation")
@Mixin(SetEntityLookTargetSometimes.class)
public abstract class SetEntityLookTargetSometimesMixin {
	@Inject(
			method = "create(Lnet/minecraft/world/entity/EntityType;FLnet/minecraft/util/valueproviders/UniformInt;)Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;",
			at = @At("HEAD"),
			cancellable = true
	)
	private static void lithiumoxide$createPlayerFast(
			EntityType<?> type,
			float maxDist,
			UniformInt interval,
			CallbackInfoReturnable<BehaviorControl<LivingEntity>> cir
	) {
		if (type != EntityTypes.PLAYER) {
			return;
		}
		cir.setReturnValue(PlayerLookTargets.createRandomized(
				maxDist, interval, "OneShot[SetEntityLookTargetSometimes(player_fast)]"));
	}
}

package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.EntityEquipmentVisibilityAccess;
import com.lithiumoxide.ai.LivingEntityVisibilityAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(LivingEntity.class)
public abstract class LivingEntityVisibilityMixin implements LivingEntityVisibilityAccess {
	@Shadow
	@Final
	protected EntityEquipment equipment;

	@Shadow
	public abstract float getArmorCoverPercentage();

	@WrapMethod(method = "getVisibilityPercent")
	private double lithiumoxide$fastVisibilityPercent(
			ServerLevel level,
			Entity targetingEntity,
			Operation<Double> original
	) {
		if (!AiConfig.isFastTargetingConditionsEnabled()) {
			return original.call(level, targetingEntity);
		}
		final LivingEntity self = (LivingEntity) (Object) this;
		if (targetingEntity == null
				|| (!(self instanceof Player) && !((EntityEquipmentVisibilityAccess) (Object) this.equipment).lithiumoxide$hasMobVisibility())) {
			double visibility = 1.0;
			if (self.isDiscrete()) {
				visibility *= 0.8;
			}
			if (self.isInvisible()) {
				float cover = this.getArmorCoverPercentage();
				if (cover < 0.1F) {
					cover = 0.1F;
				}
				visibility *= 0.7 * (double) cover;
			}
			return visibility;
		}
		return original.call(level, targetingEntity);
	}

	@Override
	public boolean lithiumoxide$mayHaveMobVisibility() {
		final LivingEntity self = (LivingEntity) (Object) this;
		return (self instanceof Player)
				|| ((EntityEquipmentVisibilityAccess) (Object) this.equipment).lithiumoxide$hasMobVisibility();
	}
}

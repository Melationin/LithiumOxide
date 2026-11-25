package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityConfig;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.sensing.Sensing;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(Sensing.class)
public abstract class SensingLineOfSightMixin {
	@Shadow
	@Final
	private Mob mob;

	@WrapMethod(method = "hasLineOfSight(Lnet/minecraft/world/entity/Entity;)Z")
	private boolean lithiumoxide$fastCoincidentLineOfSight(Entity target, Operation<Boolean> original) {
		if (EntityConfig.isFastLineOfSightEnabled()
				&& target.level() == this.mob.level()
				&& Double.compare(this.mob.getX(), target.getX()) == 0
				&& Double.compare(this.mob.getEyeY(), target.getEyeY()) == 0
				&& Double.compare(this.mob.getZ(), target.getZ()) == 0) {
			return true;
		}
		return original.call(target);
	}
}

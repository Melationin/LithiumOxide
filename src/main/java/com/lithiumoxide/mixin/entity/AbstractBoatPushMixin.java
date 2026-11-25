package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityConfig;
import com.lithiumoxide.push.PushConfig;
import com.lithiumoxide.push.VehiclePushSoaHelper;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Predicate;

@Mixin(AbstractBoat.class)
public abstract class AbstractBoatPushMixin {
	@WrapOperation(
			method = "tick()V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"
			)
	)
	private List<Entity> lithiumoxide$soaBoatPushEntities(
			Level instance,
			Entity self,
			AABB hitbox,
			Predicate<? super Entity> predicate,
			Operation<List<Entity>> original
	) {
		if (!EntityConfig.isVehiclePushSoaEnabled()
				|| !PushConfig.isEntityPushEnabled()
				|| !(instance instanceof ServerLevel serverLevel)
				|| !serverLevel.getServer().isSameThread()
				|| !serverLevel.dragonParts().isEmpty()) {
			return original.call(instance, self, hitbox, predicate);
		}
		return VehiclePushSoaHelper.collectPushableByForBoat((AbstractBoat) (Object) this, serverLevel, hitbox);
	}
}

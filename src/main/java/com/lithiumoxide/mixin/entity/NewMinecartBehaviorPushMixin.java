package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityConfig;
import com.lithiumoxide.push.PushConfig;
import com.lithiumoxide.push.VehiclePushSoaHelper;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartBehavior;
import net.minecraft.world.entity.vehicle.minecart.NewMinecartBehavior;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(NewMinecartBehavior.class)
public abstract class NewMinecartBehaviorPushMixin extends MinecartBehavior {
	protected NewMinecartBehaviorPushMixin(AbstractMinecart minecart) {
		super(minecart);
	}

	@WrapMethod(method = "pickupEntities(Lnet/minecraft/world/phys/AABB;)Z")
	private boolean lithiumoxide$soaPickupEntities(AABB hitbox, Operation<Boolean> original) {
		if (!EntityConfig.isVehiclePushSoaEnabled()
				|| !PushConfig.isEntityPushEnabled()
				|| !(this.level() instanceof ServerLevel serverLevel)
				|| !serverLevel.getServer().isSameThread()
				|| !serverLevel.dragonParts().isEmpty()) {
			return original.call(hitbox);
		}
		return VehiclePushSoaHelper.handleNewMinecartPickup(this.minecart, serverLevel, hitbox);
	}

	@WrapMethod(method = "pushEntities(Lnet/minecraft/world/phys/AABB;)Z")
	private boolean lithiumoxide$soaPushEntities(AABB hitbox, Operation<Boolean> original) {
		if (!EntityConfig.isVehiclePushSoaEnabled()
				|| !PushConfig.isEntityPushEnabled()
				|| !(this.level() instanceof ServerLevel serverLevel)
				|| !serverLevel.getServer().isSameThread()
				|| !serverLevel.dragonParts().isEmpty()) {
			return original.call(hitbox);
		}
		return VehiclePushSoaHelper.handleNewMinecartPush(this.minecart, serverLevel, hitbox);
	}
}

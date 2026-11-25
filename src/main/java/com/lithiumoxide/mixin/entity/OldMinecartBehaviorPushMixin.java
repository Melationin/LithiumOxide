package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityConfig;
import com.lithiumoxide.push.PushConfig;
import com.lithiumoxide.push.VehiclePushSoaHelper;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.MinecartBehavior;
import net.minecraft.world.entity.vehicle.minecart.OldMinecartBehavior;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(OldMinecartBehavior.class)
public abstract class OldMinecartBehaviorPushMixin extends MinecartBehavior {
	protected OldMinecartBehaviorPushMixin(AbstractMinecart minecart) {
		super(minecart);
	}

	@WrapMethod(method = "pushAndPickupEntities()Z")
	private boolean lithiumoxide$soaPushAndPickupEntities(Operation<Boolean> original) {
		if (!EntityConfig.isVehiclePushSoaEnabled()
				|| !PushConfig.isEntityPushEnabled()
				|| !(this.level() instanceof ServerLevel serverLevel)
				|| !serverLevel.getServer().isSameThread()
				|| !serverLevel.dragonParts().isEmpty()) {
			return original.call();
		}
		return VehiclePushSoaHelper.handleOldMinecartPushAndPickup(this.minecart, serverLevel);
	}
}

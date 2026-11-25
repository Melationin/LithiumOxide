package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.EntityTypeSensorAccess;
import com.lithiumoxide.ai.VillagerSensorFlags;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(EntityType.class)
public abstract class EntityTypeSensorMixin implements EntityTypeSensorAccess {
	@Unique
	private byte lithiumoxide$sensorFlags = -1;

	@Override
	public byte lithiumoxide$getSensorFlags() {
		byte flags = this.lithiumoxide$sensorFlags;
		if (flags < 0) {
			flags = VillagerSensorFlags.computeTypeFlags((EntityType<?>) (Object) this);
			this.lithiumoxide$sensorFlags = flags;
		}
		return flags;
	}
}

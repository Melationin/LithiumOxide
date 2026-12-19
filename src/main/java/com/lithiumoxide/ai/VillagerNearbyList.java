package com.lithiumoxide.ai;

import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.sensing.VillagerHostilesSensor;

import java.util.ArrayList;

public final class VillagerNearbyList extends ArrayList<LivingEntity> {
	public static final byte HOSTILE = 1, BABY = 2, GOLEM = 4;
	byte flags;

	@Override
	public boolean add(LivingEntity entity) {
		var type = entity.getType();
		if (type == EntityTypes.VILLAGER) {
			if (entity.isBaby()) flags |= BABY;
		} else if (type == EntityTypes.IRON_GOLEM) {
			flags |= GOLEM;
		} else if ((flags & HOSTILE) == 0 && VillagerHostilesSensor.ACCEPTABLE_DISTANCE_FROM_HOSTILES.containsKey(type)) {
			flags |= HOSTILE;
		}
		return super.add(entity);
	}

	@Override
	public void clear() {
		super.clear();
		flags = 0;
	}
}

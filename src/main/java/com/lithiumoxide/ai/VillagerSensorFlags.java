package com.lithiumoxide.ai;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;

/**
 * Bitflags summarizing villager-sensor entity categories on {@link EntityType} and
 * {@link LazySortedLivingEntityList} scans.
 */
public final class VillagerSensorFlags {
	public static final byte FLAG_IRON_GOLEM = 1 << 0;
	public static final byte FLAG_VILLAGER = 1 << 1;
	public static final byte FLAG_VILLAGER_HOSTILE = 1 << 2;

	// Summary bit layout matches FLAG_IRON_GOLEM (bit 0) and FLAG_VILLAGER_HOSTILE (bit 2),
	// with bit 1 representing at least one baby villager.
	public static final byte FLAG_BABY_VILLAGER = FLAG_VILLAGER;

	private VillagerSensorFlags() {
	}

	public static byte computeTypeFlags(EntityType<?> type) {
		if (type == EntityTypes.IRON_GOLEM) {
			return FLAG_IRON_GOLEM;
		}
		if (type == EntityTypes.VILLAGER) {
			return FLAG_VILLAGER;
		}
		if (type == EntityTypes.DROWNED
				|| type == EntityTypes.EVOKER
				|| type == EntityTypes.HUSK
				|| type == EntityTypes.ILLUSIONER
				|| type == EntityTypes.PILLAGER
				|| type == EntityTypes.RAVAGER
				|| type == EntityTypes.VEX
				|| type == EntityTypes.VINDICATOR
				|| type == EntityTypes.ZOGLIN
				|| type == EntityTypes.ZOMBIE
				|| type == EntityTypes.ZOMBIE_VILLAGER) {
			return FLAG_VILLAGER_HOSTILE;
		}
		return 0;
	}

	public static byte summaryFlagForEntity(LivingEntity mob) {
		final byte typeFlags = ((EntityTypeSensorAccess) mob.getType()).lithiumoxide$getSensorFlags();
		if (typeFlags == 0) {
			return 0;
		}
		if ((typeFlags & FLAG_VILLAGER) != 0) {
			return mob.isBaby() ? FLAG_BABY_VILLAGER : 0;
		}
		return typeFlags;
	}

	public static byte computeSummaryFlags(List<LivingEntity> entities) {
		byte summary = 0;
		for (int i = 0, n = entities.size(); i < n; i++) {
			summary |= summaryFlagForEntity(entities.get(i));
		}
		return summary;
	}
}

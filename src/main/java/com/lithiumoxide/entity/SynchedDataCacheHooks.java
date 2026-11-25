package com.lithiumoxide.entity;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SyncedDataHolder;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.piglin.Piglin;

import java.util.Optional;

/**
 * Central registration and synchronization hooks for {@code mixin.entity.synched_data_cache}.
 *
 * <p>Accessor instances are published lazily from {@code <clinit>} {@code @At("TAIL")} hooks on
 * {@link Entity}, {@link LivingEntity}, and {@link Piglin}, so this class never triggers premature
 * {@link SynchedEntityData#defineId} registration ordering issues.
 */
public final class SynchedDataCacheHooks {
	public static volatile EntityDataAccessor<Byte> SHARED_FLAGS_ID;
	public static volatile EntityDataAccessor<Float> HEALTH_ID;
	public static volatile EntityDataAccessor<Optional<BlockPos>> SLEEPING_POS_ID;
	public static volatile EntityDataAccessor<Boolean> PIGLIN_BABY_ID;

	private SynchedDataCacheHooks() {
	}

	public static void registerSharedFlagsAccessor(EntityDataAccessor<Byte> accessor) {
		SHARED_FLAGS_ID = accessor;
	}

	public static void registerHealthAccessor(EntityDataAccessor<Float> accessor) {
		HEALTH_ID = accessor;
	}

	public static void registerSleepingPosAccessor(EntityDataAccessor<Optional<BlockPos>> accessor) {
		SLEEPING_POS_ID = accessor;
	}

	public static void registerPiglinBabyAccessor(EntityDataAccessor<Boolean> accessor) {
		PIGLIN_BABY_ID = accessor;
	}

	public static void initAll(SyncedDataHolder entity, SynchedEntityData.DataItem<?>[] itemsById) {
		if (!(entity instanceof Entity)) {
			return;
		}
		final EntityDataAccessor<Byte> flagsId = SHARED_FLAGS_ID;
		if (flagsId != null && flagsId.id() < itemsById.length) {
			final SynchedEntityData.DataItem<?> item = itemsById[flagsId.id()];
			if (item != null && item.getValue() instanceof Byte b) {
				((EntitySharedFlagsCacheAccess) entity).lithiumoxide$setCachedSharedFlags(b);
			}
		}
		if (entity instanceof LivingEntity) {
			final LivingEntityHealthCacheAccess livingAccess = (LivingEntityHealthCacheAccess) entity;
			final EntityDataAccessor<Float> healthId = HEALTH_ID;
			if (healthId != null && healthId.id() < itemsById.length) {
				final SynchedEntityData.DataItem<?> item = itemsById[healthId.id()];
				if (item != null && item.getValue() instanceof Float f) {
					livingAccess.lithiumoxide$setCachedHealth(f);
				}
			}
			final EntityDataAccessor<Optional<BlockPos>> sleepingId = SLEEPING_POS_ID;
			if (sleepingId != null && sleepingId.id() < itemsById.length) {
				final SynchedEntityData.DataItem<?> item = itemsById[sleepingId.id()];
				if (item != null && item.getValue() instanceof Optional<?> opt) {
					livingAccess.lithiumoxide$setCachedSleeping(opt.isPresent());
				}
			}
		}
		if (entity instanceof Piglin) {
			final EntityDataAccessor<Boolean> babyId = PIGLIN_BABY_ID;
			if (babyId != null && babyId.id() < itemsById.length) {
				final SynchedEntityData.DataItem<?> item = itemsById[babyId.id()];
				if (item != null && item.getValue() instanceof Boolean b) {
					((PiglinBabyCacheAccess) entity).lithiumoxide$setCachedBaby(b);
				}
			}
		}
	}

	public static void syncValue(SyncedDataHolder entity, EntityDataAccessor<?> accessor, Object value) {
		if (accessor == SHARED_FLAGS_ID) {
			if (entity instanceof EntitySharedFlagsCacheAccess access && value instanceof Byte b) {
				access.lithiumoxide$setCachedSharedFlags(b);
			}
		} else if (accessor == HEALTH_ID) {
			if (entity instanceof LivingEntityHealthCacheAccess access && value instanceof Float f) {
				access.lithiumoxide$setCachedHealth(f);
			}
		} else if (accessor == SLEEPING_POS_ID) {
			if (entity instanceof LivingEntityHealthCacheAccess access && value instanceof Optional<?> opt) {
				access.lithiumoxide$setCachedSleeping(opt.isPresent());
			}
		} else if (accessor == PIGLIN_BABY_ID) {
			if (entity instanceof PiglinBabyCacheAccess access && value instanceof Boolean b) {
				access.lithiumoxide$setCachedBaby(b);
			}
		}
	}
}

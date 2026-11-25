package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityConfig;
import com.lithiumoxide.entity.LivingEntityHealthCacheAccess;
import com.lithiumoxide.entity.SynchedDataCacheHooks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

@Mixin(LivingEntity.class)
public abstract class LivingEntityHealthCacheMixin implements LivingEntityHealthCacheAccess {
	@Shadow
	@Final
	private static EntityDataAccessor<Float> DATA_HEALTH_ID;

	@Shadow
	@Final
	private static EntityDataAccessor<Optional<BlockPos>> SLEEPING_POS_ID;

	@Unique
	private float lithiumoxide$cachedHealth;
	@Unique
	private boolean lithiumoxide$cachedSleeping;

	@Inject(method = "<clinit>", at = @At("TAIL"))
	private static void lithiumoxide$captureLivingDataIds(CallbackInfo ci) {
		SynchedDataCacheHooks.registerHealthAccessor(DATA_HEALTH_ID);
		SynchedDataCacheHooks.registerSleepingPosAccessor(SLEEPING_POS_ID);
	}

	@WrapMethod(method = "getHealth")
	private float lithiumoxide$fastGetHealth(Operation<Float> original) {
		if (EntityConfig.isSynchedDataCacheEnabled()) {
			return this.lithiumoxide$cachedHealth;
		}
		return original.call();
	}

	@WrapMethod(method = "isSleeping")
	private boolean lithiumoxide$fastIsSleeping(Operation<Boolean> original) {
		if (EntityConfig.isSynchedDataCacheEnabled()) {
			return this.lithiumoxide$cachedSleeping;
		}
		return original.call();
	}

	@Override
	public void lithiumoxide$setCachedHealth(float health) {
		this.lithiumoxide$cachedHealth = health;
	}

	@Override
	public void lithiumoxide$setCachedSleeping(boolean sleeping) {
		this.lithiumoxide$cachedSleeping = sleeping;
	}
}

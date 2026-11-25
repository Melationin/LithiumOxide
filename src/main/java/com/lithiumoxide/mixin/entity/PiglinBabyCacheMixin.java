package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityConfig;
import com.lithiumoxide.entity.PiglinBabyCacheAccess;
import com.lithiumoxide.entity.SynchedDataCacheHooks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.monster.piglin.Piglin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Piglin.class)
public abstract class PiglinBabyCacheMixin implements PiglinBabyCacheAccess {
	@Shadow
	@Final
	private static EntityDataAccessor<Boolean> DATA_BABY_ID;

	@Unique
	private boolean lithiumoxide$cachedBaby;

	@Inject(method = "<clinit>", at = @At("TAIL"))
	private static void lithiumoxide$capturePiglinBabyId(CallbackInfo ci) {
		SynchedDataCacheHooks.registerPiglinBabyAccessor(DATA_BABY_ID);
	}

	@WrapMethod(method = "isBaby")
	private boolean lithiumoxide$fastIsBaby(Operation<Boolean> original) {
		if (EntityConfig.isSynchedDataCacheEnabled()) {
			return this.lithiumoxide$cachedBaby;
		}
		return original.call();
	}

	@Override
	public void lithiumoxide$setCachedBaby(boolean baby) {
		this.lithiumoxide$cachedBaby = baby;
	}
}

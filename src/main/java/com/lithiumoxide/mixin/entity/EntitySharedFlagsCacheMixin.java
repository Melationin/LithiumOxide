package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.entity.EntityConfig;
import com.lithiumoxide.entity.EntitySharedFlagsCacheAccess;
import com.lithiumoxide.entity.SynchedDataCacheHooks;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntitySharedFlagsCacheMixin implements EntitySharedFlagsCacheAccess {
	@Shadow
	@Final
	protected static EntityDataAccessor<Byte> DATA_SHARED_FLAGS_ID;

	@Unique
	private byte lithiumoxide$cachedSharedFlags;

	@Inject(method = "<clinit>", at = @At("TAIL"))
	private static void lithiumoxide$captureSharedFlagsId(CallbackInfo ci) {
		SynchedDataCacheHooks.registerSharedFlagsAccessor(DATA_SHARED_FLAGS_ID);
	}

	@WrapMethod(method = "getSharedFlag")
	private boolean lithiumoxide$fastGetSharedFlag(int flag, Operation<Boolean> original) {
		if (EntityConfig.isSynchedDataCacheEnabled()) {
			return (this.lithiumoxide$cachedSharedFlags & (1 << flag)) != 0;
		}
		return original.call(flag);
	}

	@Override
	public void lithiumoxide$setCachedSharedFlags(byte flags) {
		this.lithiumoxide$cachedSharedFlags = flags;
	}
}

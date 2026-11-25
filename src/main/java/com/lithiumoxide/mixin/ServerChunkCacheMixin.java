package com.lithiumoxide.mixin;

import com.lithiumoxide.LastSectionCacheAccess;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerChunkCache.class)
public abstract class ServerChunkCacheMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@Inject(method = "clearCache()V", at = @At("HEAD"))
	private void lithiumoxide$onClearCache(CallbackInfo ci) {
		((LastSectionCacheAccess) this.level).lithiumoxide$invalidateLastSection();
	}
}

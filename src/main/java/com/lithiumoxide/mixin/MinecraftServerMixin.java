package com.lithiumoxide.mixin;

import com.lithiumoxide.LithiumOxideStats;
import com.lithiumoxide.config.LithiumOxideConfig;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
	@Inject(method = "stopServer()V", at = @At("HEAD"))
	private void lithiumoxide$onStopServer(CallbackInfo ci) {
		if (LithiumOxideConfig.isDebugStatsEnabled()) {
			LithiumOxideStats.logStats("server_stop");
		}
	}
}

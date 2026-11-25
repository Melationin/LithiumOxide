package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PlayerSpatialGrid;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class EntityPlayerGridMixin {
	@Inject(method = "setPosRaw(DDD)V", at = @At("RETURN"))
	private void lithiumoxide$onPlayerSetPosRaw(double x, double y, double z, CallbackInfo ci) {
		if ((Object) this instanceof ServerPlayer player) {
			PlayerSpatialGrid.onPlayerMoved(player, x, z);
		}
	}
}

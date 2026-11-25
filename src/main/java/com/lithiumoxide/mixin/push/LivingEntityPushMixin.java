package com.lithiumoxide.mixin.push;

import com.lithiumoxide.push.PushEntitiesHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class LivingEntityPushMixin {
	@Inject(method = "pushEntities()V", at = @At("HEAD"), cancellable = true)
	private void lithiumoxide$onPushEntities(CallbackInfo ci) {
		final LivingEntity self = (LivingEntity) (Object) this;
		if (self.level() instanceof ServerLevel serverLevel) {
			if (PushEntitiesHelper.pushEntities(self, serverLevel)) {
				ci.cancel();
			}
		}
	}
}

package com.lithiumoxide.mixin.entity;

import com.lithiumoxide.config.LithiumOxideConfig;
import com.lithiumoxide.entity.ClassInstanceMultiMapDirectAccess;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.util.Continuation;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.RandomAccess;

@Mixin(EntitySection.class)
public abstract class EntitySectionDirectMixin<T extends EntityAccess> {
	@Shadow
	@Final
	private ClassInstanceMultiMap<T> storage;

	@Inject(
			method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Lnet/minecraft/util/AbortableIterationConsumer;)Lnet/minecraft/util/Continuation;",
			at = @At("HEAD"),
			cancellable = true
	)
	@SuppressWarnings("unchecked")
	private <U extends T> void lithiumoxide$directGetEntities(
			EntityTypeTest<T, U> type,
			AABB bb,
			AbortableIterationConsumer<? super U> consumer,
			CallbackInfoReturnable<Continuation> cir
	) {
		if (!LithiumOxideConfig.isDirectSectionIterationEnabled()) {
			return;
		}
		final List<? extends T> found = ((ClassInstanceMultiMapDirectAccess<T>) this.storage)
				.lithiumoxide$findRawList(type.getBaseClass());
		final int size = found.size();
		if (size == 0) {
			cir.setReturnValue(Continuation.CONTINUE);
			return;
		}
		if (found instanceof RandomAccess) {
			for (int i = 0; i < size; i++) {
				final T entity = found.get(i);
				final U maybeEntity = type.tryCast(entity);
				if (maybeEntity != null && entity.getBoundingBox().intersects(bb)
						&& consumer.accept(maybeEntity).shouldAbort()) {
					cir.setReturnValue(Continuation.ABORT);
					return;
				}
			}
		} else {
			for (T entity : found) {
				final U maybeEntity = type.tryCast(entity);
				if (maybeEntity != null && entity.getBoundingBox().intersects(bb)
						&& consumer.accept(maybeEntity).shouldAbort()) {
					cir.setReturnValue(Continuation.ABORT);
					return;
				}
			}
		}
		cir.setReturnValue(Continuation.CONTINUE);
	}
}

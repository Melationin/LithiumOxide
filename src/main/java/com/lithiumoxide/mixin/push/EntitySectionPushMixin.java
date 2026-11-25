package com.lithiumoxide.mixin.push;

import com.lithiumoxide.push.EntityPushClassifier;
import com.lithiumoxide.push.PushSectionSoA;
import com.lithiumoxide.push.PushableSectionAccess;
import com.lithiumoxide.push.ServerLevelPushAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.Visibility;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(EntitySection.class)
public abstract class EntitySectionPushMixin<T extends EntityAccess> implements PushableSectionAccess {
	@Shadow
	@Final
	private ClassInstanceMultiMap<T> storage;

	@Unique
	private PushSectionSoA lithiumoxide$pushSoA;

	@Override
	public PushSectionSoA lithiumoxide$getPushSoA() {
		return this.lithiumoxide$pushSoA;
	}

	@Override
	public PushSectionSoA lithiumoxide$getOrCreatePushSoA(ServerLevel level) {
		PushSectionSoA soa = this.lithiumoxide$pushSoA;
		if (soa == null) {
			soa = new PushSectionSoA((ServerLevelPushAccess) level);
			final List<T> all = this.storage.getAllInstances();
			for (int i = 0, n = all.size(); i < n; i++) {
				final T item = all.get(i);
				if (item instanceof Entity entity) {
					final byte kind = EntityPushClassifier.classify(entity.getClass());
					if (kind != EntityPushClassifier.KIND_NEVER_PUSHABLE) {
						soa.add(entity, kind);
					} else if (entity instanceof LivingEntity) {
						soa.unpushableLivingCount++;
					}
				}
			}
			this.lithiumoxide$pushSoA = soa;
		}
		return soa;
	}

	@Inject(method = "add(Lnet/minecraft/world/level/entity/EntityAccess;)V", at = @At("RETURN"))
	private void lithiumoxide$onEntityAdded(T entityAccess, CallbackInfo ci) {
		final PushSectionSoA soa = this.lithiumoxide$pushSoA;
		if (soa != null && entityAccess instanceof Entity entity) {
			final byte kind = EntityPushClassifier.classify(entity.getClass());
			if (kind != EntityPushClassifier.KIND_NEVER_PUSHABLE) {
				soa.add(entity, kind);
			} else if (entity instanceof LivingEntity) {
				soa.unpushableLivingCount++;
			}
		}
	}

	@Inject(method = "remove(Lnet/minecraft/world/level/entity/EntityAccess;)Z", at = @At("RETURN"))
	private void lithiumoxide$onEntityRemoved(T entityAccess, CallbackInfoReturnable<Boolean> cir) {
		final PushSectionSoA soa = this.lithiumoxide$pushSoA;
		if (soa != null && cir.getReturnValueZ() && entityAccess instanceof Entity entity) {
			if (EntityPushClassifier.classify(entity.getClass()) == EntityPushClassifier.KIND_NEVER_PUSHABLE) {
				if (entity instanceof LivingEntity) {
					soa.unpushableLivingCount = Math.max(0, soa.unpushableLivingCount - 1);
				}
			} else {
				soa.remove(entity);
			}
			if (soa.size == 0 && soa.unpushableLivingCount == 0 && soa.capacity() > 64) {
				this.lithiumoxide$pushSoA = null;
			}
		}
	}

	@Inject(
			method = "updateChunkStatus(Lnet/minecraft/world/level/entity/Visibility;)Lnet/minecraft/world/level/entity/Visibility;",
			at = @At("RETURN")
	)
	private void lithiumoxide$onUpdateChunkStatus(Visibility visibility, CallbackInfoReturnable<Visibility> cir) {
		final PushSectionSoA soa = this.lithiumoxide$pushSoA;
		if (soa != null && !visibility.isAccessible()) {
			soa.invalidateAll();
			this.lithiumoxide$pushSoA = null;
		}
	}
}

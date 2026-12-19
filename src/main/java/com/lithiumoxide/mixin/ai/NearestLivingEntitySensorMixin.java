package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.LazySortedLivingEntityList;
import com.lithiumoxide.ai.SoaLivingEntityCollector;
import com.lithiumoxide.ai.VillagerNearbyList;
import com.lithiumoxide.config.LithiumOxideConfig;
import com.lithiumoxide.push.ServerLevelPushAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.sensing.NearestLivingEntitySensor;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Mixin(NearestLivingEntitySensor.class)
public abstract class NearestLivingEntitySensorMixin<T extends LivingEntity> {
	@Unique
	private ArrayList<LivingEntity> lithiumoxide$reusableList;
	@Unique
	private LazySortedLivingEntityList lithiumoxide$reusableLazy;
	@Unique
	private SoaLivingEntityCollector lithiumoxide$soaCollector;
	@Unique
	private int lithiumoxide$peakSize;
	@Unique
	private int lithiumoxide$smallStreak;

	@Inject(
			method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$lazyDoTick(ServerLevel level, T body, CallbackInfo ci) {
		final boolean useLazy = LithiumOxideConfig.LAZY_NEAREST_ENTITIES_ENABLED;
		final boolean useSoaScan = LithiumOxideConfig.SOA_NEAREST_ENTITY_SCAN_ENABLED
				&& (level instanceof ServerLevelPushAccess);
		if (!useLazy && !useSoaScan) {
			return;
		}

		final double followRange = body.getAttributeValue(Attributes.FOLLOW_RANGE);
		final AABB boundingBox = body.getBoundingBox().inflate(followRange, followRange, followRange);

		ArrayList<LivingEntity> livingEntities;
		if (!useLazy) {
			livingEntities = new ArrayList<>();
		} else if (this.lithiumoxide$reusableList == null) {
			livingEntities = body.getType() == EntityTypes.VILLAGER
					? new VillagerNearbyList() : new ArrayList<>(16);
			this.lithiumoxide$reusableList = livingEntities;
		} else {
			livingEntities = this.lithiumoxide$reusableList;
			livingEntities.clear();
		}

		if (useSoaScan) {
			final SoaLivingEntityCollector collector = this.lithiumoxide$getOrCreateCollector();
			collector.prepare(level, boundingBox, body, livingEntities);
			((ServerLevelPushAccess) level).lithiumoxide$getEntitySectionStorage()
					.forEachAccessibleNonEmptySection(boundingBox, collector);
			collector.resetRefs();
		} else {
			level.getEntities(
					SoaLivingEntityCollector.LIVING_ENTITY_TEST,
					boundingBox,
					mob -> mob != body && mob.isAlive(),
					livingEntities
			);
		}

		final Brain<?> brain = body.getBrain();
		if (!useLazy) {
			livingEntities.sort(Comparator.comparingDouble(body::distanceToSqr));
			brain.setMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES, livingEntities);
			brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
					new NearestVisibleLivingEntities(level, body, livingEntities));
			ci.cancel();
			return;
		}

		final int size = livingEntities.size();
		if (size <= 16 && this.lithiumoxide$peakSize > 64) {
			if (++this.lithiumoxide$smallStreak >= 8) {
				livingEntities.trimToSize();
				this.lithiumoxide$reusableLazy = null;
				this.lithiumoxide$peakSize = size;
				this.lithiumoxide$smallStreak = 0;
			}
		} else {
			this.lithiumoxide$smallStreak = 0;
			if (size > this.lithiumoxide$peakSize) {
				this.lithiumoxide$peakSize = size;
			}
		}

		if (size == 0) {
			if (this.lithiumoxide$reusableLazy != null) {
				this.lithiumoxide$reusableLazy.reset(body);
			}
			brain.setMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES, List.of());
			brain.setMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, NearestVisibleLivingEntities.empty());
		} else {
			LazySortedLivingEntityList lazy = this.lithiumoxide$reusableLazy;
			if (lazy == null) {
				lazy = new LazySortedLivingEntityList(livingEntities, body);
				this.lithiumoxide$reusableLazy = lazy;
			} else {
				lazy.reset(body);
			}
			brain.setMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES, lazy);
			brain.setMemory(
					MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
					new NearestVisibleLivingEntities(level, body, lazy)
			);
		}
		ci.cancel();
	}

	@Unique
	private SoaLivingEntityCollector lithiumoxide$getOrCreateCollector() {
		SoaLivingEntityCollector collector = this.lithiumoxide$soaCollector;
		if (collector == null) {
			collector = new SoaLivingEntityCollector();
			this.lithiumoxide$soaCollector = collector;
		}
		return collector;
	}
}

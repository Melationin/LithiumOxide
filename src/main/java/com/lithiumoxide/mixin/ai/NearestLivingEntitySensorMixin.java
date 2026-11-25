package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.LazySortedLivingEntityList;
import com.lithiumoxide.ai.SoaLivingEntityCollector;
import com.lithiumoxide.ai.VillagerSensorFlags;
import com.lithiumoxide.push.PushConfig;
import com.lithiumoxide.push.ServerLevelPushAccess;
import net.minecraft.server.level.ServerLevel;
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
		final boolean useLazy = AiConfig.isLazyNearestEntitiesEnabled();
		final boolean useSoaScan = AiConfig.isSoaNearestEntityScanEnabled()
				&& PushConfig.isEntityPushEnabled()
				&& (level instanceof ServerLevelPushAccess);
		if (!useLazy && !useSoaScan) {
			return;
		}

		final double followRange = body.getAttributeValue(Attributes.FOLLOW_RANGE);
		final AABB boundingBox = body.getBoundingBox().inflate(followRange, followRange, followRange);

		if (!useLazy) {
			final ArrayList<LivingEntity> livingEntities = new ArrayList<>();
			final SoaLivingEntityCollector collector = this.lithiumoxide$getOrCreateCollector();
			collector.prepare(level, boundingBox, body, livingEntities, false);
			((ServerLevelPushAccess) level).lithiumoxide$getEntitySectionStorage()
					.forEachAccessibleNonEmptySection(boundingBox, collector);
			collector.resetRefs();
			livingEntities.sort(Comparator.comparingDouble(body::distanceToSqr));
			final Brain<?> brain = body.getBrain();
			brain.setMemory(MemoryModuleType.NEAREST_LIVING_ENTITIES, livingEntities);
			brain.setMemory(
					MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES,
					new NearestVisibleLivingEntities(level, body, livingEntities)
			);
			ci.cancel();
			return;
		}

		ArrayList<LivingEntity> livingEntities = this.lithiumoxide$reusableList;
		if (livingEntities == null) {
			livingEntities = new ArrayList<>(16);
			this.lithiumoxide$reusableList = livingEntities;
		} else {
			livingEntities.clear();
		}

		final boolean collectSummary = AiConfig.isFastVillagerSensorsEnabled();
		final byte summaryFlags;
		if (useSoaScan) {
			final SoaLivingEntityCollector collector = this.lithiumoxide$getOrCreateCollector();
			collector.prepare(level, boundingBox, body, livingEntities, collectSummary);
			((ServerLevelPushAccess) level).lithiumoxide$getEntitySectionStorage()
					.forEachAccessibleNonEmptySection(boundingBox, collector);
			summaryFlags = collector.summary;
			collector.resetRefs();
		} else {
			level.getEntities(
					SoaLivingEntityCollector.LIVING_ENTITY_TEST,
					boundingBox,
					mob -> mob != body && mob.isAlive(),
					livingEntities
			);
			summaryFlags = collectSummary ? VillagerSensorFlags.computeSummaryFlags(livingEntities) : 0;
		}

		final int size = livingEntities.size();
		if (size <= 16 && this.lithiumoxide$peakSize > 64) {
			if (++this.lithiumoxide$smallStreak >= 8) {
				final ArrayList<LivingEntity> shrunk = new ArrayList<>(16);
				if (size > 0) {
					shrunk.addAll(livingEntities);
				}
				livingEntities = shrunk;
				this.lithiumoxide$reusableList = shrunk;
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

		final Brain<?> brain = body.getBrain();
		if (size == 0) {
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
			if (collectSummary) {
				lazy.setSensorSummary(summaryFlags);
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

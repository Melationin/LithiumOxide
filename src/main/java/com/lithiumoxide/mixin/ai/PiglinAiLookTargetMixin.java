package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.PlayerSpatialGrid;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.monster.piglin.PiglinAi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

@Mixin(PiglinAi.class)
public abstract class PiglinAiLookTargetMixin {
	@Unique
	private static final Set<MemoryModuleType<?>> LITHIUMOXIDE$REQUIRED_MEMORIES = Set.of(
			MemoryModuleType.LOOK_TARGET,
			MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES
	);

	@WrapOperation(
			method = {"initIdleActivity", "initCelebrateActivity", "initRideHoglinActivity"},
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/entity/ai/behavior/SetEntityLookTarget;create(Ljava/util/function/Predicate;F)Lnet/minecraft/world/entity/ai/behavior/OneShot;"
			)
	)
	private static OneShot<LivingEntity> lithiumoxide$wrapLovedItemLookTarget(
			Predicate<LivingEntity> predicate,
			float maxDist,
			Operation<OneShot<LivingEntity>> original
	) {
		final OneShot<LivingEntity> fallback = original.call(predicate, maxDist);
		final float maxDistSqr = maxDist * maxDist;
		return new OneShot<>() {
			@Override
			public boolean trigger(ServerLevel level, LivingEntity body, long timestamp) {
				if (!AiConfig.isPlayerSpatialLookupEnabled()) {
					return fallback.trigger(level, body, timestamp);
				}
				if (level.players().isEmpty()) {
					return false;
				}
				final Brain<?> brain = body.getBrain();
				if (!brain.checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.VALUE_ABSENT)) {
					return false;
				}
				final Optional<NearestVisibleLivingEntities> visibleOpt =
						brain.getMemoryInternal(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES);
				if (visibleOpt == null || visibleOpt.isEmpty()) {
					return false;
				}
				final ServerPlayer target = PlayerSpatialGrid.findClosestVisiblePlayer(
						level,
						body,
						visibleOpt.get(),
						maxDist,
						maxDistSqr,
						true,
						predicate
				);
				if (target == null) {
					return false;
				}
				brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(target, true));
				return true;
			}

			@Override
			public Set<MemoryModuleType<?>> getRequiredMemories() {
				return LITHIUMOXIDE$REQUIRED_MEMORIES;
			}

			@Override
			public String debugString() {
				return "OneShot[PiglinAiLookTarget(player_spatial_fast)]";
			}
		};
	}
}

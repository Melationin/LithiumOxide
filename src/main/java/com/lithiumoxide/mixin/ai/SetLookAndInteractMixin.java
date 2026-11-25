package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.PlayerSpatialGrid;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.SetLookAndInteract;
import net.minecraft.world.entity.ai.behavior.declarative.BehaviorBuilder;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;
import java.util.Set;

@Mixin(SetLookAndInteract.class)
public abstract class SetLookAndInteractMixin {
	@Unique
	private static final Set<MemoryModuleType<?>> LITHIUMOXIDE$REQUIRED_MEMORIES = Set.of(
			MemoryModuleType.LOOK_TARGET,
			MemoryModuleType.INTERACTION_TARGET,
			MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES
	);

	@Inject(
			method = "create(Lnet/minecraft/world/entity/EntityType;I)Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;",
			at = @At("HEAD"),
			cancellable = true
	)
	private static void lithiumoxide$createFast(
			EntityType<?> type,
			int interactionRange,
			CallbackInfoReturnable<BehaviorControl<LivingEntity>> cir
	) {
		final int interactionRangeSqr = interactionRange * interactionRange;
		if (type == EntityTypes.PLAYER && AiConfig.PLAYER_SPATIAL_LOOKUP_ENABLED) {
			cir.setReturnValue(new OneShot<LivingEntity>() {
				@Override
				public boolean trigger(ServerLevel level, LivingEntity body, long timestamp) {
					if (AiConfig.isPlayerSpatialLookupEnabled()) {
						if (level.players().isEmpty()) {
							return false;
						}
						final Brain<?> brain = body.getBrain();
						if (!brain.checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)
								|| !brain.checkMemory(MemoryModuleType.INTERACTION_TARGET, MemoryStatus.VALUE_ABSENT)) {
							return false;
						}
						final Optional<NearestVisibleLivingEntities> visibleOpt =
								brain.getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES);
						if (visibleOpt.isEmpty()) {
							return false;
						}
						final ServerPlayer closest = PlayerSpatialGrid.findClosestVisiblePlayer(
								level,
								body,
								visibleOpt.get(),
								interactionRange,
								interactionRangeSqr,
								false
						);
						if (closest == null) {
							return false;
						}
						brain.setMemory(MemoryModuleType.INTERACTION_TARGET, closest);
						brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(closest, true));
						return true;
					}
					final Brain<?> brain = body.getBrain();
					if (!brain.checkMemory(MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED)
							|| !brain.checkMemory(MemoryModuleType.INTERACTION_TARGET, MemoryStatus.VALUE_ABSENT)) {
						return false;
					}
					final Optional<NearestVisibleLivingEntities> visibleOpt =
							brain.getMemory(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES);
					if (visibleOpt.isEmpty()) {
						return false;
					}
					final NearestVisibleLivingEntities visible = visibleOpt.get();
					final Optional<LivingEntity> closest = AiConfig.isSetLookAndInteractEnabled()
							? visible.findClosest(e -> e.is(type) && e.distanceToSqr(body) <= interactionRangeSqr)
							: visible.findClosest(e -> e.distanceToSqr(body) <= interactionRangeSqr && e.is(type));
					if (closest.isEmpty()) {
						return false;
					}
					final LivingEntity closestEntity = closest.get();
					brain.setMemory(MemoryModuleType.INTERACTION_TARGET, closestEntity);
					brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(closestEntity, true));
					return true;
				}

				@Override
				public Set<MemoryModuleType<?>> getRequiredMemories() {
					return LITHIUMOXIDE$REQUIRED_MEMORIES;
				}

				@Override
				public String debugString() {
					return "OneShot[SetLookAndInteract(player_fast)]";
				}
			});
			return;
		}
		if (!AiConfig.SET_LOOK_AND_INTERACT_ENABLED) {
			return;
		}
		cir.setReturnValue(BehaviorBuilder.create(
				i -> i.group(
								i.registered(MemoryModuleType.LOOK_TARGET),
								i.absent(MemoryModuleType.INTERACTION_TARGET),
								i.present(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES)
						)
						.apply(
								i,
								(lookTarget, interactionTarget, nearestEntities) -> (level, body, timestamp) -> {
									final NearestVisibleLivingEntities visible = i.get(nearestEntities);
									final Optional<LivingEntity> closest = AiConfig.isSetLookAndInteractEnabled()
											? visible.findClosest(e -> e.is(type) && e.distanceToSqr(body) <= interactionRangeSqr)
											: visible.findClosest(e -> e.distanceToSqr(body) <= interactionRangeSqr && e.is(type));
									if (closest.isEmpty()) {
										return false;
									}
									final LivingEntity closestEntity = closest.get();
									interactionTarget.set(closestEntity);
									lookTarget.set(new EntityTracker(closestEntity, true));
									return true;
								}
						)
		));
	}
}

package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.ConditionalOneShot;
import com.lithiumoxide.ai.PlayerSpatialGrid;
import com.lithiumoxide.config.LithiumOxideConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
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

import java.util.Map;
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

	@Unique
	private static final Map<MemoryModuleType<?>, MemoryStatus> LITHIUMOXIDE$ENTRY_CONDITION = Map.of(
			MemoryModuleType.LOOK_TARGET, MemoryStatus.REGISTERED,
			MemoryModuleType.INTERACTION_TARGET, MemoryStatus.VALUE_ABSENT,
			MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, MemoryStatus.VALUE_PRESENT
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
		if (type == EntityTypes.PLAYER && LithiumOxideConfig.PLAYER_SPATIAL_LOOKUP_ENABLED) {
			cir.setReturnValue(new ConditionalOneShot<LivingEntity>(
					LITHIUMOXIDE$ENTRY_CONDITION,
					LITHIUMOXIDE$REQUIRED_MEMORIES,
					"OneShot[SetLookAndInteract(player_fast)]"
			) {
				@Override
				public boolean trigger(ServerLevel level, LivingEntity body, long timestamp) {
					final Brain<?> brain = body.getBrain();
					final ServerPlayer closest = PlayerSpatialGrid.findClosestVisiblePlayerLazy(
							level,
							body,
							brain,
							MemoryModuleType.INTERACTION_TARGET,
							MemoryModuleType.LOOK_TARGET,
							interactionRangeSqr,
							false,
							null
					);
					if (closest == null) {
						return false;
					}
					brain.setMemory(MemoryModuleType.INTERACTION_TARGET, closest);
					brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(closest, true));
					return true;
				}
			});
			return;
		}
		if (!LithiumOxideConfig.SET_LOOK_AND_INTERACT_ENABLED) {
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
									final Optional<LivingEntity> closest = visible.findClosest(
											e -> e.is(type) && e.distanceToSqr(body) <= interactionRangeSqr
									);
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

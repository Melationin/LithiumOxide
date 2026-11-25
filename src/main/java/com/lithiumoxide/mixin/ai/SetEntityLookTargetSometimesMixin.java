package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.AiConfig;
import com.lithiumoxide.ai.PlayerSpatialGrid;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.BehaviorControl;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.SetEntityLookTargetSometimes;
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

@SuppressWarnings("deprecation")
@Mixin(SetEntityLookTargetSometimes.class)
public abstract class SetEntityLookTargetSometimesMixin {
	@Unique
	private static final Set<MemoryModuleType<?>> LITHIUMOXIDE$REQUIRED_MEMORIES = Set.of(
			MemoryModuleType.LOOK_TARGET,
			MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES
	);

	@Inject(
			method = "create(Lnet/minecraft/world/entity/EntityType;FLnet/minecraft/util/valueproviders/UniformInt;)Lnet/minecraft/world/entity/ai/behavior/BehaviorControl;",
			at = @At("HEAD"),
			cancellable = true
	)
	private static void lithiumoxide$createPlayerFast(
			EntityType<?> type,
			float maxDist,
			UniformInt interval,
			CallbackInfoReturnable<BehaviorControl<LivingEntity>> cir
	) {
		if (type != EntityTypes.PLAYER) {
			return;
		}
		final float maxDistSqr = maxDist * maxDist;
		final SetEntityLookTargetSometimes.Ticker ticker = new SetEntityLookTargetSometimes.Ticker(interval);
		cir.setReturnValue(new OneShot<LivingEntity>() {
			@Override
			public boolean trigger(ServerLevel level, LivingEntity body, long timestamp) {
				if (AiConfig.isPlayerSpatialLookupEnabled()) {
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
							false
					);
					if (target == null) {
						return false;
					}
					if (!ticker.tickDownAndCheck(level.getRandom())) {
						return false;
					}
					brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(target, true));
					return true;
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
				final Optional<LivingEntity> target = visibleOpt.get()
						.findClosest(mob -> mob.is(type) && mob.distanceToSqr(body) <= maxDistSqr);
				if (target.isEmpty()) {
					return false;
				}
				if (!ticker.tickDownAndCheck(level.getRandom())) {
					return false;
				}
				brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(target.get(), true));
				return true;
			}

			@Override
			public Set<MemoryModuleType<?>> getRequiredMemories() {
				return LITHIUMOXIDE$REQUIRED_MEMORIES;
			}

			@Override
			public String debugString() {
				return "OneShot[SetEntityLookTargetSometimes(player_fast)]";
			}
		});
	}
}

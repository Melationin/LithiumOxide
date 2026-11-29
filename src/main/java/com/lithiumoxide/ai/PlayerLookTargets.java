package com.lithiumoxide.ai;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.behavior.OneShot;
import net.minecraft.world.entity.ai.behavior.SetEntityLookTargetSometimes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Single definition of the "look at the closest visible player" {@link OneShot} that several
 * vanilla behaviors build ad hoc.
 *
 * <p>Exposing the exact entry condition through {@link ConditionalOneShot} lets
 * {@link MemoryRequirementMask} prune the start check without inspecting behavior-builder lambdas.
 */
public final class PlayerLookTargets {
	private static final Set<MemoryModuleType<?>> REQUIRED_MEMORIES = Set.of(
			MemoryModuleType.LOOK_TARGET,
			MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES
	);

	private static final Map<MemoryModuleType<?>, MemoryStatus> ENTRY_CONDITION = Map.of(
			MemoryModuleType.LOOK_TARGET, MemoryStatus.VALUE_ABSENT,
			MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES, MemoryStatus.VALUE_PRESENT
	);

	private PlayerLookTargets() {
	}

	/** Always looks at the closest visible player within {@code maxDist}. */
	public static OneShot<LivingEntity> create(float maxDist, boolean excludePassengers, String debugName) {
		return create(maxDist, excludePassengers, null, null, debugName);
	}

	/** Looks at the closest visible player, but only once the interval timer fires. */
	public static OneShot<LivingEntity> createRandomized(float maxDist, UniformInt interval, String debugName) {
		return create(maxDist, false, new SetEntityLookTargetSometimes.Ticker(interval), null, debugName);
	}

	/** Looks at the closest visible player that also matches {@code filter}. */
	public static OneShot<LivingEntity> createFiltered(float maxDist, Predicate<LivingEntity> filter, String debugName) {
		return create(maxDist, true, null, filter, debugName);
	}

	private static OneShot<LivingEntity> create(
			float maxDist,
			boolean excludePassengers,
			SetEntityLookTargetSometimes.Ticker ticker,
			Predicate<LivingEntity> filter,
			String debugName
	) {
		final float maxDistSqr = maxDist * maxDist;
		return new ConditionalOneShot<>(ENTRY_CONDITION, REQUIRED_MEMORIES, debugName) {
			@Override
			public boolean trigger(ServerLevel level, LivingEntity body, long timestamp) {
				final Brain<?> brain = body.getBrain();
				final ServerPlayer target = PlayerSpatialGrid.findClosestVisiblePlayerLazy(
						level,
						body,
						brain,
						MemoryModuleType.LOOK_TARGET,
						null,
						maxDistSqr,
						excludePassengers,
						filter
				);
				if (target == null) {
					return false;
				}
				if (ticker != null && !ticker.tickDownAndCheck(level.getRandom())) {
					return false;
				}
				brain.setMemory(MemoryModuleType.LOOK_TARGET, new EntityTracker(target, true));
				return true;
			}
		};
	}
}

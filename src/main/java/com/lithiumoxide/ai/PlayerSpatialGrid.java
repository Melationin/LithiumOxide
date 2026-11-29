package com.lithiumoxide.ai;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Stateless direct-{@link ServerLevel#players()} lookup helpers for player-only Brain AI tasks and sensors.
 *
 * <p>Scans {@link ServerLevel#players()} directly by index instead of scanning
 * {@code NEAREST_VISIBLE_LIVING_ENTITIES} (which may hold hundreds of nearby mobs) or allocating
 * streams, while preserving exact vanilla distance ordering and line-of-sight checks.
 */
public final class PlayerSpatialGrid {
	private PlayerSpatialGrid() {
	}

	/**
	 * Range-first direct scan of {@link ServerLevel#players()} deferring {@link Brain} memory checks
	 * and line-of-sight tests until a candidate player is within {@code maxDistSqr}.
	 */
	public static ServerPlayer findClosestVisiblePlayerLazy(
			ServerLevel level,
			LivingEntity body,
			Brain<?> brain,
			MemoryModuleType<?> requiredAbsentMemory,
			MemoryModuleType<?> requiredRegisteredMemory,
			double maxDistSqr,
			boolean excludePassengers,
			Predicate<LivingEntity> extraFilter
	) {
		final List<ServerPlayer> players = level.players();
		final int count = players.size();
		if (count == 0) {
			return null;
		}
		final double bx = body.getX();
		final double by = body.getY();
		final double bz = body.getZ();
		ServerPlayer first = null;
		ArrayList<ServerPlayer> matches = null;
		for (int i = 0; i < count; i++) {
			final ServerPlayer p = players.get(i);
			if (p == body || !p.isAlive() || !(distSq(bx, by, bz, p) <= maxDistSqr)
					|| (excludePassengers && body.hasPassenger(p))
					|| (extraFilter != null && !extraFilter.test(p))) {
				continue;
			}
			if (first == null) {
				first = p;
			} else {
				if (matches == null) {
					matches = new ArrayList<>(4);
					matches.add(first);
				}
				matches.add(p);
			}
		}
		if (first == null) {
			return null;
		}
		if ((requiredRegisteredMemory != null && !brain.checkMemory(requiredRegisteredMemory, MemoryStatus.REGISTERED))
				|| (requiredAbsentMemory != null && !brain.checkMemory(requiredAbsentMemory, MemoryStatus.VALUE_ABSENT))) {
			return null;
		}
		final Optional<NearestVisibleLivingEntities> opt =
				brain.getMemoryInternal(MemoryModuleType.NEAREST_VISIBLE_LIVING_ENTITIES);
		if (opt == null || opt.isEmpty()) {
			return null;
		}
		final NearestVisibleLivingEntities visible = opt.get();
		if (matches == null) {
			return isVisible(level, body, visible, first) ? first : null;
		}
		for (int i = 1, m = matches.size(); i < m; i++) {
			final ServerPlayer key = matches.get(i);
			final double keyD = distSq(bx, by, bz, key);
			int j = i - 1;
			while (j >= 0 && Double.compare(distSq(bx, by, bz, matches.get(j)), keyD) > 0) {
				matches.set(j + 1, matches.get(j));
				j--;
			}
			matches.set(j + 1, key);
		}
		for (int i = 0, m = matches.size(); i < m; i++) {
			final ServerPlayer p = matches.get(i);
			if (isVisible(level, body, visible, p)) {
				return p;
			}
		}
		return null;
	}

	public static List<Player> findNearbyPlayersForSensor(ServerLevel level, LivingEntity body, double followDist) {
		final List<ServerPlayer> players = level.players();
		final int count = players.size();
		if (count == 0) {
			return List.of();
		}
		ArrayList<Player> nearby = null;
		for (int i = 0; i < count; i++) {
			final ServerPlayer p = players.get(i);
			if (EntitySelector.NO_SPECTATORS.test(p) && body.closerThan(p, followDist)) {
				if (nearby == null) {
					nearby = new ArrayList<>(4);
				}
				nearby.add(p);
			}
		}
		if (nearby == null) {
			return List.of();
		}
		if (nearby.size() > 1) {
			nearby.sort(Comparator.comparingDouble(body::distanceToSqr));
		}
		return nearby;
	}

	private static boolean isVisible(
			ServerLevel level,
			LivingEntity body,
			NearestVisibleLivingEntities visible,
			LivingEntity target
	) {
		return visible instanceof NearestVisibleLivingEntitiesAccess a
				? a.lithiumoxide$testLineOfSight(target)
				: Sensor.isEntityTargetable(level, body, target);
	}

	private static double distSq(double bx, double by, double bz, LivingEntity target) {
		final double dx = target.getX() - bx;
		final double dy = target.getY() - by;
		final double dz = target.getZ() - bz;
		return dx * dx + dy * dy + dz * dz;
	}
}

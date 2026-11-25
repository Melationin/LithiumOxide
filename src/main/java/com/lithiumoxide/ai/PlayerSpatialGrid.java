package com.lithiumoxide.ai;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.memory.NearestVisibleLivingEntities;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

/**
 * Per-{@link ServerLevel} 64x64 2D spatial bucket grid for {@link ServerPlayer}s.
 *
 * <p>When a dimension has fewer than {@link #BUCKET_THRESHOLD} (6) players, queries iterate
 * {@link ServerLevel#players()} directly with zero grid overhead. When {@code >= 6} players
 * are present, queries look up only the 64x64 XZ cells overlapping the query radius.
 *
 * <p>The grid is rebuilt lazily on demand and only marked dirty when players join/leave the
 * level or cross a 64-block XZ cell boundary, avoiding per-tick rebuilds when players stay
 * within their cells.
 */
public final class PlayerSpatialGrid {
	public static final int BUCKET_THRESHOLD = 6;
	public static final int CELL_SHIFT = 6; // 64x64 blocks per bucket
	public static final long UNSET_CELL_KEY = Long.MIN_VALUE;

	private final Long2ObjectOpenHashMap<Object> buckets = new Long2ObjectOpenHashMap<>(16);
	private final ArrayList<ArrayList<ServerPlayer>> freeLists = new ArrayList<>(8);
	private boolean dirty = true;
	private int builtSize = -1;

	public static long packCell(int cellX, int cellZ) {
		return (((long) cellX) << 32) | (cellZ & 0xFFFFFFFFL);
	}

	public static long cellKeyFor(double x, double z) {
		return packCell(Mth.floor(x) >> CELL_SHIFT, Mth.floor(z) >> CELL_SHIFT);
	}

	public void markDirty() {
		this.dirty = true;
	}

	public void clear() {
		recycleBuckets();
		this.dirty = true;
		this.builtSize = -1;
	}

	private void recycleBuckets() {
		if (this.buckets.isEmpty()) {
			return;
		}
		for (Object val : this.buckets.values()) {
			if (val instanceof ArrayList<?> list) {
				list.clear();
				if (this.freeLists.size() < 64) {
					@SuppressWarnings("unchecked")
					final ArrayList<ServerPlayer> recycled = (ArrayList<ServerPlayer>) list;
					this.freeLists.add(recycled);
				}
			}
		}
		this.buckets.clear();
	}

	public void ensureFresh(List<ServerPlayer> players) {
		final int count = players.size();
		if (!this.dirty && this.builtSize == count) {
			return;
		}
		recycleBuckets();
		for (int i = 0; i < count; i++) {
			final ServerPlayer p = players.get(i);
			final long key = cellKeyFor(p.getX(), p.getZ());
			((ServerPlayerGridAccess) p).lithiumoxide$setPlayerGridCellKey(key);
			final Object existing = this.buckets.get(key);
			if (existing == null) {
				this.buckets.put(key, p);
			} else if (existing instanceof ServerPlayer first) {
				final ArrayList<ServerPlayer> list = this.freeLists.isEmpty()
						? new ArrayList<>(4)
						: this.freeLists.remove(this.freeLists.size() - 1);
				list.add(first);
				list.add(p);
				this.buckets.put(key, list);
			} else {
				@SuppressWarnings("unchecked")
				final ArrayList<ServerPlayer> list = (ArrayList<ServerPlayer>) existing;
				list.add(p);
			}
		}
		this.builtSize = count;
		this.dirty = false;
	}

	public static void onPlayerMoved(ServerPlayer player, double x, double z) {
		final long newKey = cellKeyFor(x, z);
		final ServerPlayerGridAccess access = (ServerPlayerGridAccess) player;
		if (access.lithiumoxide$getPlayerGridCellKey() != newKey) {
			access.lithiumoxide$setPlayerGridCellKey(newKey);
			if (player.level() instanceof ServerLevelPlayerGridAccess levelAccess) {
				final PlayerSpatialGrid grid = levelAccess.lithiumoxide$getPlayerGrid();
				if (grid != null) {
					grid.markDirty();
				}
			}
		}
	}

	public static ServerPlayer findClosestVisiblePlayer(
			ServerLevel level,
			LivingEntity body,
			NearestVisibleLivingEntities visible,
			double maxDist,
			double maxDistSqr,
			boolean excludePassengers
	) {
		return findClosestVisiblePlayer(level, body, visible, maxDist, maxDistSqr, excludePassengers, null);
	}

	public static ServerPlayer findClosestVisiblePlayer(
			ServerLevel level,
			LivingEntity body,
			NearestVisibleLivingEntities visible,
			double maxDist,
			double maxDistSqr,
			boolean excludePassengers,
			Predicate<LivingEntity> extraFilter
	) {
		final List<ServerPlayer> players = level.players();
		final int count = players.size();
		if (count == 0) {
			return null;
		}
		if (count < BUCKET_THRESHOLD) {
			return findClosestVisibleDirect(level, body, visible, players, count, maxDistSqr, excludePassengers, extraFilter);
		}
		final PlayerSpatialGrid grid = ((ServerLevelPlayerGridAccess) level).lithiumoxide$getPlayerGrid();
		grid.ensureFresh(players);
		return grid.findClosestVisibleBucketed(level, body, visible, maxDist, maxDistSqr, excludePassengers, extraFilter);
	}

	private static ServerPlayer findClosestVisibleDirect(
			ServerLevel level,
			LivingEntity body,
			NearestVisibleLivingEntities visible,
			List<ServerPlayer> players,
			int count,
			double maxDistSqr,
			boolean excludePassengers,
			Predicate<LivingEntity> extraFilter
	) {
		final double bx = body.getX();
		final double by = body.getY();
		final double bz = body.getZ();
		ServerPlayer first = null;
		double firstDistSq = 0.0;
		ArrayList<ServerPlayer> matches = null;
		for (int i = 0; i < count; i++) {
			final ServerPlayer p = players.get(i);
			if (p == body || !p.isAlive()) {
				continue;
			}
			final double dSq = distSq(bx, by, bz, p);
			if (dSq > maxDistSqr) {
				continue;
			}
			if (excludePassengers && body.hasPassenger(p)) {
				continue;
			}
			if (extraFilter != null && !extraFilter.test(p)) {
				continue;
			}
			if (first == null) {
				first = p;
				firstDistSq = dSq;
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
		if (matches == null) {
			return testVisible(level, body, visible, first) ? first : null;
		}
		return pickClosestVisibleMatch(level, body, visible, matches, bx, by, bz, firstDistSq);
	}

	private ServerPlayer findClosestVisibleBucketed(
			ServerLevel level,
			LivingEntity body,
			NearestVisibleLivingEntities visible,
			double maxDist,
			double maxDistSqr,
			boolean excludePassengers,
			Predicate<LivingEntity> extraFilter
	) {
		final double bx = body.getX();
		final double by = body.getY();
		final double bz = body.getZ();
		final int minCx = Mth.floor(bx - maxDist) >> CELL_SHIFT;
		final int maxCx = Mth.floor(bx + maxDist) >> CELL_SHIFT;
		final int minCz = Mth.floor(bz - maxDist) >> CELL_SHIFT;
		final int maxCz = Mth.floor(bz + maxDist) >> CELL_SHIFT;

		if (minCx == maxCx && minCz == maxCz) {
			final Object bucket = this.buckets.get(packCell(minCx, minCz));
			if (bucket == null) {
				return null;
			}
			if (bucket instanceof ServerPlayer p) {
				if (p != body && p.isAlive()
						&& distSq(bx, by, bz, p) <= maxDistSqr
						&& (!excludePassengers || !body.hasPassenger(p))
						&& (extraFilter == null || extraFilter.test(p))
						&& testVisible(level, body, visible, p)) {
					return p;
				}
				return null;
			}
			@SuppressWarnings("unchecked")
			final ArrayList<ServerPlayer> list = (ArrayList<ServerPlayer>) bucket;
			return findClosestVisibleDirect(level, body, visible, list, list.size(), maxDistSqr, excludePassengers, extraFilter);
		}

		ServerPlayer first = null;
		double firstDistSq = 0.0;
		ArrayList<ServerPlayer> matches = null;
		for (int cx = minCx; cx <= maxCx; cx++) {
			for (int cz = minCz; cz <= maxCz; cz++) {
				final Object bucket = this.buckets.get(packCell(cx, cz));
				if (bucket == null) {
					continue;
				}
				if (bucket instanceof ServerPlayer p) {
					if (p == body || !p.isAlive()) {
						continue;
					}
					final double dSq = distSq(bx, by, bz, p);
					if (dSq > maxDistSqr || (excludePassengers && body.hasPassenger(p)) || (extraFilter != null && !extraFilter.test(p))) {
						continue;
					}
					if (first == null) {
						first = p;
						firstDistSq = dSq;
					} else {
						if (matches == null) {
							matches = new ArrayList<>(4);
							matches.add(first);
						}
						matches.add(p);
					}
				} else {
					@SuppressWarnings("unchecked")
					final ArrayList<ServerPlayer> list = (ArrayList<ServerPlayer>) bucket;
					for (int i = 0, n = list.size(); i < n; i++) {
						final ServerPlayer p = list.get(i);
						if (p == body || !p.isAlive()) {
							continue;
						}
						final double dSq = distSq(bx, by, bz, p);
						if (dSq > maxDistSqr || (excludePassengers && body.hasPassenger(p)) || (extraFilter != null && !extraFilter.test(p))) {
							continue;
						}
						if (first == null) {
							first = p;
							firstDistSq = dSq;
						} else {
							if (matches == null) {
								matches = new ArrayList<>(4);
								matches.add(first);
							}
							matches.add(p);
						}
					}
				}
			}
		}
		if (first == null) {
			return null;
		}
		if (matches == null) {
			return testVisible(level, body, visible, first) ? first : null;
		}
		return pickClosestVisibleMatch(level, body, visible, matches, bx, by, bz, firstDistSq);
	}

	private static ServerPlayer pickClosestVisibleMatch(
			ServerLevel level,
			LivingEntity body,
			NearestVisibleLivingEntities visible,
			ArrayList<ServerPlayer> matches,
			double bx,
			double by,
			double bz,
			double firstDistSq
	) {
		final int m = matches.size();
		if (m == 2) {
			final ServerPlayer a = matches.get(0);
			final ServerPlayer b = matches.get(1);
			final double db = distSq(bx, by, bz, b);
			final ServerPlayer closer;
			final ServerPlayer farther;
			if (Double.compare(firstDistSq, db) <= 0) {
				closer = a;
				farther = b;
			} else {
				closer = b;
				farther = a;
			}
			if (testVisible(level, body, visible, closer)) {
				return closer;
			}
			return testVisible(level, body, visible, farther) ? farther : null;
		}
		sortPlayersByDistance(matches, bx, by, bz);
		for (int i = 0; i < m; i++) {
			final ServerPlayer p = matches.get(i);
			if (testVisible(level, body, visible, p)) {
				return p;
			}
		}
		return null;
	}

	public static List<Player> findNearbyPlayersForSensor(
			ServerLevel level,
			LivingEntity body,
			double followDist
	) {
		final List<ServerPlayer> players = level.players();
		final int count = players.size();
		if (count == 0) {
			return List.of();
		}
		ArrayList<Player> nearby = null;
		if (count < BUCKET_THRESHOLD) {
			for (int i = 0; i < count; i++) {
				final ServerPlayer p = players.get(i);
				if (EntitySelector.NO_SPECTATORS.test(p) && body.closerThan(p, followDist)) {
					if (nearby == null) {
						nearby = new ArrayList<>(4);
					}
					nearby.add(p);
				}
			}
		} else {
			final PlayerSpatialGrid grid = ((ServerLevelPlayerGridAccess) level).lithiumoxide$getPlayerGrid();
			grid.ensureFresh(players);
			final double bx = body.getX();
			final double bz = body.getZ();
			final int minCx = Mth.floor(bx - followDist) >> CELL_SHIFT;
			final int maxCx = Mth.floor(bx + followDist) >> CELL_SHIFT;
			final int minCz = Mth.floor(bz - followDist) >> CELL_SHIFT;
			final int maxCz = Mth.floor(bz + followDist) >> CELL_SHIFT;
			for (int cx = minCx; cx <= maxCx; cx++) {
				for (int cz = minCz; cz <= maxCz; cz++) {
					final Object bucket = grid.buckets.get(packCell(cx, cz));
					if (bucket == null) {
						continue;
					}
					if (bucket instanceof ServerPlayer p) {
						if (EntitySelector.NO_SPECTATORS.test(p) && body.closerThan(p, followDist)) {
							if (nearby == null) {
								nearby = new ArrayList<>(4);
							}
							nearby.add(p);
						}
					} else {
						@SuppressWarnings("unchecked")
						final ArrayList<ServerPlayer> list = (ArrayList<ServerPlayer>) bucket;
						for (int i = 0, n = list.size(); i < n; i++) {
							final ServerPlayer p = list.get(i);
							if (EntitySelector.NO_SPECTATORS.test(p) && body.closerThan(p, followDist)) {
								if (nearby == null) {
									nearby = new ArrayList<>(4);
								}
								nearby.add(p);
							}
						}
					}
				}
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

	private static void sortPlayersByDistance(ArrayList<ServerPlayer> list, double bx, double by, double bz) {
		final int n = list.size();
		final double[] dists = new double[n];
		for (int i = 0; i < n; i++) {
			dists[i] = distSq(bx, by, bz, list.get(i));
		}
		for (int i = 1; i < n; i++) {
			final double keyD = dists[i];
			final ServerPlayer keyP = list.get(i);
			int j = i - 1;
			while (j >= 0 && Double.compare(dists[j], keyD) > 0) {
				dists[j + 1] = dists[j];
				list.set(j + 1, list.get(j));
				j--;
			}
			dists[j + 1] = keyD;
			list.set(j + 1, keyP);
		}
	}

	private static boolean testVisible(
			ServerLevel level,
			LivingEntity body,
			NearestVisibleLivingEntities visible,
			LivingEntity target
	) {
		if (visible instanceof NearestVisibleLivingEntitiesAccess access) {
			return access.lithiumoxide$testLineOfSight(target);
		}
		return Sensor.isEntityTargetable(level, body, target);
	}

	private static double distSq(double bx, double by, double bz, LivingEntity target) {
		final double dx = bx - target.getX();
		final double dy = by - target.getY();
		final double dz = bz - target.getZ();
		return dx * dx + dy * dy + dz * dz;
	}
}

package com.lithiumoxide.explosion;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Tracks the active {@link ExplosionCollisionGrid} on the main server thread during
 * {@code ServerExplosion.hurtEntities()}, supporting O(1) fast-path access and nested explosions.
 */
public final class ExplosionGridManager {
	private static final ExplosionCollisionGrid PRIMARY_GRID = new ExplosionCollisionGrid();
	private static final ThreadLocal<ArrayList<ExplosionCollisionGrid>> OVERFLOW_TL = ThreadLocal.withInitial(ArrayList::new);
	private static final AtomicInteger ACTIVE_COUNT = new AtomicInteger(0);

	private ExplosionGridManager() {
	}

	public static boolean hasActiveGrid() {
		return ACTIVE_COUNT.get() > 0;
	}

	public static boolean pushGrid(ServerLevel level, double centerX, double centerY, double centerZ) {
		final Thread current = Thread.currentThread();
		if (ACTIVE_COUNT.compareAndSet(0, 1)) {
			PRIMARY_GRID.bind(level, current, centerX, centerY, centerZ);
			return true;
		}
		final ArrayList<ExplosionCollisionGrid> overflow = OVERFLOW_TL.get();
		final ExplosionCollisionGrid grid = new ExplosionCollisionGrid();
		grid.bind(level, current, centerX, centerY, centerZ);
		overflow.add(grid);
		ACTIVE_COUNT.incrementAndGet();
		return true;
	}

	public static void popGrid(ServerLevel level) {
		final Thread current = Thread.currentThread();
		final ArrayList<ExplosionCollisionGrid> overflow = OVERFLOW_TL.get();
		if (!overflow.isEmpty()) {
			final int last = overflow.size() - 1;
			final ExplosionCollisionGrid top = overflow.get(last);
			if (top.boundLevel == level && top.mainThread == current) {
				top.unbind();
				overflow.remove(last);
				ACTIVE_COUNT.decrementAndGet();
				return;
			}
		}
		if (PRIMARY_GRID.boundLevel == level && PRIMARY_GRID.mainThread == current) {
			PRIMARY_GRID.unbind();
			ACTIVE_COUNT.decrementAndGet();
		}
	}

	public static ExplosionCollisionGrid getActiveGrid(ServerLevel level) {
		final int count = ACTIVE_COUNT.get();
		if (count <= 0) {
			return null;
		}
		final Thread current = Thread.currentThread();
		if (count == 1 && PRIMARY_GRID.boundLevel == level && PRIMARY_GRID.mainThread == current) {
			return PRIMARY_GRID;
		}
		final ArrayList<ExplosionCollisionGrid> overflow = OVERFLOW_TL.get();
		for (int i = overflow.size() - 1; i >= 0; i--) {
			final ExplosionCollisionGrid grid = overflow.get(i);
			if (grid.boundLevel == level && grid.mainThread == current) {
				return grid;
			}
		}
		if (PRIMARY_GRID.boundLevel == level && PRIMARY_GRID.mainThread == current) {
			return PRIMARY_GRID;
		}
		return null;
	}

	public static void onBlockChanged(Level level, int x, int y, int z) {
		final int count = ACTIVE_COUNT.get();
		if (count <= 0 || !(level instanceof ServerLevel)) {
			return;
		}
		final Thread current = Thread.currentThread();
		if (PRIMARY_GRID.boundLevel == level && PRIMARY_GRID.mainThread == current) {
			PRIMARY_GRID.onBlockChanged(x, y, z);
		}
		if (count > 1) {
			final ArrayList<ExplosionCollisionGrid> overflow = OVERFLOW_TL.get();
			for (int i = 0, n = overflow.size(); i < n; i++) {
				final ExplosionCollisionGrid grid = overflow.get(i);
				if (grid.boundLevel == level && grid.mainThread == current) {
					grid.onBlockChanged(x, y, z);
				}
			}
		}
	}
}

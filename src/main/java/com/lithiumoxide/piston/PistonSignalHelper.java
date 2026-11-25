package com.lithiumoxide.piston;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.SignalGetter;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Zero-allocation, inlined implementation of {@code PistonBaseBlock#getNeighborSignal}
 * preserving 100% vanilla redstone connectivity, quasiconnectivity, and scan order.
 */
public final class PistonSignalHelper {
	private static final Direction[] DIRECTIONS = Direction.values();

	private static final BlockPos.MutableBlockPos MAIN_CHECK_POS = new BlockPos.MutableBlockPos();
	private static final BlockPos.MutableBlockPos MAIN_DIRECT_POS = new BlockPos.MutableBlockPos();
	private static boolean mainInUse;

	private PistonSignalHelper() {
	}

	public static boolean getNeighborSignal(SignalGetter signalGetter, BlockPos pos, Direction pistonFacing) {
		if (!(signalGetter instanceof ServerLevel serverLevel) || !serverLevel.getServer().isSameThread()) {
			return fallbackGetNeighborSignal(signalGetter, pos, pistonFacing);
		}
		if (mainInUse) {
			return scanWithScratch(signalGetter, pos, pistonFacing, new BlockPos.MutableBlockPos(), new BlockPos.MutableBlockPos());
		}
		mainInUse = true;
		try {
			return scanWithScratch(signalGetter, pos, pistonFacing, MAIN_CHECK_POS, MAIN_DIRECT_POS);
		} finally {
			mainInUse = false;
		}
	}

	private static boolean scanWithScratch(
			SignalGetter level,
			BlockPos pos,
			Direction pistonFacing,
			BlockPos.MutableBlockPos checkPos,
			BlockPos.MutableBlockPos directPos
	) {
		final int px = pos.getX();
		final int py = pos.getY();
		final int pz = pos.getZ();

		for (int i = 0; i < DIRECTIONS.length; i++) {
			final Direction dir = DIRECTIONS[i];
			if (dir != pistonFacing
					&& hasSignalAt(level, px + dir.getStepX(), py + dir.getStepY(), pz + dir.getStepZ(), dir, checkPos, directPos)) {
				return true;
			}
		}

		if (hasSignalAt(level, px, py, pz, Direction.DOWN, checkPos, directPos)) {
			return true;
		}

		final int ay = py + 1;
		for (int i = 0; i < DIRECTIONS.length; i++) {
			final Direction dir = DIRECTIONS[i];
			if (dir != Direction.DOWN
					&& hasSignalAt(level, px + dir.getStepX(), ay + dir.getStepY(), pz + dir.getStepZ(), dir, checkPos, directPos)) {
				return true;
			}
		}

		return false;
	}

	private static boolean hasSignalAt(
			SignalGetter level,
			int x,
			int y,
			int z,
			Direction dir,
			BlockPos.MutableBlockPos pos,
			BlockPos.MutableBlockPos directScratch
	) {
		pos.set(x, y, z);
		final BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return false;
		}
		if (state.getSignal(level, pos, dir) > 0) {
			return true;
		}
		if (!state.isRedstoneConductor(level, pos)) {
			return false;
		}
		return hasDirectSignalTo(level, x, y, z, directScratch);
	}

	private static boolean hasDirectSignalTo(
			SignalGetter level,
			int x,
			int y,
			int z,
			BlockPos.MutableBlockPos pos
	) {
		if (hasDirectFrom(level, pos.set(x, y - 1, z), Direction.DOWN)) {
			return true;
		}
		if (hasDirectFrom(level, pos.set(x, y + 1, z), Direction.UP)) {
			return true;
		}
		if (hasDirectFrom(level, pos.set(x, y, z - 1), Direction.NORTH)) {
			return true;
		}
		if (hasDirectFrom(level, pos.set(x, y, z + 1), Direction.SOUTH)) {
			return true;
		}
		if (hasDirectFrom(level, pos.set(x - 1, y, z), Direction.WEST)) {
			return true;
		}
		return hasDirectFrom(level, pos.set(x + 1, y, z), Direction.EAST);
	}

	private static boolean hasDirectFrom(SignalGetter level, BlockPos.MutableBlockPos pos, Direction dir) {
		final BlockState state = level.getBlockState(pos);
		return !state.isAir() && state.getDirectSignal(level, pos, dir) > 0;
	}

	private static boolean fallbackGetNeighborSignal(SignalGetter level, BlockPos pos, Direction pistonFacing) {
		for (int i = 0; i < DIRECTIONS.length; i++) {
			final Direction dir = DIRECTIONS[i];
			if (dir != pistonFacing && level.hasSignal(pos.relative(dir), dir)) {
				return true;
			}
		}
		if (level.hasSignal(pos, Direction.DOWN)) {
			return true;
		}
		final BlockPos above = pos.above();
		for (int i = 0; i < DIRECTIONS.length; i++) {
			final Direction dir = DIRECTIONS[i];
			if (dir != Direction.DOWN && level.hasSignal(above.relative(dir), dir)) {
				return true;
			}
		}
		return false;
	}
}

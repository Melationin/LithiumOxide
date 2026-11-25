package com.lithiumoxide.piston;

import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonHeadBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.PistonType;

/**
 * Precomputed lookup tables for fixed {@code MOVING_PISTON} and {@code PISTON_HEAD}
 * block states so piston extensions, retractions, and moving-block collision checks
 * avoid repeated chained {@code setValue(...)} state-table scans.
 */
public final class PistonStateCache {
	private static final class Tables {
		static final BlockState AIR = Blocks.AIR.defaultBlockState();
		static final BlockState[] MOVING_DEFAULT = new BlockState[6];
		static final BlockState[] MOVING_STICKY = new BlockState[6];
		// Index: (shortFlag ? 12 : 0) + (stickyFlag ? 6 : 0) + dir.get3DDataValue()
		static final BlockState[] PISTON_HEAD = new BlockState[24];

		static {
			final BlockState movingBase = Blocks.MOVING_PISTON.defaultBlockState();
			final BlockState headBase = Blocks.PISTON_HEAD.defaultBlockState();
			for (int d = 0; d < 6; d++) {
				final Direction dir = Direction.from3DDataValue(d);
				MOVING_DEFAULT[d] = movingBase
						.setValue(MovingPistonBlock.FACING, dir)
						.setValue(MovingPistonBlock.TYPE, PistonType.DEFAULT);
				MOVING_STICKY[d] = movingBase
						.setValue(MovingPistonBlock.FACING, dir)
						.setValue(MovingPistonBlock.TYPE, PistonType.STICKY);

				PISTON_HEAD[d] = headBase
						.setValue(PistonHeadBlock.FACING, dir)
						.setValue(PistonHeadBlock.TYPE, PistonType.DEFAULT)
						.setValue(PistonHeadBlock.SHORT, Boolean.FALSE);
				PISTON_HEAD[6 + d] = headBase
						.setValue(PistonHeadBlock.FACING, dir)
						.setValue(PistonHeadBlock.TYPE, PistonType.STICKY)
						.setValue(PistonHeadBlock.SHORT, Boolean.FALSE);
				PISTON_HEAD[12 + d] = headBase
						.setValue(PistonHeadBlock.FACING, dir)
						.setValue(PistonHeadBlock.TYPE, PistonType.DEFAULT)
						.setValue(PistonHeadBlock.SHORT, Boolean.TRUE);
				PISTON_HEAD[18 + d] = headBase
						.setValue(PistonHeadBlock.FACING, dir)
						.setValue(PistonHeadBlock.TYPE, PistonType.STICKY)
						.setValue(PistonHeadBlock.SHORT, Boolean.TRUE);
			}
		}

		private Tables() {
		}
	}

	private PistonStateCache() {
	}

	public static BlockState air() {
		return Tables.AIR;
	}

	public static BlockState getMovingPiston(Direction facing, boolean isSticky) {
		final int d = facing.get3DDataValue();
		return isSticky ? Tables.MOVING_STICKY[d] : Tables.MOVING_DEFAULT[d];
	}

	public static BlockState getPistonHead(boolean isShort, boolean isSticky, Direction facing) {
		final int idx = (isShort ? 12 : 0) + (isSticky ? 6 : 0) + facing.get3DDataValue();
		return Tables.PISTON_HEAD[idx];
	}
}

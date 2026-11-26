package com.lithiumoxide.shape;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.NeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;

import java.util.function.Consumer;

/**
 * Pooled {@link CollectingNeighborUpdater.NeighborUpdates} entries for NC ({@code Multi},
 * {@code Simple}, {@code Full}) and single-direction {@code Shape} updates.
 *
 * <p>Avoids per-update entry allocations and defers {@link BlockPos} materialization until
 * a target block actually overrides {@code neighborChanged} or {@code updateShape}.
 */
public final class PooledNeighborUpdates {
	private PooledNeighborUpdates() {
	}

	public static final class Multi implements CollectingNeighborUpdater.NeighborUpdates {
		private FastShapeLevelAccess fastLevel;
		private int sx;
		private int sy;
		private int sz;
		private Block sourceBlock;
		private Orientation orientation;
		private Direction skipDirection;
		private int idx;
		private boolean redstoneExperiments;

		public void init(
				FastShapeLevelAccess fastLevel,
				int sx,
				int sy,
				int sz,
				Block sourceBlock,
				Orientation orientation,
				Direction skipDirection,
				int startIdx,
				boolean redstoneExperiments
		) {
			this.fastLevel = fastLevel;
			this.sx = sx;
			this.sy = sy;
			this.sz = sz;
			this.sourceBlock = sourceBlock;
			this.orientation = orientation;
			this.skipDirection = skipDirection;
			this.idx = startIdx;
			this.redstoneExperiments = redstoneExperiments;
		}

		@Override
		public boolean runNext(Level level) {
			while (this.idx < 6) {
				final int d = this.idx++;
				final Direction dir = ShapeDirections.ORDER[d];
				if (dir == this.skipDirection) {
					continue;
				}
				final int nx = this.sx + ShapeDirections.DX[d];
				final int ny = this.sy + ShapeDirections.DY[d];
				final int nz = this.sz + ShapeDirections.DZ[d];
				final BlockState target;
				BlockPos targetPos = null;
				if (this.fastLevel != null) {
					target = this.fastLevel.lithiumoxide$getBlockStateXYZ(nx, ny, nz);
				} else {
					targetPos = new BlockPos(nx, ny, nz);
					target = level.getBlockState(targetPos);
				}
				if (!BlockShapeClassifier.needsNeighborChanged(target.getBlock())) {
					continue;
				}
				Orientation dirOrientation = null;
				if (this.redstoneExperiments) {
					if (this.orientation == null) {
						this.orientation = ExperimentalRedstoneUtils.initialOrientation(
								level,
								this.skipDirection == null ? null : this.skipDirection.getOpposite(),
								null
						);
					}
					dirOrientation = this.orientation.withFront(dir);
				}
				if (targetPos == null) {
					targetPos = new BlockPos(nx, ny, nz);
				}
				NeighborUpdater.executeUpdate(level, target, targetPos, this.sourceBlock, dirOrientation, false);
				if (this.idx < 6 && ShapeDirections.ORDER[this.idx] == this.skipDirection) {
					this.idx++;
				}
				if (this.idx < 6) {
					return true;
				}
				this.clearRefs();
				return false;
			}
			this.clearRefs();
			return false;
		}

		@Override
		public void forEachUpdatedPos(Consumer<BlockPos> consumer) {
			for (int d = 0; d < 6; d++) {
				if (ShapeDirections.ORDER[d] == this.skipDirection) {
					continue;
				}
				consumer.accept(new BlockPos(
						this.sx + ShapeDirections.DX[d],
						this.sy + ShapeDirections.DY[d],
						this.sz + ShapeDirections.DZ[d]
				));
			}
		}

		public void clearRefs() {
			this.fastLevel = null;
			this.sourceBlock = null;
			this.orientation = null;
			this.skipDirection = null;
		}
	}

	public static final class Simple implements CollectingNeighborUpdater.NeighborUpdates {
		private FastShapeLevelAccess fastLevel;
		private int x;
		private int y;
		private int z;
		private BlockPos pos;
		private Block block;
		private Orientation orientation;

		public void init(
				FastShapeLevelAccess fastLevel,
				BlockPos pos,
				Block block,
				Orientation orientation
		) {
			this.fastLevel = fastLevel;
			this.x = pos.getX();
			this.y = pos.getY();
			this.z = pos.getZ();
			this.pos = pos.getClass() == BlockPos.class ? pos : null;
			this.block = block;
			this.orientation = orientation;
		}

		@Override
		public boolean runNext(Level level) {
			final BlockState state;
			BlockPos targetPos = this.pos;
			if (this.fastLevel != null) {
				state = this.fastLevel.lithiumoxide$getBlockStateXYZ(this.x, this.y, this.z);
			} else {
				if (targetPos == null) {
					targetPos = new BlockPos(this.x, this.y, this.z);
				}
				state = level.getBlockState(targetPos);
			}
			if (BlockShapeClassifier.needsNeighborChanged(state.getBlock())) {
				if (targetPos == null) {
					targetPos = new BlockPos(this.x, this.y, this.z);
				}
				NeighborUpdater.executeUpdate(level, state, targetPos, this.block, this.orientation, false);
			}
			this.clearRefs();
			return false;
		}

		@Override
		public void forEachUpdatedPos(Consumer<BlockPos> consumer) {
			consumer.accept(this.pos != null ? this.pos : new BlockPos(this.x, this.y, this.z));
		}

		public void clearRefs() {
			this.fastLevel = null;
			this.pos = null;
			this.block = null;
			this.orientation = null;
		}
	}

	public static final class Full implements CollectingNeighborUpdater.NeighborUpdates {
		private BlockState state;
		private int x;
		private int y;
		private int z;
		private BlockPos pos;
		private Block block;
		private Orientation orientation;
		private boolean movedByPiston;

		public void init(
				BlockState state,
				BlockPos pos,
				Block block,
				Orientation orientation,
				boolean movedByPiston
		) {
			this.state = state;
			this.x = pos.getX();
			this.y = pos.getY();
			this.z = pos.getZ();
			this.pos = pos.getClass() == BlockPos.class ? pos : null;
			this.block = block;
			this.orientation = orientation;
			this.movedByPiston = movedByPiston;
		}

		@Override
		public boolean runNext(Level level) {
			final BlockPos targetPos = this.pos != null ? this.pos : new BlockPos(this.x, this.y, this.z);
			NeighborUpdater.executeUpdate(level, this.state, targetPos, this.block, this.orientation, this.movedByPiston);
			this.clearRefs();
			return false;
		}

		@Override
		public void forEachUpdatedPos(Consumer<BlockPos> consumer) {
			consumer.accept(this.pos != null ? this.pos : new BlockPos(this.x, this.y, this.z));
		}

		public void clearRefs() {
			this.state = null;
			this.pos = null;
			this.block = null;
			this.orientation = null;
		}
	}

	public static final class Shape implements CollectingNeighborUpdater.NeighborUpdates {
		private FastShapeLevelAccess fastLevel;
		private Direction direction;
		private BlockState neighborState;
		private int px;
		private int py;
		private int pz;
		private BlockPos pos;
		private int nx;
		private int ny;
		private int nz;
		private BlockPos neighborPos;
		private int updateFlags;
		private int updateLimit;

		public void init(
				FastShapeLevelAccess fastLevel,
				Direction direction,
				BlockState neighborState,
				BlockPos pos,
				BlockPos neighborPos,
				int updateFlags,
				int updateLimit
		) {
			this.fastLevel = fastLevel;
			this.direction = direction;
			this.neighborState = neighborState;
			this.px = pos.getX();
			this.py = pos.getY();
			this.pz = pos.getZ();
			this.pos = pos.getClass() == BlockPos.class ? pos : null;
			this.nx = neighborPos.getX();
			this.ny = neighborPos.getY();
			this.nz = neighborPos.getZ();
			this.neighborPos = neighborPos.getClass() == BlockPos.class ? neighborPos : null;
			this.updateFlags = updateFlags;
			this.updateLimit = updateLimit;
		}

		@Override
		public boolean runNext(Level level) {
			final BlockState target;
			BlockPos targetPos = this.pos;
			if (this.fastLevel != null) {
				target = this.fastLevel.lithiumoxide$getBlockStateXYZ(this.px, this.py, this.pz);
			} else {
				if (targetPos == null) {
					targetPos = new BlockPos(this.px, this.py, this.pz);
				}
				target = level.getBlockState(targetPos);
			}
			if (BlockShapeClassifier.needsShapeUpdate(target.getBlock())
					&& ((this.updateFlags & 128) == 0 || !target.is(Blocks.REDSTONE_WIRE))) {
				if (targetPos == null) {
					targetPos = new BlockPos(this.px, this.py, this.pz);
				}
				final BlockPos srcPos = this.neighborPos != null ? this.neighborPos : new BlockPos(this.nx, this.ny, this.nz);
				NeighborUpdater.executeShapeUpdate(
						level,
						this.direction,
						targetPos,
						srcPos,
						this.neighborState,
						this.updateFlags,
						this.updateLimit
				);
			}
			this.clearRefs();
			return false;
		}

		@Override
		public void forEachUpdatedPos(Consumer<BlockPos> consumer) {
			consumer.accept(this.pos != null ? this.pos : new BlockPos(this.px, this.py, this.pz));
		}

		public void clearRefs() {
			this.fastLevel = null;
			this.direction = null;
			this.neighborState = null;
			this.pos = null;
			this.neighborPos = null;
		}
	}
}

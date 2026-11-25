package com.lithiumoxide.shape;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import net.minecraft.world.level.redstone.NeighborUpdater;

import java.util.function.Consumer;

/**
 * Pooled single-entry six-way shape update batch using raw {@code (x, y, z)} integer coordinates.
 * Used when {@code CollectingNeighborUpdater} is already inside a cascade ({@code count > 0}),
 * materializing {@link BlockPos} objects only when a neighbor actually overrides {@code updateShape}.
 */
public final class SixWayShapeUpdate implements CollectingNeighborUpdater.NeighborUpdates {
	private FastShapeLevelAccess fastLevel;
	private int sx;
	private int sy;
	private int sz;
	private BlockPos srcPos;
	private BlockState srcState;
	private int flags;
	private int limit;
	private int idx;

	public void init(
			FastShapeLevelAccess fastLevel,
			int sx,
			int sy,
			int sz,
			BlockPos srcImmutableOrNull,
			BlockState srcState,
			int flags,
			int limit
	) {
		this.fastLevel = fastLevel;
		this.sx = sx;
		this.sy = sy;
		this.sz = sz;
		this.srcPos = srcImmutableOrNull;
		this.srcState = srcState;
		this.flags = flags;
		this.limit = limit;
		this.idx = 0;
	}

	@Override
	public boolean runNext(Level level) {
		while (this.idx < 6) {
			final int d = this.idx++;
			final int nx = this.sx + ShapeDirections.DX[d];
			final int ny = this.sy + ShapeDirections.DY[d];
			final int nz = this.sz + ShapeDirections.DZ[d];
			final BlockState target = this.fastLevel.lithiumoxide$getBlockStateXYZ(nx, ny, nz);
			if (!BlockShapeClassifier.needsShapeUpdate(target.getBlock())) {
				continue;
			}
			if ((this.flags & 128) != 0 && target.is(Blocks.REDSTONE_WIRE)) {
				continue;
			}
			if (this.srcPos == null) {
				this.srcPos = new BlockPos(this.sx, this.sy, this.sz);
			}
			final BlockPos targetPos = new BlockPos(nx, ny, nz);
			NeighborUpdater.executeShapeUpdate(
					level,
					ShapeDirections.OPPOSITE[d],
					targetPos,
					this.srcPos,
					this.srcState,
					this.flags,
					this.limit
			);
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
		for (int d = this.idx; d < 6; d++) {
			consumer.accept(new BlockPos(
					this.sx + ShapeDirections.DX[d],
					this.sy + ShapeDirections.DY[d],
					this.sz + ShapeDirections.DZ[d]
			));
		}
	}

	private void clearRefs() {
		this.fastLevel = null;
		this.srcPos = null;
		this.srcState = null;
	}
}

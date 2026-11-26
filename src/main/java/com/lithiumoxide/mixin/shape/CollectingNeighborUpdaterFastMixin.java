package com.lithiumoxide.mixin.shape;

import com.lithiumoxide.shape.BlockShapeClassifier;
import com.lithiumoxide.shape.FastShapeLevelAccess;
import com.lithiumoxide.shape.FastShapeUpdaterAccess;
import com.lithiumoxide.shape.PooledNeighborUpdates;
import com.lithiumoxide.shape.ShapeDirections;
import com.lithiumoxide.shape.SixWayShapeUpdate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.NeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Consumer;

/**
 * Allocation-free {@code (x, y, z)} pruning and pooled update entries on
 * {@link CollectingNeighborUpdater} for both PP shape updates and NC neighbor updates.
 *
 * <p>Uses {@link Overwrite} directly on the four entry points and {@code runUpdates()} to
 * eliminate Mixin {@code CallbackInfo} and {@code @WrapMethod} lambda allocations on hot paths.
 */
@Mixin(CollectingNeighborUpdater.class)
public abstract class CollectingNeighborUpdaterFastMixin implements FastShapeUpdaterAccess {
	@Unique
	private static final int LITHIUMOXIDE$SIX_WAY_POOL_SIZE = 128;
	@Unique
	private static final int LITHIUMOXIDE$MULTI_POOL_SIZE = 128;
	@Unique
	private static final int LITHIUMOXIDE$SIMPLE_POOL_SIZE = 128;
	@Unique
	private static final int LITHIUMOXIDE$FULL_POOL_SIZE = 64;
	@Unique
	private static final int LITHIUMOXIDE$SHAPE_POOL_SIZE = 64;

	@Shadow
	@Final
	private Level level;

	@Shadow
	@Final
	private int maxChainedNeighborUpdates;

	@Shadow
	@Final
	private ArrayDeque<CollectingNeighborUpdater.NeighborUpdates> stack;

	@Shadow
	@Final
	private List<CollectingNeighborUpdater.NeighborUpdates> addedThisLayer;

	@Shadow
	private int count;

	@Shadow
	private Consumer<BlockPos> debugListener;

	@Shadow
	private void addAndRun(BlockPos pos, CollectingNeighborUpdater.NeighborUpdates entry) {
		throw new AssertionError();
	}

	@Unique
	private final SixWayShapeUpdate[] lithiumoxide$sixWayPool = new SixWayShapeUpdate[LITHIUMOXIDE$SIX_WAY_POOL_SIZE];
	@Unique
	private int lithiumoxide$sixWayCursor;

	@Unique
	private final PooledNeighborUpdates.Multi[] lithiumoxide$multiPool = new PooledNeighborUpdates.Multi[LITHIUMOXIDE$MULTI_POOL_SIZE];
	@Unique
	private int lithiumoxide$multiCursor;

	@Unique
	private final PooledNeighborUpdates.Simple[] lithiumoxide$simplePool = new PooledNeighborUpdates.Simple[LITHIUMOXIDE$SIMPLE_POOL_SIZE];
	@Unique
	private int lithiumoxide$simpleCursor;

	@Unique
	private final PooledNeighborUpdates.Full[] lithiumoxide$fullPool = new PooledNeighborUpdates.Full[LITHIUMOXIDE$FULL_POOL_SIZE];
	@Unique
	private int lithiumoxide$fullCursor;

	@Unique
	private final PooledNeighborUpdates.Shape[] lithiumoxide$shapePool = new PooledNeighborUpdates.Shape[LITHIUMOXIDE$SHAPE_POOL_SIZE];
	@Unique
	private int lithiumoxide$shapeCursor;

	// 0 = unknown, 1 = false, 2 = true
	@Unique
	private byte lithiumoxide$redstoneExpState;

	@Unique
	private void lithiumoxide$resetPools() {
		this.lithiumoxide$sixWayCursor = 0;
		this.lithiumoxide$multiCursor = 0;
		this.lithiumoxide$simpleCursor = 0;
		this.lithiumoxide$fullCursor = 0;
		this.lithiumoxide$shapeCursor = 0;
	}

	@Unique
	private void lithiumoxide$resetPoolsAndClear() {
		for (int i = 0; i < this.lithiumoxide$sixWayCursor; i++) {
			this.lithiumoxide$sixWayPool[i].clearRefs();
		}
		for (int i = 0; i < this.lithiumoxide$multiCursor; i++) {
			this.lithiumoxide$multiPool[i].clearRefs();
		}
		for (int i = 0; i < this.lithiumoxide$simpleCursor; i++) {
			this.lithiumoxide$simplePool[i].clearRefs();
		}
		for (int i = 0; i < this.lithiumoxide$fullCursor; i++) {
			this.lithiumoxide$fullPool[i].clearRefs();
		}
		for (int i = 0; i < this.lithiumoxide$shapeCursor; i++) {
			this.lithiumoxide$shapePool[i].clearRefs();
		}
		this.lithiumoxide$resetPools();
	}

	@Unique
	private boolean lithiumoxide$hasRedstoneExperiments() {
		byte state = this.lithiumoxide$redstoneExpState;
		if (state == 0) {
			state = this.level.enabledFeatures().contains(FeatureFlags.REDSTONE_EXPERIMENTS) ? (byte) 2 : (byte) 1;
			this.lithiumoxide$redstoneExpState = state;
		}
		return state == 2;
	}

	@Unique
	private SixWayShapeUpdate lithiumoxide$acquireSixWay() {
		final int cursor = this.lithiumoxide$sixWayCursor;
		if (cursor < LITHIUMOXIDE$SIX_WAY_POOL_SIZE) {
			this.lithiumoxide$sixWayCursor = cursor + 1;
			SixWayShapeUpdate existing = this.lithiumoxide$sixWayPool[cursor];
			if (existing == null) {
				existing = new SixWayShapeUpdate();
				this.lithiumoxide$sixWayPool[cursor] = existing;
			}
			return existing;
		}
		return new SixWayShapeUpdate();
	}

	@Unique
	private PooledNeighborUpdates.Multi lithiumoxide$acquireMulti() {
		final int cursor = this.lithiumoxide$multiCursor;
		if (cursor < LITHIUMOXIDE$MULTI_POOL_SIZE) {
			this.lithiumoxide$multiCursor = cursor + 1;
			PooledNeighborUpdates.Multi existing = this.lithiumoxide$multiPool[cursor];
			if (existing == null) {
				existing = new PooledNeighborUpdates.Multi();
				this.lithiumoxide$multiPool[cursor] = existing;
			}
			return existing;
		}
		return new PooledNeighborUpdates.Multi();
	}

	@Unique
	private PooledNeighborUpdates.Simple lithiumoxide$acquireSimple() {
		final int cursor = this.lithiumoxide$simpleCursor;
		if (cursor < LITHIUMOXIDE$SIMPLE_POOL_SIZE) {
			this.lithiumoxide$simpleCursor = cursor + 1;
			PooledNeighborUpdates.Simple existing = this.lithiumoxide$simplePool[cursor];
			if (existing == null) {
				existing = new PooledNeighborUpdates.Simple();
				this.lithiumoxide$simplePool[cursor] = existing;
			}
			return existing;
		}
		return new PooledNeighborUpdates.Simple();
	}

	@Unique
	private PooledNeighborUpdates.Full lithiumoxide$acquireFull() {
		final int cursor = this.lithiumoxide$fullCursor;
		if (cursor < LITHIUMOXIDE$FULL_POOL_SIZE) {
			this.lithiumoxide$fullCursor = cursor + 1;
			PooledNeighborUpdates.Full existing = this.lithiumoxide$fullPool[cursor];
			if (existing == null) {
				existing = new PooledNeighborUpdates.Full();
				this.lithiumoxide$fullPool[cursor] = existing;
			}
			return existing;
		}
		return new PooledNeighborUpdates.Full();
	}

	@Unique
	private PooledNeighborUpdates.Shape lithiumoxide$acquireShape() {
		final int cursor = this.lithiumoxide$shapeCursor;
		if (cursor < LITHIUMOXIDE$SHAPE_POOL_SIZE) {
			this.lithiumoxide$shapeCursor = cursor + 1;
			PooledNeighborUpdates.Shape existing = this.lithiumoxide$shapePool[cursor];
			if (existing == null) {
				existing = new PooledNeighborUpdates.Shape();
				this.lithiumoxide$shapePool[cursor] = existing;
			}
			return existing;
		}
		return new PooledNeighborUpdates.Shape();
	}

	/**
	 * @author LithiumOxide
	 * @reason Reset pooled update entry cursors without CallbackInfo/lambda overhead.
	 */
	@Overwrite
	private void runUpdates() {
		try {
			while (!this.stack.isEmpty() || !this.addedThisLayer.isEmpty()) {
				for (int i = this.addedThisLayer.size() - 1; i >= 0; i--) {
					this.stack.push(this.addedThisLayer.get(i));
				}
				this.addedThisLayer.clear();
				final CollectingNeighborUpdater.NeighborUpdates entry = this.stack.peek();
				if (this.debugListener != null) {
					entry.forEachUpdatedPos(this.debugListener);
				}
				while (this.addedThisLayer.isEmpty()) {
					if (!entry.runNext(this.level)) {
						this.stack.pop();
						break;
					}
				}
			}
			this.stack.clear();
			this.addedThisLayer.clear();
			this.count = 0;
			this.lithiumoxide$resetPools();
		} catch (Throwable t) {
			this.stack.clear();
			this.addedThisLayer.clear();
			this.count = 0;
			this.lithiumoxide$resetPoolsAndClear();
			throw t;
		}
	}

	/**
	 * @author LithiumOxide
	 * @reason Coordinate-first NC neighbor pruning and pooled MultiNeighborUpdate without CallbackInfo/lambda overhead.
	 */
	@Overwrite
	public void updateNeighborsAtExceptFromFacing(
			BlockPos pos,
			Block sourceBlock,
			Direction skipDirection,
			Orientation orientation
	) {
		final int sx = pos.getX();
		final int sy = pos.getY();
		final int sz = pos.getZ();
		final boolean redstoneExp = this.lithiumoxide$hasRedstoneExperiments();
		final FastShapeLevelAccess fastLevel = this.level instanceof FastShapeLevelAccess fl ? fl : null;

		if (this.debugListener == null
				&& fastLevel != null
				&& (this.maxChainedNeighborUpdates < 0 || this.count < this.maxChainedNeighborUpdates)) {
			if (this.count == 0 && this.stack.isEmpty() && this.addedThisLayer.isEmpty()) {
				Orientation resolvedOrientation = orientation;
				boolean started = false;
				try {
					for (int d = 0; d < 6; d++) {
						final Direction dir = ShapeDirections.ORDER[d];
						if (dir == skipDirection) {
							continue;
						}
						final int nx = sx + ShapeDirections.DX[d];
						final int ny = sy + ShapeDirections.DY[d];
						final int nz = sz + ShapeDirections.DZ[d];
						final BlockState target = fastLevel.lithiumoxide$getBlockStateXYZ(nx, ny, nz);
						if (!BlockShapeClassifier.needsNeighborChanged(target.getBlock())) {
							continue;
						}
						Orientation dirOrientation = null;
						if (redstoneExp) {
							if (resolvedOrientation == null) {
								resolvedOrientation = ExperimentalRedstoneUtils.initialOrientation(
										this.level,
										skipDirection == null ? null : skipDirection.getOpposite(),
										null
								);
							}
							dirOrientation = resolvedOrientation.withFront(dir);
						}
						if (!started) {
							started = true;
							this.count = 1;
						}
						final BlockPos targetPos = new BlockPos(nx, ny, nz);
						NeighborUpdater.executeUpdate(this.level, target, targetPos, sourceBlock, dirOrientation, false);
						if (!this.addedThisLayer.isEmpty() || !this.stack.isEmpty()) {
							int nextIdx = d + 1;
							if (nextIdx < 6 && ShapeDirections.ORDER[nextIdx] == skipDirection) {
								nextIdx++;
							}
							if (nextIdx < 6) {
								final PooledNeighborUpdates.Multi rest = this.lithiumoxide$acquireMulti();
								rest.init(fastLevel, sx, sy, sz, sourceBlock, resolvedOrientation, skipDirection, nextIdx, redstoneExp);
								this.stack.push(rest);
							}
							this.runUpdates();
							return;
						}
					}
					if (started) {
						this.count = 0;
						this.lithiumoxide$resetPools();
					}
				} catch (Throwable t) {
					this.stack.clear();
					this.addedThisLayer.clear();
					this.count = 0;
					this.lithiumoxide$resetPoolsAndClear();
					throw t;
				}
				return;
			}

			final int firstIdx = ShapeDirections.ORDER[0] == skipDirection ? 1 : 0;
			final PooledNeighborUpdates.Multi entry = this.lithiumoxide$acquireMulti();
			entry.init(fastLevel, sx, sy, sz, sourceBlock, orientation, skipDirection, firstIdx, redstoneExp);
			this.count++;
			this.addedThisLayer.add(entry);
			return;
		}

		final int firstIdx = ShapeDirections.ORDER[0] == skipDirection ? 1 : 0;
		final PooledNeighborUpdates.Multi entry = this.lithiumoxide$acquireMulti();
		entry.init(fastLevel, sx, sy, sz, sourceBlock, orientation, skipDirection, firstIdx, redstoneExp);
		this.addAndRun(pos, entry);
	}

	/**
	 * @author LithiumOxide
	 * @reason Coordinate-first single NC pruning and pooled SimpleNeighborUpdate without CallbackInfo/lambda overhead.
	 */
	@Overwrite
	public void neighborChanged(BlockPos pos, Block sourceBlock, Orientation orientation) {
		final FastShapeLevelAccess fastLevel = this.level instanceof FastShapeLevelAccess fl ? fl : null;
		if (this.debugListener == null
				&& fastLevel != null
				&& (this.maxChainedNeighborUpdates < 0 || this.count < this.maxChainedNeighborUpdates)) {
			if (this.count == 0 && this.stack.isEmpty() && this.addedThisLayer.isEmpty()) {
				final BlockState target = fastLevel.lithiumoxide$getBlockStateXYZ(pos.getX(), pos.getY(), pos.getZ());
				if (!BlockShapeClassifier.needsNeighborChanged(target.getBlock())) {
					return;
				}
				this.count = 1;
				try {
					NeighborUpdater.executeUpdate(this.level, target, pos, sourceBlock, orientation, false);
					if (!this.addedThisLayer.isEmpty() || !this.stack.isEmpty()) {
						this.runUpdates();
					} else {
						this.count = 0;
						this.lithiumoxide$resetPools();
					}
				} catch (Throwable t) {
					this.stack.clear();
					this.addedThisLayer.clear();
					this.count = 0;
					this.lithiumoxide$resetPoolsAndClear();
					throw t;
				}
				return;
			}

			final PooledNeighborUpdates.Simple entry = this.lithiumoxide$acquireSimple();
			entry.init(fastLevel, pos, sourceBlock, orientation);
			this.count++;
			this.addedThisLayer.add(entry);
			return;
		}

		final PooledNeighborUpdates.Simple entry = this.lithiumoxide$acquireSimple();
		entry.init(fastLevel, pos, sourceBlock, orientation);
		this.addAndRun(pos, entry);
	}

	/**
	 * @author LithiumOxide
	 * @reason No-op NC pruning and pooled FullNeighborUpdate without CallbackInfo/lambda overhead.
	 */
	@Overwrite
	public void neighborChanged(
			BlockState state,
			BlockPos pos,
			Block sourceBlock,
			Orientation orientation,
			boolean movedByPiston
	) {
		if (this.debugListener == null
				&& (this.maxChainedNeighborUpdates < 0 || this.count < this.maxChainedNeighborUpdates)) {
			if (!BlockShapeClassifier.needsNeighborChanged(state.getBlock())) {
				if (this.count > 0) {
					this.count++;
				}
				return;
			}
			if (this.count == 0 && this.stack.isEmpty() && this.addedThisLayer.isEmpty()) {
				this.count = 1;
				try {
					NeighborUpdater.executeUpdate(this.level, state, pos.immutable(), sourceBlock, orientation, movedByPiston);
					if (!this.addedThisLayer.isEmpty() || !this.stack.isEmpty()) {
						this.runUpdates();
					} else {
						this.count = 0;
						this.lithiumoxide$resetPools();
					}
				} catch (Throwable t) {
					this.stack.clear();
					this.addedThisLayer.clear();
					this.count = 0;
					this.lithiumoxide$resetPoolsAndClear();
					throw t;
				}
				return;
			}

			final PooledNeighborUpdates.Full entry = this.lithiumoxide$acquireFull();
			entry.init(state, pos, sourceBlock, orientation, movedByPiston);
			this.count++;
			this.addedThisLayer.add(entry);
			return;
		}

		final PooledNeighborUpdates.Full entry = this.lithiumoxide$acquireFull();
		entry.init(state, pos, sourceBlock, orientation, movedByPiston);
		this.addAndRun(pos, entry);
	}

	/**
	 * @author LithiumOxide
	 * @reason Coordinate-first single shape pruning and pooled ShapeUpdate without CallbackInfo/lambda overhead.
	 */
	@Overwrite
	public void shapeUpdate(
			Direction direction,
			BlockState neighborState,
			BlockPos pos,
			BlockPos neighborPos,
			int updateFlags,
			int updateLimit
	) {
		final FastShapeLevelAccess fastLevel = this.level instanceof FastShapeLevelAccess fl ? fl : null;
		if (this.debugListener == null
				&& fastLevel != null
				&& (this.maxChainedNeighborUpdates < 0 || this.count < this.maxChainedNeighborUpdates)) {
			if (this.count == 0 && this.stack.isEmpty() && this.addedThisLayer.isEmpty()) {
				final BlockState target = fastLevel.lithiumoxide$getBlockStateXYZ(pos.getX(), pos.getY(), pos.getZ());
				if (!BlockShapeClassifier.needsShapeUpdate(target.getBlock())) {
					return;
				}
				if ((updateFlags & 128) != 0 && target.is(Blocks.REDSTONE_WIRE)) {
					return;
				}
				this.count = 1;
				try {
					NeighborUpdater.executeShapeUpdate(
							this.level,
							direction,
							pos.immutable(),
							neighborPos.immutable(),
							neighborState,
							updateFlags,
							updateLimit
					);
					if (!this.addedThisLayer.isEmpty() || !this.stack.isEmpty()) {
						this.runUpdates();
					} else {
						this.count = 0;
						this.lithiumoxide$resetPools();
					}
				} catch (Throwable t) {
					this.stack.clear();
					this.addedThisLayer.clear();
					this.count = 0;
					this.lithiumoxide$resetPoolsAndClear();
					throw t;
				}
				return;
			}

			final PooledNeighborUpdates.Shape entry = this.lithiumoxide$acquireShape();
			entry.init(fastLevel, direction, neighborState, pos, neighborPos, updateFlags, updateLimit);
			this.count++;
			this.addedThisLayer.add(entry);
			return;
		}

		final PooledNeighborUpdates.Shape entry = this.lithiumoxide$acquireShape();
		entry.init(fastLevel, direction, neighborState, pos, neighborPos, updateFlags, updateLimit);
		this.addAndRun(pos, entry);
	}

	@Override
	public void lithiumoxide$updateNeighbourShapesXYZ(BlockState srcState, BlockPos srcPos, int flags, int limit) {
		if (this.debugListener != null
				|| !(this.level instanceof FastShapeLevelAccess fastLevel)
				|| (this.maxChainedNeighborUpdates >= 0 && this.count >= this.maxChainedNeighborUpdates)) {
			final BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
			for (int d = 0; d < 6; d++) {
				mpos.setWithOffset(srcPos, ShapeDirections.ORDER[d]);
				this.level.neighborShapeChanged(ShapeDirections.OPPOSITE[d], mpos, srcPos, srcState, flags, limit);
			}
			return;
		}

		final int sx = srcPos.getX();
		final int sy = srcPos.getY();
		final int sz = srcPos.getZ();
		final BlockPos immutableSrcPos = srcPos.getClass() == BlockPos.class ? srcPos : null;

		if (this.count == 0 && this.stack.isEmpty() && this.addedThisLayer.isEmpty()) {
			BlockPos resolvedSrcPos = immutableSrcPos;
			for (int d = 0; d < 6; d++) {
				final int nx = sx + ShapeDirections.DX[d];
				final int ny = sy + ShapeDirections.DY[d];
				final int nz = sz + ShapeDirections.DZ[d];
				final BlockState target = fastLevel.lithiumoxide$getBlockStateXYZ(nx, ny, nz);
				if (!BlockShapeClassifier.needsShapeUpdate(target.getBlock())) {
					continue;
				}
				if ((flags & 128) != 0 && target.is(Blocks.REDSTONE_WIRE)) {
					continue;
				}
				if (resolvedSrcPos == null) {
					resolvedSrcPos = new BlockPos(sx, sy, sz);
				}
				final BlockPos targetPos = new BlockPos(nx, ny, nz);
				this.count = 1;
				try {
					NeighborUpdater.executeShapeUpdate(
							this.level,
							ShapeDirections.OPPOSITE[d],
							targetPos,
							resolvedSrcPos,
							srcState,
							flags,
							limit
					);
					if (!this.addedThisLayer.isEmpty() || !this.stack.isEmpty()) {
						this.runUpdates();
					} else {
						this.count = 0;
						this.lithiumoxide$resetPools();
					}
				} catch (Throwable t) {
					this.stack.clear();
					this.addedThisLayer.clear();
					this.count = 0;
					this.lithiumoxide$resetPoolsAndClear();
					throw t;
				}
			}
			return;
		}

		final SixWayShapeUpdate batch = this.lithiumoxide$acquireSixWay();
		batch.init(fastLevel, sx, sy, sz, immutableSrcPos, srcState, flags, limit);
		this.count++;
		this.addedThisLayer.add(batch);
	}
}

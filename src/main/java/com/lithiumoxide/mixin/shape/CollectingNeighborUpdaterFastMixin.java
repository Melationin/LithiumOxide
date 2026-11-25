package com.lithiumoxide.mixin.shape;

import com.lithiumoxide.shape.BlockShapeClassifier;
import com.lithiumoxide.shape.FastShapeLevelAccess;
import com.lithiumoxide.shape.FastShapeUpdaterAccess;
import com.lithiumoxide.shape.ShapeDirections;
import com.lithiumoxide.shape.SixWayShapeUpdate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import net.minecraft.world.level.redstone.NeighborUpdater;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Consumer;

/**
 * Adds an allocation-free {@code (x, y, z)} fast channel on {@link CollectingNeighborUpdater}
 * that checks target block states by coordinates before constructing {@code BlockPos} or
 * {@code ShapeUpdate}, and pools single {@link SixWayShapeUpdate} entries during recursive updates.
 */
@Mixin(CollectingNeighborUpdater.class)
public abstract class CollectingNeighborUpdaterFastMixin implements FastShapeUpdaterAccess {
	@Unique
	private static final int LITHIUMOXIDE$POOL_SIZE = 64;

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

	@Shadow
	private void runUpdates() {
		throw new AssertionError();
	}

	@Unique
	private final SixWayShapeUpdate[] lithiumoxide$pool = new SixWayShapeUpdate[LITHIUMOXIDE$POOL_SIZE];

	@Unique
	private int lithiumoxide$poolCursor;

	@Inject(method = "runUpdates()V", at = @At("RETURN"))
	private void lithiumoxide$onRunUpdatesReturn(CallbackInfo ci) {
		this.lithiumoxide$poolCursor = 0;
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
		final BlockPos immutableSrcPos = srcPos.immutable();

		if (this.count == 0 && this.stack.isEmpty() && this.addedThisLayer.isEmpty()) {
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
				final BlockPos targetPos = new BlockPos(nx, ny, nz);
				this.count = 1;
				try {
					NeighborUpdater.executeShapeUpdate(
							this.level,
							ShapeDirections.OPPOSITE[d],
							targetPos,
							immutableSrcPos,
							srcState,
							flags,
							limit
					);
					if (!this.addedThisLayer.isEmpty() || !this.stack.isEmpty()) {
						this.runUpdates();
					} else {
						this.count = 0;
						this.lithiumoxide$poolCursor = 0;
					}
				} catch (Throwable t) {
					this.stack.clear();
					this.addedThisLayer.clear();
					this.count = 0;
					this.lithiumoxide$poolCursor = 0;
					throw t;
				}
			}
			return;
		}

		final SixWayShapeUpdate batch;
		final int cursor = this.lithiumoxide$poolCursor;
		if (cursor < LITHIUMOXIDE$POOL_SIZE) {
			this.lithiumoxide$poolCursor = cursor + 1;
			SixWayShapeUpdate existing = this.lithiumoxide$pool[cursor];
			if (existing == null) {
				existing = new SixWayShapeUpdate();
				this.lithiumoxide$pool[cursor] = existing;
			}
			batch = existing;
		} else {
			batch = new SixWayShapeUpdate();
		}
		batch.init(fastLevel, sx, sy, sz, immutableSrcPos, srcState, flags, limit);
		this.addAndRun(immutableSrcPos, batch);
	}
}

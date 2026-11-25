package com.lithiumoxide.piston;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.piston.MovingPistonBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.Orientation;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/**
 * Allocation-free piston structure resolver and zero-HashMap-fast-path {@code moveBlocks}
 * helper preserving 100% vanilla update orders, destroy drops, 0-tick block-dropping, and
 * {@code HashMap} deletion bucket order when {@code >= 2} entries remain.
 */
public final class PistonStructureHelper {
	private static final int MAX_PUSH_DEPTH = 12;
	private static final int POOL_CAPACITY = 16;
	private static final Direction[] DIRECTIONS = Direction.values();

	private static final ResolverFrame[] FRAME_POOL = new ResolverFrame[POOL_CAPACITY];
	private static int poolDepth;

	static {
		FRAME_POOL[0] = new ResolverFrame();
	}

	private PistonStructureHelper() {
	}

	private static ResolverFrame acquireFrame() {
		final int depth = poolDepth;
		if (depth < POOL_CAPACITY) {
			poolDepth = depth + 1;
			ResolverFrame frame = FRAME_POOL[depth];
			if (frame == null) {
				frame = new ResolverFrame();
				FRAME_POOL[depth] = frame;
			}
			return frame;
		}
		return new ResolverFrame();
	}

	private static void releaseFrame(ResolverFrame frame) {
		frame.resetRefs();
		final int top = poolDepth - 1;
		if (top >= 0 && FRAME_POOL[top] == frame) {
			poolDepth = top;
		}
	}

	public static void checkIfExtend(
			PistonBaseBlock piston,
			Level level,
			BlockPos pos,
			BlockState state
	) {
		if (!(level instanceof ServerLevel serverLevel) || !serverLevel.getServer().isSameThread()) {
			return;
		}
		final Direction direction = state.getValue(PistonBaseBlock.FACING);
		final boolean hasSignal = PistonSignalHelper.getNeighborSignal(level, pos, direction);
		final boolean extended = state.getValue(PistonBaseBlock.EXTENDED);

		if (hasSignal && !extended) {
			if (canResolveExtend(level, pos, direction)) {
				level.blockEvent(pos, piston, PistonBaseBlock.TRIGGER_EXTEND, direction.get3DDataValue());
			}
		} else if (!hasSignal && extended) {
			final ResolverFrame frame = acquireFrame();
			int event = PistonBaseBlock.TRIGGER_CONTRACT;
			try {
				final int sx = pos.getX() + direction.getStepX() * 2;
				final int sy = pos.getY() + direction.getStepY() * 2;
				final int sz = pos.getZ() + direction.getStepZ() * 2;
				frame.mPos.set(sx, sy, sz);
				final BlockState ahead2State = level.getBlockState(frame.mPos);
				if (ahead2State.is(Blocks.MOVING_PISTON) && ahead2State.getValue(PistonBaseBlock.FACING) == direction) {
					final BlockEntity be = level.getBlockEntity(frame.mPos.immutable());
					if (be instanceof PistonMovingBlockEntity movingBe && movingBe.isExtending()) {
						if (movingBe.getProgress(0.0F) < 0.5F
								|| level.getGameTime() == movingBe.getLastTicked()
								|| serverLevel.isHandlingTick()) {
							event = PistonBaseBlock.TRIGGER_DROP;
						}
					}
				}
			} finally {
				releaseFrame(frame);
			}
			level.blockEvent(pos, piston, event, direction.get3DDataValue());
		}
	}

	private static boolean canResolveExtend(Level level, BlockPos pistonPos, Direction facing) {
		final ResolverFrame frame = acquireFrame();
		try {
			final int sx = pistonPos.getX() + facing.getStepX();
			final int sy = pistonPos.getY() + facing.getStepY();
			final int sz = pistonPos.getZ() + facing.getStepZ();
			frame.mPos.set(sx, sy, sz);
			final BlockState startState = level.getBlockState(frame.mPos);
			if (startState.isAir()) {
				return PistonBaseBlock.isPushable(startState, level, frame.mPos, facing, false, facing);
			}
			return resolveIntoFrame(
					frame,
					level,
					pistonPos.getX(),
					pistonPos.getY(),
					pistonPos.getZ(),
					facing,
					true
			);
		} finally {
			releaseFrame(frame);
		}
	}

	public static boolean triggerEvent(
			PistonBaseBlock piston,
			BlockState state,
			Level level,
			BlockPos pos,
			int b0,
			int b1
	) {
		final Direction direction = state.getValue(PistonBaseBlock.FACING);
		final BlockState extendedState = state.setValue(PistonBaseBlock.EXTENDED, Boolean.TRUE);
		if (!level.isClientSide()) {
			final boolean hasSignal = PistonSignalHelper.getNeighborSignal(level, pos, direction);
			if (hasSignal && (b0 == PistonBaseBlock.TRIGGER_CONTRACT || b0 == PistonBaseBlock.TRIGGER_DROP)) {
				level.setBlock(pos, extendedState, 2);
				return false;
			}
			if (!hasSignal && b0 == PistonBaseBlock.TRIGGER_EXTEND) {
				return false;
			}
		}

		final boolean isSticky = ((PistonBaseBridge) piston).lithiumoxide$isSticky();
		if (b0 == PistonBaseBlock.TRIGGER_EXTEND) {
			if (!moveBlocks(piston, level, pos, direction, true)) {
				return false;
			}
			level.setBlock(pos, extendedState, 67);
			level.playSound(
					null,
					pos,
					SoundEvents.PISTON_EXTEND,
					SoundSource.BLOCKS,
					0.5F,
					level.getRandom().nextFloat() * 0.25F + 0.6F
			);
			level.gameEvent(GameEvent.BLOCK_ACTIVATE, pos, GameEvent.Context.of(extendedState));
		} else if (b0 == PistonBaseBlock.TRIGGER_CONTRACT || b0 == PistonBaseBlock.TRIGGER_DROP) {
			final BlockPos headPos = pos.relative(direction);
			if (level.getBlockEntity(headPos) instanceof PistonMovingBlockEntity movingHead) {
				movingHead.finalTick();
			}

			final BlockState movingPistonState = PistonStateCache.getMovingPiston(direction, isSticky);
			level.setBlock(pos, movingPistonState, 276);
			level.setBlockEntity(
					MovingPistonBlock.newMovingBlockEntity(
							pos,
							movingPistonState,
							piston.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.from3DDataValue(b1 & 7)),
							direction,
							false,
							true
					)
			);
			level.updateNeighborsAt(pos, movingPistonState.getBlock());
			movingPistonState.updateNeighbourShapes(level, pos, 2);

			if (isSticky) {
				final BlockPos pullPos = pos.offset(direction.getStepX() * 2, direction.getStepY() * 2, direction.getStepZ() * 2);
				final BlockState pullState = level.getBlockState(pullPos);
				boolean finishedOldMove = false;
				if (pullState.is(Blocks.MOVING_PISTON)) {
					if (level.getBlockEntity(pullPos) instanceof PistonMovingBlockEntity movingPull
							&& movingPull.getDirection() == direction
							&& movingPull.isExtending()) {
						movingPull.finalTick();
						finishedOldMove = true;
					}
				}
				if (!finishedOldMove) {
					if (b0 == PistonBaseBlock.TRIGGER_CONTRACT
							&& !pullState.isAir()
							&& PistonBaseBlock.isPushable(pullState, level, pullPos, direction.getOpposite(), false, direction)
							&& (pullState.getPistonPushReaction() == PushReaction.PUSH_PULL
							|| pullState.is(Blocks.PISTON)
							|| pullState.is(Blocks.STICKY_PISTON))) {
						moveBlocks(piston, level, pos, direction, false);
					} else {
						level.removeBlock(headPos, false);
					}
				}
			} else {
				level.removeBlock(headPos, false);
			}

			level.playSound(
					null,
					pos,
					SoundEvents.PISTON_CONTRACT,
					SoundSource.BLOCKS,
					0.5F,
					level.getRandom().nextFloat() * 0.15F + 0.6F
			);
			level.gameEvent(GameEvent.BLOCK_DEACTIVATE, pos, GameEvent.Context.of(movingPistonState));
		}

		return true;
	}

	public static boolean moveBlocks(
			PistonBaseBlock piston,
			Level level,
			BlockPos pistonPos,
			Direction facing,
			boolean extending
	) {
		final BlockPos aheadPos = pistonPos.relative(facing);
		if (!extending && level.getBlockState(aheadPos).is(Blocks.PISTON_HEAD)) {
			level.setBlock(aheadPos, PistonStateCache.air(), 276);
		}

		final boolean isSticky = ((PistonBaseBridge) piston).lithiumoxide$isSticky();
		final ResolverFrame f = acquireFrame();
		try {
			if (!resolveIntoFrame(
					f,
					level,
					pistonPos.getX(),
					pistonPos.getY(),
					pistonPos.getZ(),
					facing,
					extending
			)) {
				return false;
			}

			final int pushCount = f.toPushCount;
			final int destroyCount = f.toDestroyCount;
			final Direction pushDir = extending ? facing : facing.getOpposite();

			// Zero-block extending fast path (pushing straight into air): 0 Map / 0 List / 0 BlockState[]
			if (pushCount == 0 && destroyCount == 0 && extending) {
				final BlockState movingHeadState = PistonStateCache.getMovingPiston(facing, isSticky);
				final BlockState headState = PistonStateCache.getPistonHead(false, isSticky, facing);
				level.setBlock(aheadPos, movingHeadState, 324);
				level.setBlockEntity(
						MovingPistonBlock.newMovingBlockEntity(
								aheadPos,
								movingHeadState,
								headState,
								facing,
								true,
								true
						)
				);
				final Orientation orientation = ExperimentalRedstoneUtils.initialOrientation(level, pushDir, null);
				level.updateNeighborsAt(aheadPos, Blocks.PISTON_HEAD, orientation);
				return true;
			}

			final long aheadPacked = aheadPos.asLong();
			f.ensureUpdateCapacity(pushCount + destroyCount);
			for (int i = 0; i < pushCount; i++) {
				final long packed = f.toPush[i];
				final BlockPos p = packed == aheadPacked ? aheadPos : BlockPos.of(packed);
				f.toPushPos[i] = p;
				f.toPushStates[i] = level.getBlockState(p);
				f.toPushRemoved[i] = false;
			}
			if (destroyCount > 0) {
				f.ensureDestroyPosCapacity(destroyCount);
				for (int i = 0; i < destroyCount; i++) {
					f.toDestroyPos[i] = BlockPos.of(f.toDestroy[i]);
				}
			}

			final BlockState air = PistonStateCache.air();
			int updateIdx = 0;

			// 1. Destroy poppable blocks (reverse order)
			for (int i = destroyCount - 1; i >= 0; i--) {
				final BlockPos pos = f.toDestroyPos[i];
				final BlockState oldState = level.getBlockState(pos);
				final BlockEntity blockEntity = oldState.hasBlockEntity() ? level.getBlockEntity(pos) : null;
				Block.dropResources(oldState, level, pos, blockEntity);
				if (!oldState.is(BlockTags.FIRE) && level.isClientSide()) {
					level.levelEvent(2001, pos, Block.getId(oldState));
				}
				level.setBlock(pos, air, 18);
				level.gameEvent(GameEvent.BLOCK_DESTROY, pos, GameEvent.Context.of(oldState));
				f.toUpdate[updateIdx++] = oldState;
			}

			// 2. Move pushed blocks (reverse order)
			final int dx = pushDir.getStepX();
			final int dy = pushDir.getStepY();
			final int dz = pushDir.getStepZ();
			final BlockState movedMovingState = PistonStateCache.getMovingPiston(facing, false);
			for (int i = pushCount - 1; i >= 0; i--) {
				final BlockPos srcPos = f.toPushPos[i];
				final BlockState currentState = level.getBlockState(srcPos);
				final int destX = srcPos.getX() + dx;
				final int destY = srcPos.getY() + dy;
				final int destZ = srcPos.getZ() + dz;
				final long destPacked = BlockPos.asLong(destX, destY, destZ);
				final int hitIdx = f.indexOfPush(destPacked);
				if (hitIdx >= 0) {
					f.toPushRemoved[hitIdx] = true;
				}
				final BlockPos destPos = destPacked == aheadPacked ? aheadPos : new BlockPos(destX, destY, destZ);
				level.setBlock(destPos, movedMovingState, 324);
				level.setBlockEntity(
						MovingPistonBlock.newMovingBlockEntity(
								destPos,
								movedMovingState,
								f.toPushStates[i],
								facing,
								extending,
								false
						)
				);
				f.toUpdate[updateIdx++] = currentState;
			}

			// 3. Place moving piston head if extending
			if (extending) {
				final int headHit = f.indexOfPush(aheadPacked);
				if (headHit >= 0) {
					f.toPushRemoved[headHit] = true;
				}
				final BlockState headState = PistonStateCache.getPistonHead(false, isSticky, facing);
				final BlockState movingHeadState = PistonStateCache.getMovingPiston(facing, isSticky);
				level.setBlock(aheadPos, movingHeadState, 324);
				level.setBlockEntity(
						MovingPistonBlock.newMovingBlockEntity(
								aheadPos,
								movingHeadState,
								headState,
								facing,
								true,
								true
						)
				);
			}

			// 4. Delete leftover vacated positions with exact vanilla HashMap iteration order when >= 2 remain
			int remainingCount = 0;
			int singleIdx = -1;
			for (int i = 0; i < pushCount; i++) {
				if (!f.toPushRemoved[i]) {
					remainingCount++;
					singleIdx = i;
				}
			}
			if (remainingCount == 1) {
				final BlockPos pos = f.toPushPos[singleIdx];
				final BlockState oldState = f.toPushStates[singleIdx];
				level.setBlock(pos, air, 82);
				oldState.updateIndirectNeighbourShapes(level, pos, 2);
				air.updateNeighbourShapes(level, pos, 2);
				air.updateIndirectNeighbourShapes(level, pos, 2);
			} else if (remainingCount >= 2) {
				final HashMap<BlockPos, BlockState> deleteAfterMove = f.deleteAfterMove;
				deleteAfterMove.clear();
				for (int i = 0; i < pushCount; i++) {
					deleteAfterMove.put(f.toPushPos[i], f.toPushStates[i]);
				}
				for (int i = 0; i < pushCount; i++) {
					if (f.toPushRemoved[i]) {
						deleteAfterMove.remove(f.toPushPos[i]);
					}
				}
				for (BlockPos pos : deleteAfterMove.keySet()) {
					level.setBlock(pos, air, 82);
				}
				for (Map.Entry<BlockPos, BlockState> entry : deleteAfterMove.entrySet()) {
					final BlockPos pos = entry.getKey();
					entry.getValue().updateIndirectNeighbourShapes(level, pos, 2);
					air.updateNeighbourShapes(level, pos, 2);
					air.updateIndirectNeighbourShapes(level, pos, 2);
				}
				deleteAfterMove.clear();
			}

			// 5. Neighbor updates (reverse order, matching updateIdx order)
			final Orientation orientation = ExperimentalRedstoneUtils.initialOrientation(level, pushDir, null);
			updateIdx = 0;
			for (int i = destroyCount - 1; i >= 0; i--) {
				final BlockState oldState = f.toUpdate[updateIdx++];
				final BlockPos pos = f.toDestroyPos[i];
				if (level instanceof ServerLevel serverLevel) {
					oldState.affectNeighborsAfterRemoval(serverLevel, pos, false);
				}
				oldState.updateIndirectNeighbourShapes(level, pos, 2);
				level.updateNeighborsAt(pos, oldState.getBlock(), orientation);
			}
			for (int i = pushCount - 1; i >= 0; i--) {
				level.updateNeighborsAt(f.toPushPos[i], f.toUpdate[updateIdx++].getBlock(), orientation);
			}
			if (extending) {
				level.updateNeighborsAt(aheadPos, Blocks.PISTON_HEAD, orientation);
			}

			return true;
		} finally {
			releaseFrame(f);
		}
	}

	private static boolean resolveIntoFrame(
			ResolverFrame f,
			Level level,
			int pistonX,
			int pistonY,
			int pistonZ,
			Direction pistonDir,
			boolean extending
	) {
		f.toPushCount = 0;
		f.toDestroyCount = 0;
		final long pistonPacked = BlockPos.asLong(pistonX, pistonY, pistonZ);
		final Direction pushDir = extending ? pistonDir : pistonDir.getOpposite();
		final int mult = extending ? 1 : 2;
		final int startX = pistonX + pistonDir.getStepX() * mult;
		final int startY = pistonY + pistonDir.getStepY() * mult;
		final int startZ = pistonZ + pistonDir.getStepZ() * mult;

		f.mPos.set(startX, startY, startZ);
		final BlockState startState = level.getBlockState(f.mPos);
		if (!PistonBaseBlock.isPushable(startState, level, f.mPos, pushDir, false, pistonDir)) {
			if (extending && startState.getPistonPushReaction() == PushReaction.POPPED) {
				f.addDestroy(BlockPos.asLong(startX, startY, startZ));
				return true;
			}
			return false;
		}

		if (startState.isAir()) {
			return true;
		}

		if (!addBlockLine(f, level, pistonPacked, pushDir, startX, startY, startZ, pistonDir)) {
			return false;
		}

		for (int i = 0; i < f.toPushCount; i++) {
			final long packed = f.toPush[i];
			final int bx = BlockPos.getX(packed);
			final int by = BlockPos.getY(packed);
			final int bz = BlockPos.getZ(packed);
			f.mPos.set(bx, by, bz);
			final BlockState bState = level.getBlockState(f.mPos);
			if (isSticky(bState) && !addBranchingBlocks(f, level, pistonPacked, pushDir, bx, by, bz, bState)) {
				return false;
			}
		}

		return true;
	}

	private static boolean isSticky(BlockState state) {
		return state.is(Blocks.SLIME_BLOCK) || state.is(Blocks.HONEY_BLOCK);
	}

	private static boolean canStickToEachOther(BlockState a, BlockState b) {
		if (a.is(Blocks.HONEY_BLOCK) && b.is(Blocks.SLIME_BLOCK)) {
			return false;
		}
		if (a.is(Blocks.SLIME_BLOCK) && b.is(Blocks.HONEY_BLOCK)) {
			return false;
		}
		return isSticky(a) || isSticky(b);
	}

	private static boolean addBranchingBlocks(
			ResolverFrame f,
			Level level,
			long pistonPacked,
			Direction pushDir,
			int x,
			int y,
			int z,
			BlockState state
	) {
		final Direction.Axis pushAxis = pushDir.getAxis();
		for (int i = 0; i < DIRECTIONS.length; i++) {
			final Direction dir = DIRECTIONS[i];
			if (dir.getAxis() != pushAxis) {
				final int nx = x + dir.getStepX();
				final int ny = y + dir.getStepY();
				final int nz = z + dir.getStepZ();
				f.mPos.set(nx, ny, nz);
				final BlockState neighborState = level.getBlockState(f.mPos);
				if (canStickToEachOther(neighborState, state)
						&& !addBlockLine(f, level, pistonPacked, pushDir, nx, ny, nz, dir)) {
					return false;
				}
			}
		}
		return true;
	}

	private static boolean addBlockLine(
			ResolverFrame f,
			Level level,
			long pistonPacked,
			Direction pushDir,
			int ox,
			int oy,
			int oz,
			Direction entryDir
	) {
		f.mPos.set(ox, oy, oz);
		BlockState blockState = level.getBlockState(f.mPos);
		if (blockState.isAir()) {
			return true;
		}
		if (!PistonBaseBlock.isPushable(blockState, level, f.mPos, pushDir, false, entryDir)) {
			return true;
		}
		final long originPacked = BlockPos.asLong(ox, oy, oz);
		if (originPacked == pistonPacked) {
			return true;
		}
		if (f.indexOfPush(originPacked) >= 0) {
			return true;
		}

		int backCount = 1;
		if (backCount + f.toPushCount > MAX_PUSH_DEPTH) {
			return false;
		}

		final int px = pushDir.getStepX();
		final int py = pushDir.getStepY();
		final int pz = pushDir.getStepZ();
		final int oppX = -px;
		final int oppY = -py;
		final int oppZ = -pz;
		final Direction oppPushDir = pushDir.getOpposite();

		while (isSticky(blockState)) {
			final int cx = ox + oppX * backCount;
			final int cy = oy + oppY * backCount;
			final int cz = oz + oppZ * backCount;
			final BlockState prevState = blockState;
			f.mPos.set(cx, cy, cz);
			blockState = level.getBlockState(f.mPos);
			if (blockState.isAir()) {
				break;
			}
			if (!canStickToEachOther(prevState, blockState)
					|| !PistonBaseBlock.isPushable(blockState, level, f.mPos, pushDir, false, oppPushDir)
					|| BlockPos.asLong(cx, cy, cz) == pistonPacked) {
				break;
			}
			backCount++;
			if (backCount + f.toPushCount > MAX_PUSH_DEPTH) {
				return false;
			}
		}

		int pushedCount = 0;
		for (int j = backCount - 1; j >= 0; j--) {
			f.toPush[f.toPushCount++] = BlockPos.asLong(ox + oppX * j, oy + oppY * j, oz + oppZ * j);
			pushedCount++;
		}

		int step = 1;
		while (true) {
			final int tx = ox + px * step;
			final int ty = oy + py * step;
			final int tz = oz + pz * step;
			final long tPacked = BlockPos.asLong(tx, ty, tz);
			final int collisionIdx = f.indexOfPush(tPacked);
			if (collisionIdx > -1) {
				f.reorderListAtCollision(pushedCount, collisionIdx);
				for (int m = 0; m <= collisionIdx + pushedCount; m++) {
					final long mPacked = f.toPush[m];
					final int mx = BlockPos.getX(mPacked);
					final int my = BlockPos.getY(mPacked);
					final int mz = BlockPos.getZ(mPacked);
					f.mPos.set(mx, my, mz);
					final BlockState mState = level.getBlockState(f.mPos);
					if (isSticky(mState) && !addBranchingBlocks(f, level, pistonPacked, pushDir, mx, my, mz, mState)) {
						return false;
					}
				}
				return true;
			}

			f.mPos.set(tx, ty, tz);
			blockState = level.getBlockState(f.mPos);
			if (blockState.isAir()) {
				return true;
			}
			if (!PistonBaseBlock.isPushable(blockState, level, f.mPos, pushDir, true, pushDir) || tPacked == pistonPacked) {
				return false;
			}
			if (blockState.getPistonPushReaction() == PushReaction.POPPED) {
				f.addDestroy(tPacked);
				return true;
			}
			if (f.toPushCount >= MAX_PUSH_DEPTH) {
				return false;
			}
			f.toPush[f.toPushCount++] = tPacked;
			pushedCount++;
			step++;
		}
	}

	private static final class ResolverFrame {
		boolean inUse;
		final long[] toPush = new long[MAX_PUSH_DEPTH];
		int toPushCount;
		final long[] reorderScratch = new long[MAX_PUSH_DEPTH];
		long[] toDestroy = new long[32];
		int toDestroyCount;

		final BlockPos.MutableBlockPos mPos = new BlockPos.MutableBlockPos();

		final BlockPos[] toPushPos = new BlockPos[MAX_PUSH_DEPTH];
		final BlockState[] toPushStates = new BlockState[MAX_PUSH_DEPTH];
		final boolean[] toPushRemoved = new boolean[MAX_PUSH_DEPTH];
		BlockPos[] toDestroyPos = new BlockPos[32];
		BlockState[] toUpdate = new BlockState[44];
		final HashMap<BlockPos, BlockState> deleteAfterMove = new HashMap<>(16);

		int indexOfPush(long packedPos) {
			for (int i = 0, n = this.toPushCount; i < n; i++) {
				if (this.toPush[i] == packedPos) {
					return i;
				}
			}
			return -1;
		}

		void addDestroy(long packedPos) {
			if (this.toDestroyCount == this.toDestroy.length) {
				this.toDestroy = Arrays.copyOf(this.toDestroy, this.toDestroy.length << 1);
			}
			this.toDestroy[this.toDestroyCount++] = packedPos;
		}

		void reorderListAtCollision(int pushedCount, int collisionIdx) {
			final int n = this.toPushCount;
			final int tailStart = n - pushedCount;
			final int midLen = tailStart - collisionIdx;
			if (midLen <= 0 || pushedCount <= 0) {
				return;
			}
			System.arraycopy(this.toPush, collisionIdx, this.reorderScratch, 0, midLen);
			System.arraycopy(this.toPush, tailStart, this.toPush, collisionIdx, pushedCount);
			System.arraycopy(this.reorderScratch, 0, this.toPush, collisionIdx + pushedCount, midLen);
		}

		void ensureDestroyPosCapacity(int required) {
			if (this.toDestroyPos.length < required) {
				this.toDestroyPos = new BlockPos[Math.max(required, this.toDestroyPos.length << 1)];
			}
		}

		void ensureUpdateCapacity(int required) {
			if (this.toUpdate.length < required) {
				this.toUpdate = new BlockState[Math.max(required, this.toUpdate.length << 1)];
			}
		}

		void resetRefs() {
			for (int i = 0; i < MAX_PUSH_DEPTH; i++) {
				this.toPushPos[i] = null;
				this.toPushStates[i] = null;
			}
			for (int i = 0; i < this.toDestroyCount && i < this.toDestroyPos.length; i++) {
				this.toDestroyPos[i] = null;
			}
			final int clearLimit = Math.min(this.toPushCount + this.toDestroyCount, this.toUpdate.length);
			for (int i = 0; i < clearLimit; i++) {
				this.toUpdate[i] = null;
			}
			if (!this.deleteAfterMove.isEmpty()) {
				this.deleteAfterMove.clear();
			}
		}
	}
}

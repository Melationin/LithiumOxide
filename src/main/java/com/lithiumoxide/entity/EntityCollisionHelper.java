package com.lithiumoxide.entity;

import com.lithiumoxide.LastSectionCacheAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Cross-tick cached-blocker fast path for {@code Entity.collide(Vec3)}.
 *
 * <p>All axes with movement are probed against the block that clamped them last tick. Every probe
 * is re-verified live; when all of them still clamp to exactly {@code 0.0} the whole sweep is
 * skipped and the movement is {@link Vec3#ZERO}. Otherwise {@code null} is returned and the
 * vanilla / Lithium implementation runs, with {@link CollisionBlockerRecorder} learning the next
 * blocker from that sweep.
 */
public final class EntityCollisionHelper {
	private static final double EPSILON = 1.0E-7;
	private static final double UNKNOWN = Double.NEGATIVE_INFINITY;

	private static final int AXIS_X = 0;
	private static final int AXIS_Y = 1;
	private static final int AXIS_Z = 2;
	private static final Direction.Axis[] AXES = {
			Direction.Axis.X, Direction.Axis.Y, Direction.Axis.Z
	};

	private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

	private EntityCollisionHelper() {
	}

	/** Reused per-thread read state. */
	private static final class Scratch {
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		final CollisionContext[] ctxHolder = new CollisionContext[1];
		final double[] clampTop = {UNKNOWN, UNKNOWN, UNKNOWN};
		boolean inUse;
	}

	/**
	 * @return {@link Vec3#ZERO} when every moving axis is proven clamped, or {@code null} when the
	 *         vanilla implementation must run.
	 */
	public static Vec3 collide(
			Entity entity,
			EntityCollisionCacheAccess cache,
			Level level,
			AABB box,
			Vec3 movement,
			float maxUpStep,
			boolean onGround
	) {
		final double dx = movement.x;
		final double dy = movement.y;
		final double dz = movement.z;
		if (movement.lengthSqr() == 0.0) {
			return movement;
		}

		Scratch s = SCRATCH.get();
		if (s.inUse) {
			s = new Scratch();
		} else {
			s.inUse = true;
		}
		try {
			final long[] blockers = cache.lithiumoxide$blockerSlots();
			if (dy != 0.0 && !probeBlockClamp(s, level, entity, blockers[AXIS_Y], AXIS_Y, dy, box)) {
				return fail();
			}
			if (dx != 0.0 && !probeBlockClamp(s, level, entity, blockers[AXIS_X], AXIS_X, dx, box)) {
				return fail();
			}
			if (dz != 0.0 && !probeBlockClamp(s, level, entity, blockers[AXIS_Z], AXIS_Z, dz, box)) {
				return fail();
			}

			// Every moving axis clamps to 0.0, so the current box never moves and vanilla still
			// hands the movement to its step-up retry under this exact gate.
			final boolean goingDown = dy < 0.0;
			if (maxUpStep > 0.0F && (goingDown || onGround) && (dx != 0.0 || dz != 0.0)
					&& !isAboveStepHeight(s, box, maxUpStep, dx, dz)
					&& !isStepUpVolumeEmpty(s, level, entity, box, movement, maxUpStep, onGround)) {
				return fail();
			}
			return success();
		} finally {
			s.ctxHolder[0] = null;
			s.inUse = false;
		}
	}

	private static Vec3 fail() {
		CollisionStats.delegated();
		return null;
	}

	private static Vec3 success() {
		CollisionStats.proven();
		return Vec3.ZERO;
	}

	/** Live re-verification of one cached blocker coordinate against the current box. */
	private static boolean probeBlockClamp(
			Scratch s,
			Level level,
			Entity entity,
			long packedPos,
			int axis,
			double dist,
			AABB box
	) {
		if (packedPos == Long.MIN_VALUE) {
			return false;
		}
		final int bx = BlockPos.getX(packedPos);
		final int by = BlockPos.getY(packedPos);
		final int bz = BlockPos.getZ(packedPos);

		final BlockState state = getBlockStateForCollisionsSingle(level, bx, by, bz);
		if (state == null || state.isAir()) {
			return false;
		}
		final VoxelShape shape = getCollisionShape(s, level, entity, state, bx, by, bz);
		if (shape.isEmpty()) {
			return false;
		}
		if (shape.move((double) bx, (double) by, (double) bz).collide(AXES[axis], box, dist) != 0.0) {
			return false;
		}
		s.clampTop[axis] = (double) by + shape.max(Direction.Axis.Y);
		return true;
	}

	/**
	 * True when every blocked horizontal axis is held by a shape that reaches above the highest
	 * reachable step ({@code box.minY + maxUpStep}). Such a shape keeps clamping at every candidate
	 * height, so the retry cannot win and the slab query is unnecessary.
	 */
	private static boolean isAboveStepHeight(Scratch s, AABB box, float maxUpStep, double dx, double dz) {
		final double maximumTop = box.minY + (double) maxUpStep;
		return (dx == 0.0 || s.clampTop[AXIS_X] > maximumTop)
				&& (dz == 0.0 || s.clampTop[AXIS_Z] > maximumTop);
	}

	/**
	 * Returns {@code true} when no collider (entity shapes, world border, blocks) occupies the slab
	 * where vanilla harvests candidate step-up heights.
	 */
	private static boolean isStepUpVolumeEmpty(
			Scratch s,
			Level level,
			Entity entity,
			AABB box,
			Vec3 movement,
			float maxUpStep,
			boolean onGround
	) {
		final double slabMinY = box.minY - (onGround ? 0.0 : 1.0E-5);
		final double slabMaxY = slabMinY + (double) maxUpStep;
		final AABB slab = new AABB(
				Math.min(box.minX, box.minX + movement.x), slabMinY, Math.min(box.minZ, box.minZ + movement.z),
				Math.max(box.maxX, box.maxX + movement.x), slabMaxY, Math.max(box.maxZ, box.maxZ + movement.z));

		final List<VoxelShape> entityCollisions = level.getEntityCollisions(entity, slab);
		if (!entityCollisions.isEmpty()) {
			final VoxelShape slabShape = Shapes.create(slab);
			for (int i = 0, n = entityCollisions.size(); i < n; i++) {
				if (Shapes.joinIsNotEmpty(entityCollisions.get(i), slabShape, BooleanOp.AND)) {
					return false;
				}
			}
		}
		final WorldBorder border = level.getWorldBorder();
		if (entity != null && border.isInsideCloseToBorder(entity, slab)) {
			return false;
		}
		for (final VoxelShape shape : level.getBlockCollisions(entity, slab)) {
			if (!shape.isEmpty()) {
				return false;
			}
		}
		return true;
	}

	private static BlockState getBlockStateForCollisionsSingle(Level level, int bx, int by, int bz) {
		if (level instanceof LastSectionCacheAccess fastLevel) {
			return fastLevel.lithiumoxide$getBlockStateForCollisions(bx, by, bz);
		}
		final net.minecraft.world.level.BlockGetter bg = level.getChunkForCollisions(bx >> 4, bz >> 4);
		if (bg == null || level.isOutsideBuildHeight(by)) {
			return null;
		}
		if (bg instanceof LevelChunk chunk) {
			final LevelChunkSection[] sections = chunk.getSections();
			final int index = level.getSectionIndex(by);
			if (index < 0 || index >= sections.length) {
				return null;
			}
			final LevelChunkSection section = sections[index];
			return section == null ? null : section.getBlockState(bx & 15, by & 15, bz & 15);
		}
		return bg.getBlockState(new BlockPos(bx, by, bz));
	}

	private static VoxelShape getCollisionShape(
			Scratch s, Level level, Entity entity, BlockState state, int bx, int by, int bz
	) {
		CollisionContext context = s.ctxHolder[0];
		if (context == null) {
			context = CollisionContext.of(entity);
			s.ctxHolder[0] = context;
		}
		return state.getCollisionShape(level, s.pos.set(bx, by, bz), context);
	}
}

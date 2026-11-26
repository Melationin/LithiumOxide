package com.lithiumoxide.entity;

import com.lithiumoxide.LastSectionCacheAccess;
import it.unimi.dsi.fastutil.doubles.DoubleList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * General, zero-semantic-change entity collision &amp; supporting-block engine.
 *
 * <p>Driven purely by general AABB / {@link VoxelShape} geometry with zero block-type
 * or entity-type hardcoding:
 * <ul>
 *     <li>Phase 1: Per-entity absorbing-element ({@code 0.0}) cached blocker probes with
 *         live non-loading world reads and fast raw-(x,y,z) section-cached block scan.</li>
 *     <li>Phase 2: Generic ceiling-tightened interval-coverage proof over live single-box and
 *         small multi-box ({@code <= 8} boxes) shapes in exact {@code Direction.axisStepOrder}
 *         to skip futile step-ups, with a pooled zero-BlockCollisions step-up fallback.</li>
 *     <li>Supporting block: Zero-allocation inner-first scan with exact distance lower-bound
 *         pruning of the 1-block outer shell and exact {@code Vec3i.compareTo} tie-breaking.</li>
 * </ul>
 */
public final class EntityCollisionHelper {
	private static final double EPSILON = 1.0E-7;
	private static final double INTERVAL_EPS = 2.0E-7;
	private static final double STEP_DOWN_EPS = -9.999999747378752E-6; // (double) -1.0E-5F

	private static final int AXIS_X = 0;
	private static final int AXIS_Y = 1;
	private static final int AXIS_Z = 2;

	private static final VoxelShape FULL_BLOCK = Shapes.block();

	private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

	private EntityCollisionHelper() {
	}

	private static final class Scratch {
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		final CollisionContext[] ctxHolder = new CollisionContext[1];

		// Reusable Y-interval buffer for Phase-2 generic interval-coverage proof (up to 16 intervals)
		final double[] ivLo = new double[16];
		final double[] ivHi = new double[16];

		// Re-entrancy guard for step-up pooled arrays
		boolean stepInUse;

		// Pooled step-up colliders
		int[] cubeX = new int[32];
		int[] cubeY = new int[32];
		int[] cubeZ = new int[32];
		int cubeCount;

		double[] boxMinX = new double[16];
		double[] boxMinY = new double[16];
		double[] boxMinZ = new double[16];
		double[] boxMaxX = new double[16];
		double[] boxMaxY = new double[16];
		double[] boxMaxZ = new double[16];
		long[] boxPos = new long[16];
		int boxCount;

		double[][] multiBoxes = new double[16][];
		int[] multiX = new int[16];
		int[] multiY = new int[16];
		int[] multiZ = new int[16];
		long[] multiPos = new long[16];
		int multiCount;

		final ArrayList<VoxelShape> complexShapes = new ArrayList<>(8);
		long[] complexPos = new long[8];

		final ArrayList<VoxelShape> extraShapes = new ArrayList<>(8);

		float[] heights = new float[16];
		int heightCount;

		// Last scan return metadata (avoids allocating result tuples)
		long lastClampPos;
		boolean lastHitZero;

		void resetStepBuffers() {
			this.cubeCount = 0;
			this.boxCount = 0;
			for (int i = 0; i < this.multiCount; i++) {
				this.multiBoxes[i] = null;
			}
			this.multiCount = 0;
			this.complexShapes.clear();
			this.extraShapes.clear();
			this.heightCount = 0;
		}

		void addCube(int x, int y, int z) {
			final int n = this.cubeCount;
			if (n == this.cubeX.length) {
				final int newLen = n << 1;
				this.cubeX = Arrays.copyOf(this.cubeX, newLen);
				this.cubeY = Arrays.copyOf(this.cubeY, newLen);
				this.cubeZ = Arrays.copyOf(this.cubeZ, newLen);
			}
			this.cubeX[n] = x;
			this.cubeY[n] = y;
			this.cubeZ[n] = z;
			this.cubeCount = n + 1;
		}

		void addBox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ, long packedPos) {
			final int n = this.boxCount;
			if (n == this.boxMinX.length) {
				final int newLen = n << 1;
				this.boxMinX = Arrays.copyOf(this.boxMinX, newLen);
				this.boxMinY = Arrays.copyOf(this.boxMinY, newLen);
				this.boxMinZ = Arrays.copyOf(this.boxMinZ, newLen);
				this.boxMaxX = Arrays.copyOf(this.boxMaxX, newLen);
				this.boxMaxY = Arrays.copyOf(this.boxMaxY, newLen);
				this.boxMaxZ = Arrays.copyOf(this.boxMaxZ, newLen);
				this.boxPos = Arrays.copyOf(this.boxPos, newLen);
			}
			this.boxMinX[n] = minX;
			this.boxMinY[n] = minY;
			this.boxMinZ[n] = minZ;
			this.boxMaxX[n] = maxX;
			this.boxMaxY[n] = maxY;
			this.boxMaxZ[n] = maxZ;
			this.boxPos[n] = packedPos;
			this.boxCount = n + 1;
		}

		void addSmallMulti(double[] boxes, int bx, int by, int bz, long packedPos) {
			final int n = this.multiCount;
			if (n == this.multiBoxes.length) {
				final int newLen = n << 1;
				this.multiBoxes = Arrays.copyOf(this.multiBoxes, newLen);
				this.multiX = Arrays.copyOf(this.multiX, newLen);
				this.multiY = Arrays.copyOf(this.multiY, newLen);
				this.multiZ = Arrays.copyOf(this.multiZ, newLen);
				this.multiPos = Arrays.copyOf(this.multiPos, newLen);
			}
			this.multiBoxes[n] = boxes;
			this.multiX[n] = bx;
			this.multiY[n] = by;
			this.multiZ[n] = bz;
			this.multiPos[n] = packedPos;
			this.multiCount = n + 1;
		}

		void addComplex(VoxelShape movedShape, long packedPos) {
			final int n = this.complexShapes.size();
			if (n == this.complexPos.length) {
				this.complexPos = Arrays.copyOf(this.complexPos, n << 1);
			}
			this.complexShapes.add(movedShape);
			this.complexPos[n] = packedPos;
		}

		void addUniqueHeight(float h) {
			final int n = this.heightCount;
			final float[] arr = this.heights;
			for (int i = 0; i < n; i++) {
				if (arr[i] == h) {
					return;
				}
			}
			if (n == arr.length) {
				this.heights = Arrays.copyOf(arr, n << 1);
			}
			this.heights[n] = h;
			this.heightCount = n + 1;
		}
	}

	/**
	 * Full replacement implementation of {@code Entity.collide(Vec3)}, matching vanilla 26.3
	 * semantics and Lithium's lazy entity/border collision fetching.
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

		if (dx == 0.0 && dy == 0.0 && dz == 0.0) {
			return movement;
		}

		final double boxMinX = box.minX;
		final double boxMinY = box.minY;
		final double boxMinZ = box.minZ;
		final double boxMaxX = box.maxX;
		final double boxMaxY = box.maxY;
		final double boxMaxZ = box.maxZ;

		// Full Phase-1 swept bounding box: box.expandTowards(movement)
		final double sMinX = dx < 0.0 ? boxMinX + dx : boxMinX;
		final double sMaxX = dx > 0.0 ? boxMaxX + dx : boxMaxX;
		final double sMinY = dy < 0.0 ? boxMinY + dy : boxMinY;
		final double sMaxY = dy > 0.0 ? boxMaxY + dy : boxMaxY;
		final double sMinZ = dz < 0.0 ? boxMinZ + dz : boxMinZ;
		final double sMaxZ = dz > 0.0 ? boxMaxZ + dz : boxMaxZ;

		// Exact vanilla BlockCollisions Cursor3D bounds for sweptBox
		final int sBlockMinX = Mth.floor(sMinX - EPSILON) - 1;
		final int sBlockMaxX = Mth.floor(sMaxX + EPSILON) + 1;
		final int sBlockMinY = Mth.floor(sMinY - EPSILON) - 1;
		final int sBlockMaxY = Mth.floor(sMaxY + EPSILON) + 1;
		final int sBlockMinZ = Mth.floor(sMinZ - EPSILON) - 1;
		final int sBlockMaxZ = Mth.floor(sMaxZ + EPSILON) + 1;

		Scratch scratch = SCRATCH.get();
		if (scratch.stepInUse) {
			scratch = new Scratch();
		}
		final CollisionContext[] ctxHolder = scratch.ctxHolder;
		ctxHolder[0] = null;

		double curMinX = boxMinX;
		double curMinY = boxMinY;
		double curMinZ = boxMinZ;
		double curMaxX = boxMaxX;
		double curMaxY = boxMaxY;
		double curMaxZ = boxMaxZ;

		// Lazy entity collisions & world border (allocated/queried ONLY if an axis survives block collision != 0.0)
		List<VoxelShape> entityCollisions = null;
		boolean entityCollisionsFetched = false;
		VoxelShape worldBorderShape = null;
		boolean worldBorderChecked = false;

		// ======================== PHASE 1: NORMAL MOVEMENT ========================
		double cy = dy;
		if (dy != 0.0) {
			if (probeCachedBlockerZero(
					cache.lithiumoxide$getLastBlockerY(), AXIS_Y, dy,
					level, entity, ctxHolder, scratch.pos,
					curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
					sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
					sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
			)) {
				cy = 0.0;
			} else {
				cy = scanAxisBlocks(
						AXIS_Y, dy, level, entity, ctxHolder, scratch,
						curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
						sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
						sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
				);
				if (scratch.lastClampPos != Long.MIN_VALUE) {
					cache.lithiumoxide$setLastBlockerY(scratch.lastClampPos);
				}
				if (cy != 0.0) {
					if (!entityCollisionsFetched) {
						entityCollisionsFetched = true;
						entityCollisions = fetchEntityCollisions(level, entity, box, dx, dy, dz, maxUpStep);
					}
					if (!entityCollisions.isEmpty()) {
						cy = collideShapeList(Direction.Axis.Y, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, entityCollisions, cy);
					}
					if (cy != 0.0) {
						if (!worldBorderChecked) {
							worldBorderChecked = true;
							worldBorderShape = fetchWorldBorderShape(level, entity, sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ);
						}
						if (worldBorderShape != null) {
							cy = collideSingleShape(Direction.Axis.Y, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, worldBorderShape, cy);
						}
					}
				}
			}
			if (cy != 0.0) {
				curMinY += cy;
				curMaxY += cy;
			}
		}

		final boolean zFirst = Math.abs(dx) < Math.abs(dz);
		double cx = dx;
		double cz = dz;

		if (zFirst) {
			if (dz != 0.0) {
				if (probeCachedBlockerZero(
						cache.lithiumoxide$getLastBlockerZ(), AXIS_Z, dz,
						level, entity, ctxHolder, scratch.pos,
						curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
						sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
						sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
				)) {
					cz = 0.0;
				} else {
					cz = scanAxisBlocks(
							AXIS_Z, dz, level, entity, ctxHolder, scratch,
							curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
							sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
							sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
					);
					if (scratch.lastClampPos != Long.MIN_VALUE) {
						cache.lithiumoxide$setLastBlockerZ(scratch.lastClampPos);
					}
					if (cz != 0.0) {
						if (!entityCollisionsFetched) {
							entityCollisionsFetched = true;
							entityCollisions = fetchEntityCollisions(level, entity, box, dx, dy, dz, maxUpStep);
						}
						if (!entityCollisions.isEmpty()) {
							cz = collideShapeList(Direction.Axis.Z, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, entityCollisions, cz);
						}
						if (cz != 0.0) {
							if (!worldBorderChecked) {
								worldBorderChecked = true;
								worldBorderShape = fetchWorldBorderShape(level, entity, sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ);
							}
							if (worldBorderShape != null) {
								cz = collideSingleShape(Direction.Axis.Z, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, worldBorderShape, cz);
							}
						}
					}
				}
				if (cz != 0.0) {
					curMinZ += cz;
					curMaxZ += cz;
				}
			}

			if (dx != 0.0) {
				if (probeCachedBlockerZero(
						cache.lithiumoxide$getLastBlockerX(), AXIS_X, dx,
						level, entity, ctxHolder, scratch.pos,
						curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
						sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
						sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
				)) {
					cx = 0.0;
				} else {
					cx = scanAxisBlocks(
							AXIS_X, dx, level, entity, ctxHolder, scratch,
							curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
							sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
							sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
					);
					if (scratch.lastClampPos != Long.MIN_VALUE) {
						cache.lithiumoxide$setLastBlockerX(scratch.lastClampPos);
					}
					if (cx != 0.0) {
						if (!entityCollisionsFetched) {
							entityCollisionsFetched = true;
							entityCollisions = fetchEntityCollisions(level, entity, box, dx, dy, dz, maxUpStep);
						}
						if (!entityCollisions.isEmpty()) {
							cx = collideShapeList(Direction.Axis.X, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, entityCollisions, cx);
						}
						if (cx != 0.0) {
							if (!worldBorderChecked) {
								worldBorderChecked = true;
								worldBorderShape = fetchWorldBorderShape(level, entity, sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ);
							}
							if (worldBorderShape != null) {
								cx = collideSingleShape(Direction.Axis.X, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, worldBorderShape, cx);
							}
						}
					}
				}
			}
		} else {
			if (dx != 0.0) {
				if (probeCachedBlockerZero(
						cache.lithiumoxide$getLastBlockerX(), AXIS_X, dx,
						level, entity, ctxHolder, scratch.pos,
						curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
						sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
						sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
				)) {
					cx = 0.0;
				} else {
					cx = scanAxisBlocks(
							AXIS_X, dx, level, entity, ctxHolder, scratch,
							curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
							sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
							sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
					);
					if (scratch.lastClampPos != Long.MIN_VALUE) {
						cache.lithiumoxide$setLastBlockerX(scratch.lastClampPos);
					}
					if (cx != 0.0) {
						if (!entityCollisionsFetched) {
							entityCollisionsFetched = true;
							entityCollisions = fetchEntityCollisions(level, entity, box, dx, dy, dz, maxUpStep);
						}
						if (!entityCollisions.isEmpty()) {
							cx = collideShapeList(Direction.Axis.X, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, entityCollisions, cx);
						}
						if (cx != 0.0) {
							if (!worldBorderChecked) {
								worldBorderChecked = true;
								worldBorderShape = fetchWorldBorderShape(level, entity, sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ);
							}
							if (worldBorderShape != null) {
								cx = collideSingleShape(Direction.Axis.X, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, worldBorderShape, cx);
							}
						}
					}
				}
				if (cx != 0.0) {
					curMinX += cx;
					curMaxX += cx;
				}
			}

			if (dz != 0.0) {
				if (probeCachedBlockerZero(
						cache.lithiumoxide$getLastBlockerZ(), AXIS_Z, dz,
						level, entity, ctxHolder, scratch.pos,
						curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
						sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
						sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
				)) {
					cz = 0.0;
				} else {
					cz = scanAxisBlocks(
							AXIS_Z, dz, level, entity, ctxHolder, scratch,
							curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
							sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ,
							sBlockMinX, sBlockMaxX, sBlockMinY, sBlockMaxY, sBlockMinZ, sBlockMaxZ
					);
					if (scratch.lastClampPos != Long.MIN_VALUE) {
						cache.lithiumoxide$setLastBlockerZ(scratch.lastClampPos);
					}
					if (cz != 0.0) {
						if (!entityCollisionsFetched) {
							entityCollisionsFetched = true;
							entityCollisions = fetchEntityCollisions(level, entity, box, dx, dy, dz, maxUpStep);
						}
						if (!entityCollisions.isEmpty()) {
							cz = collideShapeList(Direction.Axis.Z, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, entityCollisions, cz);
						}
						if (cz != 0.0) {
							if (!worldBorderChecked) {
								worldBorderChecked = true;
								worldBorderShape = fetchWorldBorderShape(level, entity, sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ);
							}
							if (worldBorderShape != null) {
								cz = collideSingleShape(Direction.Axis.Z, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ, worldBorderShape, cz);
							}
						}
					}
				}
			}
		}

		final boolean xCollided = dx != cx;
		final boolean yCollided = dy != cy;
		final boolean zCollided = dz != cz;

		if (!xCollided && !yCollided && !zCollided) {
			ctxHolder[0] = null;
			return movement;
		}

		final boolean hitGround = yCollided && dy < 0.0;

		// ======================== PHASE 2: STEP-UP ========================
		if (maxUpStep > 0.0F && (hitGround || onGround) && (xCollided || zCollided)) {
			final double stepMinY = hitGround ? boxMinY + cy : boxMinY;
			final double stepMaxY = hitGround ? boxMaxY + cy : boxMaxY;

			// Exact vanilla stepSearchBox
			final double ssMinX = dx < 0.0 ? boxMinX + dx : boxMinX;
			final double ssMaxX = dx > 0.0 ? boxMaxX + dx : boxMaxX;
			final double ssMinY = hitGround ? stepMinY : stepMinY + STEP_DOWN_EPS;
			final double ssMaxY = stepMaxY + (double) maxUpStep;
			final double ssMinZ = dz < 0.0 ? boxMinZ + dz : boxMinZ;
			final double ssMaxZ = dz > 0.0 ? boxMaxZ + dz : boxMaxZ;

			final int ssBlockMinX = Mth.floor(ssMinX - EPSILON) - 1;
			final int ssBlockMaxX = Mth.floor(ssMaxX + EPSILON) + 1;
			final int ssBlockMinY = Mth.floor(ssMinY - EPSILON) - 1;
			final int ssBlockMaxY = Mth.floor(ssMaxY + EPSILON) + 1;
			final int ssBlockMinZ = Mth.floor(ssMinZ - EPSILON) - 1;
			final int ssBlockMaxZ = Mth.floor(ssMaxZ + EPSILON) + 1;

			// 2a. Tighten effectiveMaxY using live cached ceiling blocker (Y always runs first in collideWithShapes)
			double effectiveMaxY = maxUpStep;
			final long ceilingPos = cache.lithiumoxide$getLastCeilingBlocker();
			if (ceilingPos != Long.MIN_VALUE) {
				final double clampedY = probeCeilingMaxStepY(
						ceilingPos, effectiveMaxY, level, entity, ctxHolder, scratch.pos,
						boxMinX, stepMinY, boxMinZ, boxMaxX, stepMaxY, boxMaxZ,
						ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ,
						ssBlockMinX, ssBlockMaxX, ssBlockMinY, ssBlockMaxY, ssBlockMinZ, ssBlockMaxZ
				);
				if (clampedY < effectiveMaxY) {
					effectiveMaxY = Math.max(0.0, clampedY);
				}
			}

			// 2b. Generic interval-coverage proof in exact axisStepOrder (zero circularity!)
			if (canSkipStepUp(
					zFirst, dx, dz, cx, cz, xCollided, zCollided, effectiveMaxY,
					cache, level, entity, ctxHolder, scratch,
					boxMinX, stepMinY, boxMinZ, boxMaxX, stepMaxY, boxMaxZ,
					ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ,
					ssBlockMinX, ssBlockMaxX, ssBlockMinY, ssBlockMaxY, ssBlockMinZ, ssBlockMaxZ
			)) {
				ctxHolder[0] = null;
				return buildVec3(cx, cy, cz);
			}

			// 2c. Fast pooled step-up fallback (zero BlockCollisions, zero ImmutableList, zero FloatArraySet)
			if (!entityCollisionsFetched) {
				entityCollisions = fetchEntityCollisions(level, entity, box, dx, dy, dz, maxUpStep);
			}
			final Vec3 stepped = runFastStepUpFallback(
					zFirst, dx, dy, dz, cx, cy, cz, maxUpStep,
					boxMinX, boxMinY, boxMinZ, boxMaxX, boxMaxY, boxMaxZ,
					stepMinY, stepMaxY,
					ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ,
					ssBlockMinX, ssBlockMaxX, ssBlockMinY, ssBlockMaxY, ssBlockMinZ, ssBlockMaxZ,
					entityCollisions, cache, level, entity, ctxHolder, scratch
			);
			ctxHolder[0] = null;
			if (stepped != null) {
				return stepped;
			}
			return buildVec3(cx, cy, cz);
		}

		ctxHolder[0] = null;
		return buildVec3(cx, cy, cz);
	}

	private static Vec3 buildVec3(double x, double y, double z) {
		if (x == 0.0 && y == 0.0 && z == 0.0) {
			return Vec3.ZERO;
		}
		return new Vec3(x, y, z);
	}

	/**
	 * Live probe of a single cached blocker coordinate for absorbing-element {@code 0.0} clamp.
	 * Returns {@code true} ONLY when mathematically proven that vanilla {@code BlockCollisions}
	 * yields this block and {@code Shapes.collide} returns exact {@code 0.0}.
	 */
	private static boolean probeCachedBlockerZero(
			long packedPos,
			int axis,
			double dist,
			Level level,
			Entity entity,
			CollisionContext[] ctxHolder,
			BlockPos.MutableBlockPos mutablePos,
			double curMinX, double curMinY, double curMinZ,
			double curMaxX, double curMaxY, double curMaxZ,
			double sMinX, double sMinY, double sMinZ,
			double sMaxX, double sMaxY, double sMaxZ,
			int sBlockMinX, int sBlockMaxX,
			int sBlockMinY, int sBlockMaxY,
			int sBlockMinZ, int sBlockMaxZ
	) {
		if (packedPos == Long.MIN_VALUE || Math.abs(dist) < EPSILON) {
			return false;
		}
		final int bx = BlockPos.getX(packedPos);
		final int by = BlockPos.getY(packedPos);
		final int bz = BlockPos.getZ(packedPos);

		// Fast integer bounds check BEFORE any chunk/section read
		if (bx < sBlockMinX || bx > sBlockMaxX
				|| by < sBlockMinY || by > sBlockMaxY
				|| bz < sBlockMinZ || bz > sBlockMaxZ) {
			return false;
		}
		final int edgeCount = ((bx == sBlockMinX || bx == sBlockMaxX) ? 1 : 0)
				+ ((by == sBlockMinY || by == sBlockMaxY) ? 1 : 0)
				+ ((bz == sBlockMinZ || bz == sBlockMaxZ) ? 1 : 0);
		if (edgeCount == 3) {
			return false;
		}

		final BlockState state = getBlockStateForCollisionsSingle(level, bx, by, bz);
		if (state == null || state.isAir()) {
			return false;
		}
		if (edgeCount == 1 && !state.hasLargeCollisionShape()) {
			return false;
		}
		if (edgeCount == 2 && !state.is(Blocks.MOVING_PISTON)) {
			return false;
		}

		final VoxelShape shape = getCollisionShape(state, level, entity, ctxHolder, mutablePos, bx, by, bz);
		if (shape == FULL_BLOCK) {
			if (!intersectsUnitCube(sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ, bx, by, bz)) {
				return false;
			}
			return collideSingleBox(
					axis, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
					bx, by, bz, bx + 1.0, by + 1.0, bz + 1.0, dist
			) == 0.0;
		}
		if (shape.isEmpty()) {
			return false;
		}

		final VoxelShapeBoxCacheAccess boxAccess = (VoxelShapeBoxCacheAccess) shape;
		final byte boxState = boxAccess.lithiumoxide$ensureBoxCache();
		if (boxState == VoxelShapeBoxCacheAccess.STATE_SINGLE_BOX) {
			final double bMinX = bx + boxAccess.lithiumoxide$getSingleMinX();
			final double bMinY = by + boxAccess.lithiumoxide$getSingleMinY();
			final double bMinZ = bz + boxAccess.lithiumoxide$getSingleMinZ();
			final double bMaxX = bx + boxAccess.lithiumoxide$getSingleMaxX();
			final double bMaxY = by + boxAccess.lithiumoxide$getSingleMaxY();
			final double bMaxZ = bz + boxAccess.lithiumoxide$getSingleMaxZ();
			if (!intersectsJNE(sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ, bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ)) {
				return false;
			}
			return collideSingleBox(
					axis, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
					bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ, dist
			) == 0.0;
		}
		if (boxState == VoxelShapeBoxCacheAccess.STATE_SMALL_MULTI_BOX) {
			final double[] boxes = boxAccess.lithiumoxide$getMultiBoxes();
			if (!intersectsSmallMultiBox(sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ, bx, by, bz, boxes)) {
				return false;
			}
			return collideSmallMultiBox(
					axis, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
					bx, by, bz, boxes, dist
			) == 0.0;
		}
		if (boxState == VoxelShapeBoxCacheAccess.STATE_EMPTY) {
			return false;
		}

		// Large multi-box shape (> 8 boxes, rare)
		final VoxelShape moved = shape.move((double) bx, (double) by, (double) bz);
		if (!Shapes.joinIsNotEmpty(moved, Shapes.create(sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ), BooleanOp.AND)) {
			return false;
		}
		final AABB curAABB = new AABB(curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ);
		return moved.collide(axisFromOrdinal(axis), curAABB, dist) == 0.0;
	}

	/**
	 * Fast raw-(x,y,z) section-cached block scan for a single axis in Phase 1.
	 * Matches vanilla {@code BlockCollisions} bounds, edgeCount filtering, and {@code Shapes.collide}
	 * early-zero semantics.
	 */
	private static double scanAxisBlocks(
			int axis,
			double dist,
			Level level,
			Entity entity,
			CollisionContext[] ctxHolder,
			Scratch scratch,
			double curMinX, double curMinY, double curMinZ,
			double curMaxX, double curMaxY, double curMaxZ,
			double sMinX, double sMinY, double sMinZ,
			double sMaxX, double sMaxY, double sMaxZ,
			int sBlockMinX, int sBlockMaxX,
			int sBlockMinY, int sBlockMaxY,
			int sBlockMinZ, int sBlockMaxZ
	) {
		scratch.lastClampPos = Long.MIN_VALUE;
		scratch.lastHitZero = false;

		// Tighten scan range to the swept strip for this axis (with -1/+1 margin for tall/moving shapes),
		// clamped to the exact BlockCollisions sweptBox bounds.
		// For sub-epsilon movements (< 1e-7), scan the full sweptBox so any intersecting block zeroes dist
		// identically to vanilla Shapes.collide.
		final int minX, maxX, minY, maxY, minZ, maxZ;
		if (Math.abs(dist) < EPSILON) {
			minX = sBlockMinX;
			maxX = sBlockMaxX;
			minY = sBlockMinY;
			maxY = sBlockMaxY;
			minZ = sBlockMinZ;
			maxZ = sBlockMaxZ;
		} else if (axis == AXIS_Y) {
			minX = Math.max(sBlockMinX, Mth.floor(curMinX - EPSILON) - 1);
			maxX = Math.min(sBlockMaxX, Mth.floor(curMaxX + EPSILON) + 1);
			minZ = Math.max(sBlockMinZ, Mth.floor(curMinZ - EPSILON) - 1);
			maxZ = Math.min(sBlockMaxZ, Mth.floor(curMaxZ + EPSILON) + 1);
			if (dist < 0.0) {
				minY = Math.max(sBlockMinY, Mth.floor(curMinY + dist - EPSILON) - 1);
				maxY = Math.min(sBlockMaxY, Mth.floor(curMinY + EPSILON) + 1);
			} else {
				minY = Math.max(sBlockMinY, Mth.floor(curMaxY - EPSILON) - 1);
				maxY = Math.min(sBlockMaxY, Mth.floor(curMaxY + dist + EPSILON) + 1);
			}
		} else if (axis == AXIS_X) {
			minY = Math.max(sBlockMinY, Mth.floor(curMinY - EPSILON) - 1);
			maxY = Math.min(sBlockMaxY, Mth.floor(curMaxY + EPSILON) + 1);
			minZ = Math.max(sBlockMinZ, Mth.floor(curMinZ - EPSILON) - 1);
			maxZ = Math.min(sBlockMaxZ, Mth.floor(curMaxZ + EPSILON) + 1);
			if (dist < 0.0) {
				minX = Math.max(sBlockMinX, Mth.floor(curMinX + dist - EPSILON) - 1);
				maxX = Math.min(sBlockMaxX, Mth.floor(curMinX + EPSILON) + 1);
			} else {
				minX = Math.max(sBlockMinX, Mth.floor(curMaxX - EPSILON) - 1);
				maxX = Math.min(sBlockMaxX, Mth.floor(curMaxX + dist + EPSILON) + 1);
			}
		} else {
			minX = Math.max(sBlockMinX, Mth.floor(curMinX - EPSILON) - 1);
			maxX = Math.min(sBlockMaxX, Mth.floor(curMaxX + EPSILON) + 1);
			minY = Math.max(sBlockMinY, Mth.floor(curMinY - EPSILON) - 1);
			maxY = Math.min(sBlockMaxY, Mth.floor(curMaxY + EPSILON) + 1);
			if (dist < 0.0) {
				minZ = Math.max(sBlockMinZ, Mth.floor(curMinZ + dist - EPSILON) - 1);
				maxZ = Math.min(sBlockMaxZ, Mth.floor(curMinZ + EPSILON) + 1);
			} else {
				minZ = Math.max(sBlockMinZ, Mth.floor(curMaxZ - EPSILON) - 1);
				maxZ = Math.min(sBlockMaxZ, Mth.floor(curMaxZ + dist + EPSILON) + 1);
			}
		}

		final int clampMinY = Math.max(minY, level.getMinY());
		final int clampMaxY = Math.min(maxY, level.getMaxY());
		if (clampMinY > clampMaxY || minX > maxX || minZ > maxZ) {
			return dist;
		}

		final BlockPos.MutableBlockPos mutablePos = scratch.pos;
		final Direction.Axis dirAxis = axisFromOrdinal(axis);
		VoxelShape sweptEntityShape = null;
		AABB curAABB = null;

		int lastCx = Integer.MIN_VALUE;
		int lastCz = Integer.MIN_VALUE;
		BlockGetter lastBg = null;
		LevelChunkSection[] lastSections = null;
		int lastSecIdx = Integer.MIN_VALUE;
		LevelChunkSection lastSec = null;

		double d = dist;
		final double origDist = dist;

		for (int by = clampMinY; by <= clampMaxY; by++) {
			final int ey = (by == sBlockMinY || by == sBlockMaxY) ? 1 : 0;
			final int secIdx = level.getSectionIndex(by);
			final int localY = by & 15;
			if (secIdx != lastSecIdx) {
				lastSecIdx = secIdx;
				lastSec = (lastSections != null && secIdx >= 0 && secIdx < lastSections.length) ? lastSections[secIdx] : null;
			}

			for (int bz = minZ; bz <= maxZ; bz++) {
				final int eyz = ey + ((bz == sBlockMinZ || bz == sBlockMaxZ) ? 1 : 0);
				final int cz = bz >> 4;
				final int localZ = bz & 15;

				for (int bx = minX; bx <= maxX; bx++) {
					final int edgeCount = eyz + ((bx == sBlockMinX || bx == sBlockMaxX) ? 1 : 0);
					if (edgeCount == 3) {
						continue;
					}

					final int cx = bx >> 4;
					if (cx != lastCx || cz != lastCz) {
						lastCx = cx;
						lastCz = cz;
						lastBg = level.getChunkForCollisions(cx, cz);
						if (lastBg instanceof LevelChunk lc) {
							lastSections = lc.isEmpty() ? null : lc.getSections();
						} else if (lastBg instanceof ChunkAccess ca) {
							lastSections = ca.getSections();
						} else {
							lastSections = null;
						}
						lastSec = (lastSections != null && secIdx >= 0 && secIdx < lastSections.length) ? lastSections[secIdx] : null;
					}
					if (lastBg == null) {
						continue;
					}

					final BlockState state;
					if (lastSections != null) {
						if (lastSec == null || lastSec.hasOnlyAir()) {
							continue;
						}
						state = lastSec.getBlockState(bx & 15, localY, localZ);
					} else {
						state = lastBg.getBlockState(mutablePos.set(bx, by, bz));
					}

					if (state.isAir()) {
						continue;
					}
					if (edgeCount == 1 && !state.hasLargeCollisionShape()) {
						continue;
					}
					if (edgeCount == 2 && !state.is(Blocks.MOVING_PISTON)) {
						continue;
					}

					final VoxelShape shape = getCollisionShape(state, level, entity, ctxHolder, mutablePos, bx, by, bz);
					if (shape == FULL_BLOCK) {
						if (!intersectsUnitCube(sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ, bx, by, bz)) {
							continue;
						}
						if (Math.abs(d) < EPSILON) {
							scratch.lastHitZero = true;
							return 0.0;
						}
						final double next = collideSingleBox(
								axis, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
								bx, by, bz, bx + 1.0, by + 1.0, bz + 1.0, d
						);
						if (next != d) {
							d = next;
							scratch.lastClampPos = BlockPos.asLong(bx, by, bz);
							if (d == 0.0) {
								scratch.lastHitZero = true;
								return 0.0;
							}
						}
					} else if (!shape.isEmpty()) {
						final VoxelShapeBoxCacheAccess boxAccess = (VoxelShapeBoxCacheAccess) shape;
						final byte boxState = boxAccess.lithiumoxide$ensureBoxCache();
						if (boxState == VoxelShapeBoxCacheAccess.STATE_SINGLE_BOX) {
							final double bMinX = bx + boxAccess.lithiumoxide$getSingleMinX();
							final double bMinY = by + boxAccess.lithiumoxide$getSingleMinY();
							final double bMinZ = bz + boxAccess.lithiumoxide$getSingleMinZ();
							final double bMaxX = bx + boxAccess.lithiumoxide$getSingleMaxX();
							final double bMaxY = by + boxAccess.lithiumoxide$getSingleMaxY();
							final double bMaxZ = bz + boxAccess.lithiumoxide$getSingleMaxZ();
							if (!intersectsJNE(sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ, bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ)) {
								continue;
							}
							if (Math.abs(d) < EPSILON) {
								scratch.lastHitZero = true;
								return 0.0;
							}
							final double next = collideSingleBox(
									axis, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
									bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ, d
							);
							if (next != d) {
								d = next;
								scratch.lastClampPos = BlockPos.asLong(bx, by, bz);
								if (d == 0.0) {
									scratch.lastHitZero = true;
									return 0.0;
								}
							}
						} else if (boxState == VoxelShapeBoxCacheAccess.STATE_SMALL_MULTI_BOX) {
							final double[] boxes = boxAccess.lithiumoxide$getMultiBoxes();
							if (!intersectsSmallMultiBox(sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ, bx, by, bz, boxes)) {
								continue;
							}
							if (Math.abs(d) < EPSILON) {
								scratch.lastHitZero = true;
								return 0.0;
							}
							final double next = collideSmallMultiBox(
									axis, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
									bx, by, bz, boxes, d
							);
							if (next != d) {
								d = next;
								scratch.lastClampPos = BlockPos.asLong(bx, by, bz);
								if (d == 0.0) {
									scratch.lastHitZero = true;
									return 0.0;
								}
							}
						} else if (boxState == VoxelShapeBoxCacheAccess.STATE_LARGE_MULTI_BOX) {
							final VoxelShape moved = shape.move((double) bx, (double) by, (double) bz);
							if (sweptEntityShape == null) {
								sweptEntityShape = Shapes.create(sMinX, sMinY, sMinZ, sMaxX, sMaxY, sMaxZ);
							}
							if (!Shapes.joinIsNotEmpty(moved, sweptEntityShape, BooleanOp.AND)) {
								continue;
							}
							if (Math.abs(d) < EPSILON) {
								scratch.lastHitZero = true;
								return 0.0;
							}
							if (curAABB == null) {
								curAABB = new AABB(curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ);
							}
							final double next = moved.collide(dirAxis, curAABB, d);
							if (next != d) {
								d = next;
								scratch.lastClampPos = BlockPos.asLong(bx, by, bz);
								if (d == 0.0) {
									scratch.lastHitZero = true;
									return 0.0;
								}
							}
						}
					}
				}
			}
		}

		if (d == origDist) {
			scratch.lastClampPos = Long.MIN_VALUE;
		}
		return d;
	}

	/**
	 * Probes the live cached ceiling blocker along +Y from {@code stepBox} with {@code maxUpStep}.
	 * Returns the tightened upper bound on step-up Y displacement (or {@code maxUpStep} on miss).
	 */
	private static double probeCeilingMaxStepY(
			long packedPos,
			double maxUpStep,
			Level level,
			Entity entity,
			CollisionContext[] ctxHolder,
			BlockPos.MutableBlockPos mutablePos,
			double stepMinX, double stepMinY, double stepMinZ,
			double stepMaxX, double stepMaxY, double stepMaxZ,
			double ssMinX, double ssMinY, double ssMinZ,
			double ssMaxX, double ssMaxY, double ssMaxZ,
			int ssBlockMinX, int ssBlockMaxX,
			int ssBlockMinY, int ssBlockMaxY,
			int ssBlockMinZ, int ssBlockMaxZ
	) {
		final int bx = BlockPos.getX(packedPos);
		final int by = BlockPos.getY(packedPos);
		final int bz = BlockPos.getZ(packedPos);
		if (bx < ssBlockMinX || bx > ssBlockMaxX
				|| by < ssBlockMinY || by > ssBlockMaxY
				|| bz < ssBlockMinZ || bz > ssBlockMaxZ) {
			return maxUpStep;
		}
		final int edgeCount = ((bx == ssBlockMinX || bx == ssBlockMaxX) ? 1 : 0)
				+ ((by == ssBlockMinY || by == ssBlockMaxY) ? 1 : 0)
				+ ((bz == ssBlockMinZ || bz == ssBlockMaxZ) ? 1 : 0);
		if (edgeCount == 3) {
			return maxUpStep;
		}

		final BlockState state = getBlockStateForCollisionsSingle(level, bx, by, bz);
		if (state == null || state.isAir()) {
			return maxUpStep;
		}
		if (edgeCount == 1 && !state.hasLargeCollisionShape()) {
			return maxUpStep;
		}
		if (edgeCount == 2 && !state.is(Blocks.MOVING_PISTON)) {
			return maxUpStep;
		}

		final VoxelShape shape = getCollisionShape(state, level, entity, ctxHolder, mutablePos, bx, by, bz);
		if (shape == FULL_BLOCK) {
			if (!intersectsUnitCube(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ, bx, by, bz)) {
				return maxUpStep;
			}
			return collideSingleBox(
					AXIS_Y, stepMinX, stepMinY, stepMinZ, stepMaxX, stepMaxY, stepMaxZ,
					bx, by, bz, bx + 1.0, by + 1.0, bz + 1.0, maxUpStep
			);
		}
		if (shape.isEmpty()) {
			return maxUpStep;
		}
		final VoxelShapeBoxCacheAccess boxAccess = (VoxelShapeBoxCacheAccess) shape;
		final byte boxState = boxAccess.lithiumoxide$ensureBoxCache();
		if (boxState == VoxelShapeBoxCacheAccess.STATE_SINGLE_BOX) {
			final double bMinX = bx + boxAccess.lithiumoxide$getSingleMinX();
			final double bMinY = by + boxAccess.lithiumoxide$getSingleMinY();
			final double bMinZ = bz + boxAccess.lithiumoxide$getSingleMinZ();
			final double bMaxX = bx + boxAccess.lithiumoxide$getSingleMaxX();
			final double bMaxY = by + boxAccess.lithiumoxide$getSingleMaxY();
			final double bMaxZ = bz + boxAccess.lithiumoxide$getSingleMaxZ();
			if (!intersectsJNE(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ, bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ)) {
				return maxUpStep;
			}
			return collideSingleBox(
					AXIS_Y, stepMinX, stepMinY, stepMinZ, stepMaxX, stepMaxY, stepMaxZ,
					bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ, maxUpStep
			);
		}
		if (boxState == VoxelShapeBoxCacheAccess.STATE_SMALL_MULTI_BOX) {
			final double[] boxes = boxAccess.lithiumoxide$getMultiBoxes();
			if (!intersectsSmallMultiBox(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ, bx, by, bz, boxes)) {
				return maxUpStep;
			}
			return collideSmallMultiBox(
					AXIS_Y, stepMinX, stepMinY, stepMinZ, stepMaxX, stepMaxY, stepMaxZ,
					bx, by, bz, boxes, maxUpStep
			);
		}
		if (boxState == VoxelShapeBoxCacheAccess.STATE_LARGE_MULTI_BOX) {
			final VoxelShape moved = shape.move((double) bx, (double) by, (double) bz);
			if (!Shapes.joinIsNotEmpty(moved, Shapes.create(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ), BooleanOp.AND)) {
				return maxUpStep;
			}
			return moved.collide(Direction.Axis.Y, new AABB(stepMinX, stepMinY, stepMinZ, stepMaxX, stepMaxY, stepMaxZ), maxUpStep);
		}
		return maxUpStep;
	}

	/**
	 * Proves that for every candidate step-up height {@code h} in {@code [0, maxUpStep]},
	 * {@code stepped.horizontalDistanceSqr() <= cx*cx + cz*cz}.
	 * Evaluates axes strictly in {@code Direction.axisStepOrder} to eliminate any circularity.
	 */
	private static boolean canSkipStepUp(
			boolean zFirst,
			double dx, double dz,
			double cx, double cz,
			boolean xCollided, boolean zCollided,
			double effectiveMaxY,
			EntityCollisionCacheAccess cache,
			Level level,
			Entity entity,
			CollisionContext[] ctxHolder,
			Scratch scratch,
			double stepMinX, double stepMinY, double stepMinZ,
			double stepMaxX, double stepMaxY, double stepMaxZ,
			double ssMinX, double ssMinY, double ssMinZ,
			double ssMaxX, double ssMaxY, double ssMaxZ,
			int ssBlockMinX, int ssBlockMaxX,
			int ssBlockMinY, int ssBlockMaxY,
			int ssBlockMinZ, int ssBlockMaxZ
	) {
		if (zFirst) {
			final boolean zProvenZero;
			if (dz == 0.0 || !zCollided) {
				zProvenZero = (dz == 0.0);
			} else if (cz == 0.0 && Math.abs(dz) >= EPSILON) {
				if (!isHorizontalAxisCovered(
						AXIS_Z, dz, effectiveMaxY,
						cache.lithiumoxide$getLastBlockerZ(), cache.lithiumoxide$getLastHeadBlockerZ(),
						stepMinZ, stepMaxZ, stepMinX, stepMaxX, stepMinY, stepMaxY,
						ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ,
						ssBlockMinX, ssBlockMaxX, ssBlockMinY, ssBlockMaxY, ssBlockMinZ, ssBlockMaxZ,
						level, entity, ctxHolder, scratch
				)) {
					return false;
				}
				zProvenZero = true;
			} else {
				return false;
			}

			if (dx == 0.0 || !xCollided) {
				return true;
			}
			if (cx == 0.0 && Math.abs(dx) >= EPSILON) {
				final double worstMinZ = zProvenZero ? stepMinZ : Math.max(stepMinZ, stepMinZ + dz);
				final double worstMaxZ = zProvenZero ? stepMaxZ : Math.min(stepMaxZ, stepMaxZ + dz);
				if (worstMinZ >= worstMaxZ) {
					return false;
				}
				return isHorizontalAxisCovered(
						AXIS_X, dx, effectiveMaxY,
						cache.lithiumoxide$getLastBlockerX(), cache.lithiumoxide$getLastHeadBlockerX(),
						stepMinX, stepMaxX, worstMinZ, worstMaxZ, stepMinY, stepMaxY,
						ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ,
						ssBlockMinX, ssBlockMaxX, ssBlockMinY, ssBlockMaxY, ssBlockMinZ, ssBlockMaxZ,
						level, entity, ctxHolder, scratch
				);
			}
			return false;
		} else {
			final boolean xProvenZero;
			if (dx == 0.0 || !xCollided) {
				xProvenZero = (dx == 0.0);
			} else if (cx == 0.0 && Math.abs(dx) >= EPSILON) {
				if (!isHorizontalAxisCovered(
						AXIS_X, dx, effectiveMaxY,
						cache.lithiumoxide$getLastBlockerX(), cache.lithiumoxide$getLastHeadBlockerX(),
						stepMinX, stepMaxX, stepMinZ, stepMaxZ, stepMinY, stepMaxY,
						ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ,
						ssBlockMinX, ssBlockMaxX, ssBlockMinY, ssBlockMaxY, ssBlockMinZ, ssBlockMaxZ,
						level, entity, ctxHolder, scratch
				)) {
					return false;
				}
				xProvenZero = true;
			} else {
				return false;
			}

			if (dz == 0.0 || !zCollided) {
				return true;
			}
			if (cz == 0.0 && Math.abs(dz) >= EPSILON) {
				final double worstMinX = xProvenZero ? stepMinX : Math.max(stepMinX, stepMinX + dx);
				final double worstMaxX = xProvenZero ? stepMaxX : Math.min(stepMaxX, stepMaxX + dx);
				if (worstMinX >= worstMaxX) {
					return false;
				}
				return isHorizontalAxisCovered(
						AXIS_Z, dz, effectiveMaxY,
						cache.lithiumoxide$getLastBlockerZ(), cache.lithiumoxide$getLastHeadBlockerZ(),
						stepMinZ, stepMaxZ, worstMinX, worstMaxX, stepMinY, stepMaxY,
						ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ,
						ssBlockMinX, ssBlockMaxX, ssBlockMinY, ssBlockMaxY, ssBlockMinZ, ssBlockMaxZ,
						level, entity, ctxHolder, scratch
				);
			}
			return false;
		}
	}

	/**
	 * Checks whether the union of valid blocking Y-intervals from live blockers at {@code pos1}/{@code pos2}
	 * (supporting unit cubes, single-box, and small multi-box shapes) covers {@code [-EPSILON, effectiveMaxY]}.
	 */
	private static boolean isHorizontalAxisCovered(
			int axis,
			double dA,
			double effectiveMaxY,
			long pos1,
			long pos2,
			double stepMinA, double stepMaxA,
			double worstMinO, double worstMaxO,
			double stepMinY, double stepMaxY,
			double ssMinX, double ssMinY, double ssMinZ,
			double ssMaxX, double ssMaxY, double ssMaxZ,
			int ssBlockMinX, int ssBlockMaxX,
			int ssBlockMinY, int ssBlockMaxY,
			int ssBlockMinZ, int ssBlockMaxZ,
			Level level,
			Entity entity,
			CollisionContext[] ctxHolder,
			Scratch scratch
	) {
		final double[] ivLo = scratch.ivLo;
		final double[] ivHi = scratch.ivHi;
		int count = appendBlockingYIntervals(
				pos1, axis, dA, stepMinA, stepMaxA, worstMinO, worstMaxO, stepMinY, stepMaxY,
				ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ,
				ssBlockMinX, ssBlockMaxX, ssBlockMinY, ssBlockMaxY, ssBlockMinZ, ssBlockMaxZ,
				level, entity, ctxHolder, scratch.pos, ivLo, ivHi, 0
		);

		// Fast path: check if pos1 alone already covers [-EPSILON, effectiveMaxY]
		if (count > 0 && intervalsCover(ivLo, ivHi, count, effectiveMaxY)) {
			return true;
		}

		if (pos2 == Long.MIN_VALUE || pos2 == pos1) {
			return false;
		}

		count = appendBlockingYIntervals(
				pos2, axis, dA, stepMinA, stepMaxA, worstMinO, worstMaxO, stepMinY, stepMaxY,
				ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ,
				ssBlockMinX, ssBlockMaxX, ssBlockMinY, ssBlockMaxY, ssBlockMinZ, ssBlockMaxZ,
				level, entity, ctxHolder, scratch.pos, ivLo, ivHi, count
		);

		return count > 0 && intervalsCover(ivLo, ivHi, count, effectiveMaxY);
	}

	private static boolean intervalsCover(double[] ivLo, double[] ivHi, int count, double targetMax) {
		double covered = -EPSILON;
		boolean progressed;
		do {
			progressed = false;
			for (int i = 0; i < count; i++) {
				if (ivLo[i] <= covered && ivHi[i] > covered) {
					covered = ivHi[i];
					if (covered >= targetMax) {
						return true;
					}
					progressed = true;
				}
			}
		} while (progressed);
		return covered >= targetMax;
	}

	/**
	 * Appends all step-Y intervals {@code [bMinY - stepMaxY + INTERVAL_EPS, bMaxY - stepMinY - INTERVAL_EPS]}
	 * from sub-boxes of {@code packedPos} that block {@code axis} at exact {@code 0.0} across {@code [worstMinO, worstMaxO]}.
	 */
	private static int appendBlockingYIntervals(
			long packedPos,
			int axis,
			double dA,
			double stepMinA, double stepMaxA,
			double worstMinO, double worstMaxO,
			double stepMinY, double stepMaxY,
			double ssMinX, double ssMinY, double ssMinZ,
			double ssMaxX, double ssMaxY, double ssMaxZ,
			int ssBlockMinX, int ssBlockMaxX,
			int ssBlockMinY, int ssBlockMaxY,
			int ssBlockMinZ, int ssBlockMaxZ,
			Level level,
			Entity entity,
			CollisionContext[] ctxHolder,
			BlockPos.MutableBlockPos mutablePos,
			double[] ivLo,
			double[] ivHi,
			int count
	) {
		if (packedPos == Long.MIN_VALUE) {
			return count;
		}
		final int bx = BlockPos.getX(packedPos);
		final int by = BlockPos.getY(packedPos);
		final int bz = BlockPos.getZ(packedPos);
		if (bx < ssBlockMinX || bx > ssBlockMaxX
				|| by < ssBlockMinY || by > ssBlockMaxY
				|| bz < ssBlockMinZ || bz > ssBlockMaxZ) {
			return count;
		}
		final int edgeCount = ((bx == ssBlockMinX || bx == ssBlockMaxX) ? 1 : 0)
				+ ((by == ssBlockMinY || by == ssBlockMaxY) ? 1 : 0)
				+ ((bz == ssBlockMinZ || bz == ssBlockMaxZ) ? 1 : 0);
		if (edgeCount == 3) {
			return count;
		}

		final BlockState state = getBlockStateForCollisionsSingle(level, bx, by, bz);
		if (state == null || state.isAir()) {
			return count;
		}
		if (edgeCount == 1 && !state.hasLargeCollisionShape()) {
			return count;
		}
		if (edgeCount == 2 && !state.is(Blocks.MOVING_PISTON)) {
			return count;
		}

		final VoxelShape shape = getCollisionShape(state, level, entity, ctxHolder, mutablePos, bx, by, bz);
		if (shape == FULL_BLOCK) {
			if (!intersectsUnitCube(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ, bx, by, bz)) {
				return count;
			}
			return maybeAddBoxInterval(
					axis, dA, stepMinA, stepMaxA, worstMinO, worstMaxO, stepMinY, stepMaxY,
					bx, by, bz, bx + 1.0, by + 1.0, bz + 1.0, ivLo, ivHi, count
			);
		}
		if (shape.isEmpty()) {
			return count;
		}
		final VoxelShapeBoxCacheAccess boxAccess = (VoxelShapeBoxCacheAccess) shape;
		final byte boxState = boxAccess.lithiumoxide$ensureBoxCache();
		if (boxState == VoxelShapeBoxCacheAccess.STATE_SINGLE_BOX) {
			final double bMinX = bx + boxAccess.lithiumoxide$getSingleMinX();
			final double bMinY = by + boxAccess.lithiumoxide$getSingleMinY();
			final double bMinZ = bz + boxAccess.lithiumoxide$getSingleMinZ();
			final double bMaxX = bx + boxAccess.lithiumoxide$getSingleMaxX();
			final double bMaxY = by + boxAccess.lithiumoxide$getSingleMaxY();
			final double bMaxZ = bz + boxAccess.lithiumoxide$getSingleMaxZ();
			if (!intersectsJNE(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ, bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ)) {
				return count;
			}
			return maybeAddBoxInterval(
					axis, dA, stepMinA, stepMaxA, worstMinO, worstMaxO, stepMinY, stepMaxY,
					bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ, ivLo, ivHi, count
			);
		}
		if (boxState == VoxelShapeBoxCacheAccess.STATE_SMALL_MULTI_BOX) {
			final double[] boxes = boxAccess.lithiumoxide$getMultiBoxes();
			if (!intersectsSmallMultiBox(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ, bx, by, bz, boxes)) {
				return count;
			}
			for (int i = 0; i < boxes.length && count < ivLo.length; i += 6) {
				count = maybeAddBoxInterval(
						axis, dA, stepMinA, stepMaxA, worstMinO, worstMaxO, stepMinY, stepMaxY,
						bx + boxes[i], by + boxes[i + 1], bz + boxes[i + 2],
						bx + boxes[i + 3], by + boxes[i + 4], bz + boxes[i + 5],
						ivLo, ivHi, count
				);
			}
		}
		return count;
	}

	private static int maybeAddBoxInterval(
			int axis,
			double dA,
			double stepMinA, double stepMaxA,
			double worstMinO, double worstMaxO,
			double stepMinY, double stepMaxY,
			double bMinX, double bMinY, double bMinZ,
			double bMaxX, double bMaxY, double bMaxZ,
			double[] ivLo, double[] ivHi, int count
	) {
		final double bMinA = (axis == AXIS_X) ? bMinX : bMinZ;
		final double bMaxA = (axis == AXIS_X) ? bMaxX : bMaxZ;
		final double bMinO = (axis == AXIS_X) ? bMinZ : bMinX;
		final double bMaxO = (axis == AXIS_X) ? bMaxZ : bMaxX;

		if (!(worstMaxO - EPSILON >= bMinO && worstMinO + EPSILON < bMaxO)) {
			return count;
		}
		if (dA > 0.0) {
			if (!(stepMaxA - EPSILON < bMinA && (bMinA - stepMaxA) == 0.0)) {
				return count;
			}
		} else {
			if (!(stepMinA + EPSILON >= bMaxA && (bMaxA - stepMinA) == 0.0)) {
				return count;
			}
		}
		final double lo = bMinY - stepMaxY + INTERVAL_EPS;
		final double hi = bMaxY - stepMinY - INTERVAL_EPS;
		if (lo < hi && count < ivLo.length) {
			ivLo[count] = lo;
			ivHi[count] = hi;
			return count + 1;
		}
		return count;
	}

	/**
	 * Pooled, allocation-minimal Phase-2 step-up fallback matching vanilla
	 * {@code collectCollidersIgnoringWorldBorder} + {@code collectCandidateStepUpHeights} +
	 * {@code collideWithShapes} 100%, while learning ceiling &amp; upper-head blockers for subsequent ticks.
	 */
	private static Vec3 runFastStepUpFallback(
			boolean zFirst,
			double dx, double dy, double dz,
			double cx, double cy, double cz,
			float maxUpStep,
			double boxMinX, double boxMinY, double boxMinZ,
			double boxMaxX, double boxMaxY, double boxMaxZ,
			double stepMinY, double stepMaxY,
			double ssMinX, double ssMinY, double ssMinZ,
			double ssMaxX, double ssMaxY, double ssMaxZ,
			int ssBlockMinX, int ssBlockMaxX,
			int ssBlockMinY, int ssBlockMaxY,
			int ssBlockMinZ, int ssBlockMaxZ,
			List<VoxelShape> entityCollisions,
			EntityCollisionCacheAccess cache,
			Level level,
			Entity entity,
			CollisionContext[] ctxHolder,
			Scratch scratch
	) {
		scratch.stepInUse = true;
		try {
			scratch.resetStepBuffers();

			// 1. Add entity collisions & world border (exact vanilla order: entities -> worldBorder -> blocks)
			if (entityCollisions != null && !entityCollisions.isEmpty()) {
				scratch.extraShapes.addAll(entityCollisions);
			}
			final VoxelShape wbShape = fetchWorldBorderShape(level, entity, ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ);
			if (wbShape != null) {
				scratch.extraShapes.add(wbShape);
			}

			// 2. Scan stepSearchBox once into pooled cubes / singleBoxes / smallMulti / complexShapes
			final int clampMinY = Math.max(ssBlockMinY, level.getMinY());
			final int clampMaxY = Math.min(ssBlockMaxY, level.getMaxY());
			final BlockPos.MutableBlockPos mutablePos = scratch.pos;
			VoxelShape stepEntityShape = null;

			int lastCx = Integer.MIN_VALUE;
			int lastCz = Integer.MIN_VALUE;
			BlockGetter lastBg = null;
			LevelChunkSection[] lastSections = null;
			int lastSecIdx = Integer.MIN_VALUE;
			LevelChunkSection lastSec = null;

			for (int by = clampMinY; by <= clampMaxY; by++) {
				final int ey = (by == ssBlockMinY || by == ssBlockMaxY) ? 1 : 0;
				final int secIdx = level.getSectionIndex(by);
				final int localY = by & 15;
				if (secIdx != lastSecIdx) {
					lastSecIdx = secIdx;
					lastSec = (lastSections != null && secIdx >= 0 && secIdx < lastSections.length) ? lastSections[secIdx] : null;
				}
				for (int bz = ssBlockMinZ; bz <= ssBlockMaxZ; bz++) {
					final int eyz = ey + ((bz == ssBlockMinZ || bz == ssBlockMaxZ) ? 1 : 0);
					final int czChunk = bz >> 4;
					final int localZ = bz & 15;
					for (int bx = ssBlockMinX; bx <= ssBlockMaxX; bx++) {
						final int edgeCount = eyz + ((bx == ssBlockMinX || bx == ssBlockMaxX) ? 1 : 0);
						if (edgeCount == 3) {
							continue;
						}
						final int cxChunk = bx >> 4;
						if (cxChunk != lastCx || czChunk != lastCz) {
							lastCx = cxChunk;
							lastCz = czChunk;
							lastBg = level.getChunkForCollisions(cxChunk, czChunk);
							if (lastBg instanceof LevelChunk lc) {
								lastSections = lc.isEmpty() ? null : lc.getSections();
							} else if (lastBg instanceof ChunkAccess ca) {
								lastSections = ca.getSections();
							} else {
								lastSections = null;
							}
							lastSec = (lastSections != null && secIdx >= 0 && secIdx < lastSections.length) ? lastSections[secIdx] : null;
						}
						if (lastBg == null) {
							continue;
						}

						final BlockState state;
						if (lastSections != null) {
							if (lastSec == null || lastSec.hasOnlyAir()) {
								continue;
							}
							state = lastSec.getBlockState(bx & 15, localY, localZ);
						} else {
							state = lastBg.getBlockState(mutablePos.set(bx, by, bz));
						}

						if (state.isAir()) {
							continue;
						}
						if (edgeCount == 1 && !state.hasLargeCollisionShape()) {
							continue;
						}
						if (edgeCount == 2 && !state.is(Blocks.MOVING_PISTON)) {
							continue;
						}

						final VoxelShape shape = getCollisionShape(state, level, entity, ctxHolder, mutablePos, bx, by, bz);
						if (shape == FULL_BLOCK) {
							if (intersectsUnitCube(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ, bx, by, bz)) {
								scratch.addCube(bx, by, bz);
							}
						} else if (!shape.isEmpty()) {
							final VoxelShapeBoxCacheAccess boxAccess = (VoxelShapeBoxCacheAccess) shape;
							final byte boxState = boxAccess.lithiumoxide$ensureBoxCache();
							if (boxState == VoxelShapeBoxCacheAccess.STATE_SINGLE_BOX) {
								final double bMinX = bx + boxAccess.lithiumoxide$getSingleMinX();
								final double bMinY = by + boxAccess.lithiumoxide$getSingleMinY();
								final double bMinZ = bz + boxAccess.lithiumoxide$getSingleMinZ();
								final double bMaxX = bx + boxAccess.lithiumoxide$getSingleMaxX();
								final double bMaxY = by + boxAccess.lithiumoxide$getSingleMaxY();
								final double bMaxZ = bz + boxAccess.lithiumoxide$getSingleMaxZ();
								if (intersectsJNE(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ, bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ)) {
									scratch.addBox(bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ, BlockPos.asLong(bx, by, bz));
								}
							} else if (boxState == VoxelShapeBoxCacheAccess.STATE_SMALL_MULTI_BOX) {
								final double[] boxes = boxAccess.lithiumoxide$getMultiBoxes();
								if (intersectsSmallMultiBox(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ, bx, by, bz, boxes)) {
									scratch.addSmallMulti(boxes, bx, by, bz, BlockPos.asLong(bx, by, bz));
								}
							} else if (boxState == VoxelShapeBoxCacheAccess.STATE_LARGE_MULTI_BOX) {
								final VoxelShape moved = shape.move((double) bx, (double) by, (double) bz);
								if (stepEntityShape == null) {
									stepEntityShape = Shapes.create(ssMinX, ssMinY, ssMinZ, ssMaxX, ssMaxY, ssMaxZ);
								}
								if (Shapes.joinIsNotEmpty(moved, stepEntityShape, BooleanOp.AND)) {
									scratch.addComplex(moved, BlockPos.asLong(bx, by, bz));
								}
							}
						}
					}
				}
			}

			final int cubeCount = scratch.cubeCount;
			final int boxCount = scratch.boxCount;
			final int multiCount = scratch.multiCount;
			final int complexCount = scratch.complexShapes.size();
			final int extraCount = scratch.extraShapes.size();
			if (cubeCount == 0 && boxCount == 0 && multiCount == 0 && complexCount == 0 && extraCount == 0) {
				return null;
			}

			// 3. Collect unique candidate step-up heights (exact vanilla collectCandidateStepUpHeights semantics)
			final float stepYFloat = (float) cy;
			for (int i = 0; i < extraCount; i++) {
				collectYCoordsIntoHeights(scratch.extraShapes.get(i), stepMinY, maxUpStep, stepYFloat, scratch);
			}
			final int[] cubeY = scratch.cubeY;
			for (int i = 0; i < cubeCount; i++) {
				final int y = cubeY[i];
				final float h0 = (float) ((double) y - stepMinY);
				if (h0 >= 0.0F) {
					if (h0 > maxUpStep) {
						continue;
					}
					if (h0 != stepYFloat) {
						scratch.addUniqueHeight(h0);
					}
				}
				final float h1 = (float) ((double) (y + 1) - stepMinY);
				if (h1 >= 0.0F && h1 <= maxUpStep && h1 != stepYFloat) {
					scratch.addUniqueHeight(h1);
				}
			}
			final double[] sBoxMinY = scratch.boxMinY;
			final double[] sBoxMaxY = scratch.boxMaxY;
			for (int i = 0; i < boxCount; i++) {
				final float h0 = (float) (sBoxMinY[i] - stepMinY);
				if (h0 >= 0.0F) {
					if (h0 > maxUpStep) {
						continue;
					}
					if (h0 != stepYFloat) {
						scratch.addUniqueHeight(h0);
					}
				}
				final float h1 = (float) (sBoxMaxY[i] - stepMinY);
				if (h1 >= 0.0F && h1 <= maxUpStep && h1 != stepYFloat) {
					scratch.addUniqueHeight(h1);
				}
			}
			final double[][] multiBoxes = scratch.multiBoxes;
			final int[] multiY = scratch.multiY;
			for (int i = 0; i < multiCount; i++) {
				final double[] boxes = multiBoxes[i];
				final double by = multiY[i];
				for (int j = 0; j < boxes.length; j += 6) {
					final float h0 = (float) (by + boxes[j + 1] - stepMinY);
					if (h0 >= 0.0F && h0 <= maxUpStep && h0 != stepYFloat) {
						scratch.addUniqueHeight(h0);
					}
					final float h1 = (float) (by + boxes[j + 4] - stepMinY);
					if (h1 >= 0.0F && h1 <= maxUpStep && h1 != stepYFloat) {
						scratch.addUniqueHeight(h1);
					}
				}
			}
			for (int i = 0; i < complexCount; i++) {
				collectYCoordsIntoHeights(scratch.complexShapes.get(i), stepMinY, maxUpStep, stepYFloat, scratch);
			}

			final int hCount = scratch.heightCount;
			if (hCount == 0) {
				return null;
			}
			Arrays.sort(scratch.heights, 0, hCount);

			// 4. Evaluate candidate heights in ascending order
			final double baseHorizDistSqr = cx * cx + cz * cz;
			final long lastBlockerX = cache.lithiumoxide$getLastBlockerX();
			final long lastBlockerZ = cache.lithiumoxide$getLastBlockerZ();

			long discoveredCeiling = Long.MIN_VALUE;
			double bestCeilingClamp = Double.POSITIVE_INFINITY;
			long discoveredHeadX = Long.MIN_VALUE;
			double bestHeadXY = Double.NEGATIVE_INFINITY;
			long discoveredHeadZ = Long.MIN_VALUE;
			double bestHeadZY = Double.NEGATIVE_INFINITY;

			for (int hi = 0; hi < hCount; hi++) {
				final double h = scratch.heights[hi];

				double cMinX = boxMinX;
				double cMinY = stepMinY;
				double cMinZ = boxMinZ;
				double cMaxX = boxMaxX;
				double cMaxY = stepMaxY;
				double cMaxZ = boxMaxZ;

				// Y axis first
				double sy = h;
				if (sy != 0.0) {
					sy = collideStepBuffer(AXIS_Y, cMinX, cMinY, cMinZ, cMaxX, cMaxY, cMaxZ, sy, scratch);
					if (sy < h && scratch.lastClampPos != Long.MIN_VALUE && sy < bestCeilingClamp) {
						bestCeilingClamp = sy;
						discoveredCeiling = scratch.lastClampPos;
					}
					if (sy != 0.0) {
						cMinY += sy;
						cMaxY += sy;
					}
				}

				// Horizontal axes in exact axisStepOrder
				double sx = dx;
				double sz = dz;
				if (zFirst) {
					if (sz != 0.0) {
						sz = collideStepBuffer(AXIS_Z, cMinX, cMinY, cMinZ, cMaxX, cMaxY, cMaxZ, sz, scratch);
						if (sz == 0.0 && sy > 0.0 && scratch.lastClampPos != Long.MIN_VALUE
								&& scratch.lastClampPos != lastBlockerZ && sy >= bestHeadZY) {
							bestHeadZY = sy;
							discoveredHeadZ = scratch.lastClampPos;
						}
						if (sz != 0.0) {
							cMinZ += sz;
							cMaxZ += sz;
						}
					}
					if (sx != 0.0) {
						sx = collideStepBuffer(AXIS_X, cMinX, cMinY, cMinZ, cMaxX, cMaxY, cMaxZ, sx, scratch);
						if (sx == 0.0 && sy > 0.0 && scratch.lastClampPos != Long.MIN_VALUE
								&& scratch.lastClampPos != lastBlockerX && sy >= bestHeadXY) {
							bestHeadXY = sy;
							discoveredHeadX = scratch.lastClampPos;
						}
					}
				} else {
					if (sx != 0.0) {
						sx = collideStepBuffer(AXIS_X, cMinX, cMinY, cMinZ, cMaxX, cMaxY, cMaxZ, sx, scratch);
						if (sx == 0.0 && sy > 0.0 && scratch.lastClampPos != Long.MIN_VALUE
								&& scratch.lastClampPos != lastBlockerX && sy >= bestHeadXY) {
							bestHeadXY = sy;
							discoveredHeadX = scratch.lastClampPos;
						}
						if (sx != 0.0) {
							cMinX += sx;
							cMaxX += sx;
						}
					}
					if (sz != 0.0) {
						sz = collideStepBuffer(AXIS_Z, cMinX, cMinY, cMinZ, cMaxX, cMaxY, cMaxZ, sz, scratch);
						if (sz == 0.0 && sy > 0.0 && scratch.lastClampPos != Long.MIN_VALUE
								&& scratch.lastClampPos != lastBlockerZ && sy >= bestHeadZY) {
							bestHeadZY = sy;
							discoveredHeadZ = scratch.lastClampPos;
						}
					}
				}

				if (sx * sx + sz * sz > baseHorizDistSqr) {
					if (discoveredCeiling != Long.MIN_VALUE) {
						cache.lithiumoxide$setLastCeilingBlocker(discoveredCeiling);
					}
					if (discoveredHeadX != Long.MIN_VALUE) {
						cache.lithiumoxide$setLastHeadBlockerX(discoveredHeadX);
					}
					if (discoveredHeadZ != Long.MIN_VALUE) {
						cache.lithiumoxide$setLastHeadBlockerZ(discoveredHeadZ);
					}
					final double yOffset = boxMinY - stepMinY;
					return new Vec3(sx, sy - yOffset, sz);
				}
			}

			if (discoveredCeiling != Long.MIN_VALUE) {
				cache.lithiumoxide$setLastCeilingBlocker(discoveredCeiling);
			}
			if (discoveredHeadX != Long.MIN_VALUE) {
				cache.lithiumoxide$setLastHeadBlockerX(discoveredHeadX);
			}
			if (discoveredHeadZ != Long.MIN_VALUE) {
				cache.lithiumoxide$setLastHeadBlockerZ(discoveredHeadZ);
			}
			return null;
		} finally {
			scratch.stepInUse = false;
		}
	}

	private static void collectYCoordsIntoHeights(
			VoxelShape shape,
			double stepMinY,
			float maxUpStep,
			float stepYFloat,
			Scratch scratch
	) {
		final DoubleList ys = shape.getCoords(Direction.Axis.Y);
		for (int i = 0, n = ys.size(); i < n; i++) {
			final float h = (float) (ys.getDouble(i) - stepMinY);
			if (h < 0.0F || h == stepYFloat) {
				continue;
			}
			if (h > maxUpStep) {
				break;
			}
			scratch.addUniqueHeight(h);
		}
	}

	/**
	 * Collides a single axis against the pooled step-up colliders in exact vanilla
	 * {@code Shapes.collide} order: extraShapes -> cubes -> singleBoxes -> smallMulti -> complexShapes.
	 */
	private static double collideStepBuffer(
			int axis,
			double curMinX, double curMinY, double curMinZ,
			double curMaxX, double curMaxY, double curMaxZ,
			double dist,
			Scratch scratch
	) {
		scratch.lastClampPos = Long.MIN_VALUE;
		double d = dist;
		final Direction.Axis dirAxis = axisFromOrdinal(axis);
		AABB curAABB = null;

		// Extra shapes (entity collisions + world border)
		final ArrayList<VoxelShape> extra = scratch.extraShapes;
		final int extraCount = extra.size();
		if (extraCount > 0) {
			curAABB = new AABB(curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ);
			for (int i = 0; i < extraCount; i++) {
				if (Math.abs(d) < EPSILON) {
					return 0.0;
				}
				d = extra.get(i).collide(dirAxis, curAABB, d);
			}
		}

		// Unit cubes
		final int cubeCount = scratch.cubeCount;
		final int[] cubeX = scratch.cubeX;
		final int[] cubeY = scratch.cubeY;
		final int[] cubeZ = scratch.cubeZ;
		for (int i = 0; i < cubeCount; i++) {
			if (Math.abs(d) < EPSILON) {
				return 0.0;
			}
			final int bx = cubeX[i];
			final int by = cubeY[i];
			final int bz = cubeZ[i];
			final double next = collideSingleBox(
					axis, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
					bx, by, bz, bx + 1.0, by + 1.0, bz + 1.0, d
			);
			if (next != d) {
				d = next;
				scratch.lastClampPos = BlockPos.asLong(bx, by, bz);
				if (d == 0.0) {
					return 0.0;
				}
			}
		}

		// Single-box non-full shapes
		final int boxCount = scratch.boxCount;
		final double[] bMinX = scratch.boxMinX;
		final double[] bMinY = scratch.boxMinY;
		final double[] bMinZ = scratch.boxMinZ;
		final double[] bMaxX = scratch.boxMaxX;
		final double[] bMaxY = scratch.boxMaxY;
		final double[] bMaxZ = scratch.boxMaxZ;
		final long[] bPos = scratch.boxPos;
		for (int i = 0; i < boxCount; i++) {
			if (Math.abs(d) < EPSILON) {
				return 0.0;
			}
			final double next = collideSingleBox(
					axis, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
					bMinX[i], bMinY[i], bMinZ[i], bMaxX[i], bMaxY[i], bMaxZ[i], d
			);
			if (next != d) {
				d = next;
				scratch.lastClampPos = bPos[i];
				if (d == 0.0) {
					return 0.0;
				}
			}
		}

		// Small multi-box shapes (beds, stairs, fences, walls, panes, bars, etc.)
		final int multiCount = scratch.multiCount;
		final double[][] multiBoxes = scratch.multiBoxes;
		final int[] multiX = scratch.multiX;
		final int[] multiY = scratch.multiY;
		final int[] multiZ = scratch.multiZ;
		final long[] multiPos = scratch.multiPos;
		for (int i = 0; i < multiCount; i++) {
			if (Math.abs(d) < EPSILON) {
				return 0.0;
			}
			final double next = collideSmallMultiBox(
					axis, curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ,
					multiX[i], multiY[i], multiZ[i], multiBoxes[i], d
			);
			if (next != d) {
				d = next;
				scratch.lastClampPos = multiPos[i];
				if (d == 0.0) {
					return 0.0;
				}
			}
		}

		// Large multi-box shapes (> 8 boxes, rare)
		final ArrayList<VoxelShape> complex = scratch.complexShapes;
		final int complexCount = complex.size();
		if (complexCount > 0) {
			if (curAABB == null) {
				curAABB = new AABB(curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ);
			}
			final long[] cPos = scratch.complexPos;
			for (int i = 0; i < complexCount; i++) {
				if (Math.abs(d) < EPSILON) {
					return 0.0;
				}
				final double next = complex.get(i).collide(dirAxis, curAABB, d);
				if (next != d) {
					d = next;
					if (axis == AXIS_Y) {
						scratch.lastClampPos = cPos[i];
					}
					if (d == 0.0) {
						return 0.0;
					}
				}
			}
		}

		return d;
	}

	// ======================== SUPPORTING BLOCK ========================

	/**
	 * Zero-allocation equivalent of {@code CollisionGetter.findSupportingBlock(Entity, AABB)}.
	 * Returns packed {@link BlockPos#asLong(int, int, int)} or {@link Long#MIN_VALUE} if none.
	 */
	public static long findSupportingBlockPacked(
			Level level,
			Entity entity,
			double ex, double ey, double ez,
			double minX, double minY, double minZ,
			double maxX, double maxY, double maxZ
	) {
		final int innerMinX = Mth.floor(minX - EPSILON);
		final int innerMaxX = Mth.floor(maxX + EPSILON);
		final int innerMinY = Mth.floor(minY - EPSILON);
		final int innerMaxY = Mth.floor(maxY + EPSILON);
		final int innerMinZ = Mth.floor(minZ - EPSILON);
		final int innerMaxZ = Mth.floor(maxZ + EPSILON);

		final int outerMinX = innerMinX - 1;
		final int outerMaxX = innerMaxX + 1;
		final int outerMinY = innerMinY - 1;
		final int outerMaxY = innerMaxY + 1;
		final int outerMinZ = innerMinZ - 1;
		final int outerMaxZ = innerMaxZ + 1;

		final int minBuildY = level.getMinY();
		final int maxBuildY = level.getMaxY();

		Scratch scratch = SCRATCH.get();
		if (scratch.stepInUse) {
			scratch = new Scratch();
		}
		final BlockPos.MutableBlockPos mutablePos = scratch.pos;
		final CollisionContext[] ctxHolder = scratch.ctxHolder;
		ctxHolder[0] = null;
		VoxelShape queryEntityShape = null;

		boolean hasBest = false;
		int bestX = 0;
		int bestY = 0;
		int bestZ = 0;
		double bestDist = Double.MAX_VALUE;

		int lastCx = Integer.MIN_VALUE;
		int lastCz = Integer.MIN_VALUE;
		BlockGetter lastBg = null;
		LevelChunkSection[] lastSections = null;
		int lastSecIdx = Integer.MIN_VALUE;
		LevelChunkSection lastSec = null;

		// Pass 1: Inner blocks (edgeCount == 0)
		final int cInnerMinY = Math.max(innerMinY, minBuildY);
		final int cInnerMaxY = Math.min(innerMaxY, maxBuildY);
		for (int by = cInnerMinY; by <= cInnerMaxY; by++) {
			final double dy = (double) by + 0.5 - ey;
			final double dy2 = dy * dy;
			if (dy2 > bestDist) {
				continue;
			}
			final int secIdx = level.getSectionIndex(by);
			final int localY = by & 15;
			if (secIdx != lastSecIdx) {
				lastSecIdx = secIdx;
				lastSec = (lastSections != null && secIdx >= 0 && secIdx < lastSections.length) ? lastSections[secIdx] : null;
			}

			for (int bz = innerMinZ; bz <= innerMaxZ; bz++) {
				final double dz = (double) bz + 0.5 - ez;
				final double dyz2 = dy2 + dz * dz;
				if (dyz2 > bestDist) {
					continue;
				}
				final int cz = bz >> 4;
				final int localZ = bz & 15;

				for (int bx = innerMinX; bx <= innerMaxX; bx++) {
					final double dx = (double) bx + 0.5 - ex;
					final double dist = dyz2 + dx * dx;
					if (dist > bestDist) {
						continue;
					}
					if (dist == bestDist && hasBest && !isGreaterVec3i(bx, by, bz, bestX, bestY, bestZ)) {
						continue;
					}

					final int cx = bx >> 4;
					if (cx != lastCx || cz != lastCz) {
						lastCx = cx;
						lastCz = cz;
						lastBg = level.getChunkForCollisions(cx, cz);
						if (lastBg instanceof LevelChunk lc) {
							lastSections = lc.isEmpty() ? null : lc.getSections();
						} else if (lastBg instanceof ChunkAccess ca) {
							lastSections = ca.getSections();
						} else {
							lastSections = null;
						}
						lastSec = (lastSections != null && secIdx >= 0 && secIdx < lastSections.length) ? lastSections[secIdx] : null;
					}
					if (lastBg == null) {
						continue;
					}

					final BlockState state;
					if (lastSections != null) {
						if (lastSec == null || lastSec.hasOnlyAir()) {
							continue;
						}
						state = lastSec.getBlockState(bx & 15, localY, localZ);
					} else {
						state = lastBg.getBlockState(mutablePos.set(bx, by, bz));
					}
					if (state.isAir()) {
						continue;
					}

					final VoxelShape shape = getCollisionShape(state, level, entity, ctxHolder, mutablePos, bx, by, bz);
					final boolean hit;
					if (shape == FULL_BLOCK) {
						hit = intersectsUnitCube(minX, minY, minZ, maxX, maxY, maxZ, bx, by, bz);
					} else if (shape.isEmpty()) {
						hit = false;
					} else {
						final VoxelShapeBoxCacheAccess boxAccess = (VoxelShapeBoxCacheAccess) shape;
						final byte boxState = boxAccess.lithiumoxide$ensureBoxCache();
						if (boxState == VoxelShapeBoxCacheAccess.STATE_SINGLE_BOX) {
							hit = intersectsJNE(
									minX, minY, minZ, maxX, maxY, maxZ,
									bx + boxAccess.lithiumoxide$getSingleMinX(),
									by + boxAccess.lithiumoxide$getSingleMinY(),
									bz + boxAccess.lithiumoxide$getSingleMinZ(),
									bx + boxAccess.lithiumoxide$getSingleMaxX(),
									by + boxAccess.lithiumoxide$getSingleMaxY(),
									bz + boxAccess.lithiumoxide$getSingleMaxZ()
							);
						} else if (boxState == VoxelShapeBoxCacheAccess.STATE_SMALL_MULTI_BOX) {
							hit = intersectsSmallMultiBox(
									minX, minY, minZ, maxX, maxY, maxZ,
									bx, by, bz, boxAccess.lithiumoxide$getMultiBoxes()
							);
						} else if (boxState == VoxelShapeBoxCacheAccess.STATE_LARGE_MULTI_BOX) {
							if (queryEntityShape == null) {
								queryEntityShape = Shapes.create(minX, minY, minZ, maxX, maxY, maxZ);
							}
							hit = Shapes.joinIsNotEmpty(shape.move((double) bx, (double) by, (double) bz), queryEntityShape, BooleanOp.AND);
						} else {
							hit = false;
						}
					}

					if (hit) {
						hasBest = true;
						bestX = bx;
						bestY = by;
						bestZ = bz;
						bestDist = dist;
					}
				}
			}
		}

		// Pass 2: Outer 1-block shell (edgeCount == 1 or 2). Almost always 100% pruned by dist > bestDist!
		final int cOuterMinY = Math.max(outerMinY, minBuildY);
		final int cOuterMaxY = Math.min(outerMaxY, maxBuildY);
		for (int by = cOuterMinY; by <= cOuterMaxY; by++) {
			final double dy = (double) by + 0.5 - ey;
			final double dy2 = dy * dy;
			if (dy2 > bestDist) {
				continue;
			}
			final int eyFlag = (by == outerMinY || by == outerMaxY) ? 1 : 0;
			final int secIdx = level.getSectionIndex(by);
			final int localY = by & 15;
			if (secIdx != lastSecIdx) {
				lastSecIdx = secIdx;
				lastSec = (lastSections != null && secIdx >= 0 && secIdx < lastSections.length) ? lastSections[secIdx] : null;
			}

			for (int bz = outerMinZ; bz <= outerMaxZ; bz++) {
				final double dz = (double) bz + 0.5 - ez;
				final double dyz2 = dy2 + dz * dz;
				if (dyz2 > bestDist) {
					continue;
				}
				final int eyzFlag = eyFlag + ((bz == outerMinZ || bz == outerMaxZ) ? 1 : 0);
				final int cz = bz >> 4;
				final int localZ = bz & 15;

				for (int bx = outerMinX; bx <= outerMaxX; bx++) {
					final int edgeCount = eyzFlag + ((bx == outerMinX || bx == outerMaxX) ? 1 : 0);
					if (edgeCount == 0 || edgeCount == 3) {
						continue;
					}
					final double dx = (double) bx + 0.5 - ex;
					final double dist = dyz2 + dx * dx;
					if (dist > bestDist) {
						continue;
					}
					if (dist == bestDist && hasBest && !isGreaterVec3i(bx, by, bz, bestX, bestY, bestZ)) {
						continue;
					}

					final int cx = bx >> 4;
					if (cx != lastCx || cz != lastCz) {
						lastCx = cx;
						lastCz = cz;
						lastBg = level.getChunkForCollisions(cx, cz);
						if (lastBg instanceof LevelChunk lc) {
							lastSections = lc.isEmpty() ? null : lc.getSections();
						} else if (lastBg instanceof ChunkAccess ca) {
							lastSections = ca.getSections();
						} else {
							lastSections = null;
						}
						lastSec = (lastSections != null && secIdx >= 0 && secIdx < lastSections.length) ? lastSections[secIdx] : null;
					}
					if (lastBg == null) {
						continue;
					}

					final BlockState state;
					if (lastSections != null) {
						if (lastSec == null || lastSec.hasOnlyAir()) {
							continue;
						}
						state = lastSec.getBlockState(bx & 15, localY, localZ);
					} else {
						state = lastBg.getBlockState(mutablePos.set(bx, by, bz));
					}
					if (state.isAir()) {
						continue;
					}
					if (edgeCount == 1 && !state.hasLargeCollisionShape()) {
						continue;
					}
					if (edgeCount == 2 && !state.is(Blocks.MOVING_PISTON)) {
						continue;
					}

					final VoxelShape shape = getCollisionShape(state, level, entity, ctxHolder, mutablePos, bx, by, bz);
					final boolean hit;
					if (shape == FULL_BLOCK) {
						hit = intersectsUnitCube(minX, minY, minZ, maxX, maxY, maxZ, bx, by, bz);
					} else if (shape.isEmpty()) {
						hit = false;
					} else {
						final VoxelShapeBoxCacheAccess boxAccess = (VoxelShapeBoxCacheAccess) shape;
						final byte boxState = boxAccess.lithiumoxide$ensureBoxCache();
						if (boxState == VoxelShapeBoxCacheAccess.STATE_SINGLE_BOX) {
							hit = intersectsJNE(
									minX, minY, minZ, maxX, maxY, maxZ,
									bx + boxAccess.lithiumoxide$getSingleMinX(),
									by + boxAccess.lithiumoxide$getSingleMinY(),
									bz + boxAccess.lithiumoxide$getSingleMinZ(),
									bx + boxAccess.lithiumoxide$getSingleMaxX(),
									by + boxAccess.lithiumoxide$getSingleMaxY(),
									bz + boxAccess.lithiumoxide$getSingleMaxZ()
							);
						} else if (boxState == VoxelShapeBoxCacheAccess.STATE_SMALL_MULTI_BOX) {
							hit = intersectsSmallMultiBox(
									minX, minY, minZ, maxX, maxY, maxZ,
									bx, by, bz, boxAccess.lithiumoxide$getMultiBoxes()
							);
						} else if (boxState == VoxelShapeBoxCacheAccess.STATE_LARGE_MULTI_BOX) {
							if (queryEntityShape == null) {
								queryEntityShape = Shapes.create(minX, minY, minZ, maxX, maxY, maxZ);
							}
							hit = Shapes.joinIsNotEmpty(shape.move((double) bx, (double) by, (double) bz), queryEntityShape, BooleanOp.AND);
						} else {
							hit = false;
						}
					}

					if (hit) {
						hasBest = true;
						bestX = bx;
						bestY = by;
						bestZ = bz;
						bestDist = dist;
					}
				}
			}
		}

		ctxHolder[0] = null;
		return hasBest ? BlockPos.asLong(bestX, bestY, bestZ) : Long.MIN_VALUE;
	}

	/**
	 * Matches {@code bestPos.compareTo(candidate) < 0} where {@link net.minecraft.core.Vec3i#compareTo}
	 * orders by Y, then Z, then X.
	 */
	private static boolean isGreaterVec3i(int candX, int candY, int candZ, int bestX, int bestY, int bestZ) {
		if (bestY != candY) {
			return bestY < candY;
		}
		if (bestZ != candZ) {
			return bestZ < candZ;
		}
		return bestX < candX;
	}

	// ======================== PRIMITIVE COLLISION & LOOKUP HELPERS ========================

	private static BlockState getBlockStateForCollisionsSingle(Level level, int bx, int by, int bz) {
		if (level instanceof LastSectionCacheAccess fastLevel) {
			return fastLevel.lithiumoxide$getBlockStateForCollisions(bx, by, bz);
		}
		final BlockGetter bg = level.getChunkForCollisions(bx >> 4, bz >> 4);
		if (bg == null) {
			return null;
		}
		if (level.isOutsideBuildHeight(by)) {
			return Blocks.VOID_AIR.defaultBlockState();
		}
		if (bg instanceof LevelChunk lc) {
			if (lc.isEmpty()) {
				return Blocks.VOID_AIR.defaultBlockState();
			}
			final LevelChunkSection[] sections = lc.getSections();
			final int secIdx = level.getSectionIndex(by);
			if (secIdx < 0 || secIdx >= sections.length) {
				return Blocks.VOID_AIR.defaultBlockState();
			}
			final LevelChunkSection sec = sections[secIdx];
			if (sec == null || sec.hasOnlyAir()) {
				return Blocks.AIR.defaultBlockState();
			}
			return sec.getBlockState(bx & 15, by & 15, bz & 15);
		}
		if (bg instanceof ChunkAccess ca) {
			final LevelChunkSection[] sections = ca.getSections();
			final int secIdx = level.getSectionIndex(by);
			if (secIdx < 0 || secIdx >= sections.length) {
				return Blocks.VOID_AIR.defaultBlockState();
			}
			final LevelChunkSection sec = sections[secIdx];
			if (sec == null || sec.hasOnlyAir()) {
				return Blocks.AIR.defaultBlockState();
			}
			return sec.getBlockState(bx & 15, by & 15, bz & 15);
		}
		return bg.getBlockState(new BlockPos(bx, by, bz));
	}

	private static VoxelShape getCollisionShape(
			BlockState state,
			Level level,
			Entity entity,
			CollisionContext[] ctxHolder,
			BlockPos.MutableBlockPos mutablePos,
			int bx, int by, int bz
	) {
		CollisionContext ctx = ctxHolder[0];
		if (ctx == null) {
			ctx = entity == null ? CollisionContext.empty() : CollisionContext.of(entity);
			ctxHolder[0] = ctx;
		}
		return ctx.getCollisionShape(state, level, mutablePos.set(bx, by, bz));
	}

	private static List<VoxelShape> fetchEntityCollisions(
			Level level,
			Entity entity,
			AABB box,
			double dx, double dy, double dz,
			float maxUpStep
	) {
		AABB search = box.expandTowards(dx, dy, dz);
		if (maxUpStep != 0.0F) {
			search = search.expandTowards(0.0, (double) maxUpStep, 0.0);
		}
		return level.getEntityCollisions(entity, search);
	}

	private static VoxelShape fetchWorldBorderShape(
			Level level,
			Entity entity,
			double minX, double minY, double minZ,
			double maxX, double maxY, double maxZ
	) {
		if (entity == null) {
			return null;
		}
		final WorldBorder border = level.getWorldBorder();
		final AABB queryBox = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
		if (border.isInsideCloseToBorder(entity, queryBox)) {
			return border.getCollisionShape();
		}
		return null;
	}

	private static double collideShapeList(
			Direction.Axis axis,
			double curMinX, double curMinY, double curMinZ,
			double curMaxX, double curMaxY, double curMaxZ,
			List<VoxelShape> shapes,
			double dist
	) {
		final AABB curAABB = new AABB(curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ);
		double d = dist;
		for (int i = 0, n = shapes.size(); i < n; i++) {
			if (Math.abs(d) < EPSILON) {
				return 0.0;
			}
			d = shapes.get(i).collide(axis, curAABB, d);
		}
		return d;
	}

	private static double collideSingleShape(
			Direction.Axis axis,
			double curMinX, double curMinY, double curMinZ,
			double curMaxX, double curMaxY, double curMaxZ,
			VoxelShape shape,
			double dist
	) {
		if (Math.abs(dist) < EPSILON) {
			return 0.0;
		}
		return shape.collide(axis, new AABB(curMinX, curMinY, curMinZ, curMaxX, curMaxY, curMaxZ), dist);
	}

	private static boolean intersectsUnitCube(
			double minX, double minY, double minZ,
			double maxX, double maxY, double maxZ,
			int bx, int by, int bz
	) {
		return minX < (double) (bx + 1) && maxX > (double) bx
				&& minY < (double) (by + 1) && maxY > (double) by
				&& minZ < (double) (bz + 1) && maxZ > (double) bz;
	}

	private static boolean intersectsJNE(
			double minX, double minY, double minZ,
			double maxX, double maxY, double maxZ,
			double bMinX, double bMinY, double bMinZ,
			double bMaxX, double bMaxY, double bMaxZ
	) {
		return minX < bMaxX - EPSILON && bMinX < maxX - EPSILON
				&& minY < bMaxY - EPSILON && bMinY < maxY - EPSILON
				&& minZ < bMaxZ - EPSILON && bMinZ < maxZ - EPSILON;
	}

	private static boolean intersectsSmallMultiBox(
			double minX, double minY, double minZ,
			double maxX, double maxY, double maxZ,
			int bx, int by, int bz,
			double[] boxes
	) {
		for (int i = 0; i < boxes.length; i += 6) {
			if (minX < bx + boxes[i + 3] - EPSILON && bx + boxes[i] < maxX - EPSILON
					&& minY < by + boxes[i + 4] - EPSILON && by + boxes[i + 1] < maxY - EPSILON
					&& minZ < bz + boxes[i + 5] - EPSILON && bz + boxes[i + 2] < maxZ - EPSILON) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Bit-exact scalar equivalent of {@code VoxelShape.collideX} for a small multi-box shape
	 * ({@code <= 8} boxes). Checks {@code |dist| < EPSILON} once up-front to match single-shape semantics.
	 */
	private static double collideSmallMultiBox(
			int axis,
			double boxMinX, double boxMinY, double boxMinZ,
			double boxMaxX, double boxMaxY, double boxMaxZ,
			int bx, int by, int bz,
			double[] boxes,
			double dist
	) {
		if (Math.abs(dist) < EPSILON) {
			return 0.0;
		}
		double d = dist;
		final boolean positive = dist > 0.0;
		for (int i = 0; i < boxes.length; i += 6) {
			d = collideSingleBoxNoEpsZero(
					axis, positive,
					boxMinX, boxMinY, boxMinZ, boxMaxX, boxMaxY, boxMaxZ,
					bx + boxes[i], by + boxes[i + 1], bz + boxes[i + 2],
					bx + boxes[i + 3], by + boxes[i + 4], bz + boxes[i + 5],
					d
			);
		}
		return d;
	}

	/**
	 * Bit-exact scalar equivalent of {@code VoxelShape.collideX} for any single axis-aligned box.
	 */
	private static double collideSingleBox(
			int axis,
			double boxMinX, double boxMinY, double boxMinZ,
			double boxMaxX, double boxMaxY, double boxMaxZ,
			double bMinX, double bMinY, double bMinZ,
			double bMaxX, double bMaxY, double bMaxZ,
			double dist
	) {
		if (Math.abs(dist) < EPSILON) {
			return 0.0;
		}
		return collideSingleBoxNoEpsZero(
				axis, dist > 0.0,
				boxMinX, boxMinY, boxMinZ, boxMaxX, boxMaxY, boxMaxZ,
				bMinX, bMinY, bMinZ, bMaxX, bMaxY, bMaxZ,
				dist
		);
	}

	private static double collideSingleBoxNoEpsZero(
			int axis,
			boolean positive,
			double boxMinX, double boxMinY, double boxMinZ,
			double boxMaxX, double boxMaxY, double boxMaxZ,
			double bMinX, double bMinY, double bMinZ,
			double bMaxX, double bMaxY, double bMaxZ,
			double dist
	) {
		if (axis == AXIS_Y) {
			if (positive) {
				if (boxMaxY - EPSILON < bMinY) {
					final double d = bMinY - boxMaxY;
					if (d >= -EPSILON && d < dist
							&& boxMaxX - EPSILON >= bMinX && boxMinX + EPSILON < bMaxX
							&& boxMaxZ - EPSILON >= bMinZ && boxMinZ + EPSILON < bMaxZ) {
						return d;
					}
				}
			} else {
				if (boxMinY + EPSILON >= bMaxY) {
					final double d = bMaxY - boxMinY;
					if (d <= EPSILON && d > dist
							&& boxMaxX - EPSILON >= bMinX && boxMinX + EPSILON < bMaxX
							&& boxMaxZ - EPSILON >= bMinZ && boxMinZ + EPSILON < bMaxZ) {
						return d;
					}
				}
			}
			return dist;
		}
		if (axis == AXIS_X) {
			if (positive) {
				if (boxMaxX - EPSILON < bMinX) {
					final double d = bMinX - boxMaxX;
					if (d >= -EPSILON && d < dist
							&& boxMaxY - EPSILON >= bMinY && boxMinY + EPSILON < bMaxY
							&& boxMaxZ - EPSILON >= bMinZ && boxMinZ + EPSILON < bMaxZ) {
						return d;
					}
				}
			} else {
				if (boxMinX + EPSILON >= bMaxX) {
					final double d = bMaxX - boxMinX;
					if (d <= EPSILON && d > dist
							&& boxMaxY - EPSILON >= bMinY && boxMinY + EPSILON < bMaxY
							&& boxMaxZ - EPSILON >= bMinZ && boxMinZ + EPSILON < bMaxZ) {
						return d;
					}
				}
			}
			return dist;
		}
		// AXIS_Z
		if (positive) {
			if (boxMaxZ - EPSILON < bMinZ) {
				final double d = bMinZ - boxMaxZ;
				if (d >= -EPSILON && d < dist
						&& boxMaxX - EPSILON >= bMinX && boxMinX + EPSILON < bMaxX
						&& boxMaxY - EPSILON >= bMinY && boxMinY + EPSILON < bMaxY) {
					return d;
				}
			}
		} else {
			if (boxMinZ + EPSILON >= bMaxZ) {
				final double d = bMaxZ - boxMinZ;
				if (d <= EPSILON && d > dist
						&& boxMaxX - EPSILON >= bMinX && boxMinX + EPSILON < bMaxX
						&& boxMaxY - EPSILON >= bMinY && boxMinY + EPSILON < bMaxY) {
					return d;
				}
			}
		}
		return dist;
	}

	private static Direction.Axis axisFromOrdinal(int axis) {
		return switch (axis) {
			case AXIS_X -> Direction.Axis.X;
			case AXIS_Y -> Direction.Axis.Y;
			default -> Direction.Axis.Z;
		};
	}
}

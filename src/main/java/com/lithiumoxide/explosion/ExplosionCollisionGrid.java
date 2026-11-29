package com.lithiumoxide.explosion;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Arrays;

/**
 * Reusable 27x27x27 2-bit-per-cell collision grid (~4.8 KiB) shared across all entities
 * in a single ServerExplosion.hurtEntities() call, with lazy resolution, word-level
 * all-empty short-circuiting, allocation-free DDA ray traversal, and O(1) cell invalidation.
 *
 * <p>Cell encoding (2 bits per voxel):
 * <ul>
 *   <li>0 (00): UNKNOWN — not yet resolved</li>
 *   <li>1 (01): EMPTY — empty collision shape</li>
 *   <li>2 (10): FULL_CUBE — full [0, 1]^3 unit cube collider</li>
 *   <li>3 (11): COMPLEX — non-empty non-full or context-dependent collider</li>
 * </ul>
 */
public final class ExplosionCollisionGrid {
	public static final int HALF_RADIUS = 13;
	public static final int GRID_SIZE = HALF_RADIUS * 2 + 1; // 27
	public static final int TOTAL_CELLS = GRID_SIZE * GRID_SIZE * GRID_SIZE; // 19683
	public static final int WORD_COUNT = (TOTAL_CELLS + 31) >>> 5; // 616 longs = 4928 bytes (~4.8 KiB)

	private static final int CELL_UNKNOWN = 0;
	private static final int CELL_EMPTY = 1;
	private static final int CELL_FULL_CUBE = 2;
	private static final int CELL_COMPLEX = 3;

	private static final long EMPTY_BITS_PATTERN = 0x5555555555555555L;
	private static final long NON_EMPTY_BIT_MASK = 0xAAAAAAAAAAAAAAAAL;
	private static final BlockState AIR_STATE = Blocks.AIR.defaultBlockState();
	private static final BlockState VOID_AIR_STATE = Blocks.VOID_AIR.defaultBlockState();

	/**
	 * Single-thread handoff slot: {@code hurtEntities()} creates a grid and publishes it here,
	 * the static {@code getSeenPercent(Vec3, Entity)} reads it back. Main thread only.
	 */
	public static ExplosionCollisionGrid current;

	private final long[] cells = new long[WORD_COUNT];
	private final BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

	ServerLevel boundLevel;
	private int originX;
	private int originY;
	private int originZ;
	private boolean initialized;

	private int prevChunkX = Integer.MIN_VALUE;
	private int prevChunkZ = Integer.MIN_VALUE;
	private LevelChunk prevChunk;
	private long prevSectionKey = Long.MIN_VALUE;
	private LevelChunkSection prevSection;

	public void bind(ServerLevel level, double centerX, double centerY, double centerZ) {
		this.boundLevel = level;
		this.originX = Mth.floor(centerX) - HALF_RADIUS;
		this.originY = Mth.floor(centerY) - HALF_RADIUS;
		this.originZ = Mth.floor(centerZ) - HALF_RADIUS;
		this.initialized = false;
		this.prevChunkX = Integer.MIN_VALUE;
		this.prevChunkZ = Integer.MIN_VALUE;
		this.prevChunk = null;
		this.prevSectionKey = Long.MIN_VALUE;
		this.prevSection = null;
	}

	public void unbind() {
		this.boundLevel = null;
		this.initialized = false;
		this.prevChunk = null;
		this.prevSection = null;
	}

	public boolean isBoundTo(ServerLevel level) {
		return level == this.boundLevel;
	}

	public void onBlockChanged(Level level, int x, int y, int z) {
		if (level != this.boundLevel || !this.initialized) {
			return;
		}
		final int lx = x - this.originX;
		final int ly = y - this.originY;
		final int lz = z - this.originZ;
		if ((lx | ly | lz) < 0 || lx >= GRID_SIZE || ly >= GRID_SIZE || lz >= GRID_SIZE) {
			return;
		}
		final int idx = (ly * GRID_SIZE + lz) * GRID_SIZE + lx;
		this.cells[idx >>> 5] &= ~(3L << ((idx & 31) << 1));
	}

	private void ensureInitialized() {
		if (!this.initialized) {
			Arrays.fill(this.cells, 0L);
			this.initialized = true;
		}
	}

	public float getSeenPercent(ServerLevel level, Vec3 explosionCenter, Entity entity) {
		final AABB box = entity.getBoundingBox();
		final double stepX = 1.0D / ((box.maxX - box.minX) * 2.0D + 1.0D);
		final double stepY = 1.0D / ((box.maxY - box.minY) * 2.0D + 1.0D);
		final double stepZ = 1.0D / ((box.maxZ - box.minZ) * 2.0D + 1.0D);
		if (stepX < 0.0D || stepY < 0.0D || stepZ < 0.0D) {
			return 0.0F;
		}
		final double offsetX = (1.0D - Math.floor(1.0D / stepX) * stepX) / 2.0D;
		final double offsetZ = (1.0D - Math.floor(1.0D / stepZ) * stepZ) / 2.0D;

		this.ensureInitialized();

		final double centerX = explosionCenter.x;
		final double centerY = explosionCenter.y;
		final double centerZ = explosionCenter.z;

		final double boxMinX = Math.min(box.minX, box.maxX) + offsetX;
		final double boxMaxX = Math.max(box.minX, box.maxX) + offsetX;
		final double boxMinY = Math.min(box.minY, box.maxY);
		final double boxMaxY = Math.max(box.minY, box.maxY);
		final double boxMinZ = Math.min(box.minZ, box.maxZ) + offsetZ;
		final double boxMaxZ = Math.max(box.minZ, box.maxZ) + offsetZ;

		final int minBX = Mth.floor(Math.min(boxMinX, centerX) - 1.0E-4D);
		final int maxBX = Mth.floor(Math.max(boxMaxX, centerX) + 1.0E-4D);
		final int minBY = Mth.floor(Math.min(boxMinY, centerY) - 1.0E-4D);
		final int maxBY = Mth.floor(Math.max(boxMaxY, centerY) + 1.0E-4D);
		final int minBZ = Mth.floor(Math.min(boxMinZ, centerZ) - 1.0E-4D);
		final int maxBZ = Mth.floor(Math.max(boxMaxZ, centerZ) + 1.0E-4D);

		if (this.isBoxAllEmpty(level, minBX, maxBX, minBY, maxBY, minBZ, maxBZ)) {
			return 1.0F;
		}

		int unblocked = 0;
		int total = 0;
		CollisionContext collisionContext = null;

		for (double rx = 0.0D; rx <= 1.0D; rx += stepX) {
			final double px = Mth.lerp(rx, box.minX, box.maxX) + offsetX;
			for (double ry = 0.0D; ry <= 1.0D; ry += stepY) {
				final double py = Mth.lerp(ry, box.minY, box.maxY);
				for (double rz = 0.0D; rz <= 1.0D; rz += stepZ) {
					final double pz = Mth.lerp(rz, box.minZ, box.maxZ) + offsetZ;
					final int res = this.isRayBlocked(level, px, py, pz, centerX, centerY, centerZ, explosionCenter, entity, collisionContext);
					if (res == 0) {
						unblocked++;
					} else if (res < 0) {
						// Lazily created CollisionContext was needed and used inside fallback
						collisionContext = CollisionContext.of(entity);
						if (res == -1) {
							unblocked++;
						}
					}
					total++;
				}
			}
		}

		return (float) unblocked / (float) total;
	}

	private boolean isBoxAllEmpty(
			ServerLevel level,
			int minBX, int maxBX,
			int minBY, int maxBY,
			int minBZ, int maxBZ
	) {
		final int minLX = minBX - this.originX;
		final int maxLX = maxBX - this.originX;
		final int minLY = minBY - this.originY;
		final int maxLY = maxBY - this.originY;
		final int minLZ = minBZ - this.originZ;
		final int maxLZ = maxBZ - this.originZ;

		if ((minLX | minLY | minLZ) < 0 || maxLX >= GRID_SIZE || maxLY >= GRID_SIZE || maxLZ >= GRID_SIZE) {
			return false;
		}

		final long[] grid = this.cells;
		final int ox = this.originX;
		final int oy = this.originY;
		final int oz = this.originZ;

		for (int ly = minLY; ly <= maxLY; ly++) {
			final int yBase = ly * GRID_SIZE;
			final int wy = oy + ly;
			for (int lz = minLZ; lz <= maxLZ; lz++) {
				final int rowStart = (yBase + lz) * GRID_SIZE;
				final int startIdx = rowStart + minLX;
				final int endIdx = rowStart + maxLX;
				final int w0 = startIdx >>> 5;
				final int w1 = endIdx >>> 5;
				final int bitStart = (startIdx & 31) << 1;
				final int bitEnd = (endIdx & 31) << 1;

				if (w0 == w1) {
					final long mask = ((~0L) << bitStart) & ((~0L) >>> (62 - bitEnd));
					final long masked = grid[w0] & mask;
					if (masked == (EMPTY_BITS_PATTERN & mask)) {
						continue;
					}
					if ((masked & NON_EMPTY_BIT_MASK) != 0L) {
						return false;
					}
				} else {
					final long mask0 = (~0L) << bitStart;
					final long mask1 = (~0L) >>> (62 - bitEnd);
					final long a0 = grid[w0] & mask0;
					final long a1 = grid[w1] & mask1;
					if (a0 == (EMPTY_BITS_PATTERN & mask0) && a1 == (EMPTY_BITS_PATTERN & mask1)) {
						continue;
					}
					if (((a0 | a1) & NON_EMPTY_BIT_MASK) != 0L) {
						return false;
					}
				}

				final int wz = oz + lz;
				for (int lx = minLX; lx <= maxLX; lx++) {
					final int idx = rowStart + lx;
					final int wordIdx = idx >>> 5;
					final int shift = (idx & 31) << 1;
					final int cell = (int) ((grid[wordIdx] >>> shift) & 3L);
					if (cell == CELL_UNKNOWN) {
						if (this.resolveAndStoreCell(level, ox + lx, wy, wz, wordIdx, shift) >= CELL_FULL_CUBE) {
							return false;
						}
					} else if (cell >= CELL_FULL_CUBE) {
						return false;
					}
				}
			}
		}

		return true;
	}

	/**
	 * Returns:
	 *  0  -> miss (unblocked), context unchanged
	 *  1  -> hit (blocked), context unchanged
	 * -1  -> miss (unblocked), CollisionContext was null and had to be instantiated
	 * -2  -> hit (blocked), CollisionContext was null and had to be instantiated
	 */
	private int isRayBlocked(
			ServerLevel level,
			double fromX, double fromY, double fromZ,
			double toX, double toY, double toZ,
			Vec3 toVec,
			Entity entity,
			CollisionContext existingCtx
	) {
		if (fromX == toX && fromY == toY && fromZ == toZ) {
			return 0;
		}

		boolean createdCtx = false;
		CollisionContext ctx = existingCtx;

		final double endX = Mth.lerp(-1.0E-7D, toX, fromX);
		final double endY = Mth.lerp(-1.0E-7D, toY, fromY);
		final double endZ = Mth.lerp(-1.0E-7D, toZ, fromZ);
		final double startX = Mth.lerp(-1.0E-7D, fromX, toX);
		final double startY = Mth.lerp(-1.0E-7D, fromY, toY);
		final double startZ = Mth.lerp(-1.0E-7D, fromZ, toZ);

		int bx = Mth.floor(startX);
		int by = Mth.floor(startY);
		int bz = Mth.floor(startZ);

		int hit = this.checkVoxelHit(level, bx, by, bz, fromX, fromY, fromZ, toX, toY, toZ, toVec, entity, ctx);
		if (hit < 0) {
			createdCtx = true;
			ctx = CollisionContext.of(entity);
			hit = (hit == -2) ? 1 : 0;
		}
		if (hit != 0) {
			return createdCtx ? -2 : 1;
		}

		final double dX = endX - startX;
		final double dY = endY - startY;
		final double dZ = endZ - startZ;
		final int stepX = Mth.sign(dX);
		final int stepY = Mth.sign(dY);
		final int stepZ = Mth.sign(dZ);
		final double tDeltaX = stepX == 0 ? Double.MAX_VALUE : (double) stepX / dX;
		final double tDeltaY = stepY == 0 ? Double.MAX_VALUE : (double) stepY / dY;
		final double tDeltaZ = stepZ == 0 ? Double.MAX_VALUE : (double) stepZ / dZ;
		double tMaxX = tDeltaX * (stepX > 0 ? 1.0D - Mth.frac(startX) : Mth.frac(startX));
		double tMaxY = tDeltaY * (stepY > 0 ? 1.0D - Mth.frac(startY) : Mth.frac(startY));
		double tMaxZ = tDeltaZ * (stepZ > 0 ? 1.0D - Mth.frac(startZ) : Mth.frac(startZ));

		while (tMaxX <= 1.0D || tMaxY <= 1.0D || tMaxZ <= 1.0D) {
			if (tMaxX < tMaxY) {
				if (tMaxX < tMaxZ) {
					bx += stepX;
					tMaxX += tDeltaX;
				} else {
					bz += stepZ;
					tMaxZ += tDeltaZ;
				}
			} else if (tMaxY < tMaxZ) {
				by += stepY;
				tMaxY += tDeltaY;
			} else {
				bz += stepZ;
				tMaxZ += tDeltaZ;
			}

			hit = this.checkVoxelHit(level, bx, by, bz, fromX, fromY, fromZ, toX, toY, toZ, toVec, entity, ctx);
			if (hit < 0) {
				createdCtx = true;
				ctx = CollisionContext.of(entity);
				hit = (hit == -2) ? 1 : 0;
			}
			if (hit != 0) {
				return createdCtx ? -2 : 1;
			}
		}

		return createdCtx ? -1 : 0;
	}

	/**
	 * Returns:
	 *  0  -> no hit, ctx untouched
	 *  1  -> hit, ctx untouched
	 * -1  -> no hit, ctx was null and created internally
	 * -2  -> hit, ctx was null and created internally
	 */
	private int checkVoxelHit(
			ServerLevel level,
			int bx, int by, int bz,
			double fromX, double fromY, double fromZ,
			double toX, double toY, double toZ,
			Vec3 toVec,
			Entity entity,
			CollisionContext ctx
	) {
		final int lx = bx - this.originX;
		final int ly = by - this.originY;
		final int lz = bz - this.originZ;
		if ((lx | ly | lz) >= 0 && lx < GRID_SIZE && ly < GRID_SIZE && lz < GRID_SIZE) {
			final int idx = (ly * GRID_SIZE + lz) * GRID_SIZE + lx;
			final int wordIdx = idx >>> 5;
			final int shift = (idx & 31) << 1;
			int cell = (int) ((this.cells[wordIdx] >>> shift) & 3L);
			if (cell == CELL_UNKNOWN) {
				cell = this.resolveAndStoreCell(level, bx, by, bz, wordIdx, shift);
			}
			if (cell == CELL_EMPTY) {
				return 0;
			}
			if (cell == CELL_FULL_CUBE) {
				return hitUnitCube(bx, by, bz, fromX, fromY, fromZ, toX, toY, toZ) ? 1 : 0;
			}
		}

		final BlockState state = this.getBlockStateFast(level, bx, by, bz);
		if (state.isAir()) {
			return 0;
		}
		boolean createdCtx = false;
		if (ctx == null) {
			ctx = CollisionContext.of(entity);
			createdCtx = true;
		}
		final BlockPos.MutableBlockPos mpos = this.mutablePos.set(bx, by, bz);
		final VoxelShape shape = ClipContext.Block.COLLIDER.get(state, level, mpos, ctx);
		if (shape.isEmpty()) {
			return createdCtx ? -1 : 0;
		}
		final boolean hit;
		if (shape == Shapes.block()) {
			hit = hitUnitCube(bx, by, bz, fromX, fromY, fromZ, toX, toY, toZ);
		} else {
			hit = shape.clip(new Vec3(fromX, fromY, fromZ), toVec, mpos) != null;
		}
		if (createdCtx) {
			return hit ? -2 : -1;
		}
		return hit ? 1 : 0;
	}

	private int resolveAndStoreCell(ServerLevel level, int x, int y, int z, int wordIdx, int shift) {
		final int cell = this.classifyBlock(level, x, y, z);
		final long mask = ~(3L << shift);
		this.cells[wordIdx] = (this.cells[wordIdx] & mask) | ((long) cell << shift);
		return cell;
	}

	private int classifyBlock(ServerLevel level, int x, int y, int z) {
		if (level.isOutsideBuildHeight(y)) {
			return CELL_EMPTY;
		}
		final int cx = x >> 4;
		final int cz = z >> 4;
		if (!ChunkPos.isValid(cx, cz)) {
			return CELL_EMPTY;
		}
		final BlockState state;
		if (level.isDebug()) {
			state = level.getBlockState(this.mutablePos.set(x, y, z));
		} else {
			final LevelChunkSection section = this.getSectionFast(level, cx, y, cz);
			if (section == null || section.hasOnlyAir()) {
				return CELL_EMPTY;
			}
			state = section.getBlockState(x & 15, y & 15, z & 15);
		}

		if (state.isAir()) {
			return CELL_EMPTY;
		}
		final Block block = state.getBlock();
		if (block instanceof LiquidBlock || block instanceof PowderSnowBlock || block instanceof ScaffoldingBlock) {
			return CELL_COMPLEX;
		}
		final BlockPos.MutableBlockPos mpos = this.mutablePos.set(x, y, z);
		final VoxelShape shape = state.getCollisionShape(level, mpos);
		if (shape.isEmpty()) {
			return CELL_EMPTY;
		}
		if (shape == Shapes.block() || state.isCollisionShapeFullBlock(level, mpos)) {
			return CELL_FULL_CUBE;
		}
		return CELL_COMPLEX;
	}

	private LevelChunkSection getSectionFast(ServerLevel level, int cx, int y, int cz) {
		final long sectionKey = SectionPos.asLong(cx, y >> 4, cz);
		if (sectionKey == this.prevSectionKey) {
			return this.prevSection;
		}
		LevelChunk chunk = this.prevChunk;
		if (chunk == null || cx != this.prevChunkX || cz != this.prevChunkZ) {
			chunk = level.getChunk(cx, cz);
			this.prevChunk = chunk;
			this.prevChunkX = cx;
			this.prevChunkZ = cz;
		}
		if (chunk.isEmpty()) {
			return null;
		}
		final LevelChunkSection[] sections = chunk.getSections();
		final int sectionIndex = level.getSectionIndex(y);
		if (sectionIndex < 0 || sectionIndex >= sections.length) {
			return null;
		}
		final LevelChunkSection section = sections[sectionIndex];
		if (section == null) {
			return null;
		}
		this.prevSectionKey = sectionKey;
		this.prevSection = section;
		return section;
	}

	private BlockState getBlockStateFast(ServerLevel level, int x, int y, int z) {
		if (level.isOutsideBuildHeight(y)) {
			return VOID_AIR_STATE;
		}
		final int cx = x >> 4;
		final int cz = z >> 4;
		if (!ChunkPos.isValid(cx, cz)) {
			return VOID_AIR_STATE;
		}
		if (level.isDebug()) {
			return level.getBlockState(this.mutablePos.set(x, y, z));
		}
		final LevelChunkSection section = this.getSectionFast(level, cx, y, cz);
		if (section == null) {
			return AIR_STATE;
		}
		return section.hasOnlyAir() ? AIR_STATE : section.getBlockState(x & 15, y & 15, z & 15);
	}

	private static boolean hitUnitCube(
			int bx, int by, int bz,
			double fromX, double fromY, double fromZ,
			double toX, double toY, double toZ
	) {
		final double dx = toX - fromX;
		final double dy = toY - fromY;
		final double dz = toZ - fromZ;
		if (dx * dx + dy * dy + dz * dz < 1.0E-7D) {
			return false;
		}
		final double vx = fromX + dx * 0.001D;
		final double vy = fromY + dy * 0.001D;
		final double vz = fromZ + dz * 0.001D;
		final double rx = vx - (double) bx;
		final double ry = vy - (double) by;
		final double rz = vz - (double) bz;
		if (rx >= 0.0D && rx < 1.0D && ry >= 0.0D && ry < 1.0D && rz >= 0.0D && rz < 1.0D) {
			return true;
		}

		final double minX = (double) bx;
		final double minY = (double) by;
		final double minZ = (double) bz;
		final double maxX = minX + 1.0D;
		final double maxY = minY + 1.0D;
		final double maxZ = minZ + 1.0D;

		if (dx > 1.0E-7D) {
			if (clipFace(minX, minY, maxY, minZ, maxZ, fromX, fromY, fromZ, dx, dy, dz)) {
				return true;
			}
		} else if (dx < -1.0E-7D) {
			if (clipFace(maxX, minY, maxY, minZ, maxZ, fromX, fromY, fromZ, dx, dy, dz)) {
				return true;
			}
		}
		if (dy > 1.0E-7D) {
			if (clipFace(minY, minZ, maxZ, minX, maxX, fromY, fromZ, fromX, dy, dz, dx)) {
				return true;
			}
		} else if (dy < -1.0E-7D) {
			if (clipFace(maxY, minZ, maxZ, minX, maxX, fromY, fromZ, fromX, dy, dz, dx)) {
				return true;
			}
		}
		if (dz > 1.0E-7D) {
			return clipFace(minZ, minX, maxX, minY, maxY, fromZ, fromX, fromY, dz, dx, dy);
		} else if (dz < -1.0E-7D) {
			return clipFace(maxZ, minX, maxX, minY, maxY, fromZ, fromX, fromY, dz, dx, dy);
		}
		return false;
	}

	private static boolean clipFace(
			double plane,
			double minU, double maxU,
			double minV, double maxV,
			double fromMain, double fromU, double fromV,
			double dMain, double dU, double dV
	) {
		final double t = (plane - fromMain) / dMain;
		if (0.0D < t && t < 1.0D) {
			final double u = fromU + t * dU;
			final double v = fromV + t * dV;
			return (minU - 1.0E-7D) < u && u < (maxU + 1.0E-7D)
					&& (minV - 1.0E-7D) < v && v < (maxV + 1.0E-7D);
		}
		return false;
	}
}

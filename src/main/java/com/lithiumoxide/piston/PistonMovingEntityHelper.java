package com.lithiumoxide.piston;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/**
 * Allocation-free and scalar-inlined entity sweep/sticking helpers for
 * {@link PistonMovingBlockEntity}, skipping empty sweeps without allocating
 * {@link AABB}, {@link ArrayList}, predicates, or box lists.
 */
public final class PistonMovingEntityHelper {
	private static final ArrayList<Entity> MAIN_HITS = new ArrayList<>(16);
	private static boolean mainHitsInUse;

	private PistonMovingEntityHelper() {
	}

	public static boolean moveCollidedEntities(
			Level level,
			BlockPos pos,
			float newProgress,
			PistonMovingBlockEntity self
	) {
		if (!(level instanceof ServerLevel serverLevel)
				|| !serverLevel.getServer().isSameThread()
				|| !(level instanceof PistonServerLevelAccess entityAccess)
				|| !level.dragonParts().isEmpty()) {
			return false;
		}

		final PistonMovingEntityBridge bridge = (PistonMovingEntityBridge) self;
		final VoxelShape shape = bridge.lithiumoxide$getCollisionRelatedBlockState().getCollisionShape(level, pos);
		if (shape.isEmpty()) {
			return true;
		}

		final Direction movementDir = self.getMovementDirection();
		final double delta = newProgress - bridge.lithiumoxide$getProgress();
		final double ext = bridge.lithiumoxide$getExtendedProgress(bridge.lithiumoxide$getProgress());
		final Direction pDir = self.getDirection();
		final double offX = pos.getX() + ext * pDir.getStepX();
		final double offY = pos.getY() + ext * pDir.getStepY();
		final double offZ = pos.getZ() + ext * pDir.getStepZ();

		final boolean isFullBlock = shape == Shapes.block();
		final double mMinX;
		final double mMinY;
		final double mMinZ;
		final double mMaxX;
		final double mMaxY;
		final double mMaxZ;
		if (isFullBlock) {
			mMinX = offX;
			mMinY = offY;
			mMinZ = offZ;
			mMaxX = offX + 1.0D;
			mMaxY = offY + 1.0D;
			mMaxZ = offZ + 1.0D;
		} else {
			final AABB bounds = shape.bounds();
			mMinX = bounds.minX + offX;
			mMinY = bounds.minY + offY;
			mMinZ = bounds.minZ + offZ;
			mMaxX = bounds.maxX + offX;
			mMaxY = bounds.maxY + offY;
			mMaxZ = bounds.maxZ + offZ;
		}

		final double signedDelta = delta * movementDir.getAxisDirection().getStep();
		final double negDelta = Math.min(signedDelta, 0.0D);
		final double posDelta = Math.max(signedDelta, 0.0D);

		double aMinX = mMinX;
		double aMinY = mMinY;
		double aMinZ = mMinZ;
		double aMaxX = mMaxX;
		double aMaxY = mMaxY;
		double aMaxZ = mMaxZ;
		switch (movementDir) {
			case WEST -> {
				aMaxX = mMinX + posDelta;
				aMinX = mMinX + negDelta;
			}
			case EAST -> {
				aMinX = mMaxX + negDelta;
				aMaxX = mMaxX + posDelta;
			}
			case DOWN -> {
				aMaxY = mMinY + posDelta;
				aMinY = mMinY + negDelta;
			}
			case UP -> {
				aMinY = mMaxY + negDelta;
				aMaxY = mMaxY + posDelta;
			}
			case NORTH -> {
				aMaxZ = mMinZ + posDelta;
				aMinZ = mMinZ + negDelta;
			}
			case SOUTH -> {
				aMinZ = mMaxZ + negDelta;
				aMaxZ = mMaxZ + posDelta;
			}
		}

		final double sweepMinX = Math.min(aMinX, mMinX);
		final double sweepMinY = Math.min(aMinY, mMinY);
		final double sweepMinZ = Math.min(aMinZ, mMinZ);
		final double sweepMaxX = Math.max(aMaxX, mMaxX);
		final double sweepMaxY = Math.max(aMaxY, mMaxY);
		final double sweepMaxZ = Math.max(aMaxZ, mMaxZ);

		final int minSX = SectionPos.posToSectionCoord(sweepMinX - 2.0D);
		final int minSY = SectionPos.posToSectionCoord(sweepMinY - 4.0D);
		final int minSZ = SectionPos.posToSectionCoord(sweepMinZ - 2.0D);
		final int maxSX = SectionPos.posToSectionCoord(sweepMaxX + 2.0D);
		final int maxSY = SectionPos.posToSectionCoord(sweepMaxY);
		final int maxSZ = SectionPos.posToSectionCoord(sweepMaxZ + 2.0D);
		if ((maxSX - minSX) >= 4 || (maxSZ - minSZ) >= 4) {
			return false;
		}

		Profiler.get().incrementCounter("getEntities");

		final EntitySectionStorage<Entity> sectionStorage = entityAccess.lithiumoxide$getPistonEntitySectionStorage();
		final PistonSectionStorageAccess storageAccess = (PistonSectionStorageAccess) sectionStorage;
		if (storageAccess.lithiumoxide$getSectionIds().isEmpty()) {
			return true;
		}

		final boolean ownsMainList = !mainHitsInUse;
		ArrayList<Entity> multiHits = null;
		Entity singleHit = null;
		if (ownsMainList) {
			mainHitsInUse = true;
		}
		try {
			final Long2ObjectMap<EntitySection<Entity>> sections = storageAccess.lithiumoxide$getSections();
			final int nonNegMinSZ = Math.max(minSZ, 0);
			final int negMaxSZ = Math.min(-1, maxSZ);
			final int nonNegMinSY = Math.max(minSY, 0);
			final int negMaxSY = Math.min(-1, maxSY);

			for (int sx = minSX; sx <= maxSX; sx++) {
				for (int sz = nonNegMinSZ; sz <= maxSZ; sz++) {
					for (int sy = nonNegMinSY; sy <= maxSY; sy++) {
						final EntitySection<Entity> section = sections.get(SectionPos.asLong(sx, sy, sz));
						if (section != null && !section.isEmpty() && section.getStatus().isAccessible()) {
							final Object res = collectCollisionsInSection(
									section,
									sweepMinX, sweepMinY, sweepMinZ, sweepMaxX, sweepMaxY, sweepMaxZ,
									singleHit, multiHits, ownsMainList
							);
							if (res instanceof Entity e) {
								singleHit = e;
							} else if (res != null) {
								@SuppressWarnings("unchecked")
								final ArrayList<Entity> list = (ArrayList<Entity>) res;
								multiHits = list;
								singleHit = null;
							}
						}
					}
					for (int sy = minSY; sy <= negMaxSY; sy++) {
						final EntitySection<Entity> section = sections.get(SectionPos.asLong(sx, sy, sz));
						if (section != null && !section.isEmpty() && section.getStatus().isAccessible()) {
							final Object res = collectCollisionsInSection(
									section,
									sweepMinX, sweepMinY, sweepMinZ, sweepMaxX, sweepMaxY, sweepMaxZ,
									singleHit, multiHits, ownsMainList
							);
							if (res instanceof Entity e) {
								singleHit = e;
							} else if (res != null) {
								@SuppressWarnings("unchecked")
								final ArrayList<Entity> list = (ArrayList<Entity>) res;
								multiHits = list;
								singleHit = null;
							}
						}
					}
				}
				for (int sz = minSZ; sz <= negMaxSZ; sz++) {
					for (int sy = nonNegMinSY; sy <= maxSY; sy++) {
						final EntitySection<Entity> section = sections.get(SectionPos.asLong(sx, sy, sz));
						if (section != null && !section.isEmpty() && section.getStatus().isAccessible()) {
							final Object res = collectCollisionsInSection(
									section,
									sweepMinX, sweepMinY, sweepMinZ, sweepMaxX, sweepMaxY, sweepMaxZ,
									singleHit, multiHits, ownsMainList
							);
							if (res instanceof Entity e) {
								singleHit = e;
							} else if (res != null) {
								@SuppressWarnings("unchecked")
								final ArrayList<Entity> list = (ArrayList<Entity>) res;
								multiHits = list;
								singleHit = null;
							}
						}
					}
					for (int sy = minSY; sy <= negMaxSY; sy++) {
						final EntitySection<Entity> section = sections.get(SectionPos.asLong(sx, sy, sz));
						if (section != null && !section.isEmpty() && section.getStatus().isAccessible()) {
							final Object res = collectCollisionsInSection(
									section,
									sweepMinX, sweepMinY, sweepMinZ, sweepMaxX, sweepMaxY, sweepMaxZ,
									singleHit, multiHits, ownsMainList
							);
							if (res instanceof Entity e) {
								singleHit = e;
							} else if (res != null) {
								@SuppressWarnings("unchecked")
								final ArrayList<Entity> list = (ArrayList<Entity>) res;
								multiHits = list;
								singleHit = null;
							}
						}
					}
				}
			}

			if (singleHit == null && multiHits == null) {
				return true;
			}

			final boolean isSlime = bridge.lithiumoxide$getMovedState().is(Blocks.SLIME_BLOCK);
			final List<AABB> boxes = isFullBlock ? null : shape.toAabbs();
			if (singleHit != null) {
				processCollidedEntity(
						pos,
						movementDir,
						delta,
						isSlime,
						isFullBlock,
						aMinX, aMinY, aMinZ, aMaxX, aMaxY, aMaxZ,
						boxes,
						offX, offY, offZ,
						negDelta, posDelta,
						bridge,
						singleHit
				);
			} else {
				for (int i = 0, n = multiHits.size(); i < n; i++) {
					processCollidedEntity(
							pos,
							movementDir,
							delta,
							isSlime,
							isFullBlock,
							aMinX, aMinY, aMinZ, aMaxX, aMaxY, aMaxZ,
							boxes,
							offX, offY, offZ,
							negDelta, posDelta,
							bridge,
							multiHits.get(i)
					);
				}
			}
			return true;
		} finally {
			if (ownsMainList) {
				if (!MAIN_HITS.isEmpty()) {
					MAIN_HITS.clear();
				}
				mainHitsInUse = false;
			}
		}
	}

	private static Object collectCollisionsInSection(
			EntitySection<Entity> section,
			double minX, double minY, double minZ,
			double maxX, double maxY, double maxZ,
			Entity singleHit,
			ArrayList<Entity> multiHits,
			boolean ownsMainList
	) {
		final List<Entity> all = ((PistonMultiMapAccess) ((PistonEntitySectionAccess) section).lithiumoxide$getStorage())
				.lithiumoxide$getAllInstancesRaw();
		for (int i = 0, n = all.size(); i < n; i++) {
			final Entity e = all.get(i);
			if (!e.isSpectator() && e.getBoundingBox().intersects(minX, minY, minZ, maxX, maxY, maxZ)) {
				if (multiHits != null) {
					multiHits.add(e);
				} else if (singleHit == null) {
					singleHit = e;
				} else {
					multiHits = ownsMainList ? MAIN_HITS : new ArrayList<>(8);
					if (ownsMainList) {
						multiHits.clear();
					}
					multiHits.add(singleHit);
					multiHits.add(e);
					singleHit = null;
				}
			}
		}
		return multiHits != null ? multiHits : singleHit;
	}

	private static void processCollidedEntity(
			BlockPos pos,
			Direction movementDir,
			double delta,
			boolean isSlime,
			boolean isFullBlock,
			double fullAreaMinX, double fullAreaMinY, double fullAreaMinZ,
			double fullAreaMaxX, double fullAreaMaxY, double fullAreaMaxZ,
			List<AABB> boxes,
			double offX, double offY, double offZ,
			double negDelta, double posDelta,
			PistonMovingEntityBridge bridge,
			Entity entity
	) {
		if (entity.getPistonPushReaction() == PushReaction.IGNORE_ENTITY) {
			return;
		}

		if (isSlime && entity.canSimulateMovement()) {
			final Vec3 vel = entity.getDeltaMovement();
			double vx = vel.x;
			double vy = vel.y;
			double vz = vel.z;
			switch (movementDir.getAxis()) {
				case X -> vx = movementDir.getStepX();
				case Y -> vy = movementDir.getStepY();
				case Z -> vz = movementDir.getStepZ();
			}
			entity.setDeltaMovement(vx, vy, vz);
		}

		final AABB eBox = entity.getBoundingBox();
		double moved = 0.0D;
		if (isFullBlock) {
			if (eBox.intersects(fullAreaMinX, fullAreaMinY, fullAreaMinZ, fullAreaMaxX, fullAreaMaxY, fullAreaMaxZ)) {
				moved = Math.max(
						moved,
						getMovementScalar(
								fullAreaMinX, fullAreaMinY, fullAreaMinZ,
								fullAreaMaxX, fullAreaMaxY, fullAreaMaxZ,
								movementDir,
								eBox
						)
				);
			}
		} else {
			for (int k = 0, boxCount = boxes.size(); k < boxCount; k++) {
				final AABB b = boxes.get(k);
				final double bmMinX = b.minX + offX;
				final double bmMinY = b.minY + offY;
				final double bmMinZ = b.minZ + offZ;
				final double bmMaxX = b.maxX + offX;
				final double bmMaxY = b.maxY + offY;
				final double bmMaxZ = b.maxZ + offZ;

				double baMinX = bmMinX;
				double baMinY = bmMinY;
				double baMinZ = bmMinZ;
				double baMaxX = bmMaxX;
				double baMaxY = bmMaxY;
				double baMaxZ = bmMaxZ;
				switch (movementDir) {
					case WEST -> {
						baMaxX = bmMinX + posDelta;
						baMinX = bmMinX + negDelta;
					}
					case EAST -> {
						baMinX = bmMaxX + negDelta;
						baMaxX = bmMaxX + posDelta;
					}
					case DOWN -> {
						baMaxY = bmMinY + posDelta;
						baMinY = bmMinY + negDelta;
					}
					case UP -> {
						baMinY = bmMaxY + negDelta;
						baMaxY = bmMaxY + posDelta;
					}
					case NORTH -> {
						baMaxZ = bmMinZ + posDelta;
						baMinZ = bmMinZ + negDelta;
					}
					case SOUTH -> {
						baMinZ = bmMaxZ + negDelta;
						baMaxZ = bmMaxZ + posDelta;
					}
				}
				if (eBox.intersects(baMinX, baMinY, baMinZ, baMaxX, baMaxY, baMaxZ)) {
					moved = Math.max(
							moved,
							getMovementScalar(baMinX, baMinY, baMinZ, baMaxX, baMaxY, baMaxZ, movementDir, eBox)
					);
					if (moved >= delta) {
						break;
					}
				}
			}
		}

		if (moved <= 0.0D) {
			return;
		}
		moved = Math.min(moved, delta) + 0.01D;
		bridge.lithiumoxide$moveEntityByPiston(movementDir, entity, moved, movementDir);
		if (!bridge.lithiumoxide$isExtending() && bridge.lithiumoxide$isSourcePiston()) {
			bridge.lithiumoxide$fixEntityWithinPistonBase(pos, entity, movementDir, delta);
		}
	}

	private static double getMovementScalar(
			double aMinX, double aMinY, double aMinZ,
			double aMaxX, double aMaxY, double aMaxZ,
			Direction dir,
			AABB entityBox
	) {
		return switch (dir) {
			case EAST -> aMaxX - entityBox.minX;
			case WEST -> entityBox.maxX - aMinX;
			case UP -> aMaxY - entityBox.minY;
			case DOWN -> entityBox.maxY - aMinY;
			case SOUTH -> aMaxZ - entityBox.minZ;
			case NORTH -> entityBox.maxZ - aMinZ;
		};
	}

	public static boolean moveStuckEntities(
			Level level,
			BlockPos pos,
			float newProgress,
			PistonMovingBlockEntity self
	) {
		final PistonMovingEntityBridge bridge = (PistonMovingEntityBridge) self;
		if (!bridge.lithiumoxide$isStickyForEntities()) {
			return true;
		}
		final Direction movementDir = self.getMovementDirection();
		if (!movementDir.getAxis().isHorizontal()) {
			return true;
		}
		if (!(level instanceof ServerLevel serverLevel)
				|| !serverLevel.getServer().isSameThread()
				|| !(level instanceof PistonServerLevelAccess entityAccess)
				|| !level.dragonParts().isEmpty()) {
			return false;
		}

		final double blockMaxY = bridge.lithiumoxide$getMovedState().getCollisionShape(level, pos).max(Direction.Axis.Y);
		final double ext = bridge.lithiumoxide$getExtendedProgress(bridge.lithiumoxide$getProgress());
		final Direction pDir = self.getDirection();
		final double offX = pos.getX() + ext * pDir.getStepX();
		final double offY = pos.getY() + ext * pDir.getStepY();
		final double offZ = pos.getZ() + ext * pDir.getStepZ();

		final double hMinX = offX;
		final double hMinY = offY + blockMaxY;
		final double hMinZ = offZ;
		final double hMaxX = offX + 1.0D;
		final double hMaxY = offY + 1.5000010000000001D;
		final double hMaxZ = offZ + 1.0D;

		final int minSX = SectionPos.posToSectionCoord(hMinX - 2.0D);
		final int minSY = SectionPos.posToSectionCoord(hMinY - 4.0D);
		final int minSZ = SectionPos.posToSectionCoord(hMinZ - 2.0D);
		final int maxSX = SectionPos.posToSectionCoord(hMaxX + 2.0D);
		final int maxSY = SectionPos.posToSectionCoord(hMaxY);
		final int maxSZ = SectionPos.posToSectionCoord(hMaxZ + 2.0D);
		if ((maxSX - minSX) >= 4 || (maxSZ - minSZ) >= 4) {
			return false;
		}

		Profiler.get().incrementCounter("getEntities");

		final EntitySectionStorage<Entity> sectionStorage = entityAccess.lithiumoxide$getPistonEntitySectionStorage();
		final PistonSectionStorageAccess storageAccess = (PistonSectionStorageAccess) sectionStorage;
		if (storageAccess.lithiumoxide$getSectionIds().isEmpty()) {
			return true;
		}

		final boolean ownsMainList = !mainHitsInUse;
		ArrayList<Entity> multiHits = null;
		Entity singleHit = null;
		if (ownsMainList) {
			mainHitsInUse = true;
		}
		try {
			final Long2ObjectMap<EntitySection<Entity>> sections = storageAccess.lithiumoxide$getSections();
			final int nonNegMinSZ = Math.max(minSZ, 0);
			final int negMaxSZ = Math.min(-1, maxSZ);
			final int nonNegMinSY = Math.max(minSY, 0);
			final int negMaxSY = Math.min(-1, maxSY);

			for (int sx = minSX; sx <= maxSX; sx++) {
				for (int sz = nonNegMinSZ; sz <= maxSZ; sz++) {
					for (int sy = nonNegMinSY; sy <= maxSY; sy++) {
						final EntitySection<Entity> section = sections.get(SectionPos.asLong(sx, sy, sz));
						if (section != null && !section.isEmpty() && section.getStatus().isAccessible()) {
							final Object res = collectStuckInSection(
									section, pos,
									hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ,
									singleHit, multiHits, ownsMainList
							);
							if (res instanceof Entity e) {
								singleHit = e;
							} else if (res != null) {
								@SuppressWarnings("unchecked")
								final ArrayList<Entity> list = (ArrayList<Entity>) res;
								multiHits = list;
								singleHit = null;
							}
						}
					}
					for (int sy = minSY; sy <= negMaxSY; sy++) {
						final EntitySection<Entity> section = sections.get(SectionPos.asLong(sx, sy, sz));
						if (section != null && !section.isEmpty() && section.getStatus().isAccessible()) {
							final Object res = collectStuckInSection(
									section, pos,
									hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ,
									singleHit, multiHits, ownsMainList
							);
							if (res instanceof Entity e) {
								singleHit = e;
							} else if (res != null) {
								@SuppressWarnings("unchecked")
								final ArrayList<Entity> list = (ArrayList<Entity>) res;
								multiHits = list;
								singleHit = null;
							}
						}
					}
				}
				for (int sz = minSZ; sz <= negMaxSZ; sz++) {
					for (int sy = nonNegMinSY; sy <= maxSY; sy++) {
						final EntitySection<Entity> section = sections.get(SectionPos.asLong(sx, sy, sz));
						if (section != null && !section.isEmpty() && section.getStatus().isAccessible()) {
							final Object res = collectStuckInSection(
									section, pos,
									hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ,
									singleHit, multiHits, ownsMainList
							);
							if (res instanceof Entity e) {
								singleHit = e;
							} else if (res != null) {
								@SuppressWarnings("unchecked")
								final ArrayList<Entity> list = (ArrayList<Entity>) res;
								multiHits = list;
								singleHit = null;
							}
						}
					}
					for (int sy = minSY; sy <= negMaxSY; sy++) {
						final EntitySection<Entity> section = sections.get(SectionPos.asLong(sx, sy, sz));
						if (section != null && !section.isEmpty() && section.getStatus().isAccessible()) {
							final Object res = collectStuckInSection(
									section, pos,
									hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ,
									singleHit, multiHits, ownsMainList
							);
							if (res instanceof Entity e) {
								singleHit = e;
							} else if (res != null) {
								@SuppressWarnings("unchecked")
								final ArrayList<Entity> list = (ArrayList<Entity>) res;
								multiHits = list;
								singleHit = null;
							}
						}
					}
				}
			}

			if (singleHit == null && multiHits == null) {
				return true;
			}
			final double delta = newProgress - bridge.lithiumoxide$getProgress();
			if (singleHit != null) {
				bridge.lithiumoxide$moveEntityByPiston(movementDir, singleHit, delta, movementDir);
			} else {
				for (int i = 0, n = multiHits.size(); i < n; i++) {
					bridge.lithiumoxide$moveEntityByPiston(movementDir, multiHits.get(i), delta, movementDir);
				}
			}
			return true;
		} finally {
			if (ownsMainList) {
				if (!MAIN_HITS.isEmpty()) {
					MAIN_HITS.clear();
				}
				mainHitsInUse = false;
			}
		}
	}

	private static Object collectStuckInSection(
			EntitySection<Entity> section,
			BlockPos pos,
			double minX, double minY, double minZ,
			double maxX, double maxY, double maxZ,
			Entity singleHit,
			ArrayList<Entity> multiHits,
			boolean ownsMainList
	) {
		final List<Entity> all = ((PistonMultiMapAccess) ((PistonEntitySectionAccess) section).lithiumoxide$getStorage())
				.lithiumoxide$getAllInstancesRaw();
		for (int i = 0, n = all.size(); i < n; i++) {
			final Entity e = all.get(i);
			if (!e.isSpectator()
					&& e.getPistonPushReaction() == PushReaction.PUSH_PULL
					&& e.onGround()
					&& e.getBoundingBox().intersects(minX, minY, minZ, maxX, maxY, maxZ)
					&& (e.isSupportedBy(pos)
					|| (e.getX() >= minX && e.getX() <= maxX && e.getZ() >= minZ && e.getZ() <= maxZ))) {
				if (multiHits != null) {
					multiHits.add(e);
				} else if (singleHit == null) {
					singleHit = e;
				} else {
					multiHits = ownsMainList ? MAIN_HITS : new ArrayList<>(8);
					if (ownsMainList) {
						multiHits.clear();
					}
					multiHits.add(singleHit);
					multiHits.add(e);
					singleHit = null;
				}
			}
		}
		return multiHits != null ? multiHits : singleHit;
	}
}

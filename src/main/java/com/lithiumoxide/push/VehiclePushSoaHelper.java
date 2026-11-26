package com.lithiumoxide.push;

import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Continuation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Fast SoA push/pickup range queries for {@code OldMinecartBehavior},
 * {@code NewMinecartBehavior}, and {@code AbstractBoat}, reusing {@link PushSectionSoA}
 * in exact vanilla {@code SectionPos.asLong} and insertion order.
 */
public final class VehiclePushSoaHelper {
	private VehiclePushSoaHelper() {
	}

	public static boolean handleOldMinecartPushAndPickup(AbstractMinecart minecart, ServerLevel level) {
		final AABB hitbox = minecart.getBoundingBox().inflate(0.2F, 0.0D, 0.2F);
		if (minecart.isRideable() && minecart.getDeltaMovement().horizontalDistanceSqr() >= 0.01D) {
			final Object hits = collectVisibleHits(minecart, level, hitbox);
			if (hits instanceof Entity single) {
				applyOldRideableHit(minecart, single);
			} else if (hits instanceof ArrayList<?> list) {
				for (int i = 0, n = list.size(); i < n; i++) {
					applyOldRideableHit(minecart, (Entity) list.get(i));
				}
			}
		} else {
			final Object hits = collectMinecartHits(minecart, level, hitbox);
			if (hits instanceof Entity single) {
				single.push(minecart);
			} else if (hits instanceof ArrayList<?> list) {
				for (int i = 0, n = list.size(); i < n; i++) {
					((Entity) list.get(i)).push(minecart);
				}
			}
		}
		return false;
	}

	public static boolean handleNewMinecartPickup(AbstractMinecart minecart, ServerLevel level, AABB hitbox) {
		if (!minecart.isRideable() || minecart.isVehicle()) {
			return false;
		}
		final Object hits = collectVisibleHits(minecart, level, hitbox);
		if (hits instanceof Entity single) {
			return tryStartRidingMinecart(minecart, single);
		}
		if (hits instanceof ArrayList<?> list) {
			for (int i = 0, n = list.size(); i < n; i++) {
				if (tryStartRidingMinecart(minecart, (Entity) list.get(i))) {
					return true;
				}
			}
		}
		return false;
	}

	public static boolean handleNewMinecartPush(AbstractMinecart minecart, ServerLevel level, AABB hitbox) {
		if (minecart.isRideable()) {
			final Object hits = collectVisibleHits(minecart, level, hitbox);
			if (hits instanceof Entity single) {
				return tryPushAgainstRideableMinecart(minecart, single);
			}
			if (hits instanceof ArrayList<?> list) {
				boolean pushed = false;
				for (int i = 0, n = list.size(); i < n; i++) {
					if (tryPushAgainstRideableMinecart(minecart, (Entity) list.get(i))) {
						pushed = true;
					}
				}
				return pushed;
			}
			return false;
		}

		final Object hits = collectMinecartHits(minecart, level, hitbox);
		if (hits == null) {
			return false;
		}
		if (hits instanceof Entity single) {
			single.push(minecart);
			return true;
		}
		@SuppressWarnings("unchecked")
		final ArrayList<Entity> list = (ArrayList<Entity>) hits;
		for (int i = 0, n = list.size(); i < n; i++) {
			list.get(i).push(minecart);
		}
		return true;
	}

	public static List<Entity> collectPushableByForBoat(AbstractBoat boat, ServerLevel level, AABB hitbox) {
		final Object hits = collectVisibleHits(boat, level, hitbox);
		if (hits == null) {
			return Collections.emptyList();
		}
		if (hits instanceof Entity single) {
			return Collections.singletonList(single);
		}
		@SuppressWarnings("unchecked")
		final ArrayList<Entity> list = (ArrayList<Entity>) hits;
		return list;
	}

	private static void applyOldRideableHit(AbstractMinecart minecart, Entity e) {
		if (!(e instanceof Player) && !(e instanceof IronGolem) && !(e instanceof AbstractMinecart)
				&& !minecart.isVehicle() && !e.isPassenger()) {
			e.startRiding(minecart);
		} else {
			e.push(minecart);
		}
	}

	private static boolean tryStartRidingMinecart(AbstractMinecart minecart, Entity e) {
		if (!(e instanceof Player) && !(e instanceof IronGolem) && !(e instanceof AbstractMinecart)
				&& !minecart.isVehicle() && !e.isPassenger()) {
			return e.startRiding(minecart);
		}
		return false;
	}

	private static boolean tryPushAgainstRideableMinecart(AbstractMinecart minecart, Entity e) {
		if (e instanceof Player || e instanceof IronGolem || e instanceof AbstractMinecart
				|| minecart.isVehicle() || e.isPassenger()) {
			e.push(minecart);
			return true;
		}
		return false;
	}

	/**
	 * Scans {@code PushSectionSoA.visibleBits} matching {@code EntitySelector.pushableBy(self)}
	 * in exact vanilla section and insertion order.
	 *
	 * @return {@code null} for 0 hits, {@code Entity} for 1 hit, or {@code ArrayList<Entity>} for >= 2 hits.
	 */
	private static Object collectVisibleHits(Entity self, ServerLevel level, AABB hitbox) {
		final boolean checkTeams = ((ScoreboardTeamsAccess) level.getScoreboard()).lithiumoxide$hasAnyPlayerTeams();
		PlayerTeam selfTeam = null;
		Team.CollisionRule selfRule = Team.CollisionRule.ALWAYS;
		if (checkTeams) {
			selfTeam = self.getTeam();
			selfRule = selfTeam == null ? Team.CollisionRule.ALWAYS : selfTeam.getCollisionRule();
			if (selfRule == Team.CollisionRule.NEVER) {
				return null;
			}
		}

		final ServerLevelPushAccess levelPush = (ServerLevelPushAccess) level;
		final EntitySectionStorage<Entity> sectionStorage = levelPush.lithiumoxide$getEntitySectionStorage();
		final int minSX = SectionPos.posToSectionCoord(hitbox.minX - 2.0D);
		final int minSY = SectionPos.posToSectionCoord(hitbox.minY - 4.0D);
		final int minSZ = SectionPos.posToSectionCoord(hitbox.minZ - 2.0D);
		final int maxSX = SectionPos.posToSectionCoord(hitbox.maxX + 2.0D);
		final int maxSY = SectionPos.posToSectionCoord(hitbox.maxY + 0.0D);
		final int maxSZ = SectionPos.posToSectionCoord(hitbox.maxZ + 2.0D);

		if ((maxSX - minSX) >= 4 || (maxSZ - minSZ) >= 4) {
			return collectVisibleLargeRange(self, level, levelPush, sectionStorage, hitbox, checkTeams, selfTeam, selfRule);
		}
		return scanSmallRange(
				level, levelPush, sectionStorage,
				minSX, minSY, minSZ, maxSX, maxSY, maxSZ,
				self, true, checkTeams, selfTeam, selfRule,
				hitbox.minX, hitbox.minY, hitbox.minZ, hitbox.maxX, hitbox.maxY, hitbox.maxZ
		);
	}

	/**
	 * Scans {@code PushSectionSoA.minecartBits} matching non-rideable/idle minecart push filter
	 * in exact vanilla section and insertion order.
	 */
	private static Object collectMinecartHits(AbstractMinecart minecart, ServerLevel level, AABB hitbox) {
		final ServerLevelPushAccess levelPush = (ServerLevelPushAccess) level;
		final EntitySectionStorage<Entity> sectionStorage = levelPush.lithiumoxide$getEntitySectionStorage();
		final int minSX = SectionPos.posToSectionCoord(hitbox.minX - 2.0D);
		final int minSY = SectionPos.posToSectionCoord(hitbox.minY - 4.0D);
		final int minSZ = SectionPos.posToSectionCoord(hitbox.minZ - 2.0D);
		final int maxSX = SectionPos.posToSectionCoord(hitbox.maxX + 2.0D);
		final int maxSY = SectionPos.posToSectionCoord(hitbox.maxY + 0.0D);
		final int maxSZ = SectionPos.posToSectionCoord(hitbox.maxZ + 2.0D);

		if ((maxSX - minSX) >= 4 || (maxSZ - minSZ) >= 4) {
			return collectMinecartLargeRange(minecart, level, sectionStorage, hitbox);
		}
		return scanSmallRange(
				level, levelPush, sectionStorage,
				minSX, minSY, minSZ, maxSX, maxSY, maxSZ,
				minecart, false, false, null, null,
				hitbox.minX, hitbox.minY, hitbox.minZ, hitbox.maxX, hitbox.maxY, hitbox.maxZ
		);
	}

	/**
	 * Shared 4-quadrant {@code SectionPos.asLong} signed-order scan for both visible and minecart-only
	 * queries with zero heap allocations on 0 or 1 hit.
	 */
	private static Object scanSmallRange(
			ServerLevel level,
			ServerLevelPushAccess levelPush,
			EntitySectionStorage<Entity> sectionStorage,
			int minSX, int minSY, int minSZ,
			int maxSX, int maxSY, int maxSZ,
			Entity self,
			boolean visibleMode,
			boolean checkTeams,
			PlayerTeam selfTeam,
			Team.CollisionRule selfRule,
			double hMinX, double hMinY, double hMinZ,
			double hMaxX, double hMaxY, double hMaxZ
	) {
		final int nonNegMinSZ = Math.max(minSZ, 0);
		final int negMaxSZ = Math.min(-1, maxSZ);
		final int nonNegMinSY = Math.max(minSY, 0);
		final int negMaxSY = Math.min(-1, maxSY);

		Object hits = null;
		for (int sx = minSX; sx <= maxSX; sx++) {
			for (int zPass = 0; zPass < 2; zPass++) {
				final int zStart = zPass == 0 ? nonNegMinSZ : minSZ;
				final int zEnd = zPass == 0 ? maxSZ : negMaxSZ;
				for (int sz = zStart; sz <= zEnd; sz++) {
					final boolean chunkTicking = visibleMode && levelPush.lithiumoxide$isChunkEntityTicking(sx, sz);
					for (int yPass = 0; yPass < 2; yPass++) {
						final int yStart = yPass == 0 ? nonNegMinSY : minSY;
						final int yEnd = yPass == 0 ? maxSY : negMaxSY;
						for (int sy = yStart; sy <= yEnd; sy++) {
							final EntitySection<Entity> section = sectionStorage.getSection(SectionPos.asLong(sx, sy, sz));
							if (section == null || section.isEmpty() || !section.getStatus().isAccessible()) {
								continue;
							}
							final PushSectionSoA soa = ((PushableSectionAccess) section).lithiumoxide$getOrCreatePushSoA(level);
							if (visibleMode) {
								if (soa.visibleCount != 0) {
									hits = scanSectionVisible(soa, self, chunkTicking, checkTeams, selfTeam, selfRule,
											hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ, hits);
								}
							} else if (soa.minecartCount != 0) {
								hits = scanSectionMinecarts(soa, (AbstractMinecart) self,
										hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ, hits);
							}
						}
					}
				}
			}
		}
		return hits;
	}

	private static Object collectVisibleLargeRange(
			Entity self,
			ServerLevel level,
			ServerLevelPushAccess levelPush,
			EntitySectionStorage<Entity> sectionStorage,
			AABB hitbox,
			boolean checkTeams,
			PlayerTeam selfTeam,
			Team.CollisionRule selfRule
	) {
		final double hMinX = hitbox.minX;
		final double hMinY = hitbox.minY;
		final double hMinZ = hitbox.minZ;
		final double hMaxX = hitbox.maxX;
		final double hMaxY = hitbox.maxY;
		final double hMaxZ = hitbox.maxZ;
		final Object[] hitsHolder = {null};
		final long[] lastChunk = {Long.MIN_VALUE};
		final boolean[] lastTicking = {false};
		sectionStorage.forEachAccessibleNonEmptySection(hitbox, section -> {
			final PushSectionSoA soa = ((PushableSectionAccess) section).lithiumoxide$getOrCreatePushSoA(level);
			if (soa.visibleCount == 0) {
				return Continuation.CONTINUE;
			}
			final Entity sample = findFirstNonNull(soa);
			if (sample == null) {
				return Continuation.CONTINUE;
			}
			final int cx = SectionPos.blockToSectionCoord(sample.getBlockX());
			final int cz = SectionPos.blockToSectionCoord(sample.getBlockZ());
			final long chunkKey = ((long) cx << 32) | (cz & 0xFFFFFFFFL);
			final boolean ticking;
			if (chunkKey == lastChunk[0]) {
				ticking = lastTicking[0];
			} else {
				ticking = levelPush.lithiumoxide$isChunkEntityTicking(cx, cz);
				lastChunk[0] = chunkKey;
				lastTicking[0] = ticking;
			}
			hitsHolder[0] = scanSectionVisible(soa, self, ticking, checkTeams, selfTeam, selfRule,
					hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ, hitsHolder[0]);
			return Continuation.CONTINUE;
		});
		return hitsHolder[0];
	}

	private static Object collectMinecartLargeRange(
			AbstractMinecart minecart,
			ServerLevel level,
			EntitySectionStorage<Entity> sectionStorage,
			AABB hitbox
	) {
		final double hMinX = hitbox.minX;
		final double hMinY = hitbox.minY;
		final double hMinZ = hitbox.minZ;
		final double hMaxX = hitbox.maxX;
		final double hMaxY = hitbox.maxY;
		final double hMaxZ = hitbox.maxZ;
		final Object[] hitsHolder = {null};
		sectionStorage.forEachAccessibleNonEmptySection(hitbox, section -> {
			final PushSectionSoA soa = ((PushableSectionAccess) section).lithiumoxide$getOrCreatePushSoA(level);
			if (soa.minecartCount != 0) {
				hitsHolder[0] = scanSectionMinecarts(soa, minecart,
						hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ, hitsHolder[0]);
			}
			return Continuation.CONTINUE;
		});
		return hitsHolder[0];
	}

	private static Entity findFirstNonNull(PushSectionSoA soa) {
		final Entity[] entities = soa.entities;
		for (int i = 0, n = soa.size; i < n; i++) {
			if (entities[i] != null) {
				return entities[i];
			}
		}
		return null;
	}

	private static Object scanSectionVisible(
			PushSectionSoA soa,
			Entity self,
			boolean chunkTicking,
			boolean checkTeams,
			PlayerTeam selfTeam,
			Team.CollisionRule selfRule,
			double hMinX, double hMinY, double hMinZ,
			double hMaxX, double hMaxY, double hMaxZ,
			Object hits
	) {
		final int size = soa.size;
		final double[] minXs = soa.minX;
		final double[] minYs = soa.minY;
		final double[] minZs = soa.minZ;
		final double[] maxXs = soa.maxX;
		final double[] maxYs = soa.maxY;
		final double[] maxZs = soa.maxZ;
		final Entity[] entities = soa.entities;
		final byte[] kinds = soa.pushKinds;

		if (soa.visibleCount == size) {
			for (int j = 0; j < size; j++) {
				if (minXs[j] < hMaxX && maxXs[j] > hMinX
						&& minYs[j] < hMaxY && maxYs[j] > hMinY
						&& minZs[j] < hMaxZ && maxZs[j] > hMinZ) {
					final Entity other = entities[j];
					if (other != self && isVisibleSlotPushable(other, kinds[j], chunkTicking, checkTeams, selfTeam, selfRule)) {
						hits = addHit(hits, other);
					}
				}
			}
		} else {
			final long[] words = soa.visibleBits;
			final int wordCount = (size + 63) >>> 6;
			for (int w = 0; w < wordCount; w++) {
				long word = words[w];
				while (word != 0L) {
					final int j = (w << 6) + Long.numberOfTrailingZeros(word);
					word &= word - 1L;
					if (minXs[j] < hMaxX && maxXs[j] > hMinX
							&& minYs[j] < hMaxY && maxYs[j] > hMinY
							&& minZs[j] < hMaxZ && maxZs[j] > hMinZ) {
						final Entity other = entities[j];
						if (other != self && isVisibleSlotPushable(other, kinds[j], chunkTicking, checkTeams, selfTeam, selfRule)) {
							hits = addHit(hits, other);
						}
					}
				}
			}
		}
		return hits;
	}

	private static boolean isVisibleSlotPushable(
			Entity other,
			byte kind,
			boolean chunkTicking,
			boolean checkTeams,
			PlayerTeam selfTeam,
			Team.CollisionRule selfRule
	) {
		if (other.isSpectator()) {
			return false;
		}
		if (kind == EntityPushClassifier.KIND_STANDARD_LIVING) {
			final LivingEntity living = (LivingEntity) other;
			if (chunkTicking) {
				if (!living.isAlive() || living.onClimbable()) {
					return false;
				}
			} else if (!living.isPushable()) {
				return false;
			}
		} else if (!other.isPushable()) {
			return false;
		}
		return !checkTeams || PushEntitiesHelper.isTeamPushAllowed(selfTeam, selfRule, other);
	}

	private static Object scanSectionMinecarts(
			PushSectionSoA soa,
			AbstractMinecart self,
			double hMinX, double hMinY, double hMinZ,
			double hMaxX, double hMaxY, double hMaxZ,
			Object hits
	) {
		final double[] minXs = soa.minX;
		final double[] minYs = soa.minY;
		final double[] minZs = soa.minZ;
		final double[] maxXs = soa.maxX;
		final double[] maxYs = soa.maxY;
		final double[] maxZs = soa.maxZ;
		final Entity[] entities = soa.entities;
		final long[] words = soa.minecartBits;
		final int wordCount = (soa.size + 63) >>> 6;

		for (int w = 0; w < wordCount; w++) {
			long word = words[w];
			while (word != 0L) {
				final int j = (w << 6) + Long.numberOfTrailingZeros(word);
				word &= word - 1L;
				if (minXs[j] < hMaxX && maxXs[j] > hMinX
						&& minYs[j] < hMaxY && maxYs[j] > hMinY
						&& minZs[j] < hMaxZ && maxZs[j] > hMinZ) {
					final Entity other = entities[j];
					if (other != self && !self.hasPassenger(other) && other.isPushable()) {
						hits = addHit(hits, other);
					}
				}
			}
		}
		return hits;
	}

	@SuppressWarnings("unchecked")
	private static Object addHit(Object hits, Entity entity) {
		if (hits == null) {
			return entity;
		}
		if (hits instanceof ArrayList<?> list) {
			((ArrayList<Entity>) list).add(entity);
			return list;
		}
		final ArrayList<Entity> multi = new ArrayList<>(4);
		multi.add((Entity) hits);
		multi.add(entity);
		return multi;
	}
}

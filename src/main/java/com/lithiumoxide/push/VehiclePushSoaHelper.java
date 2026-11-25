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

		final double hMinX = hitbox.minX;
		final double hMinY = hitbox.minY;
		final double hMinZ = hitbox.minZ;
		final double hMaxX = hitbox.maxX;
		final double hMaxY = hitbox.maxY;
		final double hMaxZ = hitbox.maxZ;

		final HitAccumulator acc = new HitAccumulator();
		if ((maxSX - minSX) >= 4 || (maxSZ - minSZ) >= 4) {
			final PlayerTeam fSelfTeam = selfTeam;
			final Team.CollisionRule fSelfRule = selfRule;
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
				scanSectionVisible(soa, self, ticking, checkTeams, fSelfTeam, fSelfRule,
						hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ, acc);
				return Continuation.CONTINUE;
			});
			return acc.result();
		}

		final int nonNegMinSZ = Math.max(minSZ, 0);
		final int negMaxSZ = Math.min(-1, maxSZ);
		final int nonNegMinSY = Math.max(minSY, 0);
		final int negMaxSY = Math.min(-1, maxSY);

		for (int sx = minSX; sx <= maxSX; sx++) {
			for (int zPass = 0; zPass < 2; zPass++) {
				final int zStart = zPass == 0 ? nonNegMinSZ : minSZ;
				final int zEnd = zPass == 0 ? maxSZ : negMaxSZ;
				for (int sz = zStart; sz <= zEnd; sz++) {
					final boolean chunkTicking = levelPush.lithiumoxide$isChunkEntityTicking(sx, sz);
					for (int yPass = 0; yPass < 2; yPass++) {
						final int yStart = yPass == 0 ? nonNegMinSY : minSY;
						final int yEnd = yPass == 0 ? maxSY : negMaxSY;
						for (int sy = yStart; sy <= yEnd; sy++) {
							final EntitySection<Entity> section = sectionStorage.getSection(SectionPos.asLong(sx, sy, sz));
							if (section == null || section.isEmpty() || !section.getStatus().isAccessible()) {
								continue;
							}
							final PushSectionSoA soa = ((PushableSectionAccess) section).lithiumoxide$getOrCreatePushSoA(level);
							if (soa.visibleCount == 0) {
								continue;
							}
							scanSectionVisible(soa, self, chunkTicking, checkTeams, selfTeam, selfRule,
									hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ, acc);
						}
					}
				}
			}
		}
		return acc.result();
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

	private static void scanSectionVisible(
			PushSectionSoA soa,
			Entity self,
			boolean chunkTicking,
			boolean checkTeams,
			PlayerTeam selfTeam,
			Team.CollisionRule selfRule,
			double hMinX, double hMinY, double hMinZ,
			double hMaxX, double hMaxY, double hMaxZ,
			HitAccumulator acc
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
						acc.add(other);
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
							acc.add(other);
						}
					}
				}
			}
		}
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
		return !checkTeams || isTeamPushAllowed(selfTeam, selfRule, other);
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

		final double hMinX = hitbox.minX;
		final double hMinY = hitbox.minY;
		final double hMinZ = hitbox.minZ;
		final double hMaxX = hitbox.maxX;
		final double hMaxY = hitbox.maxY;
		final double hMaxZ = hitbox.maxZ;

		final HitAccumulator acc = new HitAccumulator();
		if ((maxSX - minSX) >= 4 || (maxSZ - minSZ) >= 4) {
			sectionStorage.forEachAccessibleNonEmptySection(hitbox, section -> {
				final PushSectionSoA soa = ((PushableSectionAccess) section).lithiumoxide$getOrCreatePushSoA(level);
				if (soa.minecartCount != 0) {
					scanSectionMinecarts(soa, minecart, hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ, acc);
				}
				return Continuation.CONTINUE;
			});
			return acc.result();
		}

		final int nonNegMinSZ = Math.max(minSZ, 0);
		final int negMaxSZ = Math.min(-1, maxSZ);
		final int nonNegMinSY = Math.max(minSY, 0);
		final int negMaxSY = Math.min(-1, maxSY);

		for (int sx = minSX; sx <= maxSX; sx++) {
			for (int zPass = 0; zPass < 2; zPass++) {
				final int zStart = zPass == 0 ? nonNegMinSZ : minSZ;
				final int zEnd = zPass == 0 ? maxSZ : negMaxSZ;
				for (int sz = zStart; sz <= zEnd; sz++) {
					for (int yPass = 0; yPass < 2; yPass++) {
						final int yStart = yPass == 0 ? nonNegMinSY : minSY;
						final int yEnd = yPass == 0 ? maxSY : negMaxSY;
						for (int sy = yStart; sy <= yEnd; sy++) {
							final EntitySection<Entity> section = sectionStorage.getSection(SectionPos.asLong(sx, sy, sz));
							if (section == null || section.isEmpty() || !section.getStatus().isAccessible()) {
								continue;
							}
							final PushSectionSoA soa = ((PushableSectionAccess) section).lithiumoxide$getOrCreatePushSoA(level);
							if (soa.minecartCount == 0) {
								continue;
							}
							scanSectionMinecarts(soa, minecart, hMinX, hMinY, hMinZ, hMaxX, hMaxY, hMaxZ, acc);
						}
					}
				}
			}
		}
		return acc.result();
	}

	private static void scanSectionMinecarts(
			PushSectionSoA soa,
			AbstractMinecart self,
			double hMinX, double hMinY, double hMinZ,
			double hMaxX, double hMaxY, double hMaxZ,
			HitAccumulator acc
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
						acc.add(other);
					}
				}
			}
		}
	}

	private static boolean isTeamPushAllowed(PlayerTeam selfTeam, Team.CollisionRule selfRule, Entity other) {
		final Team otherTeam = other.getTeam();
		final Team.CollisionRule otherRule = otherTeam == null ? Team.CollisionRule.ALWAYS : otherTeam.getCollisionRule();
		if (otherRule == Team.CollisionRule.NEVER) {
			return false;
		}
		final boolean allied = selfTeam != null && selfTeam.isAlliedTo(otherTeam);
		if ((selfRule == Team.CollisionRule.PUSH_OWN_TEAM || otherRule == Team.CollisionRule.PUSH_OWN_TEAM) && allied) {
			return false;
		}
		if ((selfRule == Team.CollisionRule.PUSH_OTHER_TEAMS || otherRule == Team.CollisionRule.PUSH_OTHER_TEAMS) && !allied) {
			return false;
		}
		return true;
	}

	private static final class HitAccumulator {
		private Entity first;
		private ArrayList<Entity> list;

		void reset() {
			this.first = null;
			this.list = null;
		}

		void add(Entity entity) {
			if (this.list != null) {
				this.list.add(entity);
			} else if (this.first == null) {
				this.first = entity;
			} else {
				final ArrayList<Entity> multi = new ArrayList<>(4);
				multi.add(this.first);
				multi.add(entity);
				this.first = null;
				this.list = multi;
			}
		}

		Object result() {
			return this.list != null ? this.list : this.first;
		}
	}
}

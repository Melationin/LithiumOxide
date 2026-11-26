package com.lithiumoxide.push;

import com.lithiumoxide.config.LithiumOxideConfig;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

import java.util.ArrayList;
import java.util.Arrays;

public final class PushEntitiesHelper {
	public static final double PUSH_DISTANCE_THRESHOLD = (double) 0.01F;
	public static final double PUSH_STRENGTH = (double) 0.05F;

	private PushEntitiesHelper() {
	}

	/**
	 * Executes the fast SoA pushEntities pass for a standard LivingEntity on ServerLevel
	 * in exact vanilla {@code EntitySectionStorage} ({@code LongAVLTreeSet}) and section
	 * insertion order.
	 *
	 * @return true if handled completely (caller should cancel vanilla pushEntities),
	 *         false if caller should fall back to vanilla/Lithium.
	 */
	public static boolean pushEntities(LivingEntity self, ServerLevel level) {
		if (!level.getServer().isSameThread()) {
			return false;
		}
		if (EntityPushClassifier.classify(self.getClass()) != EntityPushClassifier.KIND_STANDARD_LIVING) {
			return false;
		}
		if (!level.dragonParts().isEmpty()) {
			return false;
		}

		final AABB selfBox = self.getBoundingBox();
		final int minSX = SectionPos.posToSectionCoord(selfBox.minX - 2.0D);
		final int minSY = SectionPos.posToSectionCoord(selfBox.minY - 4.0D);
		final int minSZ = SectionPos.posToSectionCoord(selfBox.minZ - 2.0D);
		final int maxSX = SectionPos.posToSectionCoord(selfBox.maxX + 2.0D);
		final int maxSY = SectionPos.posToSectionCoord(selfBox.maxY + 0.0D);
		final int maxSZ = SectionPos.posToSectionCoord(selfBox.maxZ + 2.0D);
		if ((maxSX - minSX) >= 4 || (maxSZ - minSZ) >= 4) {
			return false;
		}

		final boolean checkTeams = ((ScoreboardTeamsAccess) level.getScoreboard()).lithiumoxide$hasAnyPlayerTeams();
		PlayerTeam selfTeam = null;
		Team.CollisionRule selfRule = Team.CollisionRule.ALWAYS;
		if (checkTeams) {
			selfTeam = self.getTeam();
			selfRule = selfTeam == null ? Team.CollisionRule.ALWAYS : selfTeam.getCollisionRule();
			if (selfRule == Team.CollisionRule.NEVER) {
				return true;
			}
		}

		final int maxCramming = level.getGameRules().get(GameRules.MAX_ENTITY_CRAMMING);
		final double sMinX = selfBox.minX;
		final double sMinY = selfBox.minY;
		final double sMinZ = selfBox.minZ;
		final double sMaxX = selfBox.maxX;
		final double sMaxY = selfBox.maxY;
		final double sMaxZ = selfBox.maxZ;
		final double selfX = self.getX();
		final double selfZ = self.getZ();
		final boolean selfNoPhysics = self.noPhysics;
		final boolean selfIsPassenger = self.isPassenger();
		final Entity selfRootVehicle = selfIsPassenger ? self.getRootVehicle() : self;
		final boolean selfWasPushable = !selfNoPhysics && !self.isVehicle() && self.isPushable();
		final boolean singleDiv = LithiumOxideConfig.ENTITY_PUSH_SINGLE_DIV_ENABLED;

		final ServerLevelPushAccess levelPush = (ServerLevelPushAccess) level;
		final EntitySectionStorage<Entity> sectionStorage = levelPush.lithiumoxide$getEntitySectionStorage();

		int pushableCount = 0;
		int nonPassengerCount = 0;
		double selfDx = 0.0D;
		double selfDz = 0.0D;
		int selfPushedCount = 0;
		ArrayList<Entity> specialTargets = null;
		double[] segDx = null;
		double[] segDz = null;
		int[] segCount = null;

		final int nonNegMinSZ = Math.max(minSZ, 0);
		final int negMaxSZ = Math.min(-1, maxSZ);
		final int nonNegMinSY = Math.max(minSY, 0);
		final int negMaxSY = Math.min(-1, maxSY);

		for (int sx = minSX; sx <= maxSX; sx++) {
			// Match SectionPos.asLong(x, y, z) signed ascending long order:
			// z (bits 20..41) and y (bits 0..19) iterate non-negative first, then negative.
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

							final int size = soa.size;
							final Entity[] entities = soa.entities;
							final byte[] kinds = soa.pushKinds;
							final double[] minXs = soa.minX;
							final double[] minYs = soa.minY;
							final double[] minZs = soa.minZ;
							final double[] maxXs = soa.maxX;
							final double[] maxYs = soa.maxY;
							final double[] maxZs = soa.maxZ;
							final double[] posXs = soa.posX;
							final double[] posZs = soa.posZ;

							if (soa.visibleCount == size) {
								// Dense CountedLoop fast path: enables C2 range-check elimination and unrolling.
								for (int j = 0; j < size; j++) {
									if (!(minXs[j] < sMaxX && maxXs[j] > sMinX
											&& minYs[j] < sMaxY && maxYs[j] > sMinY
											&& minZs[j] < sMaxZ && maxZs[j] > sMinZ)) {
										continue;
									}
									final Entity other = entities[j];
									if (other == self) {
										continue;
									}
									if (kinds[j] == EntityPushClassifier.KIND_STANDARD_LIVING) {
										if (!isLivingEligible(other, chunkTicking, checkTeams, selfTeam, selfRule)) {
											continue;
										}
										pushableCount++;
										if (maxCramming > 0 && !other.isPassenger()) {
											nonPassengerCount++;
										}
										if (isPushSkipped((LivingEntity) other, other, selfNoPhysics, selfIsPassenger, selfRootVehicle)) {
											continue;
										}
										double dx = selfX - posXs[j];
										double dz = selfZ - posZs[j];
										double f = Math.max(Math.abs(dx), Math.abs(dz));
										if (f >= PUSH_DISTANCE_THRESHOLD) {
											f = Math.sqrt(f);
											if (!singleDiv) {
												dx /= f;
												dz /= f;
												double g = 1.0D / f;
												if (g > 1.0D) {
													g = 1.0D;
												}
												dx *= g;
												dz *= g;
												dx *= PUSH_STRENGTH;
												dz *= PUSH_STRENGTH;
											} else {
												final double inv = 1.0D / f;
												final double scale = (inv > 1.0D ? inv : inv * inv) * PUSH_STRENGTH;
												dx *= scale;
												dz *= scale;
											}
											if (!other.isVehicle()) {
												soa.addPendingImpulse(j, -dx, -dz);
											}
											if (selfWasPushable) {
												selfDx += dx;
												selfDz += dz;
												selfPushedCount++;
											}
										}
									} else {
										if (!isSpecialEligible(other, checkTeams, selfTeam, selfRule)) {
											continue;
										}
										pushableCount++;
										if (maxCramming > 0 && !other.isPassenger()) {
											nonPassengerCount++;
										}
										if (specialTargets == null) {
											specialTargets = new ArrayList<>(4);
											segDx = new double[4];
											segDz = new double[4];
											segCount = new int[4];
										} else if (specialTargets.size() == segDx.length) {
											final int nextCap = segDx.length << 1;
											segDx = Arrays.copyOf(segDx, nextCap);
											segDz = Arrays.copyOf(segDz, nextCap);
											segCount = Arrays.copyOf(segCount, nextCap);
										}
										final int idx = specialTargets.size();
										specialTargets.add(other);
										segDx[idx] = selfDx;
										segDz[idx] = selfDz;
										segCount[idx] = selfPushedCount;
										selfDx = 0.0D;
										selfDz = 0.0D;
										selfPushedCount = 0;
									}
								}
							} else {
								// Bitmap sparse path: skips climb-hidden and tombstoned slots in insertion order.
								final long[] words = soa.visibleBits;
								final int wordCount = (size + 63) >>> 6;
								for (int w = 0; w < wordCount; w++) {
									long word = words[w];
									while (word != 0L) {
										final int j = (w << 6) + Long.numberOfTrailingZeros(word);
										word &= word - 1L;

										if (!(minXs[j] < sMaxX && maxXs[j] > sMinX
												&& minYs[j] < sMaxY && maxYs[j] > sMinY
												&& minZs[j] < sMaxZ && maxZs[j] > sMinZ)) {
											continue;
										}
										final Entity other = entities[j];
										if (other == self) {
											continue;
										}
										if (kinds[j] == EntityPushClassifier.KIND_STANDARD_LIVING) {
											if (!isLivingEligible(other, chunkTicking, checkTeams, selfTeam, selfRule)) {
												continue;
											}
											pushableCount++;
											if (maxCramming > 0 && !other.isPassenger()) {
												nonPassengerCount++;
											}
											if (isPushSkipped((LivingEntity) other, other, selfNoPhysics, selfIsPassenger, selfRootVehicle)) {
												continue;
											}
											double dx = selfX - posXs[j];
											double dz = selfZ - posZs[j];
											double f = Math.max(Math.abs(dx), Math.abs(dz));
											if (f >= PUSH_DISTANCE_THRESHOLD) {
												f = Math.sqrt(f);
												if (!singleDiv) {
													dx /= f;
													dz /= f;
													double g = 1.0D / f;
													if (g > 1.0D) {
														g = 1.0D;
													}
													dx *= g;
													dz *= g;
													dx *= PUSH_STRENGTH;
													dz *= PUSH_STRENGTH;
												} else {
													final double inv = 1.0D / f;
													final double scale = (inv > 1.0D ? inv : inv * inv) * PUSH_STRENGTH;
													dx *= scale;
													dz *= scale;
												}
												if (!other.isVehicle()) {
													soa.addPendingImpulse(j, -dx, -dz);
												}
												if (selfWasPushable) {
													selfDx += dx;
													selfDz += dz;
													selfPushedCount++;
												}
											}
										} else {
											if (!isSpecialEligible(other, checkTeams, selfTeam, selfRule)) {
												continue;
											}
											pushableCount++;
											if (maxCramming > 0 && !other.isPassenger()) {
												nonPassengerCount++;
											}
											if (specialTargets == null) {
												specialTargets = new ArrayList<>(4);
												segDx = new double[4];
												segDz = new double[4];
												segCount = new int[4];
											} else if (specialTargets.size() == segDx.length) {
												final int nextCap = segDx.length << 1;
												segDx = Arrays.copyOf(segDx, nextCap);
												segDz = Arrays.copyOf(segDz, nextCap);
												segCount = Arrays.copyOf(segCount, nextCap);
											}
											final int idx = specialTargets.size();
											specialTargets.add(other);
											segDx[idx] = selfDx;
											segDz[idx] = selfDz;
											segCount[idx] = selfPushedCount;
											selfDx = 0.0D;
											selfDz = 0.0D;
											selfPushedCount = 0;
										}
									}
								}
							}
						}
					}
				}
			}
		}

		if (pushableCount == 0) {
			return true;
		}

		boolean crammingHurt = false;
		if (maxCramming > 0 && pushableCount > maxCramming - 1 && self.getRandom().nextInt(4) == 0 && nonPassengerCount > maxCramming - 1) {
			self.hurtServer(level, self.damageSources().cramming(), 6.0F);
			crammingHurt = true;
		}

		final boolean selfStillPushable = selfWasPushable && (!crammingHurt || (!self.isVehicle() && self.isPushable()));
		if (specialTargets != null) {
			for (int i = 0, sn = specialTargets.size(); i < sn; i++) {
				if (segCount[i] > 0 && selfStillPushable) {
					applySelfImpulse(self, segDx[i], segDz[i]);
				}
				specialTargets.get(i).push(self);
			}
		}

		if (selfPushedCount > 0 && selfStillPushable) {
			applySelfImpulse(self, selfDx, selfDz);
		}

		return true;
	}

	private static boolean isLivingEligible(
			Entity other,
			boolean chunkTicking,
			boolean checkTeams,
			PlayerTeam selfTeam,
			Team.CollisionRule selfRule
	) {
		if (other.isSpectator()) {
			return false;
		}
		final LivingEntity otherLiving = (LivingEntity) other;
		if (chunkTicking) {
			if (!otherLiving.isAlive() || otherLiving.onClimbable()) {
				return false;
			}
		} else if (!otherLiving.isPushable()) {
			return false;
		}
		return !checkTeams || isTeamPushAllowed(selfTeam, selfRule, other);
	}

	private static boolean isSpecialEligible(
			Entity other,
			boolean checkTeams,
			PlayerTeam selfTeam,
			Team.CollisionRule selfRule
	) {
		if (other.isSpectator() || !other.isPushable()) {
			return false;
		}
		return !checkTeams || isTeamPushAllowed(selfTeam, selfRule, other);
	}

	private static boolean isPushSkipped(
			LivingEntity otherLiving,
			Entity other,
			boolean selfNoPhysics,
			boolean selfIsPassenger,
			Entity selfRootVehicle
	) {
		if (otherLiving.isSleeping() || selfNoPhysics || other.noPhysics) {
			return true;
		}
		if (selfIsPassenger) {
			return other.getRootVehicle() == selfRootVehicle;
		}
		return other.isPassenger() && other.getRootVehicle() == selfRootVehicle;
	}

	private static void applySelfImpulse(LivingEntity self, double dx, double dz) {
		if (dx != 0.0D || dz != 0.0D) {
			self.push(dx, 0.0D, dz);
		} else {
			self.needsSync = true;
		}
	}

	static boolean isTeamPushAllowed(PlayerTeam selfTeam, Team.CollisionRule selfRule, Entity other) {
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
}

package com.lithiumoxide.ai;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Chunk-column and sub-chunk 64-bit bitmask-accelerated POI search helpers.
 */
public final class PoiBitmaskSearch {
	private PoiBitmaskSearch() {
	}

	public static Optional<BlockPos> find(
			PoiManager manager,
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy
	) {
		if (radius < 0) {
			return Optional.empty();
		}
		final PoiManagerBitmaskAccess access = (PoiManagerBitmaskAccess) manager;
		final PoiTypeBitmaskTable table = access.lithiumoxide$getTypeBitmaskTable();
		final PoiTypeBitmaskTable.PredMaskEntry staticEntry = table.resolveStaticMask(typePred);
		if (staticEntry != null && staticEntry.mask == 0L) {
			return Optional.empty();
		}

		final long radiusSq = (long) radius * radius;
		final int cxCenter = center.getX();
		final int cyCenter = center.getY();
		final int czCenter = center.getZ();
		final int chunkRadius = Math.floorDiv(radius, 16) + 1;
		final int centerCx = cxCenter >> 4;
		final int centerCz = czCenter >> 4;
		final int minCx = centerCx - chunkRadius;
		final int maxCx = centerCx + chunkRadius;
		final int minCz = centerCz - chunkRadius;
		final int maxCz = centerCz + chunkRadius;
		final int minSecY = access.lithiumoxide$getMinSectionY();

		long dynTestedBits = 0L;
		long dynMatchedBits = 0L;

		// Vanilla ChunkPos.rangeClosed order: z outer, x inner, sectionY ascending
		for (int cz = minCz; cz <= maxCz; cz++) {
			for (int cx = minCx; cx <= maxCx; cx++) {
				final long minChunkDistSq = minChunkDistSq(cxCenter, czCenter, cx, cz);
				if (minChunkDistSq > radiusSq) {
					continue;
				}
				final PoiColumnMask col = access.lithiumoxide$getOrLoadColumnMask(cx, cz);
				final long colMask = col.maskFor(occupancy);
				if (colMask == 0L) {
					continue;
				}

				final long queryMask;
				if (staticEntry != null) {
					queryMask = staticEntry.mask;
				} else {
					final long untested = colMask & ~dynTestedBits & ~PoiTypeBitmaskTable.OVERFLOW_BIT;
					if (untested != 0L) {
						long b = untested;
						while (b != 0L) {
							final int slot = Long.numberOfTrailingZeros(b);
							final Holder<PoiType> holder = table.holderForSlot(slot);
							if (holder != null && typePred.test(holder)) {
								dynMatchedBits |= (1L << slot);
							}
							dynTestedBits |= (1L << slot);
							b &= b - 1L;
						}
					}
					queryMask = dynMatchedBits | (colMask & PoiTypeBitmaskTable.OVERFLOW_BIT);
				}

				if ((colMask & queryMask) == 0L) {
					continue;
				}

				final PoiSection[] sections = col.sections;
				final int numSections = sections.length;
				if (col.useNonEmptyBitset) {
					long secBits = col.nonEmptyBits;
					while (secBits != 0L) {
						final int yIdx = Long.numberOfTrailingZeros(secBits);
						secBits &= secBits - 1L;
						final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
						if (secMatchMask == 0L) {
							continue;
						}
						if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > radiusSq) {
							continue;
						}
						final BlockPos found = findFirstInSection(
								sections[yIdx], table, typePred, posPred, occupancy,
								secMatchMask, cxCenter, cyCenter, czCenter, radiusSq
						);
						if (found != null) {
							return Optional.of(found);
						}
					}
				} else {
					for (int yIdx = 0; yIdx < numSections; yIdx++) {
						final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
						if (secMatchMask == 0L) {
							continue;
						}
						if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > radiusSq) {
							continue;
						}
						final BlockPos found = findFirstInSection(
								sections[yIdx], table, typePred, posPred, occupancy,
								secMatchMask, cxCenter, cyCenter, czCenter, radiusSq
						);
						if (found != null) {
							return Optional.of(found);
						}
					}
				}
			}
		}
		return Optional.empty();
	}

	public static Optional<BlockPos> findClosest(
			PoiManager manager,
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy
	) {
		final PoiRecord rec = findClosestRecord(manager, typePred, posPred, center, radius, occupancy);
		return rec != null ? Optional.of(rec.getPos()) : Optional.empty();
	}

	public static Optional<Pair<Holder<PoiType>, BlockPos>> findClosestWithType(
			PoiManager manager,
			Predicate<Holder<PoiType>> typePred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy
	) {
		final PoiRecord rec = findClosestRecord(manager, typePred, null, center, radius, occupancy);
		return rec != null ? Optional.of(Pair.of(rec.getPoiType(), rec.getPos())) : Optional.empty();
	}

	public static List<Pair<Holder<PoiType>, BlockPos>> findNClosestFirstWithType(
			PoiManager manager,
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy,
			int limit
	) {
		if (limit <= 0 || radius < 0) {
			return Collections.emptyList();
		}
		if (limit == 1) {
			final PoiRecord best = findClosestRecord(manager, typePred, posPred, center, radius, occupancy);
			return best != null
					? Collections.singletonList(Pair.of(best.getPoiType(), best.getPos()))
					: Collections.emptyList();
		}

		final PoiManagerBitmaskAccess access = (PoiManagerBitmaskAccess) manager;
		final PoiTypeBitmaskTable table = access.lithiumoxide$getTypeBitmaskTable();
		final PoiTypeBitmaskTable.PredMaskEntry staticEntry = table.resolveStaticMask(typePred);
		if (staticEntry != null && staticEntry.mask == 0L) {
			return Collections.emptyList();
		}

		final long radiusSq = (long) radius * radius;
		final int cxCenter = center.getX();
		final int cyCenter = center.getY();
		final int czCenter = center.getZ();
		final int centerCx = cxCenter >> 4;
		final int centerCz = czCenter >> 4;
		final int minCx = (cxCenter - radius) >> 4;
		final int maxCx = (cxCenter + radius) >> 4;
		final int minCz = (czCenter - radius) >> 4;
		final int maxCz = (czCenter + radius) >> 4;
		final int ringMax = Math.max(
				Math.max(centerCx - minCx, maxCx - centerCx),
				Math.max(centerCz - minCz, maxCz - centerCz)
		);
		final int minSecY = access.lithiumoxide$getMinSectionY();

		long dynTestedBits = 0L;
		long dynMatchedBits = 0L;
		ArrayList<PoiRecord> candidates = null;
		long cutoffDistSq = radiusSq;

		for (int ring = 0; ring <= ringMax; ring++) {
			if (candidates != null && candidates.size() >= limit) {
				final long nextRingDistSq = nextRingMinDistSq(cxCenter, czCenter, ring - 1);
				if (nextRingDistSq > cutoffDistSq) {
					break;
				}
			}

			final int rMinCz = Math.max(minCz, centerCz - ring);
			final int rMaxCz = Math.min(maxCz, centerCz + ring);
			final int rMinCx = Math.max(minCx, centerCx - ring);
			final int rMaxCx = Math.min(maxCx, centerCx + ring);

			for (int cz = rMinCz; cz <= rMaxCz; cz++) {
				final boolean zOnEdge = (cz == centerCz - ring) || (cz == centerCz + ring);
				for (int cx = rMinCx; cx <= rMaxCx; cx++) {
					if (ring > 0 && !zOnEdge && cx != centerCx - ring && cx != centerCx + ring) {
						continue;
					}
					final long minChunkDistSq = minChunkDistSq(cxCenter, czCenter, cx, cz);
					if (minChunkDistSq > cutoffDistSq) {
						continue;
					}
					final PoiColumnMask col = access.lithiumoxide$getOrLoadColumnMask(cx, cz);
					final long colMask = col.maskFor(occupancy);
					if (colMask == 0L) {
						continue;
					}

					final long queryMask;
					if (staticEntry != null) {
						queryMask = staticEntry.mask;
					} else {
						final long untested = colMask & ~dynTestedBits & ~PoiTypeBitmaskTable.OVERFLOW_BIT;
						if (untested != 0L) {
							long b = untested;
							while (b != 0L) {
								final int slot = Long.numberOfTrailingZeros(b);
								final Holder<PoiType> holder = table.holderForSlot(slot);
								if (holder != null && typePred.test(holder)) {
									dynMatchedBits |= (1L << slot);
								}
								dynTestedBits |= (1L << slot);
								b &= b - 1L;
							}
						}
						queryMask = dynMatchedBits | (colMask & PoiTypeBitmaskTable.OVERFLOW_BIT);
					}

					if ((colMask & queryMask) == 0L) {
						continue;
					}

					final PoiSection[] sections = col.sections;
					final int numSections = sections.length;
					if (col.useNonEmptyBitset) {
						long secBits = col.nonEmptyBits;
						while (secBits != 0L) {
							final int yIdx = Long.numberOfTrailingZeros(secBits);
							secBits &= secBits - 1L;
							final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
							if (secMatchMask == 0L) {
								continue;
							}
							if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > cutoffDistSq) {
								continue;
							}
							candidates = collectMatchingInSection(
									sections[yIdx], table, typePred, posPred, occupancy,
									secMatchMask, cxCenter, cyCenter, czCenter, cutoffDistSq, candidates
							);
						}
					} else {
						for (int yIdx = 0; yIdx < numSections; yIdx++) {
							final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
							if (secMatchMask == 0L) {
								continue;
							}
							if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > cutoffDistSq) {
								continue;
							}
							candidates = collectMatchingInSection(
									sections[yIdx], table, typePred, posPred, occupancy,
									secMatchMask, cxCenter, cyCenter, czCenter, cutoffDistSq, candidates
							);
						}
					}
				}
			}

			if (limit < Integer.MAX_VALUE && candidates != null && candidates.size() >= limit && ring < ringMax) {
				cutoffDistSq = Math.min(radiusSq, kthSmallestDistSq(candidates, limit, cxCenter, cyCenter, czCenter));
			}
		}

		if (candidates == null || candidates.isEmpty()) {
			return Collections.emptyList();
		}

		sortRecordsL2ThenInSquare(candidates, cxCenter, cyCenter, czCenter);
		final int outCount = Math.min(limit, candidates.size());
		final ArrayList<Pair<Holder<PoiType>, BlockPos>> out = new ArrayList<>(outCount);
		for (int i = 0; i < outCount; i++) {
			final PoiRecord r = candidates.get(i);
			out.add(Pair.of(r.getPoiType(), r.getPos()));
		}
		return out;
	}

	public static long getCountInRange(
			PoiManager manager,
			Predicate<Holder<PoiType>> typePred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy
	) {
		if (radius < 0) {
			return 0L;
		}
		final PoiManagerBitmaskAccess access = (PoiManagerBitmaskAccess) manager;
		final PoiTypeBitmaskTable table = access.lithiumoxide$getTypeBitmaskTable();
		final PoiTypeBitmaskTable.PredMaskEntry staticEntry = table.resolveStaticMask(typePred);
		if (staticEntry != null && staticEntry.mask == 0L) {
			return 0L;
		}

		final long radiusSq = (long) radius * radius;
		final int cxCenter = center.getX();
		final int cyCenter = center.getY();
		final int czCenter = center.getZ();
		final int minCx = (cxCenter - radius) >> 4;
		final int maxCx = (cxCenter + radius) >> 4;
		final int minCz = (czCenter - radius) >> 4;
		final int maxCz = (czCenter + radius) >> 4;
		final int minSecY = access.lithiumoxide$getMinSectionY();

		long dynTestedBits = 0L;
		long dynMatchedBits = 0L;
		long total = 0L;

		for (int cz = minCz; cz <= maxCz; cz++) {
			for (int cx = minCx; cx <= maxCx; cx++) {
				final long minChunkDistSq = minChunkDistSq(cxCenter, czCenter, cx, cz);
				if (minChunkDistSq > radiusSq) {
					continue;
				}
				final PoiColumnMask col = access.lithiumoxide$getOrLoadColumnMask(cx, cz);
				final long colMask = col.maskFor(occupancy);
				if (colMask == 0L) {
					continue;
				}

				final long queryMask;
				if (staticEntry != null) {
					queryMask = staticEntry.mask;
				} else {
					final long untested = colMask & ~dynTestedBits & ~PoiTypeBitmaskTable.OVERFLOW_BIT;
					if (untested != 0L) {
						long b = untested;
						while (b != 0L) {
							final int slot = Long.numberOfTrailingZeros(b);
							final Holder<PoiType> holder = table.holderForSlot(slot);
							if (holder != null && typePred.test(holder)) {
								dynMatchedBits |= (1L << slot);
							}
							dynTestedBits |= (1L << slot);
							b &= b - 1L;
						}
					}
					queryMask = dynMatchedBits | (colMask & PoiTypeBitmaskTable.OVERFLOW_BIT);
				}

				if ((colMask & queryMask) == 0L) {
					continue;
				}

				final PoiSection[] sections = col.sections;
				final int numSections = sections.length;
				if (col.useNonEmptyBitset) {
					long secBits = col.nonEmptyBits;
					while (secBits != 0L) {
						final int yIdx = Long.numberOfTrailingZeros(secBits);
						secBits &= secBits - 1L;
						final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
						if (secMatchMask == 0L) {
							continue;
						}
						if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > radiusSq) {
							continue;
						}
						total += countMatchingInSection(
								sections[yIdx], table, typePred, occupancy,
								secMatchMask, cxCenter, cyCenter, czCenter, radiusSq
						);
					}
				} else {
					for (int yIdx = 0; yIdx < numSections; yIdx++) {
						final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
						if (secMatchMask == 0L) {
							continue;
						}
						if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > radiusSq) {
							continue;
						}
						total += countMatchingInSection(
								sections[yIdx], table, typePred, occupancy,
								secMatchMask, cxCenter, cyCenter, czCenter, radiusSq
						);
					}
				}
			}
		}
		return total;
	}

	public static Optional<BlockPos> getRandom(
			PoiManager manager,
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			PoiManager.Occupancy occupancy,
			BlockPos center,
			int radius,
			RandomSource random
	) {
		if (radius < 0) {
			return Optional.empty();
		}
		final PoiManagerBitmaskAccess access = (PoiManagerBitmaskAccess) manager;
		final PoiTypeBitmaskTable table = access.lithiumoxide$getTypeBitmaskTable();
		final PoiTypeBitmaskTable.PredMaskEntry staticEntry = table.resolveStaticMask(typePred);
		if (staticEntry != null && staticEntry.mask == 0L) {
			return Optional.empty();
		}

		final long radiusSq = (long) radius * radius;
		final int cxCenter = center.getX();
		final int cyCenter = center.getY();
		final int czCenter = center.getZ();
		final int minCx = (cxCenter - radius) >> 4;
		final int maxCx = (cxCenter + radius) >> 4;
		final int minCz = (czCenter - radius) >> 4;
		final int maxCz = (czCenter + radius) >> 4;
		final int minSecY = access.lithiumoxide$getMinSectionY();

		long dynTestedBits = 0L;
		long dynMatchedBits = 0L;
		ArrayList<PoiRecord> list = null;

		for (int cz = minCz; cz <= maxCz; cz++) {
			for (int cx = minCx; cx <= maxCx; cx++) {
				final long minChunkDistSq = minChunkDistSq(cxCenter, czCenter, cx, cz);
				if (minChunkDistSq > radiusSq) {
					continue;
				}
				final PoiColumnMask col = access.lithiumoxide$getOrLoadColumnMask(cx, cz);
				final long colMask = col.maskFor(occupancy);
				if (colMask == 0L) {
					continue;
				}

				final long queryMask;
				if (staticEntry != null) {
					queryMask = staticEntry.mask;
				} else {
					final long untested = colMask & ~dynTestedBits & ~PoiTypeBitmaskTable.OVERFLOW_BIT;
					if (untested != 0L) {
						long b = untested;
						while (b != 0L) {
							final int slot = Long.numberOfTrailingZeros(b);
							final Holder<PoiType> holder = table.holderForSlot(slot);
							if (holder != null && typePred.test(holder)) {
								dynMatchedBits |= (1L << slot);
							}
							dynTestedBits |= (1L << slot);
							b &= b - 1L;
						}
					}
					queryMask = dynMatchedBits | (colMask & PoiTypeBitmaskTable.OVERFLOW_BIT);
				}

				if ((colMask & queryMask) == 0L) {
					continue;
				}

				final PoiSection[] sections = col.sections;
				final int numSections = sections.length;
				if (col.useNonEmptyBitset) {
					long secBits = col.nonEmptyBits;
					while (secBits != 0L) {
						final int yIdx = Long.numberOfTrailingZeros(secBits);
						secBits &= secBits - 1L;
						final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
						if (secMatchMask == 0L) {
							continue;
						}
						if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > radiusSq) {
							continue;
						}
						list = collectMatchingInSection(
								sections[yIdx], table, typePred, null, occupancy,
								secMatchMask, cxCenter, cyCenter, czCenter, radiusSq, list
						);
					}
				} else {
					for (int yIdx = 0; yIdx < numSections; yIdx++) {
						final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
						if (secMatchMask == 0L) {
							continue;
						}
						if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > radiusSq) {
							continue;
						}
						list = collectMatchingInSection(
								sections[yIdx], table, typePred, null, occupancy,
								secMatchMask, cxCenter, cyCenter, czCenter, radiusSq, list
						);
					}
				}
			}
		}

		if (list == null || list.isEmpty()) {
			return Optional.empty();
		}
		for (int i = list.size() - 1; i >= 0; i--) {
			final int pick = random.nextInt(i + 1);
			final PoiRecord swapped = list.set(pick, list.get(i));
			list.set(i, swapped);
			final BlockPos pos = swapped.getPos();
			if (posPred.test(pos)) {
				return Optional.of(pos);
			}
		}
		return Optional.empty();
	}

	/**
	 * Single-section direct claim used by {@code AcquirePoiBitmaskMixin}: matches vanilla's
	 * {@code getType(target).ifPresent(_ -> take(poiType, (t, p) -> p.equals(target), target, 1))}.
	 */
	public static boolean takeAtIfPresent(PoiManager manager, Predicate<Holder<PoiType>> poiType, BlockPos target) {
		final PoiRecord record = ((PoiManagerBitmaskAccess) manager).lithiumoxide$getPoiRecord(target);
		if (record == null) {
			return false;
		}
		if (record.hasSpace() && poiType.test(record.getPoiType())) {
			((PoiRecordBitmaskAccess) record).lithiumoxide$acquireTicketDirect();
		}
		return true;
	}

	/**
	 * Direct single-closest POI search (zero list allocation).
	 */
	private static PoiRecord findClosestRecord(
			PoiManager manager,
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			BlockPos center,
			int radius,
			PoiManager.Occupancy occupancy
	) {
		if (radius < 0) {
			return null;
		}
		final PoiManagerBitmaskAccess access = (PoiManagerBitmaskAccess) manager;
		final PoiTypeBitmaskTable table = access.lithiumoxide$getTypeBitmaskTable();
		final PoiTypeBitmaskTable.PredMaskEntry staticEntry = table.resolveStaticMask(typePred);
		if (staticEntry != null && staticEntry.mask == 0L) {
			return null;
		}

		final long radiusSq = (long) radius * radius;
		final int cxCenter = center.getX();
		final int cyCenter = center.getY();
		final int czCenter = center.getZ();
		final int centerCx = cxCenter >> 4;
		final int centerCz = czCenter >> 4;
		final int minCx = (cxCenter - radius) >> 4;
		final int maxCx = (cxCenter + radius) >> 4;
		final int minCz = (czCenter - radius) >> 4;
		final int maxCz = (czCenter + radius) >> 4;
		final int ringMax = Math.max(
				Math.max(centerCx - minCx, maxCx - centerCx),
				Math.max(centerCz - minCz, maxCz - centerCz)
		);
		final int minSecY = access.lithiumoxide$getMinSectionY();

		long dynTestedBits = 0L;
		long dynMatchedBits = 0L;
		PoiRecord bestRecord = null;
		long bestDistSq = radiusSq;

		for (int ring = 0; ring <= ringMax; ring++) {
			if (bestRecord != null) {
				final long nextRingDistSq = nextRingMinDistSq(cxCenter, czCenter, ring - 1);
				if (nextRingDistSq > bestDistSq) {
					break;
				}
			}

			final int rMinCz = Math.max(minCz, centerCz - ring);
			final int rMaxCz = Math.min(maxCz, centerCz + ring);
			final int rMinCx = Math.max(minCx, centerCx - ring);
			final int rMaxCx = Math.min(maxCx, centerCx + ring);

			for (int cz = rMinCz; cz <= rMaxCz; cz++) {
				final boolean zOnEdge = (cz == centerCz - ring) || (cz == centerCz + ring);
				for (int cx = rMinCx; cx <= rMaxCx; cx++) {
					if (ring > 0 && !zOnEdge && cx != centerCx - ring && cx != centerCx + ring) {
						continue;
					}
					final long minChunkDistSq = minChunkDistSq(cxCenter, czCenter, cx, cz);
					if (minChunkDistSq > bestDistSq) {
						continue;
					}
					final PoiColumnMask col = access.lithiumoxide$getOrLoadColumnMask(cx, cz);
					final long colMask = col.maskFor(occupancy);
					if (colMask == 0L) {
						continue;
					}

					final long queryMask;
					if (staticEntry != null) {
						queryMask = staticEntry.mask;
					} else {
						final long untested = colMask & ~dynTestedBits & ~PoiTypeBitmaskTable.OVERFLOW_BIT;
						if (untested != 0L) {
							long b = untested;
							while (b != 0L) {
								final int slot = Long.numberOfTrailingZeros(b);
								final Holder<PoiType> holder = table.holderForSlot(slot);
								if (holder != null && typePred.test(holder)) {
									dynMatchedBits |= (1L << slot);
								}
								dynTestedBits |= (1L << slot);
								b &= b - 1L;
							}
						}
						queryMask = dynMatchedBits | (colMask & PoiTypeBitmaskTable.OVERFLOW_BIT);
					}

					if ((colMask & queryMask) == 0L) {
						continue;
					}

					final PoiSection[] sections = col.sections;
					final int numSections = sections.length;
					if (col.useNonEmptyBitset) {
						long secBits = col.nonEmptyBits;
						while (secBits != 0L) {
							final int yIdx = Long.numberOfTrailingZeros(secBits);
							secBits &= secBits - 1L;
							final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
							if (secMatchMask == 0L) {
								continue;
							}
							if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > bestDistSq) {
								continue;
							}
							final PoiRecord candidate = findClosestInSection(
									sections[yIdx], table, typePred, posPred, occupancy,
									secMatchMask, cxCenter, cyCenter, czCenter, bestRecord, bestDistSq
							);
							if (candidate != null && candidate != bestRecord) {
								bestRecord = candidate;
								bestDistSq = distSq(cxCenter, cyCenter, czCenter, candidate.getPos());
							}
						}
					} else {
						for (int yIdx = 0; yIdx < numSections; yIdx++) {
							final long secMatchMask = col.secMaskFor(occupancy, yIdx) & queryMask;
							if (secMatchMask == 0L) {
								continue;
							}
							if (minSectionDistSq(minChunkDistSq, cyCenter, minSecY + yIdx) > bestDistSq) {
								continue;
							}
							final PoiRecord candidate = findClosestInSection(
									sections[yIdx], table, typePred, posPred, occupancy,
									secMatchMask, cxCenter, cyCenter, czCenter, bestRecord, bestDistSq
							);
							if (candidate != null && candidate != bestRecord) {
								bestRecord = candidate;
								bestDistSq = distSq(cxCenter, cyCenter, czCenter, candidate.getPos());
							}
						}
					}
				}
			}
		}
		return bestRecord;
	}

	private static BlockPos findFirstInSection(
			PoiSection section,
			PoiTypeBitmaskTable table,
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			PoiManager.Occupancy occupancy,
			long secMatchMask,
			int cxCenter,
			int cyCenter,
			int czCenter,
			long radiusSq
	) {
		final PoiSectionBitmaskAccess sec = (PoiSectionBitmaskAccess) section;
		if (table.isExactSingleBit(secMatchMask)) {
			final Holder<PoiType> single = table.holderForSlot(Long.numberOfTrailingZeros(secMatchMask));
			final Set<PoiRecord> set = single != null ? sec.lithiumoxide$getRecordsByType(single) : null;
			if (set == null || set.isEmpty()) {
				return null;
			}
			for (PoiRecord r : set) {
				if (matchesOccupancy(r, occupancy)) {
					final BlockPos pos = r.getPos();
					if (distSq(cxCenter, cyCenter, czCenter, pos) <= radiusSq
							&& (posPred == null || posPred.test(pos))) {
						return pos;
					}
				}
			}
			return null;
		}
		for (Map.Entry<Holder<PoiType>, Set<PoiRecord>> e : sec.lithiumoxide$getByTypeMap().entrySet()) {
			final int slot = table.slotOf(e.getKey());
			if ((secMatchMask & (1L << slot)) == 0L) {
				continue;
			}
			if (slot == PoiTypeBitmaskTable.OVERFLOW_BIT_INDEX && !typePred.test(e.getKey())) {
				continue;
			}
			for (PoiRecord r : e.getValue()) {
				if (matchesOccupancy(r, occupancy)) {
					final BlockPos pos = r.getPos();
					if (distSq(cxCenter, cyCenter, czCenter, pos) <= radiusSq
							&& (posPred == null || posPred.test(pos))) {
						return pos;
					}
				}
			}
		}
		return null;
	}

	private static PoiRecord findClosestInSection(
			PoiSection section,
			PoiTypeBitmaskTable table,
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			PoiManager.Occupancy occupancy,
			long secMatchMask,
			int cxCenter,
			int cyCenter,
			int czCenter,
			PoiRecord bestRecord,
			long bestDistSq
	) {
		final PoiSectionBitmaskAccess sec = (PoiSectionBitmaskAccess) section;
		if (table.isExactSingleBit(secMatchMask)) {
			final Holder<PoiType> single = table.holderForSlot(Long.numberOfTrailingZeros(secMatchMask));
			final Set<PoiRecord> set = single != null ? sec.lithiumoxide$getRecordsByType(single) : null;
			if (set == null || set.isEmpty()) {
				return bestRecord;
			}
			for (PoiRecord r : set) {
				if (!matchesOccupancy(r, occupancy)) {
					continue;
				}
				final BlockPos pos = r.getPos();
				final long dSq = distSq(cxCenter, cyCenter, czCenter, pos);
				if (dSq > bestDistSq) {
					continue;
				}
				if (posPred != null && !posPred.test(pos)) {
					continue;
				}
				if (bestRecord == null || dSq < bestDistSq
						|| (dSq == bestDistSq && compareSectionOrder(pos, bestRecord.getPos()) < 0)) {
					bestRecord = r;
					bestDistSq = dSq;
				}
			}
			return bestRecord;
		}
		for (Map.Entry<Holder<PoiType>, Set<PoiRecord>> e : sec.lithiumoxide$getByTypeMap().entrySet()) {
			final int slot = table.slotOf(e.getKey());
			if ((secMatchMask & (1L << slot)) == 0L) {
				continue;
			}
			if (slot == PoiTypeBitmaskTable.OVERFLOW_BIT_INDEX && !typePred.test(e.getKey())) {
				continue;
			}
			for (PoiRecord r : e.getValue()) {
				if (!matchesOccupancy(r, occupancy)) {
					continue;
				}
				final BlockPos pos = r.getPos();
				final long dSq = distSq(cxCenter, cyCenter, czCenter, pos);
				if (dSq > bestDistSq) {
					continue;
				}
				if (posPred != null && !posPred.test(pos)) {
					continue;
				}
				if (bestRecord == null || dSq < bestDistSq
						|| (dSq == bestDistSq && compareSectionOrder(pos, bestRecord.getPos()) < 0)) {
					bestRecord = r;
					bestDistSq = dSq;
				}
			}
		}
		return bestRecord;
	}

	private static ArrayList<PoiRecord> collectMatchingInSection(
			PoiSection section,
			PoiTypeBitmaskTable table,
			Predicate<Holder<PoiType>> typePred,
			Predicate<BlockPos> posPred,
			PoiManager.Occupancy occupancy,
			long secMatchMask,
			int cxCenter,
			int cyCenter,
			int czCenter,
			long maxDistSq,
			ArrayList<PoiRecord> out
	) {
		final PoiSectionBitmaskAccess sec = (PoiSectionBitmaskAccess) section;
		if (table.isExactSingleBit(secMatchMask)) {
			final Holder<PoiType> single = table.holderForSlot(Long.numberOfTrailingZeros(secMatchMask));
			final Set<PoiRecord> set = single != null ? sec.lithiumoxide$getRecordsByType(single) : null;
			if (set == null || set.isEmpty()) {
				return out;
			}
			for (PoiRecord r : set) {
				if (!matchesOccupancy(r, occupancy)) {
					continue;
				}
				final BlockPos pos = r.getPos();
				if (distSq(cxCenter, cyCenter, czCenter, pos) > maxDistSq) {
					continue;
				}
				if (posPred != null && !posPred.test(pos)) {
					continue;
				}
				if (out == null) {
					out = new ArrayList<>(8);
				}
				out.add(r);
			}
			return out;
		}
		for (Map.Entry<Holder<PoiType>, Set<PoiRecord>> e : sec.lithiumoxide$getByTypeMap().entrySet()) {
			final int slot = table.slotOf(e.getKey());
			if ((secMatchMask & (1L << slot)) == 0L) {
				continue;
			}
			if (slot == PoiTypeBitmaskTable.OVERFLOW_BIT_INDEX && !typePred.test(e.getKey())) {
				continue;
			}
			for (PoiRecord r : e.getValue()) {
				if (!matchesOccupancy(r, occupancy)) {
					continue;
				}
				final BlockPos pos = r.getPos();
				if (distSq(cxCenter, cyCenter, czCenter, pos) > maxDistSq) {
					continue;
				}
				if (posPred != null && !posPred.test(pos)) {
					continue;
				}
				if (out == null) {
					out = new ArrayList<>(8);
				}
				out.add(r);
			}
		}
		return out;
	}

	private static long countMatchingInSection(
			PoiSection section,
			PoiTypeBitmaskTable table,
			Predicate<Holder<PoiType>> typePred,
			PoiManager.Occupancy occupancy,
			long secMatchMask,
			int cxCenter,
			int cyCenter,
			int czCenter,
			long radiusSq
	) {
		final PoiSectionBitmaskAccess sec = (PoiSectionBitmaskAccess) section;
		long count = 0L;
		if (table.isExactSingleBit(secMatchMask)) {
			final Holder<PoiType> single = table.holderForSlot(Long.numberOfTrailingZeros(secMatchMask));
			final Set<PoiRecord> set = single != null ? sec.lithiumoxide$getRecordsByType(single) : null;
			if (set == null || set.isEmpty()) {
				return 0L;
			}
			for (PoiRecord r : set) {
				if (matchesOccupancy(r, occupancy) && distSq(cxCenter, cyCenter, czCenter, r.getPos()) <= radiusSq) {
					count++;
				}
			}
			return count;
		}
		for (Map.Entry<Holder<PoiType>, Set<PoiRecord>> e : sec.lithiumoxide$getByTypeMap().entrySet()) {
			final int slot = table.slotOf(e.getKey());
			if ((secMatchMask & (1L << slot)) == 0L) {
				continue;
			}
			if (slot == PoiTypeBitmaskTable.OVERFLOW_BIT_INDEX && !typePred.test(e.getKey())) {
				continue;
			}
			for (PoiRecord r : e.getValue()) {
				if (matchesOccupancy(r, occupancy) && distSq(cxCenter, cyCenter, czCenter, r.getPos()) <= radiusSq) {
					count++;
				}
			}
		}
		return count;
	}

	private static boolean matchesOccupancy(PoiRecord r, PoiManager.Occupancy occupancy) {
		return switch (occupancy) {
			case HAS_SPACE -> r.hasSpace();
			case IS_OCCUPIED -> r.isOccupied();
			case ANY -> true;
		};
	}

	private static long kthSmallestDistSq(ArrayList<PoiRecord> list, int k, int cx, int cy, int cz) {
		sortRecordsL2ThenInSquare(list, cx, cy, cz);
		return distSq(cx, cy, cz, list.get(k - 1).getPos());
	}

	private static void sortRecordsL2ThenInSquare(ArrayList<PoiRecord> list, int cx, int cy, int cz) {
		if (list.size() <= 1) {
			return;
		}
		list.sort((a, b) -> {
			final BlockPos pa = a.getPos();
			final BlockPos pb = b.getPos();
			final int cmp = Long.compare(distSq(cx, cy, cz, pa), distSq(cx, cy, cz, pb));
			return cmp != 0 ? cmp : compareSectionOrder(pa, pb);
		});
	}

	private static int compareSectionOrder(BlockPos a, BlockPos b) {
		int cmp = Integer.compare(a.getZ() >> 4, b.getZ() >> 4);
		if (cmp != 0) {
			return cmp;
		}
		cmp = Integer.compare(a.getX() >> 4, b.getX() >> 4);
		if (cmp != 0) {
			return cmp;
		}
		return Integer.compare(a.getY() >> 4, b.getY() >> 4);
	}

	private static long distSq(int cx, int cy, int cz, BlockPos pos) {
		final long dx = pos.getX() - cx;
		final long dy = pos.getY() - cy;
		final long dz = pos.getZ() - cz;
		return dx * dx + dy * dy + dz * dz;
	}

	private static long minChunkDistSq(int centerX, int centerZ, int cx, int cz) {
		final int minX = cx << 4;
		final int maxX = minX + 15;
		final long dx = centerX < minX ? minX - centerX : (centerX > maxX ? centerX - maxX : 0);
		final int minZ = cz << 4;
		final int maxZ = minZ + 15;
		final long dz = centerZ < minZ ? minZ - centerZ : (centerZ > maxZ ? centerZ - maxZ : 0);
		return dx * dx + dz * dz;
	}

	private static long minSectionDistSq(long minChunkDistSq, int centerY, int sectionY) {
		final int minY = sectionY << 4;
		final int maxY = minY + 15;
		final long dy = centerY < minY ? minY - centerY : (centerY > maxY ? centerY - maxY : 0);
		return minChunkDistSq + dy * dy;
	}

	private static long nextRingMinDistSq(int centerX, int centerZ, int completedRing) {
		final int localX = centerX & 15;
		final int localZ = centerZ & 15;
		final int dxPos = ((completedRing + 1) << 4) - localX;
		final int dxNeg = (completedRing << 4) + localX + 1;
		final int dzPos = ((completedRing + 1) << 4) - localZ;
		final int dzNeg = (completedRing << 4) + localZ + 1;
		final long minD = Math.min(Math.min(dxPos, dxNeg), Math.min(dzPos, dzNeg));
		return minD * minD;
	}
}

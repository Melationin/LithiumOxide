package com.lithiumoxide.ai;

import com.mojang.datafixers.util.Pair;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Single-use POI query. Stream and terminal searches share type pruning.
 */
public final class PoiBitmaskSearch {
	// One query owns its dynamic predicate results. Only known stable filters are cached across calls.
	private final PoiManagerBitmaskAccess storage;
	private final PoiTypeBitmaskTable table;
	private final Predicate<Holder<PoiType>> type;
	private final PoiManager.Occupancy occupancy;
	private long tested;
	private long matched;

	public PoiBitmaskSearch(PoiManager manager, Predicate<Holder<PoiType>> type, PoiManager.Occupancy occupancy) {
		this.storage = (PoiManagerBitmaskAccess) manager;
		this.table = storage.lithiumoxide$getTypeBitmaskTable();
		this.type = type;
		this.occupancy = occupancy;
		Long cached = table.resolveStaticMask(type);
		// The overflow bit only says "maybe". Always check the real holder in that bucket.
		tested = cached == null ? PoiTypeBitmaskTable.OVERFLOW_BIT : -1L;
		matched = cached == null ? PoiTypeBitmaskTable.OVERFLOW_BIT : cached;
	}

	private long matchingTypes(PoiColumnMask column) {
		long available = column.types;
		for (long bits = available & ~tested; bits != 0; bits &= bits - 1) {
			int slot = Long.numberOfTrailingZeros(bits);
			if (type.test(table.holderForSlot(slot))) matched |= 1L << slot;
		}
		tested |= available;
		return available & matched;
	}

	// Keep loading lazy, including direct getInChunk calls. getInSquare ignores Y.
	public Stream<PoiRecord> inChunk(ChunkPos chunk) {
		return Stream.of(chunk).flatMap(this::streamColumn);
	}

	public Stream<PoiRecord> inSquare(BlockPos center, int radius) {
		if (radius < 0 || matched == 0) return Stream.empty();
		int x = center.getX(), z = center.getZ();
		ChunkPos min = new ChunkPos((x - radius) >> 4, (z - radius) >> 4);
		ChunkPos max = new ChunkPos((x + radius) >> 4, (z + radius) >> 4);
		return ChunkPos.rangeClosed(min, max).flatMap(this::streamColumn).filter(record -> {
			BlockPos pos = record.getPos();
			return Math.abs(pos.getX() - x) <= radius && Math.abs(pos.getZ() - z) <= radius;
		});
	}

	private Stream<PoiRecord> streamColumn(ChunkPos chunk) {
		PoiColumnMask col = storage.lithiumoxide$getOrLoadColumnMask(chunk.x(), chunk.z());
		long mask = matchingTypes(col);
		if (mask == 0) return Stream.empty();

		return IntStream.iterate(col.nextSection(0), i -> i < col.sections.length, i -> col.nextSection(i + 1))
				.filter(i -> (col.masks[i] & mask) != 0)
				.mapToObj(i -> col.sections[i])
				.flatMap(section -> section.getRecords(holder -> matches(holder, mask), occupancy));
	}

	private boolean matches(Holder<PoiType> holder, long mask) {
		long bit = table.bitMaskFor(holder);
		return (mask & bit) != 0 && (bit != PoiTypeBitmaskTable.OVERFLOW_BIT || type.test(holder));
	}

	/** Terminal operations share the same masks and avoid building streams per section. */
	private interface RecordSink {
		boolean accept(PoiRecord record, long distance);
	}

	private void scan(BlockPos center, int radius, RecordSink sink) {
		if (radius < 0 || matched == 0) return;
		int x = center.getX(), z = center.getZ();
		long radiusSq = (long) radius * radius;
		for (int cz = (z - radius) >> 4; cz <= (z + radius) >> 4; cz++) {
			for (int cx = (x - radius) >> 4; cx <= (x + radius) >> 4; cx++) {
				if (scanColumn(cx, cz, center, radiusSq, sink)) return;
			}
		}
	}

	private boolean scanColumn(int cx, int cz, BlockPos center, long cutoff, RecordSink sink) {
		long horizontal = minChunkDistSq(center.getX(), center.getZ(), cx, cz);
		if (horizontal > cutoff) return false;
		PoiColumnMask col = storage.lithiumoxide$getOrLoadColumnMask(cx, cz);
		long mask = matchingTypes(col);
		if (mask == 0) return false;

		int minY = storage.lithiumoxide$getMinSectionY();
		for (int i = col.nextSection(0); i < col.sections.length; i = col.nextSection(i + 1)) {
			long sectionMask = col.masks[i] & mask;
			if (sectionMask == 0 || minSectionDistSq(horizontal, center.getY(), minY + i) > cutoff) continue;

			var byType = ((PoiSectionBitmaskAccess) col.sections[i]).lithiumoxide$getByTypeMap();
			if (sectionMask > 0 && Long.bitCount(sectionMask) == 1) {
				var holder = table.holderForSlot(Long.numberOfTrailingZeros(sectionMask));
				if (visitRecords(byType.get(holder), center, cutoff, sink)) return true;
			} else {
				for (var entry : byType.entrySet()) {
					if (matches(entry.getKey(), sectionMask)
							&& visitRecords(entry.getValue(), center, cutoff, sink)) return true;
				}
			}
		}
		return false;
	}

	private boolean visitRecords(Set<PoiRecord> records, BlockPos center, long cutoff, RecordSink sink) {
		if (records == null) return false;
		for (PoiRecord record : records) {
			if (!matchesOccupancy(record, occupancy)) continue;
			long distance = distSq(center.getX(), center.getY(), center.getZ(), record.getPos());
			if (distance <= cutoff && sink.accept(record, distance)) return true;
		}
		return false;
	}

	public Optional<BlockPos> find(Predicate<BlockPos> filter, BlockPos center, int radius) {
		BlockPos[] result = new BlockPos[1];
		scan(center, radius, (record, distance) -> {
			if (!filter.test(record.getPos())) return false;
			result[0] = record.getPos();
			return true;
		});
		return Optional.ofNullable(result[0]);
	}

	public long count(BlockPos center, int radius) {
		long[] total = {0};
		scan(center, radius, (record, distance) -> {
			total[0]++;
			return false;
		});
		return total[0];
	}

	public Optional<BlockPos> random(Predicate<BlockPos> filter, BlockPos center, int radius, RandomSource random) {
		ArrayList<PoiRecord> list = new ArrayList<>();
		scan(center, radius, (record, distance) -> {
			list.add(record);
			return false;
		});
		for (int i = list.size() - 1; i >= 0; i--) {
			int pick = random.nextInt(i + 1);
			PoiRecord swapped = list.set(pick, list.get(i));
			list.set(i, swapped);
			if (filter.test(swapped.getPos())) return Optional.of(swapped.getPos());
		}
		return Optional.empty();
	}

	// Both nearest queries visit the same rings. Only their cutoff and result storage differ.
	private abstract static class Nearest implements RecordSink {
		long cutoff;

		void finishRing() {}
	}

	private void scanRings(BlockPos center, int radius, Nearest result) {
		if (radius < 0 || matched == 0) return;
		int x = center.getX(), z = center.getZ();
		int originX = x >> 4, originZ = z >> 4;
		int minX = (x - radius) >> 4, maxX = (x + radius) >> 4;
		int minZ = (z - radius) >> 4, maxZ = (z + radius) >> 4;
		int lastRing = Math.max(Math.max(originX - minX, maxX - originX), Math.max(originZ - minZ, maxZ - originZ));
		result.cutoff = (long) radius * radius;
		for (int ring = 0; ring <= lastRing; ring++) {
			for (int cz = Math.max(minZ, originZ - ring); cz <= Math.min(maxZ, originZ + ring); cz++) {
				for (int cx = Math.max(minX, originX - ring); cx <= Math.min(maxX, originX + ring); cx++) {
					if (Math.abs(cz - originZ) != ring && Math.abs(cx - originX) != ring) continue;
					scanColumn(cx, cz, center, result.cutoff, result);
				}
			}
			if (ring == lastRing) break;
			result.finishRing();
			if (nextRingMinDistSq(x, z, ring) > result.cutoff) break;
		}
	}

	public Optional<PoiRecord> closest(Predicate<BlockPos> filter, BlockPos center, int radius) {
		var result = new Nearest() {
			PoiRecord best;

			@Override
			public boolean accept(PoiRecord record, long distance) {
				BlockPos pos = record.getPos();
				if (distance > cutoff || (filter != null && !filter.test(pos))) return false;
				if (best == null || distance < cutoff || compareSectionOrder(pos, best.getPos()) < 0) {
					best = record;
					cutoff = distance;
				}
				return false;
			}
		};
		scanRings(center, radius, result);
		return Optional.ofNullable(result.best);
	}

	public List<Pair<Holder<PoiType>, BlockPos>> closestFirst(
			Predicate<BlockPos> filter, BlockPos center, int radius, int limit
	) {
		if (limit <= 0 || radius < 0) return List.of();
		ArrayList<PoiRecord> candidates = new ArrayList<>();
		int x = center.getX(), y = center.getY(), z = center.getZ();
		scanRings(center, radius, new Nearest() {
			@Override
			public boolean accept(PoiRecord record, long distance) {
				if (filter == null || filter.test(record.getPos())) candidates.add(record);
				return false;
			}

			@Override
			void finishRing() {
				if (candidates.size() < limit) return;
				sortRecordsL2ThenInSquare(candidates, x, y, z);
				if (candidates.size() > limit) candidates.subList(limit, candidates.size()).clear();
				cutoff = distSq(x, y, z, candidates.getLast().getPos());
			}
		});
		if (candidates.isEmpty()) return List.of();
		sortRecordsL2ThenInSquare(candidates, x, y, z);
		int count = Math.min(limit, candidates.size());
		var result = new ArrayList<Pair<Holder<PoiType>, BlockPos>>(count);
		for (int i = 0; i < count; i++) {
			PoiRecord record = candidates.get(i);
			result.add(Pair.of(record.getPoiType(), record.getPos()));
		}
		return result;
	}

	/** Only publish a HOME or JOB_SITE memory after the target actually granted a ticket. */
	public static boolean takeAtIfPresent(PoiManager manager, Predicate<Holder<PoiType>> poiType, BlockPos target) {
		var section = manager.getOrLoad(SectionPos.asLong(target)).orElse(null);
		if (section == null) return false;
		PoiRecord record = section.getPoiRecord(target).orElse(null);
		return record != null && poiType.test(record.getPoiType()) && record.acquireTicket();
	}

	private static boolean matchesOccupancy(PoiRecord r, PoiManager.Occupancy occupancy) {
		return switch (occupancy) {
			case HAS_SPACE -> r.hasSpace();
			case IS_OCCUPIED -> r.isOccupied();
			case ANY -> true;
		};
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

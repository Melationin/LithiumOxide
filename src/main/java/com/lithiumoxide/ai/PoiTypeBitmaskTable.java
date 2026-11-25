package com.lithiumoxide.ai;

import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.VillagerProfession;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Per-registry mapping from {@link Holder}{@code <PoiType>} to 64-bit bitmask indices
 * (bits {@code 0..62} for exact types, bit {@code 63} as overflow bucket) plus a zero-alloc
 * identity cache for stateless {@link Predicate}{@code <Holder<PoiType>>} queries.
 */
public final class PoiTypeBitmaskTable {
	public static final int MAX_EXACT_TYPES = 63;
	public static final int OVERFLOW_BIT_INDEX = 63;
	public static final long OVERFLOW_BIT = 1L << OVERFLOW_BIT_INDEX;
	private static final int MAX_PRED_CACHE_SIZE = 256;

	public static final class PredMaskEntry {
		public final Predicate<Holder<PoiType>> predicate;
		public final long mask;

		PredMaskEntry(Predicate<Holder<PoiType>> predicate, long mask) {
			this.predicate = predicate;
			this.mask = mask;
		}
	}

	private final Holder<PoiType>[] idToHolder;
	private final Reference2IntOpenHashMap<Holder<PoiType>> holderToId;
	private final Set<Predicate<Holder<PoiType>>> knownCacheablePredicates;
	private final Reference2ObjectOpenHashMap<Predicate<Holder<PoiType>>, PredMaskEntry> predCache =
			new Reference2ObjectOpenHashMap<>(32);
	private volatile PredMaskEntry lastEntry;

	@SuppressWarnings("unchecked")
	public PoiTypeBitmaskTable(RegistryAccess registryAccess) {
		final HolderLookup.RegistryLookup<PoiType> poiReg =
				registryAccess.lookupOrThrow(Registries.POINT_OF_INTEREST_TYPE);
		final ArrayList<Holder<PoiType>> list = new ArrayList<>();
		poiReg.listElements().forEach(list::add);

		this.idToHolder = list.toArray(new Holder[0]);
		this.holderToId = new Reference2IntOpenHashMap<>(Math.max(16, this.idToHolder.length * 2));
		this.holderToId.defaultReturnValue(-1);
		for (int i = 0; i < this.idToHolder.length; i++) {
			this.holderToId.put(this.idToHolder[i], i);
		}

		final Set<Predicate<Holder<PoiType>>> known = Collections.newSetFromMap(new IdentityHashMap<>());
		known.add(PoiType.NONE);
		known.add(VillagerProfession.ALL_ACQUIRABLE_JOBS);
		final HolderLookup.RegistryLookup<VillagerProfession> profReg =
				registryAccess.lookupOrThrow(Registries.VILLAGER_PROFESSION);
		profReg.listElements().forEach(ref -> {
			final VillagerProfession prof = ref.value();
			known.add(prof.acquirableJobSite());
			known.add(prof.heldJobSite());
		});
		this.knownCacheablePredicates = known;
	}

	public int typeCount() {
		return this.idToHolder.length;
	}

	public int slotCount() {
		return Math.min(this.idToHolder.length, 64);
	}

	public int idOf(Holder<PoiType> holder) {
		return this.holderToId.getInt(holder);
	}

	public int slotOf(Holder<PoiType> holder) {
		final int id = this.holderToId.getInt(holder);
		if (id < 0 || id >= MAX_EXACT_TYPES) {
			return OVERFLOW_BIT_INDEX;
		}
		return id;
	}

	public long bitMaskFor(Holder<PoiType> holder) {
		return 1L << slotOf(holder);
	}

	public Holder<PoiType> holderForSlot(int slot) {
		return slot >= 0 && slot < MAX_EXACT_TYPES && slot < this.idToHolder.length
				? this.idToHolder[slot]
				: null;
	}

	public boolean isExactSingleBit(long mask) {
		return Long.bitCount(mask) == 1 && (mask & OVERFLOW_BIT) == 0L;
	}

	/**
	 * Resolves {@code predicate} into a cached {@link PredMaskEntry} if provably stateless,
	 * or returns {@code null} for dynamic/capturing predicates that should be tested lazily on
	 * visited bits during a single search.
	 */
	public PredMaskEntry resolveStaticMask(Predicate<Holder<PoiType>> predicate) {
		final PredMaskEntry last = this.lastEntry;
		if (last != null && last.predicate == predicate) {
			return last;
		}
		final PredMaskEntry cached = this.predCache.get(predicate);
		if (cached != null) {
			this.lastEntry = cached;
			return cached;
		}
		if (!isStatelessPredicate(predicate)) {
			return null;
		}
		long mask = 0L;
		final Holder<PoiType>[] holders = this.idToHolder;
		for (int i = 0; i < holders.length; i++) {
			if (predicate.test(holders[i])) {
				mask |= (i < MAX_EXACT_TYPES) ? (1L << i) : OVERFLOW_BIT;
			}
		}
		final PredMaskEntry created = new PredMaskEntry(predicate, mask);
		if (this.predCache.size() < MAX_PRED_CACHE_SIZE) {
			this.predCache.put(predicate, created);
		}
		this.lastEntry = created;
		return created;
	}

	private boolean isStatelessPredicate(Predicate<Holder<PoiType>> predicate) {
		return this.knownCacheablePredicates.contains(predicate)
				|| predicate.getClass().getDeclaredFields().length == 0;
	}
}

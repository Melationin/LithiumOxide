package com.lithiumoxide.ai;

import it.unimi.dsi.fastutil.objects.Reference2LongOpenHashMap;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.VillagerProfession;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Predicate;

public final class PoiTypeBitmaskTable {
	static final long OVERFLOW_BIT = Long.MIN_VALUE;
	private final List<Holder.Reference<PoiType>> types;
	private final Reference2LongOpenHashMap<Holder<PoiType>> bits = new Reference2LongOpenHashMap<>();
	private final IdentityHashMap<Predicate<Holder<PoiType>>, Long> masks = new IdentityHashMap<>();

	public PoiTypeBitmaskTable(RegistryAccess registries) {
		types = registries.lookupOrThrow(Registries.POINT_OF_INTEREST_TYPE).listElements().toList();
		bits.defaultReturnValue(OVERFLOW_BIT);
		for (int i = 0; i < Math.min(types.size(), 63); i++) bits.put(types.get(i), 1L << i);

		// Only stable filters get a cache entry. Resolve them lazily after tags are bound.
		masks.put(PoiType.NONE, null);
		masks.put(VillagerProfession.ALL_ACQUIRABLE_JOBS, null);
		registries.lookupOrThrow(Registries.VILLAGER_PROFESSION).listElements().forEach(ref -> {
			masks.put(ref.value().acquirableJobSite(), null);
			masks.put(ref.value().heldJobSite(), null);
		});
	}

	long bitMaskFor(Holder<PoiType> type) {
		return bits.getLong(type);
	}

	Holder<PoiType> holderForSlot(int slot) {
		return types.get(slot);
	}

	Long resolveStaticMask(Predicate<Holder<PoiType>> filter) {
		Long cached = masks.get(filter);
		if (cached != null || !masks.containsKey(filter)) return cached;
		long mask = 0;
		for (var type : types) {
			if (filter.test(type)) mask |= bitMaskFor(type);
		}
		masks.put(filter, mask);
		return mask;
	}
}

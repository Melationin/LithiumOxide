package com.lithiumoxide.ai;

import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;

/** One type mask per vertical section and their union for the whole column. */
public final class PoiColumnMask {
	public static final PoiColumnMask EMPTY = new PoiColumnMask(null, 0);
	public final PoiSection[] sections;
	final long[] masks;
	long types;
	private long nonEmpty;
	private final PoiTypeBitmaskTable table;

	public PoiColumnMask(PoiTypeBitmaskTable table, int height) {
		this.table = table;
		sections = new PoiSection[height];
		masks = new long[height];
	}

	int nextSection(int from) {
		if (sections.length > 64 || from >= sections.length) return from;
		return Long.numberOfTrailingZeros(nonEmpty & (-1L << from));
	}

	public void add(int index, PoiRecord record) {
		long bit = table.bitMaskFor(record.getPoiType());
		masks[index] |= bit;
		types |= bit;
		if (sections.length <= 64) nonEmpty |= 1L << index;
	}

	// Rebuild from the vanilla type buckets on bind or removal. Empty buckets may persist.
	public void refresh(int index) {
		long mask = 0;
		var section = (PoiSectionBitmaskAccess) sections[index];
		for (var entry : section.lithiumoxide$getByTypeMap().entrySet()) {
			if (!entry.getValue().isEmpty()) mask |= table.bitMaskFor(entry.getKey());
		}
		long old = masks[index];
		if (old == mask) return;
		masks[index] = mask;
		if (sections.length <= 64) {
			if (mask == 0) nonEmpty &= ~(1L << index);
			else nonEmpty |= 1L << index;
		}
		if ((old & ~mask) != 0) {
			types = 0;
			for (long sectionMask : masks) types |= sectionMask;
		} else {
			types |= mask;
		}
	}
}

package com.lithiumoxide.ai;

import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiSection;

/**
 * Per-chunk-column exact 64-bit POI bitmask summary and direct vertical section table.
 */
public final class PoiColumnMask {
	public static final PoiColumnMask EMPTY = new PoiColumnMask(0);

	public final PoiSection[] sections;
	public final long[] secAnyMask;
	public final long[] secHasSpaceMask;
	public final long[] secOccupiedMask;
	public final boolean useNonEmptyBitset;

	public long colAnyMask;
	public long colHasSpaceMask;
	public long colOccupiedMask;
	public long nonEmptyBits;

	public PoiColumnMask(int numSections) {
		this.sections = numSections > 0 ? new PoiSection[numSections] : new PoiSection[0];
		this.secAnyMask = numSections > 0 ? new long[numSections] : new long[0];
		this.secHasSpaceMask = numSections > 0 ? new long[numSections] : new long[0];
		this.secOccupiedMask = numSections > 0 ? new long[numSections] : new long[0];
		this.useNonEmptyBitset = numSections <= 64;
	}

	public long maskFor(PoiManager.Occupancy status) {
		return switch (status) {
			case HAS_SPACE -> this.colHasSpaceMask;
			case IS_OCCUPIED -> this.colOccupiedMask;
			case ANY -> this.colAnyMask;
		};
	}

	public long secMaskFor(PoiManager.Occupancy status, int yIndex) {
		return switch (status) {
			case HAS_SPACE -> this.secHasSpaceMask[yIndex];
			case IS_OCCUPIED -> this.secOccupiedMask[yIndex];
			case ANY -> this.secAnyMask[yIndex];
		};
	}

	public void updateSectionMasks(int yIndex, long anyMask, long hasSpaceMask, long occupiedMask) {
		if (yIndex < 0 || yIndex >= this.sections.length) {
			return;
		}
		if (this.secAnyMask[yIndex] == anyMask
				&& this.secHasSpaceMask[yIndex] == hasSpaceMask
				&& this.secOccupiedMask[yIndex] == occupiedMask) {
			return;
		}
		this.secAnyMask[yIndex] = anyMask;
		this.secHasSpaceMask[yIndex] = hasSpaceMask;
		this.secOccupiedMask[yIndex] = occupiedMask;
		if (this.useNonEmptyBitset) {
			final long bit = 1L << yIndex;
			if (anyMask != 0L) {
				this.nonEmptyBits |= bit;
			} else {
				this.nonEmptyBits &= ~bit;
			}
			recomputeColumnMasksBitset();
		} else {
			recomputeColumnMasksLoop();
		}
	}

	private void recomputeColumnMasksBitset() {
		long any = 0L;
		long hasSpace = 0L;
		long occupied = 0L;
		long bits = this.nonEmptyBits;
		while (bits != 0L) {
			final int yIdx = Long.numberOfTrailingZeros(bits);
			any |= this.secAnyMask[yIdx];
			hasSpace |= this.secHasSpaceMask[yIdx];
			occupied |= this.secOccupiedMask[yIdx];
			bits &= bits - 1L;
		}
		this.colAnyMask = any;
		this.colHasSpaceMask = hasSpace;
		this.colOccupiedMask = occupied;
	}

	private void recomputeColumnMasksLoop() {
		long any = 0L;
		long hasSpace = 0L;
		long occupied = 0L;
		final int len = this.sections.length;
		for (int i = 0; i < len; i++) {
			if (this.secAnyMask[i] != 0L) {
				any |= this.secAnyMask[i];
				hasSpace |= this.secHasSpaceMask[i];
				occupied |= this.secOccupiedMask[i];
			}
		}
		this.colAnyMask = any;
		this.colHasSpaceMask = hasSpace;
		this.colOccupiedMask = occupied;
	}
}

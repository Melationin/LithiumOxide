package com.lithiumoxide.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;

/**
 * Exposes chunk-column bitmasks and section geometry metadata on {@code PoiManager} / {@code SectionStorage}.
 */
public interface PoiManagerBitmaskAccess {
	PoiTypeBitmaskTable lithiumoxide$getTypeBitmaskTable();

	PoiColumnMask lithiumoxide$getOrLoadColumnMask(int cx, int cz);

	int lithiumoxide$getMinSectionY();

	int lithiumoxide$getMaxSectionY();

	int lithiumoxide$getSectionsCount();

	PoiRecord lithiumoxide$getPoiRecord(BlockPos pos);

	boolean lithiumoxide$verifyBitmasks();
}

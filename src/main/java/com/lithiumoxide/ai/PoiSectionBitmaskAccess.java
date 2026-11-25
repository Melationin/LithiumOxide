package com.lithiumoxide.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiType;

import java.util.Map;
import java.util.Set;

/**
 * Exposes per-section 64-bit POI bitmasks and direct type/record lookups on {@code PoiSection}.
 */
public interface PoiSectionBitmaskAccess {
	void lithiumoxide$bindToColumn(PoiTypeBitmaskTable table, PoiColumnMask column, int yIndex);

	boolean lithiumoxide$isBound();

	long lithiumoxide$getAnyMask();

	long lithiumoxide$getHasSpaceMask();

	long lithiumoxide$getOccupiedMask();

	void lithiumoxide$onTicketChanged(Holder<PoiType> poiType, int oldFree, int newFree);

	Set<PoiRecord> lithiumoxide$getRecordsByType(Holder<PoiType> poiType);

	Map<Holder<PoiType>, Set<PoiRecord>> lithiumoxide$getByTypeMap();

	PoiRecord lithiumoxide$getRecord(BlockPos pos);
}

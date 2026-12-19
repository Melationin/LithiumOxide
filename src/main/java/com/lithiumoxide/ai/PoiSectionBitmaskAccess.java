package com.lithiumoxide.ai;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiType;

import java.util.Map;
import java.util.Set;

public interface PoiSectionBitmaskAccess {
	void lithiumoxide$bindToColumn(PoiColumnMask column, int index);
	Map<Holder<PoiType>, Set<PoiRecord>> lithiumoxide$getByTypeMap();
}

package com.lithiumoxide.ai;

import net.minecraft.world.entity.ai.village.poi.PoiSection;

/**
 * Links a {@link net.minecraft.world.entity.ai.village.poi.PoiRecord} back to its owning
 * {@link PoiSection} so ticket acquisition/release updates sub-chunk occupancy bitmasks in O(1).
 */
public interface PoiRecordBitmaskAccess {
	void lithiumoxide$setOwnerSection(PoiSection section);

	PoiSection lithiumoxide$getOwnerSection();

	boolean lithiumoxide$acquireTicketDirect();
}

package com.lithiumoxide.ai;

import net.minecraft.core.GlobalPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;

import java.util.UUID;

public interface PoiRecordAccess {
	static PoiRecordAccess find(ServerLevel level, GlobalPos site) {
		if (site.dimension() != level.dimension()) return null;
		var section = level.getPoiManager().getOrLoad(SectionPos.asLong(site.pos())).orElse(null);
		return section == null ? null : (PoiRecordAccess) section.getPoiRecord(site.pos()).orElse(null);
	}

	UUID lithiumoxide$getClaimant();
	void lithiumoxide$setClaimant(UUID claimant);
}

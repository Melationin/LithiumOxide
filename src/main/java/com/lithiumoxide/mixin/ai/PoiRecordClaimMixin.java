package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PoiRecordAccess;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.UUID;

@Mixin(PoiRecord.class)
public abstract class PoiRecordClaimMixin implements PoiRecordAccess {
	@Unique private UUID lithiumoxide$claimant;

	@Override
	public UUID lithiumoxide$getClaimant() {
		return this.lithiumoxide$claimant;
	}

	@Override
	public void lithiumoxide$setClaimant(UUID claimant) {
		this.lithiumoxide$claimant = claimant;
	}

	@ModifyReturnValue(method = "releaseTicket", at = @At("RETURN"))
	private boolean lithiumoxide$clearClaim(boolean released) {
		if (released) this.lithiumoxide$claimant = null;
		return released;
	}
}

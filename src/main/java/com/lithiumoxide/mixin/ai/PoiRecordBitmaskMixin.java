package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PoiRecordBitmaskAccess;
import com.lithiumoxide.ai.PoiSectionBitmaskAccess;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

@Mixin(PoiRecord.class)
public abstract class PoiRecordBitmaskMixin implements PoiRecordBitmaskAccess {
	@Shadow
	@Final
	private Holder<PoiType> poiType;

	@Shadow
	private int freeTickets;

	@Shadow
	protected abstract boolean acquireTicket();

	@Unique
	private PoiSection lithiumoxide$ownerSection;

	@Override
	public void lithiumoxide$setOwnerSection(PoiSection section) {
		this.lithiumoxide$ownerSection = section;
	}

	@Override
	public PoiSection lithiumoxide$getOwnerSection() {
		return this.lithiumoxide$ownerSection;
	}

	@Override
	public boolean lithiumoxide$acquireTicketDirect() {
		return this.acquireTicket();
	}

	@WrapMethod(method = "acquireTicket")
	private boolean lithiumoxide$wrapAcquireTicket(Operation<Boolean> original) {
		final int oldFree = this.freeTickets;
		final boolean acquired = original.call();
		if (acquired && this.lithiumoxide$ownerSection != null) {
			((PoiSectionBitmaskAccess) this.lithiumoxide$ownerSection)
					.lithiumoxide$onTicketChanged(this.poiType, oldFree, this.freeTickets);
		}
		return acquired;
	}

	@WrapMethod(method = "releaseTicket")
	private boolean lithiumoxide$wrapReleaseTicket(Operation<Boolean> original) {
		final int oldFree = this.freeTickets;
		final boolean released = original.call();
		if (released && this.lithiumoxide$ownerSection != null) {
			((PoiSectionBitmaskAccess) this.lithiumoxide$ownerSection)
					.lithiumoxide$onTicketChanged(this.poiType, oldFree, this.freeTickets);
		}
		return released;
	}
}

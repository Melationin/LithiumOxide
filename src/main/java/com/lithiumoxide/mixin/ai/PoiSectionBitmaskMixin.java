package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PoiColumnMask;
import com.lithiumoxide.ai.PoiRecordBitmaskAccess;
import com.lithiumoxide.ai.PoiSectionBitmaskAccess;
import com.lithiumoxide.ai.PoiTypeBitmaskTable;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.shorts.Short2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiSection;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Arrays;
import java.util.Map;
import java.util.Set;

@Mixin(PoiSection.class)
public abstract class PoiSectionBitmaskMixin implements PoiSectionBitmaskAccess {
	@Shadow
	@Final
	private Short2ObjectMap<PoiRecord> records;

	@Shadow
	@Final
	private Map<Holder<PoiType>, Set<PoiRecord>> byType;

	@Unique
	private PoiTypeBitmaskTable lithiumoxide$typeTable;

	@Unique
	private PoiColumnMask lithiumoxide$columnMask;

	@Unique
	private int lithiumoxide$yIndex = -1;

	@Unique
	private int[] lithiumoxide$totalCounts;

	@Unique
	private int[] lithiumoxide$freeCounts;

	@Unique
	private int[] lithiumoxide$occupiedCounts;

	@Unique
	private long lithiumoxide$anyMask;

	@Unique
	private long lithiumoxide$hasSpaceMask;

	@Unique
	private long lithiumoxide$occupiedMask;

	@Override
	public void lithiumoxide$bindToColumn(PoiTypeBitmaskTable table, PoiColumnMask column, int yIndex) {
		if (this.lithiumoxide$typeTable == table
				&& this.lithiumoxide$columnMask == column
				&& this.lithiumoxide$yIndex == yIndex) {
			return;
		}
		this.lithiumoxide$typeTable = table;
		this.lithiumoxide$columnMask = column;
		this.lithiumoxide$yIndex = yIndex;

		final int slots = table.slotCount();
		if (this.lithiumoxide$totalCounts == null || this.lithiumoxide$totalCounts.length != slots) {
			this.lithiumoxide$totalCounts = new int[slots];
			this.lithiumoxide$freeCounts = new int[slots];
			this.lithiumoxide$occupiedCounts = new int[slots];
		} else {
			Arrays.fill(this.lithiumoxide$totalCounts, 0);
			Arrays.fill(this.lithiumoxide$freeCounts, 0);
			Arrays.fill(this.lithiumoxide$occupiedCounts, 0);
		}
		this.lithiumoxide$anyMask = 0L;
		this.lithiumoxide$hasSpaceMask = 0L;
		this.lithiumoxide$occupiedMask = 0L;

		final PoiSection self = (PoiSection) (Object) this;
		for (PoiRecord record : this.records.values()) {
			((PoiRecordBitmaskAccess) record).lithiumoxide$setOwnerSection(self);
			lithiumoxide$adjustCounts(
					record.getPoiType(),
					1,
					record.hasSpace() ? 1 : 0,
					record.isOccupied() ? 1 : 0
			);
		}
		lithiumoxide$pushMasks();
	}

	@Override
	public boolean lithiumoxide$isBound() {
		return this.lithiumoxide$columnMask != null && this.lithiumoxide$typeTable != null;
	}

	@Override
	public long lithiumoxide$getAnyMask() {
		return this.lithiumoxide$anyMask;
	}

	@Override
	public long lithiumoxide$getHasSpaceMask() {
		return this.lithiumoxide$hasSpaceMask;
	}

	@Override
	public long lithiumoxide$getOccupiedMask() {
		return this.lithiumoxide$occupiedMask;
	}

	@Override
	public void lithiumoxide$onTicketChanged(Holder<PoiType> poiType, int oldFree, int newFree) {
		if (this.lithiumoxide$typeTable == null) {
			return;
		}
		final int maxTickets = poiType.value().maxTickets();
		final int dFree = (newFree > 0 ? 1 : 0) - (oldFree > 0 ? 1 : 0);
		final int dOccupied = (newFree != maxTickets ? 1 : 0) - (oldFree != maxTickets ? 1 : 0);
		if (dFree == 0 && dOccupied == 0) {
			return;
		}
		lithiumoxide$adjustCounts(poiType, 0, dFree, dOccupied);
		lithiumoxide$pushMasks();
	}

	@Override
	public Set<PoiRecord> lithiumoxide$getRecordsByType(Holder<PoiType> poiType) {
		return this.byType.get(poiType);
	}

	@Override
	public Map<Holder<PoiType>, Set<PoiRecord>> lithiumoxide$getByTypeMap() {
		return this.byType;
	}

	@Override
	public PoiRecord lithiumoxide$getRecord(BlockPos pos) {
		return this.records.get(SectionPos.sectionRelativePos(pos));
	}

	@WrapMethod(method = "add(Lnet/minecraft/world/entity/ai/village/poi/PoiRecord;)Z")
	private boolean lithiumoxide$wrapAdd(PoiRecord record, Operation<Boolean> original) {
		final short rel = SectionPos.sectionRelativePos(record.getPos());
		final PoiRecord previous = this.records.get(rel);
		final boolean added = original.call(record);
		if (!added) {
			return false;
		}
		((PoiRecordBitmaskAccess) record).lithiumoxide$setOwnerSection((PoiSection) (Object) this);
		if (this.lithiumoxide$typeTable != null) {
			if (previous != null && previous != record) {
				((PoiRecordBitmaskAccess) previous).lithiumoxide$setOwnerSection(null);
				lithiumoxide$adjustCounts(
						previous.getPoiType(),
						-1,
						previous.hasSpace() ? -1 : 0,
						previous.isOccupied() ? -1 : 0
				);
			}
			lithiumoxide$adjustCounts(
					record.getPoiType(),
					1,
					record.hasSpace() ? 1 : 0,
					record.isOccupied() ? 1 : 0
			);
			lithiumoxide$pushMasks();
		}
		return true;
	}

	@WrapMethod(method = "remove(Lnet/minecraft/core/BlockPos;)V")
	private void lithiumoxide$wrapRemove(BlockPos pos, Operation<Void> original) {
		final short rel = SectionPos.sectionRelativePos(pos);
		final PoiRecord existing = this.records.get(rel);
		original.call(pos);
		if (existing != null) {
			((PoiRecordBitmaskAccess) existing).lithiumoxide$setOwnerSection(null);
			if (this.lithiumoxide$typeTable != null) {
				lithiumoxide$adjustCounts(
						existing.getPoiType(),
						-1,
						existing.hasSpace() ? -1 : 0,
						existing.isOccupied() ? -1 : 0
				);
				lithiumoxide$pushMasks();
			}
		}
	}

	@Inject(method = "clear()V", at = @At("HEAD"))
	private void lithiumoxide$onClear(CallbackInfo ci) {
		for (PoiRecord record : this.records.values()) {
			((PoiRecordBitmaskAccess) record).lithiumoxide$setOwnerSection(null);
		}
		if (this.lithiumoxide$typeTable != null) {
			Arrays.fill(this.lithiumoxide$totalCounts, 0);
			Arrays.fill(this.lithiumoxide$freeCounts, 0);
			Arrays.fill(this.lithiumoxide$occupiedCounts, 0);
			this.lithiumoxide$anyMask = 0L;
			this.lithiumoxide$hasSpaceMask = 0L;
			this.lithiumoxide$occupiedMask = 0L;
			lithiumoxide$pushMasks();
		}
	}

	@Unique
	private void lithiumoxide$adjustCounts(Holder<PoiType> poiType, int dTotal, int dFree, int dOccupied) {
		final int slot = this.lithiumoxide$typeTable.slotOf(poiType);
		final long bit = 1L << slot;
		if (dTotal != 0) {
			final int next = Math.max(0, this.lithiumoxide$totalCounts[slot] + dTotal);
			this.lithiumoxide$totalCounts[slot] = next;
			if (next > 0) {
				this.lithiumoxide$anyMask |= bit;
			} else {
				this.lithiumoxide$anyMask &= ~bit;
			}
		}
		if (dFree != 0) {
			final int next = Math.max(0, this.lithiumoxide$freeCounts[slot] + dFree);
			this.lithiumoxide$freeCounts[slot] = next;
			if (next > 0) {
				this.lithiumoxide$hasSpaceMask |= bit;
			} else {
				this.lithiumoxide$hasSpaceMask &= ~bit;
			}
		}
		if (dOccupied != 0) {
			final int next = Math.max(0, this.lithiumoxide$occupiedCounts[slot] + dOccupied);
			this.lithiumoxide$occupiedCounts[slot] = next;
			if (next > 0) {
				this.lithiumoxide$occupiedMask |= bit;
			} else {
				this.lithiumoxide$occupiedMask &= ~bit;
			}
		}
	}

	@Unique
	private void lithiumoxide$pushMasks() {
		if (this.lithiumoxide$columnMask != null) {
			this.lithiumoxide$columnMask.updateSectionMasks(
					this.lithiumoxide$yIndex,
					this.lithiumoxide$anyMask,
					this.lithiumoxide$hasSpaceMask,
					this.lithiumoxide$occupiedMask
			);
		}
	}
}

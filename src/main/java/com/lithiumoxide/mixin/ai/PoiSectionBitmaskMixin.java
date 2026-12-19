package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.PoiColumnMask;
import com.lithiumoxide.ai.PoiSectionBitmaskAccess;
import net.minecraft.core.Holder;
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
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.Set;

@Mixin(PoiSection.class)
public abstract class PoiSectionBitmaskMixin implements PoiSectionBitmaskAccess {
	@Shadow @Final private Map<Holder<PoiType>, Set<PoiRecord>> byType;
	@Unique private PoiColumnMask lithiumoxide$column;
	@Unique private int lithiumoxide$index;

	@Override
	public Map<Holder<PoiType>, Set<PoiRecord>> lithiumoxide$getByTypeMap() {
		return byType;
	}

	@Override
	public void lithiumoxide$bindToColumn(PoiColumnMask column, int index) {
		lithiumoxide$column = column;
		lithiumoxide$index = index;
		column.sections[index] = (PoiSection) (Object) this;
		column.refresh(index);
	}

	@Inject(method = "add(Lnet/minecraft/world/entity/ai/village/poi/PoiRecord;)Z", at = @At("RETURN"))
	private void lithiumoxide$onAdd(PoiRecord record, CallbackInfoReturnable<Boolean> cir) {
		if (lithiumoxide$column != null && cir.getReturnValueZ()) lithiumoxide$column.add(lithiumoxide$index, record);
	}

	@Inject(method = {"remove", "clear"}, at = @At("RETURN"))
	private void lithiumoxide$onRemove(CallbackInfo ci) {
		if (lithiumoxide$column != null) lithiumoxide$column.refresh(lithiumoxide$index);
	}
}

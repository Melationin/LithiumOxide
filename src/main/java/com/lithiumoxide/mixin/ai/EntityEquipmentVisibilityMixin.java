package com.lithiumoxide.mixin.ai;

import com.lithiumoxide.ai.EntityEquipmentVisibilityAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.EnumMap;

@Mixin(EntityEquipment.class)
public abstract class EntityEquipmentVisibilityMixin implements EntityEquipmentVisibilityAccess {
	@Shadow
	@Final
	private EnumMap<EquipmentSlot, ItemStack> items;

	@Unique
	private boolean lithiumoxide$hasMobVisibility;

	@Inject(method = "<init>(Ljava/util/EnumMap;)V", at = @At("RETURN"))
	private void lithiumoxide$onInit(EnumMap<EquipmentSlot, ItemStack> initialItems, CallbackInfo ci) {
		if (!this.items.isEmpty()) {
			this.lithiumoxide$recomputeMobVisibility();
		}
	}

	@Inject(method = "set", at = @At("RETURN"))
	private void lithiumoxide$onSet(EquipmentSlot slot, ItemStack stack, CallbackInfoReturnable<ItemStack> cir) {
		if (!stack.isEmpty() && stack.get(DataComponents.MOB_VISIBILITY) != null) {
			this.lithiumoxide$hasMobVisibility = true;
		} else if (this.lithiumoxide$hasMobVisibility) {
			this.lithiumoxide$recomputeMobVisibility();
		}
	}

	@Inject(method = "setAll", at = @At("RETURN"))
	private void lithiumoxide$onSetAll(EntityEquipment other, CallbackInfo ci) {
		this.lithiumoxide$hasMobVisibility = ((EntityEquipmentVisibilityAccess) (Object) other).lithiumoxide$hasMobVisibility();
	}

	@Inject(method = "clear", at = @At("RETURN"))
	private void lithiumoxide$onClear(CallbackInfo ci) {
		this.lithiumoxide$hasMobVisibility = false;
	}

	@Unique
	private void lithiumoxide$recomputeMobVisibility() {
		for (ItemStack stack : this.items.values()) {
			if (!stack.isEmpty() && stack.get(DataComponents.MOB_VISIBILITY) != null) {
				this.lithiumoxide$hasMobVisibility = true;
				return;
			}
		}
		this.lithiumoxide$hasMobVisibility = false;
	}

	@Override
	public boolean lithiumoxide$hasMobVisibility() {
		return this.lithiumoxide$hasMobVisibility;
	}
}

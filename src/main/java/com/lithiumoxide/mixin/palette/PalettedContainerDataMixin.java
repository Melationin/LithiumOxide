package com.lithiumoxide.mixin.palette;

import com.lithiumoxide.palette.Pow2PaletteHelper;
import net.minecraft.core.IdMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.BitStorage;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.Configuration;
import net.minecraft.world.level.chunk.Palette;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net/minecraft/world/level/chunk/PalettedContainer$Data")
public abstract class PalettedContainerDataMixin<T> {
	@Shadow
	@Final
	private Configuration configuration;

	@Shadow
	@Final
	private BitStorage storage;

	@Shadow
	@Final
	private Palette<T> palette;

	@Inject(method = "getSerializedSize(Lnet/minecraft/core/IdMap;)I", at = @At("HEAD"), cancellable = true)
	private void lithiumoxide$getSerializedSizePow2(IdMap<T> idMap, CallbackInfoReturnable<Integer> cir) {
		final int memBits = this.storage.getBits();
		if (memBits == 0) {
			return;
		}
		final int globalBits = Mth.ceillog2(idMap.size());
		final int wireBits = Pow2PaletteHelper.getWireBits(this.configuration, memBits, this.palette, globalBits);
		if (wireBits != memBits) {
			cir.setReturnValue(Pow2PaletteHelper.computeSerializedSize(
					this.configuration, this.palette, idMap, this.storage.getSize(), wireBits
			));
		}
	}

	@Inject(
			method = "write(Lnet/minecraft/network/FriendlyByteBuf;Lnet/minecraft/core/IdMap;)V",
			at = @At("HEAD"),
			cancellable = true
	)
	private void lithiumoxide$writePow2(FriendlyByteBuf buf, IdMap<T> idMap, CallbackInfo ci) {
		final int memBits = this.storage.getBits();
		if (memBits == 0) {
			return;
		}
		final int globalBits = Mth.ceillog2(idMap.size());
		final int wireBits = Pow2PaletteHelper.getWireBits(this.configuration, memBits, this.palette, globalBits);
		if (wireBits != memBits) {
			Pow2PaletteHelper.writeRepacked(buf, this.configuration, this.palette, idMap, this.storage, wireBits);
			ci.cancel();
		}
	}
}

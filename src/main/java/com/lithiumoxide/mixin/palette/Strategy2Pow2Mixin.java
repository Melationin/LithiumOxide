package com.lithiumoxide.mixin.palette;

import com.lithiumoxide.palette.PaletteConfig;
import com.lithiumoxide.palette.Pow2Configuration;
import com.lithiumoxide.palette.Pow2PaletteHelper;
import net.minecraft.core.IdMap;
import net.minecraft.world.level.chunk.Configuration;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.Palette;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net/minecraft/world/level/chunk/Strategy$2", priority = 1100)
public abstract class Strategy2Pow2Mixin<T> {
	@Unique
	private Configuration lithiumoxide$threeToFour;

	@Unique
	private Configuration[] lithiumoxide$globalConfigs;

	@Unique
	private int lithiumoxide$globalPow2Bits;

	@Unique
	private boolean lithiumoxide$needsGlobalRepack;

	@Shadow
	public abstract Configuration getConfigurationForBitCount(int bits);

	@Inject(method = "<init>(Lnet/minecraft/core/IdMap;I)V", at = @At("RETURN"))
	private void lithiumoxide$initConfigs(IdMap<T> globalMap, int bitsPerAxis, CallbackInfo ci) {
		final Configuration threeBit = this.getConfigurationForBitCount(3);
		final Palette.Factory hashFactory = (threeBit instanceof Configuration.Simple simple)
				? simple.factory()
				: HashMapPalette::create;

		this.lithiumoxide$threeToFour = new Pow2Configuration(hashFactory, 4, 3, 3);

		final int globalBits = ((StrategyAccess) (Object) this).lithiumoxide$getGlobalPaletteBitsInMemory();
		final int pow2GlobalBits = Pow2PaletteHelper.roundUpPow2(globalBits);
		this.lithiumoxide$globalPow2Bits = pow2GlobalBits;
		this.lithiumoxide$needsGlobalRepack = pow2GlobalBits != globalBits;
		if (this.lithiumoxide$needsGlobalRepack) {
			final Configuration[] cached = new Configuration[5];
			for (int i = 0; i < cached.length; i++) {
				cached[i] = new Configuration.Global(pow2GlobalBits, 4 + i);
			}
			this.lithiumoxide$globalConfigs = cached;
		}
	}

	@Inject(
			method = "getConfigurationForBitCount(I)Lnet/minecraft/world/level/chunk/Configuration;",
			at = @At("RETURN"),
			cancellable = true
	)
	private void lithiumoxide$mapToPow2(int bits, CallbackInfoReturnable<Configuration> cir) {
		if (!PaletteConfig.isEnabled()) {
			return;
		}
		switch (bits) {
			case 0, 1, 2 -> {
				// Already power of two: ZERO_BITS, ONE_BIT_LINEAR, TWO_BITS_LINEAR.
			}
			case 3 -> {
				if (this.lithiumoxide$threeToFour != null) {
					cir.setReturnValue(this.lithiumoxide$threeToFour);
				}
			}
			default -> {
				if (this.lithiumoxide$needsGlobalRepack) {
					if (bits >= 4 && bits <= 8) {
						cir.setReturnValue(this.lithiumoxide$globalConfigs[bits - 4]);
					} else {
						cir.setReturnValue(new Configuration.Global(this.lithiumoxide$globalPow2Bits, bits));
					}
				}
			}
		}
	}
}

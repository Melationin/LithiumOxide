package com.lithiumoxide.mixin.palette;

import com.lithiumoxide.palette.PaletteConfig;
import com.lithiumoxide.palette.Pow2Configuration;
import com.lithiumoxide.palette.Pow2PaletteHelper;
import net.minecraft.core.IdMap;
import net.minecraft.world.level.chunk.Configuration;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.chunk.LinearPalette;
import net.minecraft.world.level.chunk.Palette;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(targets = "net/minecraft/world/level/chunk/Strategy$1", priority = 1100)
public abstract class Strategy1Pow2Mixin<T> {
	@Unique
	private static final Configuration LITHIUMOXIDE$ONE_BIT_LINEAR =
			new Pow2Configuration(LinearPalette::create, 1, 4, 4);

	@Unique
	private static final Configuration LITHIUMOXIDE$TWO_BITS_LINEAR =
			new Pow2Configuration(LinearPalette::create, 2, 4, 4);

	@Unique
	private Configuration lithiumoxide$fiveToEight;

	@Unique
	private Configuration lithiumoxide$sixToEight;

	@Unique
	private Configuration lithiumoxide$sevenToEight;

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
		final Configuration eightBit = this.getConfigurationForBitCount(8);
		final Palette.Factory hashFactory = (eightBit instanceof Configuration.Simple simple)
				? simple.factory()
				: HashMapPalette::create;

		this.lithiumoxide$fiveToEight = new Pow2Configuration(hashFactory, 8, 5, 8);
		this.lithiumoxide$sixToEight = new Pow2Configuration(hashFactory, 8, 6, 8);
		this.lithiumoxide$sevenToEight = new Pow2Configuration(hashFactory, 8, 7, 8);

		final int globalBits = ((StrategyAccess) (Object) this).lithiumoxide$getGlobalPaletteBitsInMemory();
		final int pow2GlobalBits = Pow2PaletteHelper.roundUpPow2(globalBits);
		this.lithiumoxide$globalPow2Bits = pow2GlobalBits;
		this.lithiumoxide$needsGlobalRepack = pow2GlobalBits != globalBits;
		if (this.lithiumoxide$needsGlobalRepack) {
			final Configuration[] cached = new Configuration[8];
			for (int i = 0; i < cached.length; i++) {
				cached[i] = new Configuration.Global(pow2GlobalBits, 9 + i);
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
			case 0, 3, 4, 8 -> {
				// 0 -> ZERO_BITS; 3, 4 -> Lithium HASH_4BIT (4-bit pow2); 8 -> Lithium HASH_8BIT (8-bit pow2).
			}
			case 1 -> cir.setReturnValue(LITHIUMOXIDE$ONE_BIT_LINEAR);
			case 2 -> cir.setReturnValue(LITHIUMOXIDE$TWO_BITS_LINEAR);
			case 5 -> cir.setReturnValue(this.lithiumoxide$fiveToEight);
			case 6 -> cir.setReturnValue(this.lithiumoxide$sixToEight);
			case 7 -> cir.setReturnValue(this.lithiumoxide$sevenToEight);
			default -> {
				if (this.lithiumoxide$needsGlobalRepack) {
					if (bits >= 9 && bits <= 16) {
						cir.setReturnValue(this.lithiumoxide$globalConfigs[bits - 9]);
					} else {
						cir.setReturnValue(new Configuration.Global(this.lithiumoxide$globalPow2Bits, bits));
					}
				}
			}
		}
	}
}

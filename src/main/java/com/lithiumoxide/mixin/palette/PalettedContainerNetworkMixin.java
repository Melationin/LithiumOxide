package com.lithiumoxide.mixin.palette;

import com.lithiumoxide.palette.Pow2PaletteHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.BitStorage;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PalettedContainer.class)
public abstract class PalettedContainerNetworkMixin {
	@Unique
	private int lithiumoxide$pendingWireBits;

	@Unique
	private BitStorage lithiumoxide$pendingStorage;

	@Redirect(
			method = "read(Lnet/minecraft/network/FriendlyByteBuf;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/network/FriendlyByteBuf;readByte()B"
			)
	)
	private byte lithiumoxide$captureReadBits(FriendlyByteBuf buf) {
		final byte bits = buf.readByte();
		this.lithiumoxide$pendingWireBits = bits;
		return bits;
	}

	@Redirect(
			method = "read(Lnet/minecraft/network/FriendlyByteBuf;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/util/BitStorage;getRaw()[J"
			)
	)
	private long[] lithiumoxide$captureStorage(BitStorage storage) {
		this.lithiumoxide$pendingStorage = storage;
		return storage.getRaw();
	}

	@Redirect(
			method = "read(Lnet/minecraft/network/FriendlyByteBuf;)V",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/network/FriendlyByteBuf;readFixedSizeLongArray([J)[J"
			)
	)
	private long[] lithiumoxide$readLongArray(FriendlyByteBuf buf, long[] array) {
		final BitStorage storage = this.lithiumoxide$pendingStorage;
		this.lithiumoxide$pendingStorage = null;
		final int wireBits = this.lithiumoxide$pendingWireBits;
		if (storage != null && wireBits > 0 && wireBits != storage.getBits()) {
			Pow2PaletteHelper.readRepacked(buf, storage, wireBits);
			return array;
		}
		return buf.readFixedSizeLongArray(array);
	}
}

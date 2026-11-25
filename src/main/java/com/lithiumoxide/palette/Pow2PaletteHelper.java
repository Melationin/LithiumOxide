package com.lithiumoxide.palette;

import net.minecraft.core.IdMap;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.util.BitStorage;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.Configuration;
import net.minecraft.world.level.chunk.Palette;

/**
 * Helpers for power-of-two bit-width rounding and vanilla-compatible network repacking.
 */
public final class Pow2PaletteHelper {
	private Pow2PaletteHelper() {
	}

	public static int roundUpPow2(int bits) {
		if (bits <= 0) {
			return 0;
		}
		if (bits == 1) {
			return 1;
		}
		return 1 << (32 - Integer.numberOfLeadingZeros(bits - 1));
	}

	public static int getWireBits(Configuration config, int memBits, Palette<?> palette, int globalBitsInMemory) {
		if (memBits == 0) {
			return 0;
		}
		if (config instanceof Pow2Configuration pow2) {
			final int wireBits = pow2.bitsInWire();
			if (wireBits < memBits && palette.getSize() > (1 << wireBits)) {
				return globalBitsInMemory;
			}
			return wireBits;
		}
		if (config.alwaysRepack()) {
			return globalBitsInMemory;
		}
		return memBits;
	}

	public static <T> int computeSerializedSize(
			Configuration config,
			Palette<T> palette,
			IdMap<T> idMap,
			int entryCount,
			int wireBits
	) {
		final int valuesPerLong = 64 / wireBits;
		final int longCount = (entryCount + valuesPerLong - 1) / valuesPerLong;
		if (usesGlobalWireFallback(config, palette)) {
			return 1 + longCount * Long.BYTES;
		}
		return 1 + palette.getSerializedSize(idMap) + longCount * Long.BYTES;
	}

	public static <T> void writeRepacked(
			FriendlyByteBuf buf,
			Configuration config,
			Palette<T> palette,
			IdMap<T> idMap,
			BitStorage storage,
			int wireBits
	) {
		buf.writeByte(wireBits);
		final int entryCount = storage.getSize();
		final int[] unpacked = new int[entryCount];
		storage.unpack(unpacked);

		if (usesGlobalWireFallback(config, palette)) {
			for (int i = 0; i < entryCount; i++) {
				final int id = idMap.getId(palette.valueFor(unpacked[i]));
				unpacked[i] = id == -1 ? 0 : id;
			}
		} else {
			palette.write(buf, idMap);
		}

		final SimpleBitStorage wireStorage = new SimpleBitStorage(wireBits, entryCount, unpacked);
		buf.writeFixedSizeLongArray(wireStorage.getRaw());
	}

	public static void readRepacked(FriendlyByteBuf buf, BitStorage dstStorage, int wireBits) {
		final int entryCount = dstStorage.getSize();
		final int valuesPerLong = 64 / wireBits;
		final int longCount = (entryCount + valuesPerLong - 1) / valuesPerLong;
		final long[] wireLongs = new long[longCount];
		buf.readFixedSizeLongArray(wireLongs);

		final SimpleBitStorage wireStorage = new SimpleBitStorage(wireBits, entryCount, wireLongs);
		final int[] unpacked = new int[entryCount];
		wireStorage.unpack(unpacked);

		final SimpleBitStorage repacked = new SimpleBitStorage(dstStorage.getBits(), entryCount, unpacked);
		final long[] dstRaw = dstStorage.getRaw();
		System.arraycopy(repacked.getRaw(), 0, dstRaw, 0, dstRaw.length);
	}

	private static boolean usesGlobalWireFallback(Configuration config, Palette<?> palette) {
		if (config instanceof Pow2Configuration pow2) {
			final int wireBits = pow2.bitsInWire();
			return wireBits < pow2.bitsInMemory() && palette.getSize() > (1 << wireBits);
		}
		return false;
	}
}

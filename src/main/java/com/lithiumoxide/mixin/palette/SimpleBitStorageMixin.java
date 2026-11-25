package com.lithiumoxide.mixin.palette;

import com.lithiumoxide.palette.PaletteConfig;
import net.minecraft.util.SimpleBitStorage;
import org.apache.commons.lang3.Validate;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Replaces magic multiply-add-shift division with pure shift+mask indexing
 * on {@link SimpleBitStorage} for power-of-two bit widths ({1, 2, 4, 8, 16, 32}).
 *
 * <p>Preserves {@link Validate#inclusiveBetween} call sites in {@code get}, {@code set},
 * and {@code getAndSet} so Lithium's {@code chunk.no_validation.SimpleBitStorageMixin}
 * continues to redirect them to no-ops cleanly.
 */
@Mixin(value = SimpleBitStorage.class, priority = 900)
public abstract class SimpleBitStorageMixin {
	@Shadow
	@Final
	private long[] data;

	@Shadow
	@Final
	private int bits;

	@Shadow
	@Final
	private long mask;

	@Shadow
	@Final
	private int size;

	@Shadow
	@Final
	private int valuesPerLong;

	@Shadow
	private int cellIndex(int index) {
		throw new AssertionError();
	}

	@Unique
	private int lithiumoxide$indexShift;

	@Unique
	private int lithiumoxide$indexMask;

	@Unique
	private int lithiumoxide$bitShift;

	@Inject(method = "<init>(II[J)V", at = @At("RETURN"))
	private void lithiumoxide$initPow2(int bits, int size, long[] data, CallbackInfo ci) {
		if (Integer.bitCount(bits) == 1) {
			final int bitShift = Integer.numberOfTrailingZeros(bits);
			final int indexShift = 6 - bitShift;
			this.lithiumoxide$bitShift = bitShift;
			this.lithiumoxide$indexShift = indexShift;
			this.lithiumoxide$indexMask = (1 << indexShift) - 1;
		} else {
			this.lithiumoxide$bitShift = 0;
			this.lithiumoxide$indexShift = -1;
			this.lithiumoxide$indexMask = 0;
		}
	}

	/**
	 * @author LithiumOxide
	 * @reason Shift+mask fast path for power-of-two bit widths with out-of-line slow fallback.
	 */
	@Overwrite
	public int get(int index) {
		Validate.inclusiveBetween(0L, (long) (this.size - 1), (long) index);
		if (PaletteConfig.isEnabled()) {
			final int indexShift = this.lithiumoxide$indexShift;
			if (indexShift >= 0) {
				final int cell = index >>> indexShift;
				final int bitOffset = (index & this.lithiumoxide$indexMask) << this.lithiumoxide$bitShift;
				return (int) (this.data[cell] >>> bitOffset & this.mask);
			}
		}
		return this.lithiumoxide$getSlow(index);
	}

	/**
	 * @author LithiumOxide
	 * @reason Shift+mask fast path for power-of-two bit widths with out-of-line slow fallback.
	 */
	@Overwrite
	public void set(int index, int value) {
		Validate.inclusiveBetween(0L, (long) (this.size - 1), (long) index);
		Validate.inclusiveBetween(0L, this.mask, (long) value);
		if (PaletteConfig.isEnabled()) {
			final int indexShift = this.lithiumoxide$indexShift;
			if (indexShift >= 0) {
				final int cell = index >>> indexShift;
				final long word = this.data[cell];
				final int bitOffset = (index & this.lithiumoxide$indexMask) << this.lithiumoxide$bitShift;
				final long mask = this.mask;
				this.data[cell] = word & ~(mask << bitOffset) | ((long) value & mask) << bitOffset;
				return;
			}
		}
		this.lithiumoxide$setSlow(index, value);
	}

	/**
	 * @author LithiumOxide
	 * @reason Shift+mask fast path for power-of-two bit widths with out-of-line slow fallback.
	 */
	@Overwrite
	public int getAndSet(int index, int value) {
		Validate.inclusiveBetween(0L, (long) (this.size - 1), (long) index);
		Validate.inclusiveBetween(0L, this.mask, (long) value);
		if (PaletteConfig.isEnabled()) {
			final int indexShift = this.lithiumoxide$indexShift;
			if (indexShift >= 0) {
				final int cell = index >>> indexShift;
				final long word = this.data[cell];
				final int bitOffset = (index & this.lithiumoxide$indexMask) << this.lithiumoxide$bitShift;
				final long mask = this.mask;
				final int prev = (int) (word >>> bitOffset & mask);
				this.data[cell] = word & ~(mask << bitOffset) | ((long) value & mask) << bitOffset;
				return prev;
			}
		}
		return this.lithiumoxide$getAndSetSlow(index, value);
	}

	@Unique
	private int lithiumoxide$getSlow(int index) {
		final int cell = this.cellIndex(index);
		final long word = this.data[cell];
		final int bitOffset = (index - cell * this.valuesPerLong) * this.bits;
		return (int) (word >>> bitOffset & this.mask);
	}

	@Unique
	private void lithiumoxide$setSlow(int index, int value) {
		final int cell = this.cellIndex(index);
		final long word = this.data[cell];
		final int bitOffset = (index - cell * this.valuesPerLong) * this.bits;
		final long mask = this.mask;
		this.data[cell] = word & ~(mask << bitOffset) | ((long) value & mask) << bitOffset;
	}

	@Unique
	private int lithiumoxide$getAndSetSlow(int index, int value) {
		final int cell = this.cellIndex(index);
		final long word = this.data[cell];
		final int bitOffset = (index - cell * this.valuesPerLong) * this.bits;
		final long mask = this.mask;
		final int prev = (int) (word >>> bitOffset & mask);
		this.data[cell] = word & ~(mask << bitOffset) | ((long) value & mask) << bitOffset;
		return prev;
	}
}
